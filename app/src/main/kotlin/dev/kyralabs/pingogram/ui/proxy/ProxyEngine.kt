package dev.kyralabs.pingogram.ui.proxy

import android.content.Context
import android.content.Intent
import android.net.VpnService
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Proxy
import dev.kyralabs.pingogram.core.domain.model.ProxyType
import dev.kyralabs.pingogram.core.domain.model.SavedProxy
import dev.kyralabs.pingogram.core.domain.repository.ProxyRepository
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Stage 5.2: owns the whole proxy connection — sing-box core, VPN service
 * and the TDLib proxy entry — behind one [state] flow for the proxy page.
 *
 * Connection shapes:
 * - APP_ONLY: SOCKS5/MTProto nodes go straight into TDLib; every other node
 *   runs in the core behind a local SOCKS inbound that TDLib points at.
 * - GLOBAL: TUN captures all apps except this one (excluded in the config
 *   so the core's own sockets cannot loop); Telegram still rides the local
 *   SOCKS inbound through TDLib.
 * - CUSTOM: TUN captures only the ticked apps. This app is never in the
 *   TUN include list (same loop reason); if the user ticked it, Telegram
 *   goes through the local SOCKS inbound, otherwise TDLib is left direct.
 *   SOCKS5 nodes join the core as a `socks` outbound here; MTProto cannot
 *   (sing-box has no MTProto outbound) and is rejected with the reason.
 *
 * Every stage is logged to [ProxyLog] with the mode/protocol/node name —
 * never the server address or any credential — and failures surface as
 * [Phase.FAILED] with the stage prefixed, instead of stage 5.0's bare
 * exception message. A connection left on is persisted (`connected=true`)
 * and restored by [restoreIfNeeded] on process start.
 */
@Singleton
internal class ProxyEngine
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val proxies: ProxyRepository,
    ) {
        enum class Phase { DISCONNECTED, CONNECTING, CONNECTED, FAILED }

        data class EngineState(
            val phase: Phase = Phase.DISCONNECTED,
            val mode: ProxyMode = ProxyMode.APP_ONLY,
            val nodeName: String? = null,
            val error: String? = null,
        )

        private val _state = MutableStateFlow(EngineState())
        val state: StateFlow<EngineState> = _state.asStateFlow()

        private val store = ProxySubscriptionStore(context)
        private val mutex = Mutex()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val restoreAttempted = AtomicBoolean(false)

        init {
            ProxyVpnService.onRevoked = {
                scope.launch { handleRevoked() }
            }
        }

        /** System VPN consent intent, or null when consent is already held. */
        fun vpnPrepareIntent(): Intent? = VpnService.prepare(context)

        /**
         * Connects [node] in [mode] (with [customApps] for CUSTOM). Never
         * throws for connection failures: they land in [state] as
         * [Phase.FAILED] with a staged Chinese reason and in [ProxyLog].
         */
        suspend fun connect(node: ProxyNode, mode: ProxyMode, customApps: Set<String>) {
            mutex.withLock {
                withContext(Dispatchers.IO) { connectLocked(node, mode, customApps) }
            }
        }

        suspend fun disconnect() {
            mutex.withLock {
                withContext(Dispatchers.IO) { disconnectLocked() }
            }
        }

        /**
         * Restores a connection left on before the process died. Runs at
         * most once per process; a revoked VPN consent is reported as
         * [Phase.FAILED] without popping the system dialog from the
         * background — the user reconnects from the proxy page.
         */
        fun restoreIfNeeded() {
            if (!restoreAttempted.compareAndSet(false, true)) return
            scope.launch {
                runCatching { restore() }
                    .onFailure {
                        if (it is CancellationException) throw it
                        ProxyLog.log("engine", "恢复代理连接异常：${it.message ?: it.javaClass.simpleName}")
                    }
            }
        }

        private suspend fun restore() {
            if (_state.value.phase == Phase.CONNECTING || _state.value.phase == Phase.CONNECTED) {
                return
            }
            val saved = store.load() ?: return
            if (!saved.connected) return
            val node = saved.nodes.firstOrNull { it.name == saved.selectedName }
            if (node == null) {
                ProxyLog.log("engine", "上次连接的节点已不在订阅中，无法恢复")
                _state.value = EngineState(
                    phase = Phase.FAILED, mode = saved.mode,
                    error = "上次连接的节点已不在订阅中，请到代理页重新选择",
                )
                return
            }
            if (saved.mode != ProxyMode.APP_ONLY && vpnPrepareIntent() != null) {
                ProxyLog.log("engine", "VPN 权限已被收回，无法自动恢复全局/自定义代理")
                _state.value = EngineState(
                    phase = Phase.FAILED, mode = saved.mode, nodeName = node.name,
                    error = "VPN 权限被收回，请到代理页重新连接",
                )
                return
            }
            ProxyLog.log(
                "engine",
                "恢复上次代理连接：模式=${modeLabel(saved.mode)} 节点=${node.name} 协议=${node.protocol}",
            )
            connect(node, saved.mode, saved.customApps)
        }

        private suspend fun connectLocked(node: ProxyNode, mode: ProxyMode, customApps: Set<String>) {
            _state.value = EngineState(phase = Phase.CONNECTING, mode = mode, nodeName = node.name)
            ProxyLog.log(
                "engine",
                "开始连接：模式=${modeLabel(mode)} 节点=${node.name} 协议=${node.protocol}" +
                    if (mode == ProxyMode.CUSTOM) " 自定义应用=${customApps.size} 个" else "",
            )
            var stage = "清理旧连接"
            try {
                // Stage 5.9 (review #2): CUSTOM with no app ticked would put
                // an empty include_package in the TUN, which Android reads
                // as "capture everything" — the exact opposite of custom.
                check(mode != ProxyMode.CUSTOM || customApps.isNotEmpty()) {
                    "自定义模式还没有勾选任何应用，请先在应用列表里勾选要代理的应用"
                }
                SingBoxCore.stop()
                ProxyVpnService.stop(context)

                val tdlibDirect = node.tdlibKind != null && mode == ProxyMode.APP_ONLY
                if (tdlibDirect) {
                    stage = "设置 TDLib 代理"
                    ProxyLog.log("engine", "SOCKS5/MTProto 节点在仅本应用模式直走 TDLib，不启动核心")
                    pointTdlibAt(tdlibProxyOf(node), node.name)
                } else {
                    val effectiveNode = coreNodeOf(node, mode)
                    check(SingBoxCore.isAvailable) { "sing-box 核心未包含在此构建中，无法使用该节点" }
                    // Stage 5.9 (review #6): the local SOCKS inbound gets a
                    // fresh random credential per connect, so other apps
                    // cannot borrow 127.0.0.1:20808 as a free proxy.
                    val socksUser = "bglass-" + java.util.UUID.randomUUID().toString().take(8)
                    val socksPassword = java.util.UUID.randomUUID().toString()
                    val config = SubscriptionParser.buildConfig(
                        effectiveNode, SingBoxCore.SOCKS_PORT, mode, customApps, context.packageName,
                        socksUser = socksUser, socksPassword = socksPassword,
                    )
                    if (mode == ProxyMode.APP_ONLY) {
                        stage = "启动核心"
                        SingBoxCore.start(context, config, expectSocks = true)
                    } else {
                        stage = "启动 VPN 服务"
                        check(vpnPrepareIntent() == null) {
                            "尚未授予 VPN 权限，请在代理页点连接并允许系统 VPN 请求"
                        }
                        startVpnService()
                        stage = "启动核心（TUN）"
                        SingBoxCore.start(context, config, expectSocks = true)
                    }
                    stage = "设置 TDLib 代理"
                    if (mode == ProxyMode.CUSTOM && context.packageName !in customApps) {
                        ProxyLog.log("engine", "自定义模式未勾选本应用，Telegram 不设 TDLib 代理（直连）")
                        disableTdlib()
                    } else {
                        pointTdlibAt(
                            Proxy(
                                "127.0.0.1", SingBoxCore.SOCKS_PORT,
                                ProxyType.Socks5(socksUser, socksPassword),
                            ),
                            "sing-box · ${node.name}",
                        )
                    }
                }

                stage = "保存连接状态"
                val saved = store.load()
                if (saved != null) {
                    store.save(
                        saved.url, saved.nodes, node.name,
                        mode = mode, customApps = customApps, connected = true,
                    )
                } else {
                    ProxyLog.log("engine", "未找到订阅存档，连接状态未持久化（重启后不会自动恢复）")
                }
                _state.value = EngineState(phase = Phase.CONNECTED, mode = mode, nodeName = node.name)
                ProxyLog.log("engine", "连接成功：模式=${modeLabel(mode)} 节点=${node.name}")
                ProxyLog.refreshCoreLog(context)
            } catch (e: CancellationException) {
                cleanupAfterFailure()
                _state.value = EngineState(phase = Phase.DISCONNECTED, mode = mode)
                throw e
            } catch (e: Throwable) {
                val reason = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                ProxyLog.log("engine", "连接失败（阶段：$stage）：$reason")
                cleanupAfterFailure()
                _state.value = EngineState(
                    phase = Phase.FAILED, mode = mode, nodeName = node.name,
                    error = "[$stage] $reason",
                )
                ProxyLog.refreshCoreLog(context)
            }
        }

        private suspend fun disconnectLocked() {
            ProxyLog.log("engine", "断开代理连接")
            SingBoxCore.stop()
            ProxyVpnService.stop(context)
            runCatching { disableTdlib() }
                .onFailure { ProxyLog.log("engine", "关闭 TDLib 代理失败：${it.message}") }
            val saved = store.load()
            if (saved != null && saved.connected) {
                store.save(saved.url, saved.nodes, saved.selectedName, connected = false)
            }
            _state.value = EngineState(phase = Phase.DISCONNECTED, mode = _state.value.mode)
            ProxyLog.log("engine", "代理已断开，Telegram 直连")
        }

        private suspend fun handleRevoked() {
            mutex.withLock {
                withContext(Dispatchers.IO) {
                    if (_state.value.phase != Phase.CONNECTED &&
                        _state.value.phase != Phase.CONNECTING
                    ) {
                        return@withContext
                    }
                    // Stage 5.9 (review #3): do NOT disable the TDLib proxy
                    // here — that silently drops Telegram to a direct
                    // connection and exposes the real IP. TDLib stays
                    // pointed at the now-dead local SOCKS inbound, so
                    // Telegram is blocked (not leaked) until the user
                    // reconnects or disconnects explicitly. The saved
                    // connected=true is kept for the same reason.
                    ProxyLog.log("engine", "VPN 被收回，停止核心；TDLib 代理保持指向本地入站（阻断防直连泄漏）")
                    SingBoxCore.stop()
                    ProxyVpnService.stop(context)
                    _state.value = EngineState(
                        phase = Phase.FAILED, mode = _state.value.mode,
                        nodeName = _state.value.nodeName,
                        error = "VPN 权限被收回或被其他 VPN 占用，Telegram 已阻断防直连，请到代理页重新连接",
                    )
                }
            }
        }

        /**
         * Stage 5.9 (review #4): a failed user-initiated connect also
         * clears the TDLib proxy entry — leaving it pointed at a stopped
         * core (or a half-set entry) wedges Telegram in "connecting".
         * This differs from [handleRevoked], where blocking is intended.
         */
        private suspend fun cleanupAfterFailure() {
            runCatching { SingBoxCore.stop() }
            runCatching { ProxyVpnService.stop(context) }
            runCatching { disableTdlib() }
                .onFailure { ProxyLog.log("engine", "失败清理时关闭 TDLib 代理失败：${it.message}") }
        }

        /** Starts the VPN service and waits until it is foreground-ready. */
        private suspend fun startVpnService() {
            val ready = withTimeoutOrNull(10_000) {
                suspendCancellableCoroutine { continuation ->
                    ProxyVpnService.start(context) {
                        if (continuation.isActive) continuation.resume(Unit)
                    }
                }
            }
            check(ready != null) {
                "VPN 服务启动超时：系统可能限制了后台启动，请打开应用后在代理页重试"
            }
            ProxyLog.log("engine", "VPN 服务已就绪，启动核心建立 TUN")
        }

        /**
         * The node as a core outbound. Nodes parsed without one (SOCKS5 /
         * MTProto URI nodes, Clash entries) are converted here where the
         * core supports the protocol at all.
         */
        private fun coreNodeOf(node: ProxyNode, mode: ProxyMode): ProxyNode {
            if (node.outboundJson.isNotBlank()) return node
            return when {
                node.tdlibKind == "socks5" || node.protocol == "socks5" || node.protocol == "socks" -> {
                    val outbound = JSONObject()
                        .put("type", "socks").put("tag", "proxy")
                        .put("server", node.server).put("server_port", node.port)
                        .put("version", "5")
                    if (node.username.isNotBlank()) outbound.put("username", node.username)
                    if (node.password.isNotBlank()) outbound.put("password", node.password)
                    ProxyLog.log("engine", "SOCKS5 节点转换为核心 socks outbound（${modeLabel(mode)}模式）")
                    node.copy(outboundJson = outbound.toString())
                }
                node.tdlibKind == "mtproto" || node.protocol == "mtproto" ->
                    throw IllegalStateException(
                        "MTProto 节点只能在「仅本应用」模式下直连 TDLib，全局/自定义模式不支持",
                    )
                else -> throw IllegalStateException(
                    "该节点格式暂不支持转换（协议 ${node.protocol}），无法启动核心",
                )
            }
        }

        private fun tdlibProxyOf(node: ProxyNode): Proxy = when (node.tdlibKind) {
            "socks5" -> Proxy(node.server, node.port, ProxyType.Socks5(node.username, node.password))
            "mtproto" -> Proxy(node.server, node.port, ProxyType.Mtproto(node.secret))
            else -> throw IllegalStateException("该节点不能直走 TDLib（协议 ${node.protocol}）")
        }

        /**
         * Points TDLib at [proxy], reusing an existing entry for the same
         * server/port/protocol instead of piling up a new one on every
         * connect (stage 5.0's behaviour). Changed credentials on a reused
         * entry are written back with `edit`.
         */
        private suspend fun pointTdlibAt(proxy: Proxy, name: String) {
            val listed: Outcome<ImmutableList<SavedProxy>>? =
                withTimeoutOrNull(30_000) { proxies.proxies.first() }
            if (listed == null) {
                ProxyLog.log("engine", "等待 TDLib 代理列表超时，直接尝试新增条目")
            }
            val existing = (listed as? Outcome.Success)?.value?.firstOrNull {
                it.proxy.server == proxy.server && it.proxy.port == proxy.port &&
                    it.proxy.type.kind == proxy.type.kind
            }
            val outcome: Outcome<*> = when {
                existing == null -> {
                    ProxyLog.log("engine", "新增 TDLib 代理条目并启用")
                    tdlibCall("新增 TDLib 代理") { proxies.add(proxy, name, enable = true) }
                }
                existing.proxy == proxy -> {
                    ProxyLog.log("engine", "复用已有 TDLib 代理条目（id=${existing.id}）并启用")
                    tdlibCall("启用 TDLib 代理") { proxies.enable(existing.id) }
                }
                else -> {
                    ProxyLog.log("engine", "复用已有 TDLib 代理条目（id=${existing.id}），凭据有变，更新后启用")
                    tdlibCall("更新 TDLib 代理") { proxies.edit(existing.id, proxy, name, enable = true) }
                }
            }
            if (outcome is Outcome.Failure) {
                throw IllegalStateException("TDLib 设置代理失败：${describe(outcome.error)}")
            }
            ProxyLog.log("engine", "TDLib 代理已启用")
        }

        private suspend fun disableTdlib() {
            val outcome = tdlibCall("关闭 TDLib 代理") { proxies.disable() }
            if (outcome is Outcome.Failure) {
                throw IllegalStateException("TDLib 关闭代理失败：${describe(outcome.error)}")
            }
        }

        private suspend fun <T> tdlibCall(label: String, block: suspend () -> Outcome<T>): Outcome<T> =
            withTimeoutOrNull(30_000) { block() }
                ?: throw IllegalStateException("$label 超时：TDLib 未响应，请稍后重试")

        private fun describe(error: DomainError): String = when (error) {
            is DomainError.Network -> "网络不可达"
            is DomainError.InputRejected -> "TDLib 拒绝了该代理参数"
            is DomainError.FloodWait -> "请求过于频繁，请 ${error.seconds} 秒后重试"
            is DomainError.Unknown -> "TDLib 错误（code=${error.code}）"
            else -> error.javaClass.simpleName
        }

        private fun modeLabel(mode: ProxyMode): String = when (mode) {
            ProxyMode.APP_ONLY -> "仅本应用"
            ProxyMode.GLOBAL -> "全局"
            ProxyMode.CUSTOM -> "自定义应用"
        }
    }

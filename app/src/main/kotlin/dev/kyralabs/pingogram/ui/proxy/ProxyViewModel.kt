package dev.kyralabs.pingogram.ui.proxy

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import javax.inject.Inject

internal data class ProxyUiState(
    val url: String = "",
    /** Always latency-sorted: reachable ascending, untested next, timed out last. */
    val nodes: List<ProxyNode> = emptyList(),
    val selectedName: String? = null,
    val mode: ProxyMode = ProxyMode.APP_ONLY,
    val customApps: Set<String> = emptySet(),
    /** Per node name; a present key with a null value means the test timed out. */
    val latencies: Map<String, Int?> = emptyMap(),
    val importing: Boolean = false,
    val testing: Boolean = false,
    val testedCount: Int = 0,
    val testTotal: Int = 0,
    val status: String? = null,
    val error: String? = null,
    /** Forwarded from [ProxyEngine.state]; null only until the first emission lands. */
    val engineState: ProxyEngine.EngineState? = null,
    /** Stage 7.5: explicit opt-in to reconnecting on process start; default off, never auto-connects. */
    val autoRestore: Boolean = false,
    val coreAvailable: Boolean = SingBoxCore.isAvailable,
    val coreVersion: String? = null,
) {
    val phase: ProxyEngine.Phase get() = engineState?.phase ?: ProxyEngine.Phase.DISCONNECTED
    val selectedNode: ProxyNode? get() = nodes.firstOrNull { it.name == selectedName }
}

internal fun ProxyMode.label(): String = when (this) {
    ProxyMode.APP_ONLY -> "仅本应用"
    ProxyMode.GLOBAL -> "全局"
    ProxyMode.CUSTOM -> "自定义应用"
}

/**
 * Stage 5.2 proxy UI state. Connection work itself lives in [ProxyEngine]
 * (core start/stop, TDLib SOCKS, VpnService TUN, restore on process start);
 * this ViewModel owns the subscription, the selection, the mode, latency
 * testing/sorting and persistence of mode/customApps/selected/latencies.
 *
 * Choices worth knowing:
 * - Tapping a node only selects it. If a connection is already up (or
 *   connecting), selecting another node reconnects to it immediately.
 * - Switching mode while connected also reconnects immediately (asking for
 *   VPN consent first when the new mode needs it). Editing the custom-app
 *   list does not: it applies on the next connect, so ticking ten apps does
 *   not restart the core ten times.
 * - Importing a subscription auto-runs one latency round. If there was no
 *   valid selection before, the fastest reachable node is then auto-selected
 *   (never auto-connected). If a connection was up and the selected node is
 *   still in the new list, it reconnects with the fresh credentials; if the
 *   node vanished, it disconnects instead of silently running a stale node.
 *
 * Log events go to [ProxyLog] and never contain the subscription URL, a
 * token or node credentials.
 */
@Suppress("TooManyFunctions") // One ViewModel for the whole proxy page: import, connect, test, export.
@HiltViewModel
internal class ProxyViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val engine: ProxyEngine,
    ) : ViewModel() {
        private val store = ProxySubscriptionStore(context)
        private val _state = MutableStateFlow(ProxyUiState())
        val state: StateFlow<ProxyUiState> = _state.asStateFlow()

        /** URL of the imported subscription; [ProxyUiState.url] is just the input field. */
        private var savedUrl: String = ""

        /** A connect is waiting for the system VPN consent dialog's answer. */
        private var pendingConnect = false

        private var testJob: Job? = null

        /** Bumped when the node list is replaced, so a stale test round is discarded. */
        private var nodesGeneration = 0

        init {
            store.load()?.let { saved ->
                savedUrl = saved.url
                _state.update {
                    it.copy(
                        url = saved.url,
                        nodes = sortedNodes(saved.nodes, saved.latencies),
                        selectedName = saved.selectedName,
                        mode = saved.mode,
                        customApps = saved.customApps,
                        autoRestore = saved.autoRestore,
                        latencies = saved.latencies,
                        coreVersion = SingBoxCore.version()?.lineSequence()?.firstOrNull(),
                    )
                }
            }
            viewModelScope.launch {
                engine.state.collect { engineState ->
                    _state.update { current ->
                        // Keep the highlight on the node the engine actually
                        // restored/connected, if it is in the list.
                        val runningName = engineState.nodeName
                        val syncSelection = runningName != null &&
                            runningName != current.selectedName &&
                            current.nodes.any { it.name == runningName } &&
                            (engineState.phase == ProxyEngine.Phase.CONNECTED ||
                                engineState.phase == ProxyEngine.Phase.CONNECTING)
                        current.copy(
                            engineState = engineState,
                            selectedName = if (syncSelection) runningName else current.selectedName,
                        )
                    }
                }
            }
            // The application is expected to restore on process start; calling
            // here too covers a build where it does not. "IfNeeded" must make
            // the second call a no-op.
            runCatching { engine.restoreIfNeeded() }
                .onFailure { ProxyLog.log("ui", "恢复检查失败：${it.message ?: it.javaClass.simpleName}") }
        }

        fun onUrlChange(url: String) = _state.update { it.copy(url = url) }

        /**
         * Stage 7.5: the auto-restore opt-in. Turning it on only arms the
         * next process start; it never connects by itself. Turning it off
         * also clears a left-on connection flag via the engine's next
         * start cleanup, and takes effect immediately for restarts.
         */
        fun setAutoRestore(enabled: Boolean) {
            _state.update { it.copy(autoRestore = enabled) }
            persist()
            ProxyLog.log("ui", if (enabled) "已开启启动时自动恢复连接" else "已关闭启动时自动恢复连接")
        }

        @Suppress("LongMethod") // Fetch, replace, reconnect-or-disconnect, then auto-test.
        fun importSubscription() {
            val url = _state.value.url.trim()
            if (_state.value.importing) return
            if (url.isEmpty()) {
                _state.update { it.copy(error = "请先粘贴订阅链接", status = null) }
                return
            }
            testJob?.cancel()
            _state.update {
                it.copy(importing = true, testing = false, status = "正在导入订阅…", error = null)
            }
            ProxyLog.log("ui", "开始导入订阅")
            viewModelScope.launch {
                val nodes = withContext(Dispatchers.IO) {
                    runCatching { SubscriptionFetcher.fetch(url) }.getOrDefault(emptyList())
                }
                if (nodes.isEmpty()) {
                    ProxyLog.log("ui", "订阅导入失败：拉取失败或无节点")
                    _state.update {
                        it.copy(importing = false, status = null, error = "订阅拉取失败或无节点")
                    }
                    return@launch
                }
                val before = _state.value
                val wasConnected = before.phase == ProxyEngine.Phase.CONNECTED ||
                    before.phase == ProxyEngine.Phase.CONNECTING
                val keptSelection = before.selectedName?.takeIf { name ->
                    nodes.any { it.name == name }
                }
                testJob?.cancel()
                nodesGeneration++
                savedUrl = url
                _state.update {
                    it.copy(
                        importing = false,
                        nodes = nodes,
                        selectedName = keptSelection,
                        latencies = emptyMap(),
                        testing = false,
                        testedCount = 0,
                        testTotal = 0,
                        status = "已导入 ${nodes.size} 个节点，正在测速…",
                        error = null,
                    )
                }
                persist(latencies = emptyMap())
                ProxyLog.log("ui", "订阅导入成功：${nodes.size} 个节点")
                when {
                    wasConnected && keptSelection != null -> {
                        // Refresh the running core with the new credentials.
                        if (connect() != null) {
                            _state.update {
                                it.copy(status = "节点已更新，需要 VPN 授权，请点「连接」")
                            }
                        }
                    }
                    wasConnected -> {
                        ProxyLog.log("ui", "订阅更新后上次节点已消失，断开连接")
                        disconnect()
                        _state.update {
                            it.copy(status = "上次节点已消失，已断开，请重新选择节点")
                        }
                    }
                }
                testLatenciesInternal(autoSelectFastest = keptSelection == null && !wasConnected)
            }
        }

        /**
         * Selects [node] without connecting. When already connected (or
         * connecting) this reconnects to the new node right away and returns
         * a VPN consent intent if the system still needs one, for the UI to
         * launch; the answer comes back through [onVpnPermissionResult].
         */
        fun selectNode(node: ProxyNode): Intent? {
            val before = _state.value
            if (node.name != before.selectedName) {
                _state.update { it.copy(selectedName = node.name, error = null) }
                persist()
                ProxyLog.log("ui", "选中节点：${node.name}（${node.protocol}）")
            }
            val connected = before.phase == ProxyEngine.Phase.CONNECTED ||
                before.phase == ProxyEngine.Phase.CONNECTING
            val alreadyOnNode = connected && before.engineState?.nodeName == node.name
            return if (connected && !alreadyOnNode) connect() else null
        }

        /** Switches mode; while connected this reconnects in the new mode. */
        fun setMode(mode: ProxyMode): Intent? {
            val before = _state.value
            if (mode == before.mode) return null
            _state.update { it.copy(mode = mode, error = null) }
            persist()
            ProxyLog.log("ui", "模式切换：${mode.label()}")
            val connected = before.phase == ProxyEngine.Phase.CONNECTED ||
                before.phase == ProxyEngine.Phase.CONNECTING
            return if (connected) connect() else null
        }

        fun toggleApp(packageName: String) {
            val before = _state.value
            val apps = if (packageName in before.customApps) {
                before.customApps - packageName
            } else {
                before.customApps + packageName
            }
            val connected = before.phase == ProxyEngine.Phase.CONNECTED ||
                before.phase == ProxyEngine.Phase.CONNECTING
            _state.update {
                it.copy(
                    customApps = apps,
                    status = if (connected) "应用列表已更新，重新连接后生效" else it.status,
                )
            }
            persist()
            // Package names stay out of the log; the count is enough to debug.
            ProxyLog.log("ui", "自定义应用已选 ${apps.size} 个")
        }

        /**
         * Connects the selected node in the current mode. Returns a VPN
         * consent intent when GLOBAL/CUSTOM still needs the user's approval
         * (the UI launches it and reports back via [onVpnPermissionResult]);
         * null when the connect was started directly or cannot start.
         */
        fun connect(): Intent? {
            val current = _state.value
            val node = current.selectedNode
            if (node == null) {
                _state.update {
                    it.copy(
                        status = null,
                        error = if (current.nodes.isEmpty()) {
                            "请先导入订阅并选择节点"
                        } else {
                            "请先选择一个节点"
                        },
                    )
                }
                return null
            }
            if (current.mode != ProxyMode.APP_ONLY) {
                engine.vpnPrepareIntent()?.let { intent ->
                    pendingConnect = true
                    ProxyLog.log("ui", "等待 VPN 授权（${current.mode.label()}模式）")
                    _state.update { it.copy(status = "等待 VPN 授权…", error = null) }
                    return intent
                }
            }
            launchConnect(node, current.mode, current.customApps)
            return null
        }

        fun onVpnPermissionResult(granted: Boolean) {
            if (!pendingConnect) return
            pendingConnect = false
            if (!granted) {
                ProxyLog.log("ui", "VPN 授权被拒绝，未连接")
                _state.update {
                    it.copy(status = null, error = "VPN 授权被拒绝，未连接")
                }
                return
            }
            ProxyLog.log("ui", "VPN 授权已通过")
            // Re-read the selection: it is the source of truth, not a snapshot
            // taken before the consent dialog.
            val current = _state.value
            val node = current.selectedNode
            if (node == null) {
                _state.update { it.copy(status = null, error = "请先选择一个节点") }
                return
            }
            launchConnect(node, current.mode, current.customApps)
        }

        fun disconnect() {
            pendingConnect = false
            ProxyLog.log("ui", "断开连接")
            _state.update { it.copy(status = null, error = null) }
            viewModelScope.launch {
                runCatching { engine.disconnect() }.onFailure { error ->
                    ProxyLog.log("ui", "断开失败：${error.message ?: error.javaClass.simpleName}")
                    _state.update {
                        it.copy(error = "断开失败：${error.message ?: error.javaClass.simpleName}")
                    }
                }
            }
        }

        private fun launchConnect(node: ProxyNode, mode: ProxyMode, customApps: Set<String>) {
            // Persist first so the engine (and a process restart) see the same
            // mode/apps/selection the user just asked for. The connected flag
            // itself is the engine's to write (null = keep).
            persist()
            ProxyLog.log(
                "ui",
                "连接请求：${node.name}（${node.protocol}，${mode.label()}模式" +
                    if (mode == ProxyMode.CUSTOM) "，已选 ${customApps.size} 个应用）" else "）",
            )
            _state.update { it.copy(status = null, error = null) }
            viewModelScope.launch {
                runCatching { engine.connect(node, mode, customApps) }.onFailure { error ->
                    // The engine also reports FAILED + error through its state;
                    // this covers a connect that throws instead.
                    ProxyLog.log(
                        "ui",
                        "连接失败：${error.message ?: error.javaClass.simpleName}",
                    )
                    _state.update {
                        it.copy(
                            error = "连接失败：${error.message ?: error.javaClass.simpleName}",
                        )
                    }
                }
            }
        }

        /** One-tap latency test for every node, then re-sorts the list. */
        fun testLatencies() = testLatenciesInternal(autoSelectFastest = false)

        @Suppress("LongMethod") // Concurrent probe round, sort, persist, optional auto-select.
        private fun testLatenciesInternal(autoSelectFastest: Boolean) {
            val current = _state.value
            if (current.testing) return
            if (current.nodes.isEmpty()) {
                _state.update { it.copy(status = null, error = "请先导入订阅再测速") }
                return
            }
            val nodes = current.nodes
            val generation = nodesGeneration
            _state.update {
                it.copy(
                    testing = true,
                    testedCount = 0,
                    testTotal = nodes.size,
                    status = "测速中…",
                    error = null,
                )
            }
            ProxyLog.log("ui", "开始测速：${nodes.size} 个节点")
            testJob = viewModelScope.launch {
                val results = withContext(Dispatchers.IO) {
                    val gate = Semaphore(8)
                    coroutineScope {
                        nodes.map { node ->
                            async {
                                val latency = gate.withPermit { tcpLatency(node) }
                                _state.update {
                                    it.copy(testedCount = it.testedCount + 1)
                                }
                                node.name to latency
                            }
                        }.awaitAll().toMap()
                    }
                }
                if (generation != nodesGeneration) return@launch // list replaced mid-test
                val reachable = results.values.count { it != null }
                val hasHysteria2 = nodes.any { it.protocol == "hysteria2" || it.protocol == "hy2" }
                var autoSelected: ProxyNode? = null
                _state.update { state ->
                    val sorted = sortedNodes(state.nodes, results)
                    val fastest = sorted.firstOrNull { results[it.name] != null }
                    val phase = state.phase
                    if (autoSelectFastest && state.selectedName == null &&
                        phase != ProxyEngine.Phase.CONNECTED &&
                        phase != ProxyEngine.Phase.CONNECTING
                    ) {
                        autoSelected = fastest
                    }
                    state.copy(
                        nodes = sorted,
                        latencies = results,
                        testing = false,
                        selectedName = autoSelected?.name ?: state.selectedName,
                        status = buildString {
                            append("测速完成：$reachable/${nodes.size} 可达")
                            autoSelected?.let {
                                append("，已自动选中最快的「${it.name}」")
                            }
                            if (hasHysteria2) {
                                append("。Hysteria2 是 UDP，TCP 测速显示超时属正常")
                            }
                        },
                    )
                }
                persist(latencies = results)
                ProxyLog.log("ui", "测速完成：$reachable/${nodes.size} 可达")
                autoSelected?.let {
                    ProxyLog.log("ui", "自动选中最快节点：${it.name}（${results[it.name]}ms）")
                }
            }
        }

        /**
         * TCP connect latency. Hysteria2 is UDP-only, so a TCP probe can only
         * ever time out; it reports as timed out immediately instead of
         * burning the full timeout per node (the UI explains this).
         */
        private fun tcpLatency(node: ProxyNode): Int? {
            if (node.protocol == "hysteria2" || node.protocol == "hy2") return null
            if (node.server.isBlank() || node.port <= 0) return null
            val started = System.nanoTime()
            return runCatching {
                Socket().use { it.connect(InetSocketAddress(node.server, node.port), 2_500) }
                ((System.nanoTime() - started) / 1_000_000).toInt()
            }.getOrNull()
        }

        /**
         * Clears the subscription and disconnects. Mode and the custom-app
         * list are kept as preferences; URL, nodes, selection and latencies
         * are wiped. The cleared state is saved before disconnecting so the
         * engine's own disconnect bookkeeping cannot resurrect the nodes.
         */
        fun clearSubscription() {
            pendingConnect = false
            testJob?.cancel()
            nodesGeneration++
            val current = _state.value
            savedUrl = ""
            store.save(
                url = "",
                nodes = emptyList(),
                selectedName = null,
                mode = current.mode,
                customApps = current.customApps,
                connected = false,
                latencies = emptyMap(),
            )
            _state.update {
                it.copy(
                    url = "",
                    nodes = emptyList(),
                    selectedName = null,
                    latencies = emptyMap(),
                    testing = false,
                    testedCount = 0,
                    testTotal = 0,
                    status = "订阅已清除，已断开",
                    error = null,
                )
            }
            ProxyLog.log("ui", "订阅已清除，断开连接")
            val generation = nodesGeneration
            viewModelScope.launch {
                runCatching { engine.disconnect() }.onFailure { error ->
                    ProxyLog.log("ui", "清除后断开失败：${error.message ?: error.javaClass.simpleName}")
                }
                // A connect that was still in flight when the user cleared
                // may have saved connected=true after the clear above; write
                // the cleared state once more (unless a new import landed
                // meanwhile, which bumps the generation).
                if (generation == nodesGeneration) {
                    val latest = _state.value
                    store.save(
                        url = "",
                        nodes = emptyList(),
                        selectedName = null,
                        mode = latest.mode,
                        customApps = latest.customApps,
                        connected = false,
                        latencies = emptyMap(),
                    )
                }
            }
        }

        /** Header lines for a log export: versions/mode/node/status, no credentials. */
        fun logExportHeader(): List<String> {
            val current = _state.value
            val engineState = current.engineState
            val selected = current.selectedNode
            return buildList {
                add("应用版本：${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                add(
                    "sing-box 核心：" + (
                        SingBoxCore.version()?.lineSequence()?.firstOrNull()
                            ?: if (SingBoxCore.isAvailable) "就绪" else "未包含在此构建"
                        ),
                )
                add("模式：${current.mode.label()}")
                add(
                    "选中节点：" + (
                        selected?.let { "${it.name}（${it.protocol}）" } ?: "无"
                        ),
                )
                add(
                    "连接状态：${engineState?.phase?.name ?: "未知"}" +
                        (engineState?.nodeName?.let { " · $it" } ?: ""),
                )
                engineState?.error?.takeIf { it.isNotBlank() }?.let { add("错误：$it") }
                add("自定义应用：${current.customApps.size} 个")
                add("节点总数：${current.nodes.size}")
            }
        }

        /**
         * Exact secret values for [ProxyLog.exportText] to mask: the
         * subscription URL plus every node's password/secret/username and the
         * credential fields inside its sing-box outbound JSON (uuid, reality
         * keys, …). Collected from the same nodes the store holds.
         */
        fun logExportSecrets(): List<String> {
            val current = _state.value
            val secrets = mutableListOf<String>()
            if (savedUrl.isNotBlank()) secrets += savedUrl
            val typedUrl = current.url.trim()
            if (typedUrl.isNotBlank() && typedUrl != savedUrl) secrets += typedUrl
            current.nodes.forEach { node ->
                listOf(node.password, node.secret, node.username)
                    .filter { it.isNotBlank() }
                    .forEach { secrets += it }
                runCatching { JSONObject(node.outboundJson) }
                    .getOrNull()
                    ?.let { collectJsonSecrets(it, secrets) }
            }
            return secrets.distinct()
        }

        private fun collectJsonSecrets(value: Any, into: MutableList<String>) {
            when (value) {
                is JSONObject -> value.keys().forEach { key ->
                    val child = value.opt(key)
                    if (key in SECRET_JSON_KEYS && child is String && child.isNotBlank()) {
                        into += child
                    } else if (child != null) {
                        collectJsonSecrets(child, into)
                    }
                }
                is JSONArray -> for (i in 0 until value.length()) {
                    value.opt(i)?.let { collectJsonSecrets(it, into) }
                }
            }
        }

        /**
         * Saves selection/mode/apps (and [latencies] when given) against the
         * imported subscription. The connected flag is left to the engine
         * (null = keep), and the typed-but-unimported URL never overwrites
         * the stored subscription URL.
         */
        private fun persist(latencies: Map<String, Int?>? = null) {
            val current = _state.value
            store.save(
                url = savedUrl,
                nodes = current.nodes,
                selectedName = current.selectedName,
                mode = current.mode,
                customApps = current.customApps,
                connected = null,
                autoRestore = current.autoRestore,
                latencies = latencies,
            )
        }

        private companion object {
            val SECRET_JSON_KEYS = setOf(
                "password", "uuid", "secret", "private_key", "public_key",
                "short_id", "auth", "token", "psk", "pre_shared_key",
            )

            /**
             * Reachable nodes first by latency ascending, then untested, then
             * timed-out. The sort is stable, so ties keep subscription order.
             */
            fun sortedNodes(
                nodes: List<ProxyNode>,
                latencies: Map<String, Int?>,
            ): List<ProxyNode> = nodes.sortedWith(
                compareBy(
                    { node: ProxyNode ->
                        when {
                            latencies[node.name] != null -> 0
                            node.name in latencies -> 2
                            else -> 1
                        }
                    },
                    { node: ProxyNode -> latencies[node.name] ?: Int.MAX_VALUE },
                ),
            )
        }
    }

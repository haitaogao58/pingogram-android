package dev.kyralabs.pingogram.ui.proxy

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Proxy
import dev.kyralabs.pingogram.core.domain.model.ProxyType
import dev.kyralabs.pingogram.core.domain.repository.ProxyRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import javax.inject.Inject

internal data class ProxyUiState(
    val url: String = "",
    val nodes: List<ProxyNode> = emptyList(),
    val selectedName: String? = null,
    val running: Boolean = false,
    val busy: Boolean = false,
    val status: String? = null,
    val latencies: Map<String, Int?> = emptyMap(),
    val coreAvailable: Boolean = SingBoxCore.isAvailable,
    val coreVersion: String? = null,
)

/**
 * Stage 5.0: subscription import + node selection. Selecting a node starts
 * the ported sing-box core with a local SOCKS inbound and points TDLib at
 * it through the existing [ProxyRepository]; SOCKS5/MTProto nodes skip the
 * core and go straight into TDLib. Direct mode stops the core and disables
 * the TDLib proxy.
 */
@HiltViewModel
internal class ProxyViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val proxies: ProxyRepository,
    ) : ViewModel() {
        private val store = ProxySubscriptionStore(context)
        private val _state = MutableStateFlow(ProxyUiState())
        val state: StateFlow<ProxyUiState> = _state.asStateFlow()

        init {
            store.load()?.let { saved ->
                _state.update {
                    it.copy(
                        url = saved.url,
                        nodes = saved.nodes,
                        selectedName = saved.selectedName,
                        running = SingBoxCore.isRunning,
                        coreVersion = SingBoxCore.version()?.lineSequence()?.firstOrNull(),
                    )
                }
            }
        }

        fun onUrlChange(url: String) = _state.update { it.copy(url = url) }

        fun importSubscription() {
            val url = _state.value.url.trim()
            if (url.isEmpty() || _state.value.busy) return
            _state.update { it.copy(busy = true, status = null) }
            viewModelScope.launch {
                val nodes = withContext(Dispatchers.IO) {
                    runCatching { SubscriptionFetcher.fetch(url) }.getOrDefault(emptyList())
                }
                if (nodes.isEmpty()) {
                    _state.update { it.copy(busy = false, status = "订阅拉取失败或无节点") }
                } else {
                    store.save(url, nodes, _state.value.selectedName)
                    _state.update {
                        it.copy(
                            busy = false, nodes = nodes, latencies = emptyMap(),
                            status = "已导入 ${nodes.size} 个节点",
                        )
                    }
                }
            }
        }

        fun select(node: ProxyNode) {
            if (_state.value.busy) return
            _state.update { it.copy(busy = true, status = null, selectedName = node.name) }
            viewModelScope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { startNode(node) } }
                result.fold(
                    onSuccess = { message ->
                        store.save(_state.value.url, _state.value.nodes, node.name)
                        _state.update { it.copy(busy = false, running = true, status = message) }
                    },
                    onFailure = { error ->
                        _state.update {
                            it.copy(busy = false, running = SingBoxCore.isRunning,
                                status = "启动失败：${error.message ?: error.javaClass.simpleName}")
                        }
                    },
                )
            }
        }

        private suspend fun startNode(node: ProxyNode): String {
            when (node.tdlibKind) {
                "socks5" -> {
                    SingBoxCore.stop()
                    val proxy = Proxy(
                        node.server, node.port,
                        ProxyType.Socks5(node.username, node.password),
                    )
                    check(proxies.add(proxy, node.name, enable = true) is Outcome.Success) {
                        "TDLib 拒绝了该 SOCKS5 节点"
                    }
                    return "已通过 SOCKS5 节点连接"
                }
                "mtproto" -> {
                    SingBoxCore.stop()
                    val proxy = Proxy(node.server, node.port, ProxyType.Mtproto(node.secret))
                    check(proxies.add(proxy, node.name, enable = true) is Outcome.Success) {
                        "TDLib 拒绝了该 MTProto 节点"
                    }
                    return "已通过 MTProto 节点连接"
                }
            }
            check(node.outboundJson.isNotBlank()) { "该节点格式暂不支持转换" }
            check(SingBoxCore.isAvailable) { "sing-box 核心未包含在此构建中" }
            SingBoxCore.start(
                context,
                SubscriptionParser.buildConfig(node, SingBoxCore.SOCKS_PORT),
            )
            val local = Proxy("127.0.0.1", SingBoxCore.SOCKS_PORT, ProxyType.Socks5())
            check(proxies.add(local, "sing-box · ${node.name}", enable = true) is Outcome.Success) {
                "TDLib 拒绝了本地 SOCKS 入站"
            }
            return "sing-box 已启动，Telegram 走本地 SOCKS"
        }

        fun goDirect() {
            if (_state.value.busy) return
            _state.update { it.copy(busy = true, status = null) }
            viewModelScope.launch {
                withContext(Dispatchers.IO) { SingBoxCore.stop() }
                proxies.disable()
                _state.update { it.copy(busy = false, running = false, status = "已切换为直连") }
            }
        }

        /** TCP connect latency per node (UDP-only nodes report unreachable). */
        fun testLatencies() {
            val nodes = _state.value.nodes
            if (nodes.isEmpty() || _state.value.busy) return
            _state.update { it.copy(busy = true, status = "测速中…") }
            viewModelScope.launch {
                val results = withContext(Dispatchers.IO) {
                    nodes.associate { node -> node.name to tcpLatency(node) }
                }
                _state.update { it.copy(busy = false, latencies = results, status = "测速完成") }
            }
        }

        private fun tcpLatency(node: ProxyNode): Int? {
            if (node.server.isBlank() || node.port <= 0) return null
            val started = System.nanoTime()
            return runCatching {
                Socket().use { it.connect(InetSocketAddress(node.server, node.port), 2_500) }
                ((System.nanoTime() - started) / 1_000_000).toInt()
            }.getOrNull()
        }

        fun clearSubscription() {
            store.clear()
            _state.update { it.copy(url = "", nodes = emptyList(), selectedName = null, latencies = emptyMap(), status = "订阅已清除") }
        }
    }

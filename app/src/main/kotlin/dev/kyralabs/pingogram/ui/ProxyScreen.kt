package dev.kyralabs.pingogram.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.kyralabs.pingogram.R
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlassInteractive
import dev.kyralabs.pingogram.core.ui.glass.glassAuroraBackground
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.ui.proxy.AppPickerOverlay
import dev.kyralabs.pingogram.ui.proxy.ProxyEngine
import dev.kyralabs.pingogram.ui.proxy.ProxyLogOverlay
import dev.kyralabs.pingogram.ui.proxy.ProxyMode
import dev.kyralabs.pingogram.ui.proxy.ProxyNode
import dev.kyralabs.pingogram.ui.proxy.ProxyViewModel
import dev.kyralabs.pingogram.ui.proxy.label
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The Proxy tab (stage 5.2): subscription import, latency-sorted node list,
 * an explicit connect/disconnect button, three modes （仅本应用 / 全局 /
 * 自定义应用）, a custom-app picker and a log viewer with redacted export.
 * Connection work lives in ProxyEngine; this screen only renders state and
 * launches the system VPN consent dialog when the ViewModel hands back an
 * intent.
 *
 * Every component here — connect capsule, mode segments, input, buttons,
 * node rows, badges — is canonicalGlass (the floating bar's material, owner
 * iron rule): no Material cards, switches, checkboxes, borders or fake
 * highlights.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod") // One screen: connect, mode, subscription, nodes.
@Composable
internal fun ProxyScreen(
    modifier: Modifier = Modifier,
    viewModel: ProxyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    var showApps by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }

    val vpnLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.onVpnPermissionResult(result.resultCode == Activity.RESULT_OK)
    }
    // Connect / node tap / mode switch may all need VPN consent first; the
    // ViewModel returns the intent to launch, or null when it connected (or
    // refused) directly.
    fun launchVpnConsent(intent: Intent?) {
        intent?.let { vpnLauncher.launch(it) }
    }

    val phase = state.phase
    val engineError = state.engineState?.error?.takeIf {
        phase == ProxyEngine.Phase.FAILED && it.isNotBlank()
    }

    Box(modifier.fillMaxSize().glassAuroraBackground()) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(
                start = spacing.large, end = spacing.large,
                top = spacing.extraLarge, bottom = 120.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            item {
                Text(
                    text = stringResource(R.string.proxy_title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.displaySmallEmphasized,
                    color = colors.onSurface,
                )
                Spacer(Modifier.height(spacing.medium))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProxyGlassBadge(
                        text = when (phase) {
                            ProxyEngine.Phase.CONNECTED -> "代理运行中"
                            ProxyEngine.Phase.CONNECTING -> "代理连接中"
                            ProxyEngine.Phase.FAILED -> "代理连接失败"
                            ProxyEngine.Phase.DISCONNECTED ->
                                if (state.coreAvailable) {
                                    "sing-box 核心就绪"
                                } else {
                                    "核心未包含在此构建"
                                }
                        },
                        selected = phase == ProxyEngine.Phase.CONNECTED,
                    )
                    state.coreVersion?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(spacing.large))

                // The one big explicit connect/disconnect capsule.
                ConnectButton(
                    phase = phase,
                    connectedNodeName = state.engineState?.nodeName,
                    selectedNodeName = state.selectedName,
                    latencyMs = (state.engineState?.nodeName ?: state.selectedName)
                        ?.let { state.latencies[it] },
                    modeLabel = state.mode.label(),
                    hasSelection = state.selectedNode != null,
                ) {
                    when (phase) {
                        ProxyEngine.Phase.CONNECTED,
                        ProxyEngine.Phase.CONNECTING,
                        -> viewModel.disconnect()
                        ProxyEngine.Phase.DISCONNECTED,
                        ProxyEngine.Phase.FAILED,
                        -> launchVpnConsent(viewModel.connect())
                    }
                }
                (engineError ?: state.error)?.let { message ->
                    Spacer(Modifier.height(spacing.small))
                    Text(
                        message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.error,
                    )
                }
                Spacer(Modifier.height(spacing.large))

                // Mode: three glass segments in one glass pill.
                Row(
                    Modifier.fillMaxWidth()
                        .canonicalGlass(
                            shape = RoundedCornerShape(50),
                            tint = GlassTint.Surface,
                            sampling = GlassSampling.Half,
                        )
                        .padding(spacing.extraSmall),
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                ) {
                    ProxyMode.entries.forEach { mode ->
                        val selected = mode == state.mode
                        Box(
                            Modifier.weight(1f)
                                .canonicalGlassInteractive(
                                    shape = RoundedCornerShape(50),
                                    tint = if (selected) {
                                        GlassTint.SelectedStrong
                                    } else {
                                        GlassTint.Transparent
                                    },
                                    sampling = GlassSampling.Half,
                                )
                                .clickable {
                                    launchVpnConsent(viewModel.setMode(mode))
                                }
                                .padding(vertical = spacing.small),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                mode.label(),
                                style = if (selected) {
                                    MaterialTheme.typography.labelLargeEmphasized
                                } else {
                                    MaterialTheme.typography.labelLarge
                                },
                                color = colors.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(spacing.small))
                Text(
                    when (state.mode) {
                        ProxyMode.APP_ONLY -> "只代理本应用的 Telegram 流量，不开系统 VPN。"
                        ProxyMode.GLOBAL -> "全部应用都走代理，Telegram 同样经所选节点。"
                        ProxyMode.CUSTOM ->
                            "只有勾选的应用走代理；勾选「本应用」时 Telegram 也走节点。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(spacing.small))
                // Stage 7.5: auto-restore is an explicit opt-in, default
                // off. Without it the core/VPN never start by themselves
                // and never fight an external proxy app for the VPN slot.
                Row(
                    Modifier.fillMaxWidth()
                        .canonicalGlassInteractive(
                            shape = RoundedCornerShape(28.dp),
                            tint = GlassTint.Surface,
                            sampling = GlassSampling.Half,
                        )
                        .clickable { viewModel.setAutoRestore(!state.autoRestore) }
                        .padding(horizontal = spacing.large, vertical = spacing.medium),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "启动时自动恢复连接",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                        )
                        Text(
                            "关（默认）：不点「连接」核心与 VPN 都不自启，不与外部代理抢通道。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(spacing.medium))
                    ProxyGlassBadge(
                        text = if (state.autoRestore) "开" else "关",
                        selected = state.autoRestore,
                    )
                }
                if (state.mode == ProxyMode.CUSTOM) {
                    Spacer(Modifier.height(spacing.small))
                    Row(
                        Modifier.fillMaxWidth()
                            .canonicalGlassInteractive(
                                shape = RoundedCornerShape(28.dp),
                                tint = GlassTint.Surface,
                                sampling = GlassSampling.Half,
                            )
                            .clickable { showApps = true }
                            .padding(horizontal = spacing.large, vertical = spacing.medium),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "已选 ${state.customApps.size} 个应用",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                        )
                        Text(
                            "选择应用 ›",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.primary,
                        )
                    }
                }
                Spacer(Modifier.height(spacing.large))
            }
            item {
                // Subscription input: glass field, no Material TextField chrome.
                Box(
                    Modifier.fillMaxWidth()
                        .canonicalGlass(
                            shape = RoundedCornerShape(28.dp),
                            tint = GlassTint.Surface,
                            sampling = GlassSampling.Half,
                        )
                        .padding(horizontal = spacing.large, vertical = spacing.medium),
                ) {
                    if (state.url.isEmpty()) {
                        Text(
                            "粘贴机场订阅链接",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = state.url,
                        onValueChange = viewModel::onUrlChange,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                        singleLine = true,
                    )
                }
                Spacer(Modifier.height(spacing.small))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.small),
                    verticalArrangement = Arrangement.spacedBy(spacing.small),
                ) {
                    ProxyGlassPillButton(
                        text = if (state.importing) "导入中…" else "导入订阅",
                        selected = true,
                    ) { viewModel.importSubscription() }
                    ProxyGlassPillButton(
                        text = if (state.testing) {
                            "测速中 ${state.testedCount}/${state.testTotal}"
                        } else {
                            "一键测速"
                        },
                        selected = false,
                    ) { viewModel.testLatencies() }
                    if (state.nodes.isNotEmpty()) {
                        ProxyGlassPillButton(text = "清除", selected = false) {
                            viewModel.clearSubscription()
                        }
                    }
                }
                state.status?.let {
                    Spacer(Modifier.height(spacing.small))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                }
                Spacer(Modifier.height(spacing.small))
                // Log entry sits above the node list so it stays reachable
                // however many nodes the subscription has.
                Row(
                    Modifier.fillMaxWidth()
                        .canonicalGlassInteractive(
                            shape = RoundedCornerShape(28.dp),
                            tint = GlassTint.Surface,
                            sampling = GlassSampling.Half,
                        )
                        .clickable { showLog = true }
                        .padding(horizontal = spacing.large, vertical = spacing.medium),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "代理日志",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                    )
                    Text(
                        "查看 / 导出 ›",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary,
                    )
                }
                Spacer(Modifier.height(spacing.medium))
            }
            items(state.nodes, key = { it.name + it.protocol + it.server + it.port }) { node ->
                NodeRow(
                    node = node,
                    selected = node.name == state.selectedName,
                    connected = phase == ProxyEngine.Phase.CONNECTED &&
                        node.name == state.engineState?.nodeName,
                    latency = state.latencies[node.name],
                    latencyTested = state.latencies.containsKey(node.name),
                ) { launchVpnConsent(viewModel.selectNode(node)) }
            }
            if (state.nodes.isEmpty()) {
                item {
                    Box(
                        Modifier.fillMaxWidth()
                            .canonicalGlass(
                                shape = RoundedCornerShape(28.dp),
                                tint = GlassTint.Surface,
                                sampling = GlassSampling.Half,
                            )
                            .padding(spacing.large),
                    ) {
                        Column {
                            Icon(
                                painter = painterResource(UiR.drawable.ic_public),
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(40.dp),
                            )
                            Spacer(Modifier.height(spacing.medium))
                            Text(
                                "导入订阅后在这里选节点",
                                style = MaterialTheme.typography.titleLargeEmphasized,
                                color = colors.onSurface,
                            )
                            Spacer(Modifier.height(spacing.small))
                            Text(
                                "内置 sing-box（源自 NekoBox）。导入后会自动测速并按延迟排序，" +
                                    "点节点只是选中，点上方「连接」才真正连接。订阅链接加密保存在本机。",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (showApps) {
            AppPickerOverlay(
                selected = state.customApps,
                onToggle = viewModel::toggleApp,
                onClose = { showApps = false },
            )
        }
        if (showLog) {
            ProxyLogOverlay(
                viewModel = viewModel,
                onClose = { showLog = false },
            )
        }
    }
}

/**
 * The full-width glass connect capsule. Its label is the connection state:
 * 连接 / 连接中… / 已连接 · 节点 · 延迟（点击断开）/ 连接失败，点击重试.
 */
@Composable
private fun ConnectButton(
    phase: ProxyEngine.Phase,
    connectedNodeName: String?,
    selectedNodeName: String?,
    latencyMs: Int?,
    modeLabel: String,
    hasSelection: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    val tint = when (phase) {
        ProxyEngine.Phase.CONNECTED -> GlassTint.Primary
        ProxyEngine.Phase.CONNECTING -> GlassTint.Selected
        ProxyEngine.Phase.FAILED -> GlassTint.Error
        ProxyEngine.Phase.DISCONNECTED ->
            if (hasSelection) GlassTint.SelectedStrong else GlassTint.Surface
    }
    val mainColor = when (phase) {
        ProxyEngine.Phase.CONNECTED -> colors.onPrimary
        ProxyEngine.Phase.FAILED -> colors.onErrorContainer
        else -> colors.onSurface
    }
    val subColor = when (phase) {
        ProxyEngine.Phase.CONNECTED -> colors.onPrimary.copy(alpha = 0.85f)
        ProxyEngine.Phase.FAILED -> colors.onErrorContainer.copy(alpha = 0.85f)
        else -> colors.onSurfaceVariant
    }
    val nodeName = connectedNodeName ?: selectedNodeName
    val mainText = when (phase) {
        ProxyEngine.Phase.CONNECTED -> buildString {
            append("已连接")
            nodeName?.let { append(" · $it") }
            latencyMs?.let { append(" · ${it}ms") }
        }
        ProxyEngine.Phase.CONNECTING -> "连接中…"
        ProxyEngine.Phase.FAILED -> "连接失败，点击重试"
        ProxyEngine.Phase.DISCONNECTED -> "连接"
    }
    val subText = when (phase) {
        ProxyEngine.Phase.CONNECTED -> "$modeLabel · 点击断开"
        ProxyEngine.Phase.CONNECTING ->
            listOfNotNull(nodeName, "${modeLabel}模式", "点击取消").joinToString(" · ")
        ProxyEngine.Phase.FAILED ->
            listOfNotNull(nodeName, "${modeLabel}模式").joinToString(" · ")
        ProxyEngine.Phase.DISCONNECTED ->
            if (hasSelection) {
                listOfNotNull(nodeName, "${modeLabel}模式").joinToString(" · ")
            } else {
                "请先导入订阅并选择节点"
            }
    }
    Box(
        Modifier.fillMaxWidth()
            .canonicalGlassInteractive(
                shape = RoundedCornerShape(50),
                tint = tint,
                sampling = GlassSampling.Half,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.large, vertical = spacing.large),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                mainText,
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = mainColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            if (subText.isNotBlank()) {
                Spacer(Modifier.height(spacing.extraSmall))
                Text(
                    subText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun NodeRow(
    node: ProxyNode,
    selected: Boolean,
    connected: Boolean,
    latency: Int?,
    latencyTested: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    Row(
        Modifier.fillMaxWidth()
            .canonicalGlassInteractive(
                shape = RoundedCornerShape(28.dp),
                tint = if (selected) GlassTint.Selected else GlassTint.Surface,
                sampling = GlassSampling.Half,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.large, vertical = spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.small),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                node.name,
                style = if (selected) {
                    MaterialTheme.typography.titleMediumEmphasized
                } else {
                    MaterialTheme.typography.titleMedium
                },
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${node.server}:${node.port}",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ProxyGlassBadge(text = protocolBadge(node.protocol), selected = selected)
        ProxyGlassBadge(
            text = when {
                !latencyTested -> "未测"
                latency != null -> "${latency}ms"
                else -> "超时"
            },
            selected = latency != null,
        )
        if (connected) {
            Box(
                Modifier.size(28.dp)
                    .canonicalGlass(
                        shape = CircleShape,
                        tint = GlassTint.Primary,
                        sampling = GlassSampling.Half,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text("✓", style = MaterialTheme.typography.labelLarge, color = colors.onPrimary)
            }
        }
    }
}

private fun protocolBadge(protocol: String): String = when (protocol.lowercase()) {
    "hysteria2", "hy2" -> "HY2"
    "shadowsocks" -> "SS"
    else -> protocol.uppercase()
}

/** Shared glass pill button for the proxy screens (picker/log overlays too). */
@Composable
internal fun ProxyGlassPillButton(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    Box(
        Modifier
            .canonicalGlassInteractive(
                shape = RoundedCornerShape(50),
                tint = if (selected) GlassTint.SelectedStrong else GlassTint.Surface,
                sampling = GlassSampling.Half,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.large, vertical = spacing.small),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
    }
}

@Composable
internal fun ProxyGlassBadge(text: String, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    Box(
        Modifier
            .canonicalGlass(
                shape = RoundedCornerShape(50),
                tint = if (selected) GlassTint.Selected else GlassTint.SurfaceHighest,
                sampling = GlassSampling.Half,
            )
            .padding(horizontal = spacing.medium, vertical = spacing.extraSmall),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
    }
}

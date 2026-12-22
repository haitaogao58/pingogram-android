package dev.kyralabs.pingogram.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import dev.kyralabs.pingogram.ui.proxy.ProxyNode
import dev.kyralabs.pingogram.ui.proxy.ProxyViewModel
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The Proxy tab (stage 5.0): real subscription import and node picking on
 * the sing-box core ported from NekoBoxForAndroid. Every component here —
 * input, buttons, node rows, badges, the direct/running pill — is
 * canonicalGlass (the floating bar's material, owner iron rule): no
 * Material cards, no borders, no fake highlights.
 */
@Composable
internal fun ProxyScreen(
    modifier: Modifier = Modifier,
    viewModel: ProxyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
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
                    GlassBadge(
                        text = when {
                            state.running -> "代理运行中"
                            state.coreAvailable -> "sing-box 核心就绪"
                            else -> "核心未包含在此构建"
                        },
                        selected = state.running,
                    )
                    GlassPillButton(text = "直连", selected = !state.running) {
                        viewModel.goDirect()
                    }
                }
                state.coreVersion?.let {
                    Spacer(Modifier.height(spacing.small))
                    Text(it, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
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
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                    GlassPillButton(text = if (state.busy) "处理中…" else "导入订阅", selected = true) {
                        viewModel.importSubscription()
                    }
                    GlassPillButton(text = "测速", selected = false) { viewModel.testLatencies() }
                    if (state.nodes.isNotEmpty()) {
                        GlassPillButton(text = "清除", selected = false) { viewModel.clearSubscription() }
                    }
                }
                state.status?.let {
                    Spacer(Modifier.height(spacing.small))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                }
                Spacer(Modifier.height(spacing.medium))
            }
            items(state.nodes, key = { it.name + it.protocol + it.port }) { node ->
                NodeRow(
                    node = node,
                    selected = node.name == state.selectedName && state.running,
                    latency = state.latencies[node.name],
                    latencyTested = state.latencies.containsKey(node.name),
                ) { viewModel.select(node) }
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
                                "内置 sing-box（源自 NekoBox）只代理本应用的 Telegram 流量，" +
                                    "不抢系统 VPN。订阅链接加密保存在本机。",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NodeRow(
    node: ProxyNode,
    selected: Boolean,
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
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                node.protocol.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
        }
        if (latencyTested) {
            GlassBadge(text = latency?.let { "${it}ms" } ?: "超时", selected = latency != null)
        }
        if (selected) {
            Box(
                Modifier.size(28.dp)
                    .canonicalGlass(shape = CircleShape, tint = GlassTint.Primary, sampling = GlassSampling.Half),
                contentAlignment = Alignment.Center,
            ) {
                Text("✓", style = MaterialTheme.typography.labelLarge, color = colors.onPrimary)
            }
        }
    }
}

@Composable
private fun GlassPillButton(text: String, selected: Boolean, onClick: () -> Unit) {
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
private fun GlassBadge(text: String, selected: Boolean) {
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

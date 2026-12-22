package dev.kyralabs.pingogram.ui.proxy

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.glass.glassAuroraBackground
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.ui.ProxyGlassPillButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Stage 5.2 proxy log viewer: a full-screen glass overlay over [ProxyLog]
 * (app events + the sing-box core log, polled once a second while open).
 * New lines auto-scroll to the bottom while "跟随最新" is on; turning it off
 * freezes the view for reading (a manual scroll-up detector was left out on
 * purpose: programmatic scrolls and user drags are hard to tell apart here
 * without races, and the toggle is unambiguous).
 *
 * Export (share sheet or save-to-file) always goes through
 * [ProxyLog.exportText], which redacts the subscription URL, node
 * passwords/UUIDs and friends before anything leaves the app.
 */
@Suppress("LongMethod") // Header, export actions and the log list in one overlay.
@Composable
internal fun ProxyLogOverlay(
    viewModel: ProxyViewModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    val scope = rememberCoroutineScope()
    val lines by ProxyLog.lines.collectAsState()
    val listState = rememberLazyListState()
    var followLatest by remember { mutableStateOf(true) }
    var exportStatus by remember { mutableStateOf<String?>(null) }

    BackHandler(onBack = onClose)

    // Tail the core's log file while the viewer is open.
    LaunchedEffect(Unit) {
        while (true) {
            withContext(Dispatchers.IO) {
                ProxyLog.refreshCoreLog(context.applicationContext)
            }
            delay(1_000)
        }
    }

    LaunchedEffect(lines, followLatest) {
        if (followLatest && lines.isNotEmpty()) {
            listState.scrollToItem(lines.lastIndex)
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ProxyLog.exportText(
                        context.applicationContext,
                        viewModel.logExportHeader(),
                        viewModel.logExportSecrets(),
                    )
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        output.write(text.toByteArray(Charsets.UTF_8))
                    } ?: error("无法打开所选文件")
                }.isSuccess
            }
            exportStatus = if (saved) "日志已保存（已脱敏）" else "保存失败，请重试"
            ProxyLog.log("log", if (saved) "日志已导出到文件" else "日志导出到文件失败")
        }
    }

    Box(modifier.fillMaxSize().glassAuroraBackground()) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding()
                .padding(horizontal = spacing.large),
        ) {
            Spacer(Modifier.height(spacing.extraLarge))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "代理日志",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "共 ${lines.size} 行，导出前自动脱敏",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                ProxyGlassPillButton(text = "关闭", selected = true, onClick = onClose)
            }
            Spacer(Modifier.height(spacing.medium))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
                verticalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                ProxyGlassPillButton(
                    text = if (followLatest) "跟随最新：开" else "跟随最新：关",
                    selected = followLatest,
                ) { followLatest = !followLatest }
                ProxyGlassPillButton(text = "分享导出", selected = false) {
                    scope.launch {
                        exportStatus = shareLog(context, viewModel)
                    }
                }
                ProxyGlassPillButton(text = "存为文件", selected = false) {
                    saveLauncher.launch(logFileName())
                }
                ProxyGlassPillButton(text = "清空", selected = false) {
                    scope.launch(Dispatchers.IO) {
                        ProxyLog.clear(context.applicationContext)
                    }
                    exportStatus = null
                }
            }
            exportStatus?.let {
                Spacer(Modifier.height(spacing.small))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.primary)
            }
            Spacer(Modifier.height(spacing.small))
            Box(
                Modifier.fillMaxWidth().weight(1f)
                    .canonicalGlass(
                        shape = RoundedCornerShape(28.dp),
                        tint = GlassTint.Surface,
                        sampling = GlassSampling.Fallback,
                    )
                    .padding(horizontal = spacing.medium, vertical = spacing.small),
            ) {
                if (lines.isEmpty()) {
                    Text(
                        "暂无日志。连接一次节点后，应用事件和 sing-box 核心日志会出现在这里。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(spacing.small),
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = spacing.small),
                    ) {
                        // Index keys: identical log lines are common and must
                        // not collide; lines only ever append or clear whole.
                        itemsIndexed(lines, key = { index, _ -> index }) { _, line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                ),
                                color = colors.onSurface,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(120.dp))
        }
    }
}

private fun logFileName(): String =
    "bglass-proxy-log-" +
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"

/**
 * Writes the redacted log to cacheDir/proxy-logs and shares it through the
 * app FileProvider ("<package>.files"). If that directory is not yet in the
 * provider's file_paths, getUriForFile throws; fall back to sharing the same
 * redacted text directly instead of crashing — the export still works, it
 * just arrives as text rather than a .txt attachment.
 */
private suspend fun shareLog(context: Context, viewModel: ProxyViewModel): String {
    val appContext = context.applicationContext
    val prepared = withContext(Dispatchers.IO) {
        runCatching {
            val text = ProxyLog.exportText(
                appContext,
                viewModel.logExportHeader(),
                viewModel.logExportSecrets(),
            )
            val dir = File(appContext.cacheDir, "proxy-logs").apply { mkdirs() }
            val file = File(dir, logFileName())
            file.writeText(text, Charsets.UTF_8)
            val uri = runCatching {
                FileProvider.getUriForFile(appContext, "${appContext.packageName}.files", file)
            }.getOrNull()
            text to uri
        }.getOrNull()
    } ?: return "导出失败，请重试"

    val (text, uri) = prepared
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        if (uri != null) {
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            putExtra(Intent.EXTRA_TEXT, text)
        }
        putExtra(Intent.EXTRA_SUBJECT, "BGlass 代理日志")
    }
    return runCatching {
        context.startActivity(Intent.createChooser(send, "分享代理日志"))
        ProxyLog.log("log", if (uri != null) "日志已分享导出（文件）" else "日志已分享导出（文本）")
        "已打开分享（导出内容已脱敏）"
    }.getOrElse {
        ProxyLog.log("log", "分享日志失败：${it.message ?: it.javaClass.simpleName}")
        "没有可用的分享应用"
    }
}

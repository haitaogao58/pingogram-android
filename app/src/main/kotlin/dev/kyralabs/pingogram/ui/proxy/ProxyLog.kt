package dev.kyralabs.pingogram.ui.proxy

import android.content.Context
import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.common.OpenChatLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Stage 5.2: in-app proxy log (user asked for a log view + export to debug
 * connection failures). Two sources merge here: app-side connection events
 * ([log], called by the engine/UI) and the sing-box core's own log file
 * (neko.log under cacheDir/sing-box, written by libcore when logEnable is
 * on; tailed by [refreshCoreLog]).
 *
 * Nothing secret is ever appended by callers, and [exportText] additionally
 * redacts subscription URLs/tokens, node passwords/UUIDs and api_hash-style
 * values before the text leaves the app (share sheet / saved file).
 */
internal object ProxyLog {
    private const val MAX_LINES = 800
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    @Volatile private var coreLogOffset = 0L

    fun log(tag: String, message: String) {
        val line = "${timeFormat.format(Date())} [$tag] $message"
        _lines.update { (it + line).takeLast(MAX_LINES) }
    }

    fun clear(context: Context) {
        _lines.value = emptyList()
        runCatching { coreLogFile(context).writeText("") }
        coreLogOffset = 0L
        log("log", "日志已清空")
    }

    fun coreLogFile(context: Context): File = File(context.cacheDir, "sing-box/neko.log")

    /** Appends new core-log lines since the last call; cheap to poll while the log view is open. */
    fun refreshCoreLog(context: Context) {
        val file = coreLogFile(context)
        if (!file.exists()) return
        val length = file.length()
        if (length < coreLogOffset) coreLogOffset = 0L // truncated/rotated by the core
        if (length == coreLogOffset) return
        val fresh = runCatching {
            file.inputStream().use { input ->
                input.skip(coreLogOffset)
                input.readBytes().toString(Charsets.UTF_8)
            }
        }.getOrNull() ?: return
        coreLogOffset = length
        val newLines = fresh.lineSequence()
            .map { it.trimEnd() }
            .filter { it.isNotBlank() }
            .map { "[core] $it" }
            .toList()
        if (newLines.isNotEmpty()) {
            _lines.update { (it + newLines).takeLast(MAX_LINES) }
        }
    }

    /**
     * Full export text: header (app/core versions, mode, node name — never
     * credentials), then the merged log, redacted. [secrets] are exact values
     * the caller knows (subscription URL, node password/uuid/secret) and are
     * masked wherever they appear; generic patterns catch the rest.
     */
    fun exportText(context: Context, header: List<String>, secrets: List<String>): String {
        refreshCoreLog(context)
        val body = buildString {
            appendLine("BGlass 代理日志")
            appendLine("导出时间：${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            header.forEach { appendLine(it) }
            appendLine("----")
            _lines.value.forEach { appendLine(it) }
            // Stage 6.8: conversation-opening timings ride along (counts/ms only, no ids/content).
            val openLines = OpenChatLog.snapshot()
            if (openLines.isNotEmpty()) {
                appendLine("---- 打开对话耗时 ----")
                openLines.forEach { appendLine(it) }
            }
            // Stage 7.5: silent background errors by source and count (no content/ids/credentials),
            // so a failure that no longer toasts is still visible in the export.
            val silentLines = ErrorToastGuard.summary()
            if (silentLines.isNotEmpty()) {
                appendLine("---- 静默错误计数 ----")
                silentLines.forEach { appendLine(it) }
            }
        }
        return redact(body, secrets)
    }

    fun redact(text: String, secrets: List<String> = emptyList()): String {
        var out = text
        secrets.filter { it.length >= 4 }.forEach { secret ->
            out = out.replace(secret, "***")
            // Also mask the token/query part if a full URL was passed.
            secret.substringAfter("token=", "").substringBefore('&')
                .takeIf { it.length >= 8 }?.let { out = out.replace(it, "***") }
        }
        out = URL_WITH_QUERY.replace(out, "$1***")
        out = KEY_VALUE_SECRET.replace(out) { "${it.groupValues[1]}***" }
        out = UUID_PATTERN.replace(out, "***-uuid-***")
        out = LONG_HEX.replace(out, "***")
        return out
    }

    private val URL_WITH_QUERY = Regex("""(https?://[^\s"'<>]+?)[?#][^\s"'<>]*""")
    private val KEY_VALUE_SECRET = Regex(
        """(?i)((?:password|passwd|secret|token|api_hash|api_id|uuid|private_key|public_key|short_id)["'\s]*[:=]["'\s]*)[^\s"',}\]]+""",
    )
    private val UUID_PATTERN =
        Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
    private val LONG_HEX = Regex("""\b[0-9a-fA-F]{32,}\b""")
}

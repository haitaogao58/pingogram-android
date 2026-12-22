package dev.kyralabs.pingogram.core.common

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Stage 6.8: ring buffer of conversation-opening timings (local history hit count, first render,
 * server fill, spinner source/duration), so the owner can export them with the proxy log instead
 * of describing a spinner from memory. Callers must never put message content, chat/message ids
 * or credentials in here — counts and milliseconds only.
 */
object OpenChatLog {
    private const val MAX_LINES = 200
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val lines = ArrayDeque<String>()

    @Synchronized
    fun log(message: String) = add("[open] $message")

    /** Stage 6.9: an error path (source, type, code — never content or ids), exported with the proxy log. */
    @Synchronized
    fun error(message: String) = add("[error] $message")

    /** Stage 7.2: a live-update segment (applied/excluded/catch-up, counts and ms only). */
    @Synchronized
    fun live(message: String) = add("[live] $message")

    private fun add(message: String) {
        lines.addLast("${timeFormat.format(Date())} $message")
        while (lines.size > MAX_LINES) lines.removeFirst()
    }

    @Synchronized
    fun snapshot(): List<String> = lines.toList()
}

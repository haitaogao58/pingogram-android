package dev.kyralabs.pingogram.core.common

import dev.kyralabs.pingogram.core.common.result.DomainError

/**
 * Stage 7.5: the hard rule for error toasts, in one place. An error may only become a toast when the user
 * just did something explicit — sent, forwarded, deleted, saved, tapped a button — and that action failed.
 * Everything else (background sync, history paging, catch-up, automatic/prefetch/visible downloads, read
 * reports, typing, counts, proxy status, retries of a choice made earlier) is silent: counted here and
 * logged through [OpenChatLog] (source and count only, never message content, ids or credentials), so the
 * proxy-log export shows what failed and how often instead of the conversation showing a capsule.
 *
 * The classification is the [source] string, and it is fail-closed:
 * - A source starting with [USER_PREFIX] (`user:send`, `user:forward`, …) claims a direct user action.
 *   Only code handling that tap/save/send may use it, and the suffix names the action for the log.
 * - Every other source — including a new one nobody classified yet, and the `unclassified` default of the
 *   error effects — is silent. Adding a background path therefore cannot start toasting by accident; it
 *   has to argue for the prefix.
 * - [DomainError.Silent] never shows, whatever the source.
 * - The same user-action error again within [COOLDOWN_MILLIS] is suppressed (stage 6.9's de-duplication,
 *   now for every host that asks here, not just the chat screen's).
 *
 * Hosts ask [mayShow] before showing an error toast; paths that never emit an effect at all report through
 * [silent] so their failures are counted in the same place. Existing silent retries/backoff are untouched:
 * this guard only decides about the toast and the log line.
 */
object ErrorToastGuard {
    /** The prefix a source must carry to claim "the user just did this and it failed". */
    const val USER_PREFIX = "user:"

    /** How long the same user-action error stays suppressed after it showed once (stage 6.9). */
    const val COOLDOWN_MILLIS = 30_000L

    /** At most this many source+error counters are kept; beyond it, new ones fold into one bucket. */
    private const val MAX_COUNTERS = 128

    /** Silent failures by `source|type|code`, in first-seen order for the export summary. */
    private val silentCounts = LinkedHashMap<String, Int>()

    /** When each shown user-action error last showed, by the same key, for the cooldown. */
    private val lastShownAt = HashMap<String, Long>()

    /**
     * Whether an error toast for [error] from [source] may show now. A refusal is counted and logged as a
     * silent failure; a shown toast is logged too, so the export tells shown from suppressed.
     */
    @Synchronized
    fun mayShow(
        source: String,
        error: DomainError,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (error == DomainError.Silent || !source.startsWith(USER_PREFIX)) {
            countSilent(source, error)
            return false
        }
        val key = keyOf(source, error)
        val last = lastShownAt[key]
        if (last != null && nowMillis - last < COOLDOWN_MILLIS) {
            countSilent(source, error)
            return false
        }
        lastShownAt[key] = nowMillis
        OpenChatLog.error("toast shown source=$source type=${typeOf(error)} code=${codeOf(error)}")
        return true
    }

    /** A background failure that must never toast: counted and logged, nothing shown. */
    @Synchronized
    fun silent(
        source: String,
        error: DomainError,
    ) {
        countSilent(source, error)
    }

    /**
     * A background failure without a [DomainError] (a timeout, a refused download): counted under
     * [type], which the caller keeps to a plain class/kind name — never message text.
     */
    @Synchronized
    fun silent(
        source: String,
        type: String,
    ) {
        countSilent(source, type, code = -1)
    }

    /**
     * Whether retrying [error] as-is cannot succeed: a deterministic refusal (TDLib 400-class, not found,
     * silent) rather than a transient one (network, flood wait, 5xx). Background paths stop retrying these
     * instead of failing on a loop (stage 7.5: the discussion group's thread-open 400s).
     */
    fun isDeterministic(error: DomainError): Boolean =
        when (error) {
            DomainError.NotFound, DomainError.Silent -> true
            is DomainError.Unknown -> error.code in 400..499 && error.code != 408 && error.code != 429
            else -> false
        }

    /** One line per silent source+error with its count, for the proxy-log export; empty if none. */
    @Synchronized
    fun summary(): List<String> =
        silentCounts.map { (key, count) ->
            val (source, type, code) = key.split('|', limit = 3)
            "[error] silent source=$source type=$type code=$code count=$count"
        }

    private fun countSilent(
        source: String,
        error: DomainError,
    ) = countSilent(source, typeOf(error), codeOf(error))

    private fun countSilent(
        source: String,
        type: String,
        code: Int,
    ) {
        var key = "$source|$type|$code"
        if (key !in silentCounts && silentCounts.size >= MAX_COUNTERS) key = "other|overflow|-1"
        val count = (silentCounts[key] ?: 0) + 1
        silentCounts[key] = count
        // First sighting and every tenth after it: the ring buffer keeps the story without a
        // failing background loop evicting everything else; the export summary has the full count.
        if (count == 1 || count % 10 == 0) {
            val (shownSource, shownType, shownCode) = key.split('|', limit = 3)
            OpenChatLog.error(
                "toast silent source=$shownSource type=$shownType code=$shownCode count=$count",
            )
        }
    }

    private fun keyOf(
        source: String,
        error: DomainError,
    ): String = "$source|${typeOf(error)}|${codeOf(error)}"

    private fun typeOf(error: DomainError): String = error::class.simpleName ?: "Unknown"

    /** TDLib's code for an unknown error; never its message, which can carry content. */
    private fun codeOf(error: DomainError): Int = (error as? DomainError.Unknown)?.code ?: -1
}

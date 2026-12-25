package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Stage 9.7 (owner entertainment feature): a purely local rewrite of what someone else's message
 * says on this device. It never reaches the server and the other person never sees it; the real
 * message is untouched, so forwarding still sends the original. Keyed by chat and message, kept
 * per account slot like the stage 9.6 local identity overrides.
 */
data class LocalMessageKey(
    val chatId: Long,
    val messageId: Long,
)

/** The local message-text overrides of one account slot, by [LocalMessageKey]. */
interface LocalMessageTextRepository {
    /** Account [accountSlot]'s overrides by message, then every change. */
    fun overrides(accountSlot: Int): Flow<Map<LocalMessageKey, String>>

    /** Saves [text] for [key] under [accountSlot]; a blank text clears the entry. */
    suspend fun save(
        accountSlot: Int,
        key: LocalMessageKey,
        text: String,
    ): Outcome<Unit>

    /** Restores [key] to its real text under [accountSlot]. */
    suspend fun clear(
        accountSlot: Int,
        key: LocalMessageKey,
    ): Outcome<Unit>
}

/**
 * The active account's overrides as previews read them synchronously (the chat list, reply quotes
 * and search rows are mapped without a repository at hand). The message and chat repositories of
 * the active account keep this current; saving through the editor updates it at once too.
 */
object LocalMessageTextState {
    private val mutable = MutableStateFlow<Map<LocalMessageKey, String>>(emptyMap())

    val overrides: StateFlow<Map<LocalMessageKey, String>> = mutable.asStateFlow()

    fun update(overrides: Map<LocalMessageKey, String>) {
        mutable.value = overrides
    }

    fun overrideOf(
        chatId: Long,
        messageId: Long,
    ): String? = mutable.value[LocalMessageKey(chatId, messageId)]
}

/** The text or caption a local rewrite can replace; null for content without one. */
val MessageContent.localText: FormattedText?
    get() =
        when (this) {
            is MessageContent.Text -> text
            is MessageContent.Photo -> caption
            is MessageContent.Video -> caption
            is MessageContent.Animation -> caption
            is MessageContent.VoiceNote -> caption
            is MessageContent.Audio -> caption
            is MessageContent.Document -> caption
            is MessageContent.PaidMedia -> caption
            else -> null
        }

/** [this] content with its text or caption replaced by plain [text]; unchanged without one. */
fun MessageContent.withLocalText(text: String): MessageContent {
    val plain = FormattedText(text, persistentListOf())
    return when (this) {
        is MessageContent.Text -> copy(text = plain, linkPreview = null)
        is MessageContent.Photo -> copy(caption = plain)
        is MessageContent.Video -> copy(caption = plain)
        is MessageContent.Animation -> copy(caption = plain)
        is MessageContent.VoiceNote -> copy(caption = plain)
        is MessageContent.Audio -> copy(caption = plain)
        is MessageContent.Document -> copy(caption = plain)
        is MessageContent.PaidMedia -> copy(caption = plain)
        else -> this
    }
}

/**
 * [this] message as this device shows it under [overrides]: another person's message with a local
 * rewrite shows the rewritten text or caption, plain, without a link preview. Outgoing messages
 * and messages without an override are returned as they are.
 */
fun Message.withLocalText(overrides: Map<LocalMessageKey, String>): Message {
    if (isOutgoing || overrides.isEmpty()) return this
    val text = overrides[LocalMessageKey(chatId, id)] ?: return this
    if (content.localText == null) return this
    return copy(content = content.withLocalText(text))
}

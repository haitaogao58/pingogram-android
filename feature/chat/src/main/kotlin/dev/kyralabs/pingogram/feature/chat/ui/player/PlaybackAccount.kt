package dev.kyralabs.pingogram.feature.chat.ui.player

import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.domain.model.AuthStep
import dev.kyralabs.pingogram.core.domain.model.DeviceAccount
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.DeviceAccountsRepository
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.core.domain.repository.SharedMediaRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.fullName
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import javax.inject.Inject
import javax.inject.Provider

/**
 * What the app's playback (`ChatPlayback`) needs of the account it plays for, which is the active one as each message
 * starts (the app outlives an account): its [files] and [media], [origin], where a message comes from, and [ends],
 * which emits once that account logs out or another one becomes active, when nothing of it may play on, as what plays
 * outlives its screen (NA-01).
 */
internal class PlaybackAccount(
    val files: () -> FileRepository,
    val media: () -> SharedMediaRepository,
    val origin: suspend (Message) -> MessageOrigin,
    val ends: () -> Flow<Unit>,
    /** Stage 8.9: fetches a favourite's message in its own chat; the active account's slot keys favourites. */
    val messages: () -> MessageRepository,
    val activeSlot: suspend () -> Int,
)

/**
 * Where a message in the player comes from, for the controls outside the conversation: its account's [slot], which
 * opens it in that account, its [sender]'s name and its [chat]'s title; null where TDLib does not know them.
 */
internal data class MessageOrigin(
    val slot: Int,
    val sender: UiText?,
    val chat: String?,
)

/** Where a message comes from, in the active account: [of] looks it up in its [chats] and [users]. */
internal class MessageOrigins
    @Inject
    constructor(
        private val chats: Provider<ChatRepository>,
        private val users: Provider<UserRepository>,
        private val accounts: DeviceAccountsRepository,
    ) {
        suspend fun of(message: Message): MessageOrigin {
            val slot =
                accounts.accounts
                    .first()
                    .firstOrNull { it.isActive }
                    ?.slot ?: 0
            return messageOrigin(message, slot, chats.get(), users.get())
        }
    }

/** Where [message] comes from, in the account of [slot] whose [chats] and [users] these are. */
internal suspend fun messageOrigin(
    message: Message,
    slot: Int,
    chats: ChatRepository,
    users: UserRepository,
): MessageOrigin {
    val sender =
        when (val sender = message.sender) {
            is MessageSender.User -> {
                users.getUser(sender.userId).getOrNull()?.fullName()
            }

            is MessageSender.Chat -> {
                chats
                    .getChat(sender.chatId)
                    .getOrNull()
                    ?.title
                    ?.let(UiText::Plain)
            }
        }
    return MessageOrigin(slot, sender, chats.getChat(message.chatId).getOrNull()?.title)
}

/**
 * Emits when the account whose sign-in [steps] are logs out ([AuthStep.LoggingOut], or TDLib closes), or when another
 * of the device's [accounts] becomes active.
 */
internal fun accountEnds(
    steps: Flow<AuthStep>,
    accounts: Flow<List<DeviceAccount>>,
): Flow<Unit> =
    merge(
        steps.filter { it == AuthStep.LoggingOut || it == AuthStep.Closed }.map {},
        accounts
            .map { all -> all.firstOrNull { it.isActive }?.slot }
            .distinctUntilChanged()
            .drop(1)
            .map {},
    )

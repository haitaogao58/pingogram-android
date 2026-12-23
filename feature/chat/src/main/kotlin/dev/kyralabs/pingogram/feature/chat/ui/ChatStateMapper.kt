package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.time.TimePatterns
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachPreview
import dev.kyralabs.pingogram.feature.chat.ui.attach.attachOptions
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerBar
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import dev.kyralabs.pingogram.feature.chat.ui.composer.composerState
import dev.kyralabs.pingogram.feature.chat.ui.thread.composer
import dev.kyralabs.pingogram.feature.chat.ui.thread.header
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * Maps what the conversation is made from (the chat, its messages, its people, the time and what shows over the
 * messages) into one [ChatUiState]: the header, the items, the composer and the sheets. [ChatViewModel] combines the
 * sources and calls [state] on its dispatcher; the time formatter is kept while the zone, language and clock setting
 * stay, for [state] and for the view model's date sheet and scheduled bar.
 */
internal class ChatStateMapper(
    private val clock: WallClock,
    private val timePatterns: TimePatterns,
    private val locale: () -> Locale,
    private val appInfo: AppInfo,
    /** Whether the conversation is a forum topic's or a message thread's, whose shortcuts differ. */
    private val inThread: Boolean,
) {
    private val mapper = ChatItemMapper()
    private var timeFormatter: ChatTimeFormatter? = null

    /** Maps the header, the items, the composer and what shows over them. */
    fun state(
        chatSources: ChatSources,
        messages: MessageSources,
        people: ChatPeople,
        now: Instant,
        overlays: Overlays,
    ): ChatUiState {
        val lookup = chatSources.chat
        val chat = (lookup as? ChatLookup.Found)?.chat
        // Stage 6.8: an unset unread divider must not gate the first frame. It is only written
        // once the opening knows the chat (for a thread, after a server round trip), and this
        // gate turned already-shown local history back into the full-screen spinner for those
        // seconds. Render without a divider; it joins when known.
        val unreadAfterId = chatSources.unreadAfterId ?: NO_UNREAD_DIVIDER
        if (chat == null) {
            return ChatUiState(content = (lookup as? ChatLookup.Failed)?.error.toContent())
        }
        val formatter = timeFormatter()
        val group = chatSources.group
        val header =
            HeaderSources(
                chat = chat,
                memberCount = group.memberCount,
                secretChat = group.secretChat,
                actions = chatSources.actions,
                people = people,
                now = now,
                timeFormatter = formatter,
                isForum = group.supergroup?.isForum == true,
                recentSenders = if (chat.isGroup) recentSenders(messages.state.history.messages) else emptyList(),
            ).toHeader()
                .let { chatSources.thread.header(it, chat) }
        val history = messages.state.history
        val user = chat.userId?.let(people.users::get)
        val composer =
            composerState(chat, user, group.basicGroup, group.supergroup, group.secretChat)
                .let { chatSources.thread.composer(it, group.supergroup) }
        val canWrite = composer is ComposerUiState.Available
        val premium = people.myUserId?.let(people.users::get)?.isPremium == true
        val options = attachOptions(chat, user, people.myUserId, isPremium = premium)
        val canSchedule = (composer as? ComposerUiState.Available)?.canSchedule == true
        val bar = overlays.bar(chat, history, people)
        return ChatUiState(
            header = header,
            content = mapper.content(chat, messages, people, unreadAfterId, now, formatter),
            // Stage 7.3: optimistic badges — seen messages stop counting now,
            // not when the read receipt returns (see unreadBadge).
            unreadCount =
                unreadBadge(chat.unreadCount, chat, history, chatSources.seenUpToId) {
                    !it.isOutgoing && it.content !is MessageContent.Service
                },
            unreadMentionCount =
                unreadBadge(chat.unreadMentionCount, chat, history, chatSources.seenUpToId) {
                    it.containsUnreadMention
                },
            showsUpdateLink = !appInfo.isFromAppStore,
            typing = if (chat.isGroup) typingBubble(chatSources.actions, people, header) else null,
            composer = if (canWrite) composer.withBar(bar, options, premium) else composer,
            // A message deleted meanwhile takes its sheet with it.
            messageActions = overlays.sheet?.takeIf { history.messages.findById(it.messageId) != null },
            deleteDialog = overlays.deleteDialog,
            shortcuts = chat.shortcuts(canWrite, inThread = inThread),
            // What was picked or written stays while the user may not write; it shows again when they may.
            attachPreview =
                overlays.preview?.takeIf { canWrite }?.let { preview ->
                    AttachPreview(
                        preview.kind,
                        preview.items,
                        canSchedule,
                        preview.offersOriginal,
                        preview.original,
                        isReplacement = preview.replacing != null,
                    )
                },
            poll = overlays.pollSheet(chat, canWrite, canSchedule, options),
            checklistForm = overlays.checklistSheet(canWrite, canSchedule, options),
        )
    }

    /**
     * The top bar and composer of [chat] as memory knows it, with its [group] and [people], before the first [state]:
     * without what people are doing in it, a group's members who wrote last, the reply bar, bots and the send-as
     * choice, which [state] adds. A secret chat's composer waits for [state]: memory does not hold its secret chat.
     */
    fun known(
        chat: Chat,
        group: ChatGroup,
        people: ChatPeople,
    ): KnownConversation {
        val header =
            HeaderSources(
                chat = chat,
                memberCount = group.memberCount,
                actions = emptyList(),
                people = people,
                now = clock.now(),
                timeFormatter = timeFormatter(),
                isForum = group.supergroup?.isForum == true,
            ).toHeader()
        val user = chat.userId?.let(people.users::get)
        val composer =
            if (chat.type is ChatType.Secret) {
                ComposerUiState.Hidden
            } else {
                composerState(chat, user, group.basicGroup, group.supergroup)
            }
        val premium = people.myUserId?.let(people.users::get)?.isPremium == true
        val options = attachOptions(chat, user, people.myUserId, isPremium = premium)
        return KnownConversation(
            header = header,
            composer = (composer as? ComposerUiState.Available)?.withBar(null, options, premium) ?: composer,
        )
    }

    /** The formatter for the current time zone, language and clock setting, which can change while the app runs. */
    fun timeFormatter(): ChatTimeFormatter {
        val zone: ZoneId = clock.zone()
        val locale = locale()
        val is24HourClock = timePatterns.is24HourClock()
        return timeFormatter?.takeIf { it.isFor(zone, locale, is24HourClock) }
            ?: ChatTimeFormatter(zone, locale, is24HourClock, timePatterns).also { timeFormatter = it }
    }
}

/** The composer with [bar], and the [attachOptions] of the chat unless it edits: an edit sends no attachments. */
private fun ComposerUiState.Available.withBar(
    bar: ComposerBar?,
    attachOptions: ImmutableList<AttachOption>,
    canRepeat: Boolean,
): ComposerUiState.Available =
    copy(
        bar = bar,
        attachOptions = if (bar is ComposerBar.Edit) persistentListOf() else attachOptions,
        // A Telegram Premium subscriber may repeat what they schedule; an edit schedules nothing.
        canRepeat = canRepeat && canSchedule && bar !is ComposerBar.Edit,
    )

/** Not found for a chat TDLib does not know, an error with a retry for other failures; loading without a failure. */
private fun DomainError?.toContent(): ChatContent =
    when (this) {
        null -> ChatContent.Loading
        DomainError.NotFound -> ChatContent.NotFound
        else -> ChatContent.Error(this)
    }

/**
 * Stage 7.3: the jump button's badge for the messages [counts] picks out
 * (unread, or unread mentions), optimistic over what the screen has shown
 * ([seenUpToId]) instead of gated on the read receipt.
 *
 * [serverCount] with [Chat.lastReadInboxMessageId] is TDLib's word, and for a
 * thread only the snapshot from when it was asked for; it calibrates, it does
 * not gate the display. Seen up to the newest loaded message of a window that
 * reaches the end is 0 at once (the receipt for that view advances the read
 * point past everything below it anyway). Where the window covers the read
 * point, the loaded messages past it are the whole count — which also lets a
 * thread's badge rise for new messages its stale snapshot never counted.
 * Elsewhere (a gap of unloaded unread below the window) the server count
 * stands, less the loaded ones already seen.
 */
private fun unreadBadge(
    serverCount: Int,
    chat: Chat,
    history: ChatHistory,
    seenUpToId: Long,
    counts: (Message) -> Boolean,
): Int {
    val messages = history.messages
    val newestLoadedId = messages.firstOrNull()?.id
    if (history.reachedEnd && newestLoadedId != null && seenUpToId >= newestLoadedId) return 0
    val readUpToId = maxOf(chat.lastReadInboxMessageId, seenUpToId)
    val loadedUnread = messages.count { it.id > readUpToId && counts(it) }
    val coversReadPoint = history.reachedStart || (messages.lastOrNull()?.id ?: Long.MAX_VALUE) <= readUpToId
    if (coversReadPoint) return loadedUnread
    val seenLoaded =
        messages.count { it.id > chat.lastReadInboxMessageId && it.id <= seenUpToId && counts(it) }
    return maxOf(loadedUnread, serverCount - seenLoaded).coerceAtLeast(0)
}

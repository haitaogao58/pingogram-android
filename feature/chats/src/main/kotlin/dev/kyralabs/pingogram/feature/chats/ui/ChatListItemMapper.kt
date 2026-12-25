package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.domain.keyword.MutedWords
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatDraft
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.DraftContent
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.domain.model.SecretChat
import dev.kyralabs.pingogram.core.domain.model.SenderAction
import dev.kyralabs.pingogram.core.domain.model.SendingState
import dev.kyralabs.pingogram.core.domain.model.ServiceAction
import dev.kyralabs.pingogram.core.domain.model.Supergroup
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.model.UserType
import dev.kyralabs.pingogram.core.domain.model.isOnlineAt
import dev.kyralabs.pingogram.core.domain.repository.shownName
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.component.AvatarShape
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.bidiIsolated
import dev.kyralabs.pingogram.core.ui.text.chatActionText
import dev.kyralabs.pingogram.core.ui.text.draftPreviewText
import dev.kyralabs.pingogram.core.ui.text.isDeleted
import dev.kyralabs.pingogram.core.ui.text.messagePreviewText
import dev.kyralabs.pingogram.core.ui.text.shortName
import dev.kyralabs.pingogram.core.ui.text.stateText
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import java.time.Instant

/**
 * What rows show besides their chats, as of one emission: the users, supergroups, secret chats and actions of every
 * chat, the current user, the minute (for times and online dots that expire), the user's own names for chats
 * ([localNames], `REQUIREMENTS.md` FR-X20), and whether a message has a muted word ([mutes], FR-X21: one function
 * per settings, so a row compares it by identity and matches its message once).
 */
internal class RowSnapshot(
    val users: ImmutableMap<Long, User>,
    val supergroups: ImmutableMap<Long, Supergroup>,
    val secretChats: ImmutableMap<Int, SecretChat>,
    val actionsByChat: ImmutableMap<Long, ImmutableList<SenderAction>>,
    val myUserId: Long?,
    val now: Instant,
    val localNames: ImmutableMap<Long, String> = persistentMapOf(),
    val mutes: MessageMutes? = null,
) {
    /** The current user, looked up once for every row. */
    val me: User? = myUserId?.let(users::get)

    /** The user's own name for [chat], unless it is a contact's private chat, whose contact name shows (FR-X20). */
    fun localNameOf(chat: Chat): String? =
        // Stage 9.6: a local identity name shows even for a contact's private chat.
        chat.userId?.let(users::get)?.localIdentityName
            ?: localNames.shownName(chat.id, isContact = chat.userId?.let(users::get)?.isContact == true)

    /** Whether [chat]'s last message has a muted word, which its preview then says instead of its text (FR-X21). */
    fun isLastMessageMuted(chat: Chat): Boolean = chat.lastMessage?.let { mutes?.invoke(chat, it, me) } == true
}

/** Whether a message of a chat, as the current user sees it, has a muted word ([MutedWords.mutes]). */
internal typealias MessageMutes = (chat: Chat, message: Message, me: User?) -> Boolean

/**
 * What the rows of one emission are made from: the [snapshot], the list shown (for pins), how to format times, and the
 * forums' topics by chat id ([forumTopics], those loaded so far).
 */
internal class RowSources(
    val list: ChatListType,
    val snapshot: RowSnapshot,
    val timeFormatter: ChatListTimeFormatter,
    val forumTopics: Map<Long, ForumRowSummary> = emptyMap(),
)

/**
 * Maps chats to [ChatListItemModel]s, reusing the previous row of a chat when everything it is made from is the same
 * (`docs/PERFORMANCE.md` §4): user statuses change many times a minute, and each change emits every row. The inputs
 * are compared field by field, mostly by identity, as the repositories keep unchanged objects; only a changed chat,
 * one of its users, its group or secret chat, its actions, the list, the current user or the minute maps a row again.
 *
 * Not thread-safe: one flow collection uses it at a time.
 */
internal class ChatListItemMapper {
    private var previous: Map<Long, Row> = emptyMap()
    private var previousItems: ImmutableList<ChatListItemModel> = persistentListOf()

    fun map(
        chats: List<Chat>,
        sources: RowSources,
    ): ImmutableList<ChatListItemModel> {
        val rows = HashMap<Long, Row>(chats.size * 2)
        var reusedAll = chats.size == previousItems.size
        val items =
            chats.mapIndexed { index, chat ->
                // Compared before anything is built: most rows stay as they were.
                val reused = previous[chat.id]?.takeIf { it.inputs.matches(chat, sources) }
                val row = reused ?: sources.inputsOf(chat).let { inputs -> Row(inputs, inputs.toItem(sources)) }
                rows[chat.id] = row
                if (reusedAll && (reused == null || previousItems[index] !== row.item)) reusedAll = false
                row.item
            }
        previous = rows
        // Nothing changed: the same list instance, so the state flow does not even compare the rows.
        if (!reusedAll) previousItems = items.toImmutableList()
        return previousItems
    }

    private class Row(
        val inputs: RowInputs,
        val item: ChatListItemModel,
    )
}

/**
 * Everything one row is made from. [referencedUsers] are the users whose names it may show (the last message's sender,
 * members of a service message, people typing), in the order [forEachReferencedUserId] gives them.
 */
private data class RowInputs(
    val chat: Chat,
    val list: ChatListType,
    val user: User?,
    val supergroup: Supergroup?,
    val secretChat: SecretChat?,
    val actions: ImmutableList<SenderAction>?,
    val forumTopics: ForumRowSummary?,
    val referencedUsers: List<User?>,
    val myUserId: Long?,
    val now: Instant,
    val timeFormatter: ChatListTimeFormatter,
    val localName: String?,
    val mutes: MessageMutes?,
    val me: User?,
    val isLastMessageMuted: Boolean = false,
) {
    /** Whether these are the inputs [chat] has in [sources] ([inputsOf]), found without building those. */
    fun matches(
        chat: Chat,
        sources: RowSources,
    ): Boolean {
        val snapshot = sources.snapshot
        val sameList =
            list == sources.list &&
                myUserId == snapshot.myUserId &&
                now == snapshot.now &&
                timeFormatter == sources.timeFormatter
        return sameList &&
            this.chat == chat &&
            localName == snapshot.localNameOf(chat) &&
            // The same message, muted words and user: the same answer, without matching again.
            mutes === snapshot.mutes &&
            me == snapshot.me &&
            sameAround(chat, sources)
    }

    /** Whether what [chat]'s row shows besides the chat itself is the same in [sources]. */
    private fun sameAround(
        chat: Chat,
        sources: RowSources,
    ): Boolean {
        val snapshot = sources.snapshot
        val users = snapshot.users
        val actions = snapshot.actionsByChat[chat.id]
        val sameChats =
            user == chat.userId?.let(users::get) &&
                supergroup == (chat.type as? ChatType.Supergroup)?.let { snapshot.supergroups[it.supergroupId] } &&
                secretChat == (chat.type as? ChatType.Secret)?.let { snapshot.secretChats[it.secretChatId] }
        if (!sameChats || this.actions != actions || forumTopics != sources.forumTopics[chat.id]) return false
        var index = 0
        var sameUsers = true
        forEachReferencedUserId(chat, actions) { id ->
            sameUsers = sameUsers && index < referencedUsers.size && referencedUsers[index] == users[id]
            index++
        }
        return sameUsers && index == referencedUsers.size
    }
}

private fun RowSources.inputsOf(chat: Chat): RowInputs {
    val actions = snapshot.actionsByChat[chat.id]
    val users = snapshot.users
    return RowInputs(
        chat = chat,
        list = list,
        user = chat.userId?.let(users::get),
        supergroup = (chat.type as? ChatType.Supergroup)?.let { snapshot.supergroups[it.supergroupId] },
        secretChat = (chat.type as? ChatType.Secret)?.let { snapshot.secretChats[it.secretChatId] },
        actions = actions,
        forumTopics = forumTopics[chat.id],
        referencedUsers = buildList { forEachReferencedUserId(chat, actions) { add(users[it]) } },
        myUserId = snapshot.myUserId,
        now = snapshot.now,
        timeFormatter = timeFormatter,
        localName = snapshot.localNameOf(chat),
        mutes = snapshot.mutes,
        me = snapshot.me,
        isLastMessageMuted = snapshot.isLastMessageMuted(chat),
    )
}

/** Each user whose name a row may show, in order; [toItem] looks up no others. */
private inline fun forEachReferencedUserId(
    chat: Chat,
    actions: List<SenderAction>?,
    onUser: (Long) -> Unit,
) {
    val message = chat.lastMessage
    (message?.sender as? MessageSender.User)?.let { onUser(it.userId) }
    when (val action = (message?.content as? MessageContent.Service)?.action) {
        is ServiceAction.MembersAdded -> action.userIds.singleOrNull()?.let(onUser)
        is ServiceAction.MemberRemoved -> onUser(action.userId)
        else -> Unit
    }
    actions?.forEach { (it.sender as? MessageSender.User)?.let { sender -> onUser(sender.userId) } }
}

private fun RowInputs.toItem(sources: RowSources): ChatListItemModel {
    val isSavedMessages = chat.type is ChatType.Private && chat.userId == myUserId
    val isDeletedAccount = user?.isDeleted == true
    val name = senderNames(sources.snapshot.users)
    val preview = preview(isSavedMessages, name)
    val lastMessage = chat.lastMessage
    val isPinned = chat.positionIn(list)?.isPinned == true
    return ChatListItemModel(
        id = chat.id,
        title = chatTitle(chat, isSavedMessages, isDeletedAccount, localName),
        photo = if (isSavedMessages) null else chat.photo,
        placeholderIcon = placeholderIcon(isSavedMessages, isDeletedAccount),
        avatarShape =
            AvatarShape.ofChat(
                isForum = supergroup?.isForum == true,
                isGroup = chat.isGroup,
                isChannel = chat.isChannel,
                isSavedMessages = isSavedMessages,
            ),
        isSavedMessages = isSavedMessages,
        isOnline = !isSavedMessages && user?.showsOnlineAt(now) == true,
        badge = titleBadge(user, supergroup),
        emojiStatusId = user?.takeUnless { isSavedMessages || isDeletedAccount }?.emojiStatusId ?: 0,
        isSecret = chat.type is ChatType.Secret,
        isMuted = chat.isMuted,
        isPinned = isPinned,
        unreadCount = chat.unreadCount,
        // A forum whose messages are all read has no topic to count, whatever the last count said.
        unreadTopicCount = forumTopics?.unreadTopicCount?.takeIf { it > 0 && chat.unreadCount > 0 },
        topics = forumTopics?.topics?.takeIf { it.isNotEmpty() },
        hasUnreadMention = chat.unreadMentionCount > 0,
        hasUnreadReactions = chat.unreadReactionCount > 0,
        isMarkedAsUnread = chat.isMarkedAsUnread,
        time = timeOf(preview)?.let { timeFormatter.format(it, now) }.orEmpty(),
        outgoingStatus =
            lastMessage
                ?.takeIf { preview !is ChatPreview.Draft && !isSavedMessages && !chat.isChannel }
                ?.outgoingStatus(chat.lastReadOutboxMessageId),
        preview = preview,
        actions =
            rowActions(
                isUnread = chat.unreadCount > 0 || chat.isMarkedAsUnread,
                // A folder can hold archived chats too.
                isArchived = chat.positionIn(ChatListType.Archive) != null,
                isPinned = isPinned,
                isMuted = chat.isMuted,
                canMute = !isSavedMessages,
            ),
    )
}

/**
 * "Saved Messages" and "Deleted Account" from resources, otherwise the user's own name for the chat ([localName],
 * `REQUIREMENTS.md` FR-X20) or its title; also for search results.
 */
internal fun chatTitle(
    chat: Chat,
    isSavedMessages: Boolean,
    isDeletedAccount: Boolean,
    localName: String? = null,
): UiText =
    when {
        isSavedMessages -> UiText.resource(R.string.chat_saved_messages)
        isDeletedAccount -> UiText.resource(R.string.user_deleted_account)
        localName != null -> UiText.Plain(localName)
        else -> UiText.Plain(chat.title)
    }

/** The bookmark of Saved Messages or the person of a deleted account on the avatar placeholder; null for initials. */
internal fun placeholderIcon(
    isSavedMessages: Boolean,
    isDeletedAccount: Boolean,
): Int? =
    when {
        isSavedMessages -> R.drawable.ic_bookmark_filled
        isDeletedAccount -> R.drawable.ic_person_filled
        else -> null
    }

/**
 * The names of senders: [shortName] for users ("Deleted Account" for deleted ones), the chat's title for messages the
 * chat sends itself (anonymous admins, channel posts); null for anyone else.
 */
private fun RowInputs.senderNames(users: Map<Long, User>): (MessageSender) -> UiText? =
    { sender ->
        when (sender) {
            is MessageSender.User -> users[sender.userId]?.shortName()
            is MessageSender.Chat -> if (sender.chatId == chat.id) UiText.Plain(chat.title) else null
        }
    }

/**
 * By precedence: what people are doing, the state of a secret chat that cannot be written to (waiting for the other
 * user, ended), the draft, the last message. Saved Messages shows nobody typing; a draft that is only a reply, without
 * a text, shows as no draft.
 */
private fun RowInputs.preview(
    isSavedMessages: Boolean,
    name: (MessageSender) -> UiText?,
): ChatPreview {
    val action = actions?.takeIf { !isSavedMessages }?.let { chatActionText(it, chat.isGroup, name) }
    val draft = chat.shownDraft
    val message = chat.lastMessage
    val secretState = secretChat?.stateText(user?.shortName() ?: UiText.Plain(chat.title))
    return when {
        action != null -> {
            ChatPreview.Action(action)
        }

        secretState != null -> {
            ChatPreview.SecretChat(secretState)
        }

        draft != null -> {
            ChatPreview.Draft(draftPreviewText(draft.content))
        }

        message != null && isLastMessageMuted -> {
            ChatPreview.Message(senderPrefix(message, name), UiText.resource(R.string.preview_muted_word), null)
        }

        message != null -> {
            ChatPreview.Message(
                sender = senderPrefix(message, name),
                text = messagePreviewText(message, myUserId, name),
                contentIcon = contentIcon(message.content),
            )
        }

        else -> {
            ChatPreview.None
        }
    }
}

/**
 * "You" or the sender's name before a message in a group; none in other chats, for channel posts, for messages the
 * group sends as itself (anonymous admins), for unknown users and for service messages, which name their sender.
 */
private fun RowInputs.senderPrefix(
    message: Message,
    name: (MessageSender) -> UiText?,
): UiText? {
    val sender = message.sender
    return when {
        !chat.isGroup || message.isChannelPost || message.content is MessageContent.Service -> null
        message.isOutgoing -> UiText.resource(R.string.preview_sender_you)
        sender is MessageSender.User -> name(sender)?.bidiIsolated()
        else -> null
    }
}

/**
 * The chat's draft unless it is only a reply, which the conversation's composer shows, not the chat list; also for
 * the Drafts page.
 */
internal val Chat.shownDraft: ChatDraft?
    get() = draft?.takeUnless { (it.content as? DraftContent.Text)?.text?.text?.isEmpty() == true }

/** When the [preview]ed message was sent: a newer draft's time while the draft shows. */
private fun RowInputs.timeOf(preview: ChatPreview): Long? {
    val messageDate = chat.lastMessage?.date
    val draftDate = chat.shownDraft?.date
    return if (preview is ChatPreview.Draft && draftDate != null) maxOf(draftDate, messageDate ?: 0) else messageDate
}

/** Null for an incoming message. */
private fun Message.outgoingStatus(lastReadOutboxMessageId: Long): OutgoingStatus? =
    when {
        !isOutgoing -> null
        sendingState is SendingState.Pending -> OutgoingStatus.Pending
        sendingState is SendingState.Failed -> OutgoingStatus.Failed
        id <= lastReadOutboxMessageId -> OutgoingStatus.Read
        else -> OutgoingStatus.Sent
    }

/** The user of a private or secret chat; null for groups and channels. */
internal val Chat.userId: Long?
    get() =
        when (val type = type) {
            is ChatType.Private -> type.userId
            is ChatType.Secret -> type.userId
            else -> null
        }

/** A basic group or a supergroup that is not a channel: messages there show who sent them. */
internal val Chat.isGroup: Boolean
    get() = type is ChatType.BasicGroup || (type as? ChatType.Supergroup)?.isChannel == false

internal val Chat.isChannel: Boolean
    get() = (type as? ChatType.Supergroup)?.isChannel == true

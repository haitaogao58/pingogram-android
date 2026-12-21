package dev.kyralabs.pingogram.feature.chats.ui.preview

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.ArchiveRowStyle
import dev.kyralabs.pingogram.core.domain.model.ConnectionStatus
import dev.kyralabs.pingogram.core.domain.model.TopicColor
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.component.AvatarShape
import dev.kyralabs.pingogram.core.ui.component.DeleteDialog
import dev.kyralabs.pingogram.core.ui.component.DeleteForEveryone
import dev.kyralabs.pingogram.core.ui.component.DeleteKind
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.bidiIsolated
import dev.kyralabs.pingogram.feature.chats.ui.ArchiveEntry
import dev.kyralabs.pingogram.feature.chats.ui.ChatListContent
import dev.kyralabs.pingogram.feature.chats.ui.ChatListItemModel
import dev.kyralabs.pingogram.feature.chats.ui.ChatListKind
import dev.kyralabs.pingogram.feature.chats.ui.ChatListSummary
import dev.kyralabs.pingogram.feature.chats.ui.ChatListUiState
import dev.kyralabs.pingogram.feature.chats.ui.ChatPreview
import dev.kyralabs.pingogram.feature.chats.ui.ChatSelection
import dev.kyralabs.pingogram.feature.chats.ui.CommunityEntry
import dev.kyralabs.pingogram.feature.chats.ui.FolderTab
import dev.kyralabs.pingogram.feature.chats.ui.HeaderAccount
import dev.kyralabs.pingogram.feature.chats.ui.KEYWORD_ALERTS_FOLDER_ID
import dev.kyralabs.pingogram.feature.chats.ui.OutgoingStatus
import dev.kyralabs.pingogram.feature.chats.ui.RowTopic
import dev.kyralabs.pingogram.feature.chats.ui.TitleBadge
import dev.kyralabs.pingogram.feature.chats.ui.rowActions
import dev.kyralabs.pingogram.feature.chats.ui.selectionActions
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet

/**
 * Sample states of the chat list, shared by the previews and the screenshot tests: rows in every look the list has
 * (unread, muted, pinned, typing, draft, Saved Messages, badges, online, failed, read), with and without folders, with
 * the archive row, in selection mode, the archive, and the delete dialogs.
 */
internal object ChatListPreviewData {
    private fun row(
        id: Long,
        title: String,
        preview: ChatPreview,
        time: String,
        unreadCount: Int = 0,
        isMuted: Boolean = false,
        isPinned: Boolean = false,
        isOnline: Boolean = false,
        badge: TitleBadge? = null,
        outgoingStatus: OutgoingStatus? = null,
        isMarkedAsUnread: Boolean = false,
        canMute: Boolean = true,
        avatarShape: AvatarShape = AvatarShape.Circle,
    ) = ChatListItemModel(
        id = id,
        title = UiText.Plain(title),
        photo = null,
        placeholderIcon = null,
        isSavedMessages = false,
        isOnline = isOnline,
        badge = badge,
        isSecret = false,
        isMuted = isMuted,
        isPinned = isPinned,
        unreadCount = unreadCount,
        hasUnreadMention = false,
        hasUnreadReactions = false,
        isMarkedAsUnread = isMarkedAsUnread,
        time = time,
        outgoingStatus = outgoingStatus,
        preview = preview,
        actions = rowActions(unreadCount > 0 || isMarkedAsUnread, isArchived = false, isPinned, isMuted, canMute),
        avatarShape = avatarShape,
    )

    private fun message(
        text: String,
        sender: UiText? = null,
        contentIcon: Int? = null,
    ) = ChatPreview.Message(sender?.bidiIsolated(), UiText.Plain(text), contentIcon)

    private val you = UiText.resource(R.string.preview_sender_you)

    val items =
        persistentListOf(
            row(
                id = 1,
                title = "",
                preview = message("Boarding pass, gate B12"),
                time = "9:41 AM",
                isPinned = true,
                canMute = false,
            ).copy(
                title = UiText.resource(R.string.chat_saved_messages),
                placeholderIcon = R.drawable.ic_bookmark_filled,
                avatarShape = AvatarShape.SavedMessages,
            ),
            row(
                id = 2,
                title = "Ada Lovelace",
                preview = ChatPreview.Action(UiText.resource(R.string.action_typing)),
                time = "9:38 AM",
                unreadCount = 3,
                isPinned = true,
                isOnline = true,
            ),
            row(
                id = 3,
                title = "Analytical Engine Club",
                preview =
                    message(
                        "The new punch cards arrived, come and see them tonight!",
                        UiText.Plain("Charles"),
                        R.drawable.ic_image,
                    ),
                time = "9:12 AM",
                unreadCount = 12,
                avatarShape = AvatarShape.Group,
            ).copy(hasUnreadMention = true),
            row(
                id = 4,
                title = "Grace Hopper",
                preview = ChatPreview.Draft(UiText.Plain("Found the moth in relay 70")),
                time = "8:55 AM",
            ),
            row(
                id = 5,
                title = "Orbital Mechanics Weekly",
                preview = message("Issue 42: transfer orbits explained", contentIcon = R.drawable.ic_description),
                time = "Mon",
                unreadCount = 1_204,
                isMuted = true,
                badge = TitleBadge.Verified,
                avatarShape = AvatarShape.Channel,
            ),
            row(
                id = 6,
                title = "Katherine Johnson",
                preview = message("Trajectory checks out. Go for launch.", you),
                time = "Sun",
                outgoingStatus = OutgoingStatus.Read,
            ).copy(hasUnreadReactions = true),
            row(
                id = 7,
                title = "Alan Turing",
                preview = message("Can machines think?", you),
                time = "Sat",
                outgoingStatus = OutgoingStatus.Failed,
            ).copy(isSecret = true),
            row(
                id = 8,
                title = "Free Crypto Giveaway",
                preview = message("Send 1 coin, get 2 back!", contentIcon = R.drawable.ic_link),
                time = "Mar 17",
                badge = TitleBadge.Scam,
                avatarShape = AvatarShape.Channel,
            ),
            row(
                id = 9,
                title = "Book club",
                preview = message("Next up: Hidden Figures", UiText.Plain("Mary")),
                time = "Mar 2",
                isMarkedAsUnread = true,
                // A forum: its avatar is a rounded square, and it names its newest topics above the preview.
                avatarShape = AvatarShape.RoundedSquare,
            ).copy(
                topics =
                    persistentListOf(
                        RowTopic(id = 3, name = "Reading list", color = TopicColor.Green, isUnread = false),
                        RowTopic(id = 1, name = "General", color = null, isUnread = false),
                        RowTopic(id = 4, name = "Meetups", color = TopicColor.Violet, isUnread = false),
                    ),
            ),
            row(
                id = 10,
                title = "",
                preview = message("Thanks!"),
                time = "3/17/25",
            ).copy(
                title = UiText.resource(R.string.user_deleted_account),
                placeholderIcon = R.drawable.ic_person_filled,
            ),
        )

    val folders =
        persistentListOf(
            FolderTab.AllChats(unreadCount = 4),
            FolderTab.Folder(id = 1, title = "Work", unreadCount = 2, iconName = "Work"),
            FolderTab.Folder(id = 2, title = "Family", unreadCount = 0, iconName = "Favorite"),
            FolderTab.Folder(id = 3, title = "Channels", unreadCount = 1, iconName = "Channels"),
        )

    /** The main list: Saved Messages and Ada pinned, as one group under "Pinned", then the other chats. */
    val mainList = ChatListContent.Content(items, pinnedCount = items.count { it.isPinned })

    val contentWithFolders = ChatListUiState(content = mainList, folderTabs = folders)

    val content = ChatListUiState(content = mainList)

    /**
     * Names in another script than the strings around them, which keep their order as the names are isolated
     * (`bidiIsolated`, `docs/DESIGN_SYSTEM.md` §9): a Hebrew sender before an English message, a Hebrew name typing
     * in an English string, an English sender before a Hebrew message.
     */
    val namesInOtherScripts =
        ChatListUiState(
            content =
                ChatListContent.Content(
                    persistentListOf(
                        row(
                            id = 20,
                            title = "Book club",
                            preview = message("See you at 9!", UiText.Plain("שרה")),
                            time = "9:41 AM",
                        ),
                        row(
                            id = 21,
                            title = "Chess club",
                            preview =
                                ChatPreview.Action(
                                    UiText.resource(R.string.named_action_typing, UiText.Plain("שרה").bidiIsolated()),
                                ),
                            time = "9:40 AM",
                            unreadCount = 2,
                        ),
                        row(
                            id = 22,
                            title = "Hackers",
                            preview = message("שלום!", UiText.Plain("Ada")),
                            time = "9:12 AM",
                        ),
                    ),
                ),
        )

    /**
     * Two communities whose chats show as one entry each (the owner's board 19b): one expanded, with a forum among its
     * chats, one muted.
     */
    val withCommunities: ChatListUiState =
        run {
            val pinned = items.count { it.isPinned }
            val kyraLabs =
                persistentListOf(
                    row(
                        id = 41,
                        title = "Kyra Labs Updates",
                        preview = message("Pingogram 1.2 beta is out"),
                        time = "9:30 AM",
                        unreadCount = 1,
                        avatarShape = AvatarShape.Channel,
                    ),
                    // A forum: its badge counts its topics with unread messages, not the messages.
                    row(
                        id = 42,
                        title = "Pingogram Beta",
                        preview = message("Pager swipe feels great", UiText.Plain("Riya")),
                        time = "9:02 AM",
                        unreadCount = 57,
                        avatarShape = AvatarShape.RoundedSquare,
                    ).copy(
                        unreadTopicCount = 3,
                        topics =
                            persistentListOf(
                                RowTopic(id = 5, name = "Bug reports", color = TopicColor.Red, isUnread = true),
                                RowTopic(id = 1, name = "General", color = null, isUnread = true),
                                RowTopic(id = 7, name = "Feature ideas", color = TopicColor.Blue, isUnread = false),
                                RowTopic(id = 8, name = "Translations", color = TopicColor.Yellow, isUnread = true),
                            ),
                    ),
                    row(
                        id = 43,
                        title = "Moderators",
                        preview = message("Approved 3 join requests", UiText.Plain("Sahil")),
                        time = "Yesterday",
                        avatarShape = AvatarShape.Group,
                    ),
                )
            val androidDevs =
                (ANDROID_DEVS_FIRST_CHAT until ANDROID_DEVS_FIRST_CHAT + ANDROID_DEVS_CHATS)
                    .map { id ->
                        row(
                            id = id,
                            title = "Android Devs $id",
                            preview = message("Compose 1.12 is stable"),
                            time = "Mon",
                            unreadCount = 3,
                            isMuted = true,
                            avatarShape = AvatarShape.Group,
                        )
                    }.toImmutableList()
            val communities =
                persistentListOf(
                    CommunityEntry(
                        id = 40,
                        name = "Kyra Labs Community",
                        photo = null,
                        chats = kyraLabs,
                        unreadChatCount = kyraLabs.count { it.isUnread },
                        isMuted = false,
                        isExpanded = true,
                        before = pinned,
                    ),
                    CommunityEntry(
                        id = 50,
                        name = "Android Devs",
                        photo = null,
                        chats = androidDevs,
                        unreadChatCount = androidDevs.count { it.isUnread },
                        isMuted = true,
                        isExpanded = false,
                        before = pinned + 2,
                    ),
                )
            content.copy(content = mainList.copy(communities = communities))
        }

    val connecting = content.copy(connection = ConnectionStatus.Connecting)

    /** The Chats tab header's status line and avatar: 12 unread chats, 3 of them mentioning the user. */
    val summary =
        ChatListSummary(
            unreadChats = 12,
            mentionChats = 3,
            account = HeaderAccount(id = 1, name = UiText.Plain("Ada Lovelace"), photo = null),
        )

    val loading = ChatListUiState()

    val empty = ChatListUiState(content = ChatListContent.Empty(isFolder = false))

    val emptyFolder =
        ChatListUiState(content = ChatListContent.Empty(isFolder = true), folderTabs = folders, selectedFolderId = 2)

    val error = ChatListUiState(content = ChatListContent.Error(DomainError.Network))

    val archive =
        ArchiveEntry(
            chatCount = 14,
            titles = persistentListOf("Rocket Club", "Old Team", "Newsletter"),
            unreadCount = 2,
        )

    val contentWithArchive = contentWithFolders.copy(archive = archive)

    /** The archive row as one line ([ArchiveRowStyle.Compact]). */
    val contentWithCompactArchive = contentWithFolders.copy(archive = archive.copy(isCompact = true))

    /** The archive row hidden: the top bar's button opens the archive. */
    val contentWithHiddenArchive = contentWithFolders.copy(hiddenArchive = archive)

    /**
     * Three chats selected: Ada (pinned), the club (unread) and Katherine. Not all are pinned, muted or read, so the
     * toolbar offers pin, mute and mark as read.
     */
    val selecting: ChatListUiState =
        items.filter { it.id == 2L || it.id == 3L || it.id == 6L }.let { selected ->
            contentWithFolders.copy(
                selection = ChatSelection(selected.map { it.id }.toImmutableSet(), selectionActions(selected)),
            )
        }

    private val archivedItems =
        items.drop(ARCHIVED_FROM).map { item ->
            item.copy(
                isPinned = false,
                actions = rowActions(item.isUnread, isArchived = true, isPinned = false, item.isMuted, canMute = true),
            )
        }

    val archived =
        ChatListUiState(kind = ChatListKind.Archive, content = ChatListContent.Content(archivedItems.toImmutableList()))

    val archivedEmpty = ChatListUiState(kind = ChatListKind.Archive, content = ChatListContent.Empty(isFolder = false))

    val deletePrivateChat =
        DeleteDialog.Single(4, UiText.Plain("Grace Hopper"), DeleteKind.DeleteChat, DeleteForEveryone.OtherUser)

    val leaveGroup = DeleteDialog.Single(3, UiText.Plain("Analytical Engine Club"), DeleteKind.LeaveGroup, null)

    val deleteChats = DeleteDialog.Bulk(persistentListOf(2, 3, 4))

    val deletePrivateChatDialog = content.copy(deleteDialog = deletePrivateChat)

    val leaveGroupDialog = content.copy(deleteDialog = leaveGroup)

    /**
     * The "Keyword alerts" tab selected (board 30): the three chats with a match of the last week, the newest first,
     * each with the word it matched as a chip.
     */
    val keywordAlerts: ChatListUiState =
        ChatListUiState(
            content =
                ChatListContent.Content(
                    persistentListOf(
                        row(
                            id = 41,
                            title = "Kyra Labs Updates",
                            preview = message("Spenzia's public launch is moving to 1 December"),
                            time = "2:32 PM",
                            isMuted = true,
                            avatarShape = AvatarShape.Channel,
                        ).copy(keyword = "launch"),
                        row(
                            id = 42,
                            title = "Pingogram Beta",
                            preview = message("0.9.4 rollout is at 50%", UiText.Plain("Arjun")),
                            time = "1:05 PM",
                            unreadCount = 3,
                            avatarShape = AvatarShape.Group,
                        ).copy(keyword = "0.9.4"),
                        row(
                            id = 43,
                            title = "Hash Hackers Deals",
                            preview = message("Pingogram Pro lifetime deal is back"),
                            time = "11:40 AM",
                            isMuted = true,
                            avatarShape = AvatarShape.Channel,
                        ).copy(keyword = "Pingogram"),
                    ),
                ),
            folderTabs = (folders + FolderTab.KeywordAlerts(chatCount = 3)).toImmutableList(),
            selectedFolderId = KEYWORD_ALERTS_FOLDER_ID,
        )

    /** The archive shows the rows from Orbital Mechanics Weekly on. */
    private const val ARCHIVED_FROM = 4
    private const val ANDROID_DEVS_FIRST_CHAT = 51L
    private const val ANDROID_DEVS_CHATS = 4
}

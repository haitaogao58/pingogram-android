package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatFolderInvite
import dev.kyralabs.pingogram.core.domain.model.ChatFolderInviteLink
import dev.kyralabs.pingogram.core.domain.model.ChatFolderSettings
import dev.kyralabs.pingogram.core.domain.model.RecommendedChatFolder
import kotlinx.collections.immutable.toImmutableList

/**
 * Creating and editing chat folders (`REQUIREMENTS.md` FR-L3, Settings → Chat folders). The folders themselves, their
 * order and the main list's place among them come from `ChatRepository.folders`, which follows every change made here
 * or on another device. Telegram's refusals: `DomainError.ChatFolderEmpty` for a folder that includes nothing,
 * `DomainError.TooManyChatFolders` past the account's limit (10, or 20 with Telegram Premium), and
 * `DomainError.InviteLinkInvalid` for a folder invite link that no longer works.
 */
@Suppress("TooManyFunctions") // One function per TDLib request of chat folders.
interface ChatFolderRepository {
    /** What folder [id] holds. */
    suspend fun folder(id: Int): Outcome<ChatFolderSettings>

    /** Creates a folder with [settings]; answers with its id. */
    suspend fun createFolder(settings: ChatFolderSettings): Outcome<Int>

    /** Replaces what folder [id] holds with [settings]. */
    suspend fun editFolder(
        id: Int,
        settings: ChatFolderSettings,
    ): Outcome<Unit>

    /**
     * Puts chats [chatIds] in folder [id], or takes them out of it with [inFolder] false: the one way a chat is added
     * to or removed from a folder outside the folder editor (stage 7.3, the chat list's long-press toolbar), and it
     * goes through the same [folder] + [editFolder] the editor saves with, so both entries share one implementation.
     * Adding lists the chats among the folder's included chats (a pinned chat stays pinned only) and un-excludes
     * them; removing unlists and unpins them and excludes them, so a chat the folder's kinds of chats would pull
     * back in stays out. Removing the folder's last chat is refused as `DomainError.ChatFolderEmpty` by [editFolder]
     * (stage 7.3: TDLib refuses an empty folder), which the caller shows.
     */
    suspend fun setChatsInFolder(
        id: Int,
        chatIds: List<Long>,
        inFolder: Boolean,
    ): Outcome<Unit> {
        if (chatIds.isEmpty()) return Outcome.Success(Unit)
        val settings =
            when (val outcome = folder(id)) {
                is Outcome.Success -> outcome.value
                is Outcome.Failure -> return outcome
            }
        val ids = chatIds.toSet()
        val edited =
            if (inFolder) {
                settings.copy(
                    includedChatIds =
                        (
                            settings.includedChatIds +
                                ids.filter { it !in settings.includedChatIds && it !in settings.pinnedChatIds }
                            ).toImmutableList(),
                    excludedChatIds = settings.excludedChatIds.filterNot { it in ids }.toImmutableList(),
                )
            } else {
                settings.copy(
                    pinnedChatIds = settings.pinnedChatIds.filterNot { it in ids }.toImmutableList(),
                    includedChatIds = settings.includedChatIds.filterNot { it in ids }.toImmutableList(),
                    excludedChatIds =
                        (settings.excludedChatIds + ids.filter { it !in settings.excludedChatIds }).toImmutableList(),
                )
            }
        return if (edited == settings) Outcome.Success(Unit) else editFolder(id, edited)
    }

    /**
     * The chats the user could leave with shared folder [id] (`getChatFolderChatsToLeave`): those joined through its
     * links that are in no other folder.
     */
    suspend fun chatsToLeave(id: Int): Outcome<List<Long>>

    /** Deletes folder [id], leaving [leaveChatIds] too (from [chatsToLeave]; empty to stay in every chat). */
    suspend fun deleteFolder(
        id: Int,
        leaveChatIds: List<Long> = emptyList(),
    ): Outcome<Unit>

    /**
     * Puts the folders in the order of [folderIds] (every folder, once), the main list at [mainChatListPosition] among
     * them (0 before the first folder); only Telegram Premium users can move the main list.
     */
    suspend fun reorderFolders(
        folderIds: List<Int>,
        mainChatListPosition: Int,
    ): Outcome<Unit>

    /** The folders Telegram suggests from the user's chats. */
    suspend fun recommendedFolders(): Outcome<List<RecommendedChatFolder>>

    /** The chats of folder [id] that an invite link can share: groups and channels the user can invite to. */
    suspend fun shareableChats(id: Int): Outcome<List<Long>>

    /** The invite links the user made for folder [id]. */
    suspend fun inviteLinks(id: Int): Outcome<List<ChatFolderInviteLink>>

    /**
     * Makes an invite link for folder [id] that shares [chatIds] (from [shareableChats]); the folder becomes shared.
     */
    suspend fun createInviteLink(
        id: Int,
        chatIds: List<Long>,
    ): Outcome<ChatFolderInviteLink>

    /** Deletes [link] of folder [id]; the chats joined through it stay. */
    suspend fun deleteInviteLink(
        id: Int,
        link: String,
    ): Outcome<Unit>

    /** What the folder invite [link] (`t.me/addlist/…`) offers, without adding anything. */
    suspend fun checkInviteLink(link: String): Outcome<ChatFolderInvite>

    /** Adds the folder of invite [link], joining [chatIds] of its missing chats. */
    suspend fun addFolderByInviteLink(
        link: String,
        chatIds: List<Long>,
    ): Outcome<Unit>
}

package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.mapper.toChatFolderInvite
import dev.kyralabs.pingogram.core.data.mapper.toChatFolderInviteLink
import dev.kyralabs.pingogram.core.data.mapper.toChatFolderSettings
import dev.kyralabs.pingogram.core.data.mapper.toRecommendedChatFolder
import dev.kyralabs.pingogram.core.data.mapper.toTdChatFolder
import dev.kyralabs.pingogram.core.domain.model.ChatFolderInvite
import dev.kyralabs.pingogram.core.domain.model.ChatFolderInviteLink
import dev.kyralabs.pingogram.core.domain.model.ChatFolderSettings
import dev.kyralabs.pingogram.core.domain.model.RecommendedChatFolder
import dev.kyralabs.pingogram.core.domain.repository.ChatFolderRepository
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/**
 * [ChatFolderRepository] on TDLib's chat folder requests (no cache: `updateChatFolders`, which `TdlibChatRepository`
 * keeps, announces every change of the folders, and a folder's contents are asked for when edited). A folder that
 * includes nothing is refused before it reaches TDLib, with `DomainError.ChatFolderEmpty`.
 */
@Suppress("TooManyFunctions") // One function per TDLib request, as in ChatFolderRepository.
@AccountScoped
class TdlibChatFolderRepository
    @Inject
    constructor(
        private val client: TdlibClient,
    ) : ChatFolderRepository {
        override suspend fun folder(id: Int): Outcome<ChatFolderSettings> =
            client.request(TdApi.GetChatFolder(id)).map { it.toChatFolderSettings() }

        override suspend fun createFolder(settings: ChatFolderSettings): Outcome<Int> =
            if (!settings.includesAnything) {
                Outcome.Failure(DomainError.ChatFolderEmpty)
            } else {
                when (val outcome = client.request(TdApi.CreateChatFolder(settings.toTdChatFolder()))) {
                    is Outcome.Success -> {
                        loadFolderChats(outcome.value.id)
                        Outcome.Success(outcome.value.id)
                    }

                    is Outcome.Failure -> outcome
                }
            }

        override suspend fun editFolder(
            id: Int,
            settings: ChatFolderSettings,
        ): Outcome<Unit> =
            if (!settings.includesAnything) {
                Outcome.Failure(DomainError.ChatFolderEmpty)
            } else {
                when (val outcome = client.request(TdApi.EditChatFolder(id, settings.toTdChatFolder()))) {
                    is Outcome.Success -> {
                        loadFolderChats(id)
                        Outcome.Success(Unit)
                    }

                    is Outcome.Failure -> outcome
                }
            }

        /**
         * Loads folder [id]'s chats into TDLib's loaded set (stage 7.3). Editing a folder announces the folder and
         * which lists its chats belong to, but a chat newly added to it has no position in the folder's list until
         * that list loads it (`chatPosition` order 0 = not loaded there), and the chat list sorts by position — so
         * without this, a channel or chat just added to a folder the user had already opened (its list fully loaded,
         * nothing left to page in) never appeared in it. `loadChats` pages in the chats of the list that are not
         * loaded yet, the newly added one among them, and TDLib then reports its position; it answers 404 once the
         * whole list is loaded, which ends the loop. The result is not the edit's: a load that fails leaves the
         * folder edited, and the chat list pages the folder in again when its tab is shown.
         */
        private suspend fun loadFolderChats(id: Int) {
            repeat(MAX_LOAD_PAGES) {
                val outcome = client.request(TdApi.LoadChats(TdApi.ChatListFolder(id), LOAD_PAGE_SIZE))
                if (outcome is Outcome.Failure) return
            }
        }

        override suspend fun chatsToLeave(id: Int): Outcome<List<Long>> =
            client.request(TdApi.GetChatFolderChatsToLeave(id)).map { it.chatIds.toList() }

        override suspend fun deleteFolder(
            id: Int,
            leaveChatIds: List<Long>,
        ): Outcome<Unit> = client.request(TdApi.DeleteChatFolder(id, leaveChatIds.toLongArray())).map {}

        override suspend fun reorderFolders(
            folderIds: List<Int>,
            mainChatListPosition: Int,
        ): Outcome<Unit> = client.request(TdApi.ReorderChatFolders(folderIds.toIntArray(), mainChatListPosition)).map {}

        override suspend fun recommendedFolders(): Outcome<List<RecommendedChatFolder>> =
            client.request(TdApi.GetRecommendedChatFolders()).map { recommended ->
                recommended.chatFolders.map { it.toRecommendedChatFolder() }
            }

        override suspend fun shareableChats(id: Int): Outcome<List<Long>> =
            client.request(TdApi.GetChatsForChatFolderInviteLink(id)).map { it.chatIds.toList() }

        override suspend fun inviteLinks(id: Int): Outcome<List<ChatFolderInviteLink>> =
            client.request(TdApi.GetChatFolderInviteLinks(id)).map { links ->
                links.inviteLinks.map { it.toChatFolderInviteLink() }
            }

        override suspend fun createInviteLink(
            id: Int,
            chatIds: List<Long>,
        ): Outcome<ChatFolderInviteLink> =
            client
                .request(TdApi.CreateChatFolderInviteLink(id, "", chatIds.toLongArray()))
                .map { it.toChatFolderInviteLink() }

        override suspend fun deleteInviteLink(
            id: Int,
            link: String,
        ): Outcome<Unit> = client.request(TdApi.DeleteChatFolderInviteLink(id, link)).map {}

        override suspend fun checkInviteLink(link: String): Outcome<ChatFolderInvite> =
            client.request(TdApi.CheckChatFolderInviteLink(link)).map { it.toChatFolderInvite() }

        override suspend fun addFolderByInviteLink(
            link: String,
            chatIds: List<Long>,
        ): Outcome<Unit> = client.request(TdApi.AddChatFolderByInviteLink(link, chatIds.toLongArray())).map {}
        private companion object {
            /** Chats per `loadChats` page while [loadFolderChats] pulls a folder's list in. */
            const val LOAD_PAGE_SIZE = 100

            /** Pages [loadFolderChats] loads at most: a folder past 2 000 chats pages in from its tab as before. */
            const val MAX_LOAD_PAGES = 20
        }
    }

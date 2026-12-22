package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.MediaFavorite
import kotlinx.coroutines.flow.Flow

/**
 * The account's media favorites ([MediaFavorite], Stage 7.0): the local map from a favorited message to the copies
 * of it in Saved Messages. The copies themselves are Telegram's (they sync like any Saved Messages); only this map
 * is kept on this device, in the account's own storage, and it goes when the account logs out — the copies stay in
 * Saved Messages then, but the star no longer knows them. Writes fail with `DomainError.Unknown` when the map
 * cannot be written.
 */
interface MediaFavoriteRepository {
    /** The favorite of message [messageId] of chat [chatId], or null, then every change. */
    fun favorite(
        chatId: Long,
        messageId: Long,
    ): Flow<MediaFavorite?>

    /** Saves [favorite], in place of the message's earlier entry if any. */
    suspend fun save(favorite: MediaFavorite): Outcome<Unit>

    /** Removes the entry of message [messageId] of chat [chatId]; nothing to do without one. */
    suspend fun remove(
        chatId: Long,
        messageId: Long,
    ): Outcome<Unit>

    /**
     * Removes every entry whose copies include any of [savedMessageIds] of [savedChatId]: unfavoriting an album
     * from one of its pages clears the entries of the whole group, loaded or not.
     */
    suspend fun removeBySaved(
        savedChatId: Long,
        savedMessageIds: List<Long>,
    ): Outcome<Unit>
}

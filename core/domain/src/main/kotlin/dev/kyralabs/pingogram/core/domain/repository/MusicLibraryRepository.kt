package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import kotlinx.coroutines.flow.Flow

/**
 * Stage 8.9: the music player's library — the play mode and the songs the user hearted, kept per account
 * ([accountSlot], the device account slot, so another account on the device has its own favourites).
 */
interface MusicLibraryRepository {
    /** The play mode, then every change. Never fails: unreadable settings read as [MusicPlayMode.ListLoop]. */
    val playMode: Flow<MusicPlayMode>

    suspend fun setPlayMode(mode: MusicPlayMode): Outcome<Unit>

    /** Account [accountSlot]'s favourite songs, newest heart first, then every change. */
    fun favourites(accountSlot: Int): Flow<List<MusicFavourite>>

    /** Hearts [favourite] for account [accountSlot], or unhearts it if it already is one. */
    suspend fun toggleFavourite(
        accountSlot: Int,
        favourite: MusicFavourite,
    ): Outcome<Unit>

    suspend fun removeFavourite(
        accountSlot: Int,
        chatId: Long,
        messageId: Long,
    ): Outcome<Unit>
}

/** How the music queue advances (stage 8.9), in the order the mode button cycles through them. */
enum class MusicPlayMode {
    /** The same song again. */
    SingleLoop,

    /** The next song in the queue, wrapping at the end. */
    ListLoop,

    /** A random other song of the queue. */
    Shuffle,

    /** The queue walked backwards, for chats whose songs list newest first. */
    Reverse,
    ;

    val next: MusicPlayMode get() = entries[(ordinal + 1) % entries.size]
}

/**
 * A hearted song: where it lives ([chatId] + [messageId], so it can be fetched and streamed again even after
 * the file left the device), its [fileId] as last known, and what the list shows without fetching it.
 * [coverFileId] is the album cover thumbnail's file, null without one.
 */
data class MusicFavourite(
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val title: String,
    val performer: String,
    val durationSeconds: Int,
    val coverFileId: Int?,
) {
    // Titles and performers can be personal.
    override fun toString() = "MusicFavourite(chatId=$chatId, messageId=$messageId, …)"
}

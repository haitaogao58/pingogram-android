package dev.kyralabs.pingogram.core.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.IO
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.updates.updateRouter
import dev.kyralabs.pingogram.core.domain.model.MediaFavorite
import dev.kyralabs.pingogram.core.domain.repository.MediaFavoriteRepository
import dev.kyralabs.pingogram.core.tdlib.AccountSlot
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.TdlibDirectories
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.IOException
import javax.inject.Inject

/**
 * [MediaFavoriteRepository] in a small file of the account's TDLib directory (`media-favorites.txt`), which the
 * account leaving the device deletes with the rest of it (`AccountStorage`); the demo keeps its map in memory only.
 * As [FileBookmarkRepository] does: read once on the [io] dispatcher, written whole through a temporary file after
 * each change, at most [MAX_FAVORITES] entries kept (the oldest dropped first), and everything deleted when the
 * account logs out (a [TdlibUpdateCache] for that).
 *
 * The copies in Saved Messages are forwarded messages, so TDLib first gives them temporary ids and replaces them
 * once Telegram accepts (or refuses) the send: the map follows `updateMessageSendSucceeded` and
 * `updateMessageSendFailed` to the copies' final ids, or unfavoriting after a restart would delete nothing. A copy
 * the user deletes in Saved Messages by hand leaves the map too (`updateDeleteMessages`), so the star goes out
 * with it. Nothing of it leaves the device or is logged.
 */
@AccountScoped
class FileMediaFavoriteRepository internal constructor(
    client: TdlibClient,
    private val scope: CoroutineScope,
    private val file: File?,
    private val io: CoroutineDispatcher,
) : MediaFavoriteRepository,
    TdlibUpdateCache {
    @Inject
    constructor(
        client: TdlibClient,
        slot: AccountSlot,
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
        @Dispatcher(IO) io: CoroutineDispatcher,
    ) : this(
        client = client,
        scope = scope,
        file = if (slot.isDemo) null else TdlibDirectories.of(context.filesDir, slot).root.resolve(FILE_NAME),
        io = io,
    )

    /** The entries, oldest first; null until read. */
    private val store = MutableStateFlow<List<MediaFavorite>?>(null)
    private val mutex = Mutex()

    /** The updates [follow] still has to apply, in TDLib's order: a rename and a deletion must not trade places. */
    private val followQueue = Channel<TdApi.Update>(Channel.UNLIMITED)

    init {
        // Subscribed before the constructor returns, as for every TdlibUpdateCache.
        val router = client.updateRouter(scope)
        router.onSessionEnd { scope.launch { clear() } }
        router.onUpdates(
            setOf(
                TdApi.UpdateMessageSendSucceeded::class,
                TdApi.UpdateMessageSendFailed::class,
                TdApi.UpdateDeleteMessages::class,
            ),
        ) { update -> followQueue.trySend(update) }
        scope.launch { for (update in followQueue) follow(update) }
    }

    override fun favorite(
        chatId: Long,
        messageId: Long,
    ): Flow<MediaFavorite?> =
        loaded { entries -> entries.firstOrNull { it.chatId == chatId && it.messageId == messageId } }

    override suspend fun save(favorite: MediaFavorite): Outcome<Unit> =
        change { entries ->
            val others = entries.filterNot { it.chatId == favorite.chatId && it.messageId == favorite.messageId }
            (others + favorite).takeLast(MAX_FAVORITES)
        }

    override suspend fun remove(
        chatId: Long,
        messageId: Long,
    ): Outcome<Unit> =
        change { entries -> entries.filterNot { it.chatId == chatId && it.messageId == messageId } }

    override suspend fun removeBySaved(
        savedChatId: Long,
        savedMessageIds: List<Long>,
    ): Outcome<Unit> =
        change { entries ->
            entries.filterNot { entry ->
                entry.savedChatId == savedChatId && entry.savedMessageIds.any { it in savedMessageIds }
            }
        }

    /**
     * A copy got its final id ([TdApi.UpdateMessageSendSucceeded], [TdApi.UpdateMessageSendFailed]: the failed
     * copy stays in Saved Messages under its new id, and unfavoriting deletes it there), or copies were deleted
     * ([TdApi.UpdateDeleteMessages], not from the cache): the map follows, dropping entries left without copies.
     * Only entries the update touches are rewritten; most updates touch none.
     */
    private suspend fun follow(update: TdApi.Update) {
        // Through change, which reads the map first where it is not read yet: a copy whose send finished while the
        // app was away gets its final id even before anything asks for the star. An update that touches no entry
        // transforms the list into itself and writes nothing.
        change { entries ->
            when (update) {
                is TdApi.UpdateMessageSendSucceeded ->
                    entries.renamed(update.message.chatId, update.oldMessageId, update.message.id)

                is TdApi.UpdateMessageSendFailed ->
                    entries.renamed(update.message.chatId, update.oldMessageId, update.message.id)

                is TdApi.UpdateDeleteMessages ->
                    if (update.fromCache) entries else entries.withoutCopies(update.chatId, update.messageIds.toSet())

                else -> entries
            }
        }
    }

    private fun <T> loaded(map: (List<MediaFavorite>) -> T): Flow<T> =
        flow {
            if (store.value == null) {
                mutex.withLock { store.value ?: withContext(io) { readFavorites(file) }.also { store.value = it } }
            }
            emitAll(store.filterNotNull().map(map))
        }.distinctUntilChanged()

    private suspend fun change(transform: (List<MediaFavorite>) -> List<MediaFavorite>): Outcome<Unit> =
        mutex.withLock {
            val current = store.value ?: withContext(io) { readFavorites(file) }.also { store.value = it }
            val next = transform(current)
            if (next == current) return Outcome.Success(Unit)
            store.value = next
            try {
                file?.let { target -> withContext(io) { writeFavorites(target, next) } }
                Outcome.Success(Unit)
            } catch (error: IOException) {
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Favorites not saved: ${error.message}"))
            }
        }

    private suspend fun clear() {
        mutex.withLock {
            store.value = emptyList()
            withContext(io) { file?.delete() }
        }
    }

    internal companion object {
        const val FILE_NAME = "media-favorites.txt"

        /** The most entries kept: an album takes one per message, so this is still a small file. */
        const val MAX_FAVORITES = 5_000
    }
}

/** The entries with copy [oldId] of chat [chatId] renamed to [newId]; the same list where none names it. */
private fun List<MediaFavorite>.renamed(
    chatId: Long,
    oldId: Long,
    newId: Long,
): List<MediaFavorite> {
    if (oldId == newId || none { it.savedChatId == chatId && oldId in it.savedMessageIds }) return this
    return map { entry ->
        if (entry.savedChatId == chatId && oldId in entry.savedMessageIds) {
            entry.copy(savedMessageIds = entry.savedMessageIds.map { if (it == oldId) newId else it }.toImmutableList())
        } else {
            entry
        }
    }
}

/** The entries without the deleted copies [ids] of chat [chatId], dropping those left with none. */
private fun List<MediaFavorite>.withoutCopies(
    chatId: Long,
    ids: Set<Long>,
): List<MediaFavorite> {
    if (none { it.savedChatId == chatId && it.savedMessageIds.any(ids::contains) }) return this
    return mapNotNull { entry ->
        if (entry.savedChatId != chatId) {
            entry
        } else {
            entry
                .copy(savedMessageIds = entry.savedMessageIds.filterNot(ids::contains).toImmutableList())
                .takeIf { it.savedMessageIds.isNotEmpty() }
        }
    }
}

private fun readFavorites(file: File?): List<MediaFavorite> =
    try {
        file?.takeIf { it.isFile }?.readLines()?.mapNotNull(::decodeFavorite).orEmpty()
    } catch (_: IOException) {
        emptyList()
    }

/** Writes [entries] whole through a temporary file, so a write cut short leaves the last good one. */
private fun writeFavorites(
    target: File,
    entries: List<MediaFavorite>,
) {
    target.parentFile?.mkdirs()
    val temporary = File(target.parentFile, "${target.name}.tmp")
    temporary.writeText(entries.joinToString("") { encode(it) + "\n" })
    if (!temporary.renameTo(target)) throw IOException("Could not replace ${target.name}")
}

private const val FAVORITE = "F"
private const val FAVORITE_FIELDS = 5

/** An entry's line: "F", the chat, the message, the Saved Messages chat and the copy ids, tab-separated. */
private fun encode(favorite: MediaFavorite) =
    listOf(
        FAVORITE,
        favorite.chatId,
        favorite.messageId,
        favorite.savedChatId,
        favorite.savedMessageIds.joinToString(","),
    ).joinToString("\t")

private fun decodeFavorite(line: String): MediaFavorite? {
    val fields = line.split('\t', limit = FAVORITE_FIELDS).takeIf { it.size == FAVORITE_FIELDS && it[0] == FAVORITE }
        ?: return null
    val chatId = fields[1].toLongOrNull()
    val messageId = fields[2].toLongOrNull()
    val savedChatId = fields[3].toLongOrNull()
    val savedMessageIds = fields[4].split(',').mapNotNull { it.toLongOrNull() }
    return if (chatId != null && messageId != null && savedChatId != null && savedMessageIds.isNotEmpty()) {
        MediaFavorite(chatId, messageId, savedChatId, savedMessageIds.toImmutableList())
    } else {
        null
    }
}

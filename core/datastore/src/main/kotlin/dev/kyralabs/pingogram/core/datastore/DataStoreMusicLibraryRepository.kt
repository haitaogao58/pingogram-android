package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.MusicFavourite
import dev.kyralabs.pingogram.core.domain.repository.MusicLibraryRepository
import dev.kyralabs.pingogram.core.domain.repository.MusicPlayMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stage 8.9: [MusicLibraryRepository] in the settings DataStore. The mode is its enum name; each account slot's
 * favourites are a string set under `music.favourites.<slot>`, one encoded song per entry (see [encode]), the
 * hearting time first so the set still sorts newest first. A malformed entry is dropped, never a crash.
 */
@Singleton
class DataStoreMusicLibraryRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : MusicLibraryRepository {
        override val playMode: Flow<MusicPlayMode> =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .map { preferences ->
                    MusicPlayMode.entries.firstOrNull { it.name == preferences[PLAY_MODE] }
                        ?: MusicPlayMode.ListLoop
                }.distinctUntilChanged()

        override suspend fun setPlayMode(mode: MusicPlayMode): Outcome<Unit> =
            edit { it[PLAY_MODE] = mode.name }

        override fun favourites(accountSlot: Int): Flow<List<MusicFavourite>> =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .map { preferences ->
                    preferences[favouritesKey(accountSlot)]
                        .orEmpty()
                        .mapNotNull(::decode)
                        .sortedByDescending { it.first }
                        .map { it.second }
                }.distinctUntilChanged()

        override suspend fun toggleFavourite(
            accountSlot: Int,
            favourite: MusicFavourite,
        ): Outcome<Unit> =
            edit { preferences ->
                val key = favouritesKey(accountSlot)
                val current = preferences[key].orEmpty()
                val existing =
                    current.firstOrNull { entry ->
                        decode(entry)?.second?.let {
                            it.chatId == favourite.chatId && it.messageId == favourite.messageId
                        } == true
                    }
                preferences[key] =
                    if (existing != null) {
                        current - existing
                    } else {
                        current + encode(System.currentTimeMillis(), favourite)
                    }
            }

        override suspend fun removeFavourite(
            accountSlot: Int,
            chatId: Long,
            messageId: Long,
        ): Outcome<Unit> =
            edit { preferences ->
                val key = favouritesKey(accountSlot)
                preferences[key] =
                    preferences[key].orEmpty().filterNot { entry ->
                        decode(entry)?.second?.let { it.chatId == chatId && it.messageId == messageId } == true
                    }.toSet()
            }

        private suspend fun edit(change: (MutablePreferences) -> Unit): Outcome<Unit> =
            try {
                dataStore.edit(change)
                Outcome.Success(Unit)
            } catch (error: IOException) {
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Music library not saved: ${error.message}"))
            }
    }

private val PLAY_MODE = stringPreferencesKey("music.play_mode")

private fun favouritesKey(accountSlot: Int) = stringSetPreferencesKey("music.favourites.$accountSlot")

/** One favourite as `heartedAt|chatId|messageId|fileId|durationSeconds|coverFileId|title|performer`, text escaped. */
private fun encode(
    heartedAt: Long,
    favourite: MusicFavourite,
): String =
    listOf(
        heartedAt.toString(),
        favourite.chatId.toString(),
        favourite.messageId.toString(),
        favourite.fileId.toString(),
        favourite.durationSeconds.toString(),
        (favourite.coverFileId ?: 0).toString(),
        URLEncoder.encode(favourite.title, Charsets.UTF_8.name()),
        URLEncoder.encode(favourite.performer, Charsets.UTF_8.name()),
    ).joinToString("|")

private fun decode(entry: String): Pair<Long, MusicFavourite>? {
    val parts = entry.split("|")
    if (parts.size != 8) return null
    val heartedAt = parts[0].toLongOrNull() ?: return null
    val chatId = parts[1].toLongOrNull() ?: return null
    val messageId = parts[2].toLongOrNull() ?: return null
    val fileId = parts[3].toIntOrNull() ?: return null
    val duration = parts[4].toIntOrNull() ?: return null
    val cover = parts[5].toIntOrNull()?.takeIf { it != 0 }
    val title = runCatching { URLDecoder.decode(parts[6], Charsets.UTF_8.name()) }.getOrNull() ?: return null
    val performer = runCatching { URLDecoder.decode(parts[7], Charsets.UTF_8.name()) }.getOrNull() ?: return null
    return heartedAt to MusicFavourite(chatId, messageId, fileId, title, performer, duration, cover)
}

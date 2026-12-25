package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.LocalMessageKey
import dev.kyralabs.pingogram.core.domain.repository.LocalMessageTextRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stage 9.7: [LocalMessageTextRepository] in the settings DataStore. Each account slot's overrides
 * are a string set under `local_message_text.<slot>`, one encoded entry per message (see [encode]).
 * A malformed entry is dropped, never a crash. Local only: nothing here is sent anywhere.
 */
@Singleton
class DataStoreLocalMessageTextRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : LocalMessageTextRepository {
        override fun overrides(accountSlot: Int): Flow<Map<LocalMessageKey, String>> =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .map { preferences ->
                    preferences[overridesKey(accountSlot)]
                        .orEmpty()
                        .mapNotNull(::decode)
                        .toMap()
                }.distinctUntilChanged()

        override suspend fun save(
            accountSlot: Int,
            key: LocalMessageKey,
            text: String,
        ): Outcome<Unit> =
            edit { preferences ->
                val preferencesKey = overridesKey(accountSlot)
                val kept =
                    preferences[preferencesKey].orEmpty().filterNot { entry -> decode(entry)?.first == key }
                preferences[preferencesKey] =
                    if (text.isBlank()) kept.toSet() else (kept + encode(key, text)).toSet()
            }

        override suspend fun clear(
            accountSlot: Int,
            key: LocalMessageKey,
        ): Outcome<Unit> = save(accountSlot, key, "")

        private suspend fun edit(change: (MutablePreferences) -> Unit): Outcome<Unit> =
            try {
                dataStore.edit(change)
                Outcome.Success(Unit)
            } catch (error: IOException) {
                Outcome.Failure(
                    DomainError.Unknown(code = 0, message = "Local message text not saved: ${error.message}"),
                )
            }
    }

private fun overridesKey(accountSlot: Int) = stringSetPreferencesKey("local_message_text.$accountSlot")

/** One override as `chatId|messageId|text`, the text escaped. */
private fun encode(
    key: LocalMessageKey,
    text: String,
): String =
    listOf(
        key.chatId.toString(),
        key.messageId.toString(),
        URLEncoder.encode(text, Charsets.UTF_8.name()),
    ).joinToString("|")

private fun decode(entry: String): Pair<LocalMessageKey, String>? {
    val parts = entry.split("|")
    if (parts.size != 3) return null
    val chatId = parts[0].toLongOrNull() ?: return null
    val messageId = parts[1].toLongOrNull() ?: return null
    val text = runCatching { URLDecoder.decode(parts[2], Charsets.UTF_8.name()) }.getOrNull() ?: return null
    return if (text.isBlank()) null else LocalMessageKey(chatId, messageId) to text
}

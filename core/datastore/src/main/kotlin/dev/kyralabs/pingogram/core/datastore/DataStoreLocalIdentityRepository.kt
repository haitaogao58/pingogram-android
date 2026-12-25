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
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityOverride
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stage 9.6: [LocalIdentityRepository] in the settings DataStore. Each account slot's overrides are a
 * string set under `local_identity.<slot>`, one encoded entry per user (see [encode]). A malformed
 * entry is dropped, never a crash. Local only: nothing here is sent anywhere.
 */
@Singleton
class DataStoreLocalIdentityRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : LocalIdentityRepository {
        override fun overrides(accountSlot: Int): Flow<Map<Long, LocalIdentityOverride>> =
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
            userId: Long,
            override: LocalIdentityOverride,
        ): Outcome<Unit> =
            edit { preferences ->
                val key = overridesKey(accountSlot)
                val kept =
                    preferences[key].orEmpty().filterNot { entry -> decode(entry)?.first == userId }
                preferences[key] =
                    if (override.isEmpty) kept.toSet() else (kept + encode(userId, override)).toSet()
            }

        override suspend fun clear(
            accountSlot: Int,
            userId: Long,
        ): Outcome<Unit> = save(accountSlot, userId, LocalIdentityOverride())

        private suspend fun edit(change: (MutablePreferences) -> Unit): Outcome<Unit> =
            try {
                dataStore.edit(change)
                Outcome.Success(Unit)
            } catch (error: IOException) {
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Local identity not saved: ${error.message}"))
            }
    }

private fun overridesKey(accountSlot: Int) = stringSetPreferencesKey("local_identity.$accountSlot")

/** One override as `userId|name|bio|avatarUri`, text escaped. */
private fun encode(
    userId: Long,
    override: LocalIdentityOverride,
): String =
    listOf(
        userId.toString(),
        URLEncoder.encode(override.name, Charsets.UTF_8.name()),
        URLEncoder.encode(override.bio, Charsets.UTF_8.name()),
        URLEncoder.encode(override.avatarUri, Charsets.UTF_8.name()),
    ).joinToString("|")

private fun decode(entry: String): Pair<Long, LocalIdentityOverride>? {
    val parts = entry.split("|")
    if (parts.size != 4) return null
    val userId = parts[0].toLongOrNull() ?: return null
    val name = runCatching { URLDecoder.decode(parts[1], Charsets.UTF_8.name()) }.getOrNull() ?: return null
    val bio = runCatching { URLDecoder.decode(parts[2], Charsets.UTF_8.name()) }.getOrNull() ?: return null
    val avatarUri = runCatching { URLDecoder.decode(parts[3], Charsets.UTF_8.name()) }.getOrNull() ?: return null
    val override = LocalIdentityOverride(name = name, bio = bio, avatarUri = avatarUri)
    return if (override.isEmpty) null else userId to override
}

package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.DeviceNotificationPreferences
import dev.kyralabs.pingogram.core.domain.repository.DeviceNotificationPreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [DeviceNotificationPreferencesRepository] in the app's settings, a Preferences DataStore ([SettingsDataStore]).
 * A file that cannot be read and missing keys read as the defaults ([DeviceNotificationPreferences]): message
 * notifications on, channels' off.
 */
@Singleton
class DataStoreDeviceNotificationPreferencesRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : DeviceNotificationPreferencesRepository {
        override val preferences: Flow<DeviceNotificationPreferences> =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .map { stored ->
                    val defaults = DeviceNotificationPreferences()
                    DeviceNotificationPreferences(
                        messageNotificationsEnabled =
                            stored[MESSAGE_NOTIFICATIONS] ?: defaults.messageNotificationsEnabled,
                        channelNotificationsEnabled =
                            stored[CHANNEL_NOTIFICATIONS] ?: defaults.channelNotificationsEnabled,
                    )
                }.distinctUntilChanged()

        override suspend fun setMessageNotificationsEnabled(enabled: Boolean): Outcome<Unit> =
            save { it[MESSAGE_NOTIFICATIONS] = enabled }

        override suspend fun setChannelNotificationsEnabled(enabled: Boolean): Outcome<Unit> =
            save { it[CHANNEL_NOTIFICATIONS] = enabled }

        private suspend fun save(edit: (MutablePreferences) -> Unit): Outcome<Unit> =
            try {
                dataStore.edit(edit)
                Outcome.Success(Unit)
            } catch (error: IOException) {
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not saved: ${error.message}"))
            }
    }

// The keys in the settings file; renaming them loses what users saved under them.
private val MESSAGE_NOTIFICATIONS = booleanPreferencesKey("notifications.device_messages_enabled")
private val CHANNEL_NOTIFICATIONS = booleanPreferencesKey("notifications.device_channels_enabled")

package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.DeviceNotificationPreferences
import kotlinx.coroutines.flow.Flow

/**
 * This device's message notification switches (Settings → Notifications): the master switch and the channels'
 * own, [DeviceNotificationPreferences]. Kept on this device across accounts and logouts, like "Keep connected";
 * every account on the device follows them.
 */
interface DeviceNotificationPreferencesRepository {
    /** The switches now, then every change. A setting that cannot be read counts as the defaults. */
    val preferences: Flow<DeviceNotificationPreferences>

    /** Saves the master switch; fails with `DomainError.Unknown` if it cannot be written (a full disk). */
    suspend fun setMessageNotificationsEnabled(enabled: Boolean): Outcome<Unit>

    /** Saves the channels' switch; fails with `DomainError.Unknown` if it cannot be written (a full disk). */
    suspend fun setChannelNotificationsEnabled(enabled: Boolean): Outcome<Unit>
}

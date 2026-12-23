package dev.kyralabs.pingogram.core.domain.model

/**
 * Which message notifications this device shows, on top of the account's own settings
 * ([ScopeNotificationSettings], mutes and exceptions, which TDLib applies first and which sync to every device).
 * These are kept on this device only: turning them off here never changes the account, and the connection the
 * "Keep connected" service holds open, with its own notification, is not affected either way.
 *
 * @property messageNotificationsEnabled private chats, groups and channels post message notifications at all.
 *   Off, none of them does, whatever the account's settings say; calls still ring.
 * @property channelNotificationsEnabled channels post message notifications, while [messageNotificationsEnabled]
 *   is on. Off by default: channel posts are the ones that fill the notification shade, so a channel is read in
 *   the app (its unread count still shows) until the user asks for its notifications here. A channel the account
 *   settings mute stays muted either way; this only ever holds notifications back, never adds one TDLib withheld.
 */
data class DeviceNotificationPreferences(
    val messageNotificationsEnabled: Boolean = true,
    val channelNotificationsEnabled: Boolean = false,
)

package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * What the Settings screen shows: the account's card, the rows that open the other settings pages, and "Log out".
 *
 * @property account the logged-in account; null until TDLib has announced its user.
 * @property otherAccounts the device's other signed-in accounts, below the card (`docs/adr/0031-multiple-accounts.md`);
 *   empty while the app offers one account only.
 * @property canAddAccount "Add account" shows: the app offers several accounts and fewer than the limit are signed in.
 * @property isLogOutDialogOpen the log out confirmation is open.
 * @property isLoggingOut logging out was confirmed and is in progress; once TDLib starts logging out, the app leaves
 *   for the login flow (FR-A8), so this screen never sees it finish.
 */
@Immutable
data class SettingsUiState(
    val account: AccountUiModel? = null,
    val otherAccounts: ImmutableList<OtherAccountUiModel> = persistentListOf(),
    val canAddAccount: Boolean = false,
    val isLogOutDialogOpen: Boolean = false,
    val isLoggingOut: Boolean = false,
)

/**
 * The logged-in account, on its card at the top of Settings.
 *
 * @property userId the account's user id, which picks its avatar placeholder.
 * @property name the first and last names.
 * @property phoneNumber the phone number formatted for its country ("+44 7911 123456"), or as `+` and its digits until
 *   TDLib has formatted it; empty if TDLib reports none.
 * @property username the first active username, without `@`; null without one.
 * @property isPremium the account subscribes to Telegram Premium, as TDLib reports it (`user.is_premium`).
 */
@Immutable
data class AccountUiModel(
    val userId: Long,
    val name: String,
    val photo: ProfilePhoto?,
    val phoneNumber: String,
    val username: String?,
    val isPremium: Boolean = false,
) {
    override fun toString() = "AccountUiModel(userId=$userId, …)"
}

/**
 * Another account on this device, a row below the card that switches to it.
 *
 * @property slot the account's slot, which [SettingsEvent.SwitchAccount] names.
 * @property phoneNumber formatted as the card's ([AccountUiModel.phoneNumber]).
 * @property unreadChats the account's unread chats in its main list, shown as a badge; 0 for none.
 */
@Immutable
data class OtherAccountUiModel(
    val slot: Int,
    val userId: Long,
    val name: String,
    val photo: ProfilePhoto?,
    val phoneNumber: String,
    val unreadChats: Int,
) {
    override fun toString() = "OtherAccountUiModel(slot=$slot, …)"
}

/** The pages Settings opens, each pushed above the Settings tab, or beside Settings home on expanded windows. */
enum class SettingsPage {
    EditProfile,

    /** General settings (Stage 7.3): the existing everyday pages gathered under one clear entry. */
    General,
    Appearance,

    /** How chats behave: sending, voice messages and the chat list's gestures (owner decision 2026-11-19). */
    Chats,
    ChatFolders,
    Stickers,
    Notifications,
    DataStorage,
    PowerSaving,
    Language,
    About,
    PrivacySecurity,

    /** Active sessions, the "Devices" (`docs/DESIGN_SYSTEM.md` §13.9). */
    ActiveSessions,

    /** The user's QR code, from the account card. */
    MyQrCode,

    /** Focus profiles (board 31), in "On this phone". */
    Focus,

    /** Keyword alerts (board 30), in "On this phone". */
    KeywordAlerts,

    /** The message reminders kept on this phone (the owner's board 29), in "On this phone". */
    Reminders,

    /** Backup & restore (`docs/adr/0039-local-backup-and-restore.md`), in "On this phone". */
    Backup,
}

/**
 * The pages above a page of Settings home ([parent]) that the settings search opens directly
 * (`docs/DESIGN_SYSTEM.md` §13.9), with [parent] below them on the back stack, so back returns through it.
 */
enum class SettingsSubPage(
    val parent: SettingsPage,
) {
    ColorTheme(SettingsPage.Appearance),
    ChatAppearance(SettingsPage.Appearance),
    ChatWallpaper(SettingsPage.Appearance),
    DoubleTapReaction(SettingsPage.Chats),
    SwipeActions(SettingsPage.Chats),
    ChatsShownFirst(SettingsPage.Chats),
    MutedWords(SettingsPage.Chats),
    Cleanup(SettingsPage.Chats),
    Snippets(SettingsPage.Chats),
    Transcription(SettingsPage.Chats),
    RaiseToListen(SettingsPage.Chats),
    TrendingStickers(SettingsPage.Stickers),
    ArchivedStickers(SettingsPage.Stickers),
    CustomEmoji(SettingsPage.Stickers),
    ReactionNotifications(SettingsPage.Notifications),
    AutoDownloadMobile(SettingsPage.DataStorage),
    AutoDownloadWiFi(SettingsPage.DataStorage),
    AutoDownloadRoaming(SettingsPage.DataStorage),
    Proxies(SettingsPage.DataStorage),
    NetworkUsage(SettingsPage.DataStorage),
    Licenses(SettingsPage.About),
    LastSeen(SettingsPage.PrivacySecurity),
    PhoneNumberPrivacy(SettingsPage.PrivacySecurity),
    ProfilePhotoPrivacy(SettingsPage.PrivacySecurity),
    BioPrivacy(SettingsPage.PrivacySecurity),
    BirthdayPrivacy(SettingsPage.PrivacySecurity),
    ForwardedMessagesPrivacy(SettingsPage.PrivacySecurity),
    CallsPrivacy(SettingsPage.PrivacySecurity),
    InvitationsPrivacy(SettingsPage.PrivacySecurity),
    VoiceMessagesPrivacy(SettingsPage.PrivacySecurity),
    NewChats(SettingsPage.PrivacySecurity),
    BlockedUsers(SettingsPage.PrivacySecurity),
    Websites(SettingsPage.PrivacySecurity),
    Passkeys(SettingsPage.PrivacySecurity),
    TwoStepVerification(SettingsPage.PrivacySecurity),
    PasscodeLock(SettingsPage.PrivacySecurity),
    LockedChats(SettingsPage.PrivacySecurity),
    AutoDelete(SettingsPage.PrivacySecurity),
    DeleteAccount(SettingsPage.PrivacySecurity),
    LoginEmail(SettingsPage.PrivacySecurity),
    PersonalChannel(SettingsPage.EditProfile),
    ProfileColor(SettingsPage.EditProfile),
}

/**
 * Settings home as the list beside a page (`docs/DESIGN_SYSTEM.md` §7, expanded windows): its page rows are
 * selectable, and the row of [openPage], the page shown beside it, reads as selected; none while no page is open.
 */
@Immutable
data class SettingsPageSelection(
    val openPage: SettingsPage?,
)

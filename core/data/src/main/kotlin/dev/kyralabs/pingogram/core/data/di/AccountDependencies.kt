package dev.kyralabs.pingogram.core.data.di

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.Default
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.IO
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.data.account.SignedInUsers
import dev.kyralabs.pingogram.core.data.attachment.UploadFiles
import dev.kyralabs.pingogram.core.data.export.DocumentTree
import dev.kyralabs.pingogram.core.data.repository.AndroidNetworkRepository
import dev.kyralabs.pingogram.core.domain.repository.AppLockRepository
import dev.kyralabs.pingogram.core.domain.repository.CleanLinksRepository
import dev.kyralabs.pingogram.core.domain.repository.ComposerSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.ContactSyncSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.DeviceContactsRepository
import dev.kyralabs.pingogram.core.domain.repository.KeywordAlertsRepository
import dev.kyralabs.pingogram.core.domain.repository.LinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityRepository
import dev.kyralabs.pingogram.core.domain.repository.LocalMessageTextRepository
import dev.kyralabs.pingogram.core.domain.repository.LockedChatIdsRepository
import dev.kyralabs.pingogram.core.domain.repository.PasscodeRepository
import dev.kyralabs.pingogram.core.domain.repository.PushTokenSource
import kotlinx.coroutines.CoroutineDispatcher
import java.util.Optional

/**
 * What an account's graph ([AccountComponent]) takes from the app's: the device's parts, the app's own settings and
 * the dispatchers; its scope is its own ([AccountComponent.Factory]). `:app` hands it over from Hilt's graph, which
 * holds one of each for every account. A new account repository that needs something else from the app adds it here.
 */
@Suppress("TooManyFunctions")
interface AccountDependencies {
    @ApplicationContext
    fun context(): Context

    @Dispatcher(IO)
    fun ioDispatcher(): CoroutineDispatcher

    @Dispatcher(Default)
    fun defaultDispatcher(): CoroutineDispatcher

    fun wallClock(): WallClock

    fun uploadFiles(): UploadFiles

    fun androidNetworkRepository(): AndroidNetworkRepository

    fun documentTree(): DocumentTree

    fun deviceContactsRepository(): DeviceContactsRepository

    fun passcodeRepository(): PasscodeRepository

    /** The passcode lock is the app's (`DeviceModule`); the chat lock of each account follows it. */
    fun appLockRepository(): AppLockRepository

    fun linkPreviewSettingsRepository(): LinkPreviewSettingsRepository

    /** Whether a text loses its links' tracking parameters as it is sent (`OutgoingLinkCleaner`, FR-X8). */
    fun cleanLinksRepository(): CleanLinksRepository

    /** Whether messages go without sound unless the user picks otherwise (`SendDefaults`, FR-X11). */
    fun composerSettingsRepository(): ComposerSettingsRepository

    fun contactSyncSettingsRepository(): ContactSyncSettingsRepository

    fun lockedChatIdsRepository(): LockedChatIdsRepository

    /** Stage 9.6: the local identity overrides are the app's settings, read per account slot. */
    fun localIdentityRepository(): LocalIdentityRepository

    /** Stage 9.7: the local message-text rewrites are the app's settings, read per account slot. */
    fun localMessageTextRepository(): LocalMessageTextRepository

    /** Keyword alerts' words and where they look are the app's; each account matches its own messages with them. */
    fun keywordAlertsRepository(): KeywordAlertsRepository

    fun pushTokenSource(): Optional<PushTokenSource>

    /** The other accounts' users, which an account's push registration names. */
    fun signedInUsers(): SignedInUsers
}

package dev.kyralabs.pingogram.feature.chat.ui.player

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.core.domain.repository.AuthRepository
import dev.kyralabs.pingogram.core.domain.repository.DeviceAccountsRepository
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.core.domain.repository.MusicLibraryRepository
import dev.kyralabs.pingogram.core.domain.repository.PlaybackSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.SharedMediaRepository
import dev.kyralabs.pingogram.feature.chat.ui.AndroidChatLog
import dev.kyralabs.pingogram.feature.chat.ui.ChatPlayback
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * The app has one player, so one voice message or song plays at a time in all of it: [ChatPlayback] on an
 * [ExoAudioPlayer], with [RaiseToListen], shown outside the app by [SessionControls]. Screens play through it, each
 * with a `ScreenPlayback` of its own. The account's repositories are the active account's when each message starts.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface PlayerModule {
    @Binds
    fun audioPlayer(player: ExoAudioPlayer): AudioPlayer

    @Binds
    fun proximitySensor(sensor: AndroidProximitySensor): ProximitySensor

    @Binds
    fun earpieceRoute(route: AndroidEarpieceRoute): EarpieceRoute

    @Binds
    fun playbackControls(controls: SessionControls): PlaybackControls

    companion object {
        @Provides
        fun playbackAccount(
            files: Provider<FileRepository>,
            media: Provider<SharedMediaRepository>,
            messages: Provider<MessageRepository>,
            origins: MessageOrigins,
            auth: Provider<AuthRepository>,
            accounts: DeviceAccountsRepository,
        ): PlaybackAccount =
            PlaybackAccount(
                files = files::get,
                media = media::get,
                origin = origins::of,
                ends = { accountEnds(auth.get().authStep, accounts.accounts) },
                messages = messages::get,
                activeSlot = {
                    accounts.accounts.first().firstOrNull { it.isActive }?.slot ?: 0
                },
            )

        @Provides
        @Singleton
        fun chatPlayback(
            player: AudioPlayer,
            controls: PlaybackControls,
            account: PlaybackAccount,
            settings: PlaybackSettingsRepository,
            musicLibrary: MusicLibraryRepository,
        ): ChatPlayback = ChatPlayback(player, controls, account, settings, AndroidChatLog, musicLibrary)
    }
}

package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.AccountWallpapers
import dev.kyralabs.pingogram.core.domain.model.AppearanceSettings
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.domain.model.ColorSource
import dev.kyralabs.pingogram.core.domain.model.Contrast
import dev.kyralabs.pingogram.core.domain.model.GroupBubbles
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.domain.repository.AppearanceRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettings
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.MediaStyleRepository
import dev.kyralabs.pingogram.core.domain.repository.WallpaperRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the Appearance page shows (`REQUIREMENTS.md` FR-S2): nothing until the settings are read, then the settings. */
@Immutable
sealed interface AppearanceUiState {
    data object Loading : AppearanceUiState

    /**
     * The [settings], how the chat list looks: its story rings and chat type icons ([chatList]), the account's
     * wallpapers for the "Chat wallpaper" row's summary ([wallpapers]), and which chrome the media viewer wears
     * ([douyinStyle], Stage 7.0).
     */
    data class Content(
        val settings: AppearanceSettings,
        val chatList: ChatListSettings = ChatListSettings(),
        val wallpapers: AccountWallpapers = AccountWallpapers(),
        val douyinStyle: Boolean = true,
    ) : AppearanceUiState
}

/** What the user changes on the Appearance page, handled by [AppearanceViewModel.onEvent]. */
sealed interface AppearanceEvent {
    data class SetThemeMode(
        val themeMode: ThemeMode,
    ) : AppearanceEvent

    data class SetAmoled(
        val enabled: Boolean,
    ) : AppearanceEvent

    data class SetContrast(
        val contrast: Contrast,
    ) : AppearanceEvent

    /** "Show stories" turned on or off. */
    data class SetShowStories(
        val show: Boolean,
    ) : AppearanceEvent

    /** "Chat type icons" turned on or off. */
    data class SetShowChatTypeIcons(
        val show: Boolean,
    ) : AppearanceEvent

    /** A color theme picked from the row of chips. */
    data class SetColorTheme(
        val option: ColorThemeOption,
    ) : AppearanceEvent

    /** How group bubbles are colored (`docs/DESIGN_SYSTEM.md` §13.6). */
    data class SetGroupBubbles(
        val bubbles: GroupBubbles,
    ) : AppearanceEvent

    /** How much the conversation's top bar shows (`docs/DESIGN_SYSTEM.md` §13.5). */
    data class SetChatHeaderStyle(
        val style: ChatHeaderStyle,
    ) : AppearanceEvent

    /** "Shouts" turned on or off (`docs/DESIGN_SYSTEM.md` §13.6). */
    data class SetShouts(
        val show: Boolean,
    ) : AppearanceEvent

    /** "Douyin-style media viewer" turned on or off (Stage 7.0). */
    data class SetDouyinStyle(
        val enabled: Boolean,
    ) : AppearanceEvent

    /** "Reset": the look's settings back to their defaults ([AppearanceSettings]'s). */
    data object Reset : AppearanceEvent

    /** "Undo" after a reset: the settings as they were before it. */
    data object UndoReset : AppearanceEvent
}

/** One-off side effects of [AppearanceViewModel], handled once by its route. */
sealed interface AppearanceEffect {
    /** A setting could not be saved, shown in a snackbar (errors are never dialogs). */
    data class ShowError(
        val error: DomainError,
    ) : AppearanceEffect

    /** The look's settings were reset, shown in a snackbar with "Undo". */
    data object ResetDone : AppearanceEffect
}

/**
 * The Appearance page (`REQUIREMENTS.md` FR-S2): the saved settings, and saving each change. The page shows what is
 * saved, which the app's theme follows too, so a change shows on the page and in the theme at once, and a change that
 * cannot be saved changes neither. Nothing to restore after process death: the settings are saved. Its "Chat list"
 * group holds how the chat list looks ([ChatListSettingsRepository]); how chats behave is the Chats page's.
 */
@HiltViewModel
class AppearanceViewModel
    @Inject
    constructor(
        private val appearanceRepository: AppearanceRepository,
        private val chatListSettingsRepository: ChatListSettingsRepository,
        wallpaperRepository: WallpaperRepository,
        private val mediaStyleRepository: MediaStyleRepository,
    ) : ViewModel() {
        val uiState: StateFlow<AppearanceUiState> =
            combine<AppearanceSettings, ChatListSettings, AccountWallpapers, Boolean, AppearanceUiState>(
                appearanceRepository.appearance,
                chatListSettingsRepository.settings,
                wallpaperRepository.defaults,
                mediaStyleRepository.douyinStyle,
            ) { settings, chatList, wallpapers, douyinStyle ->
                AppearanceUiState.Content(settings, chatList, wallpapers, douyinStyle)
            }.stateIn(viewModelScope, SharingStarted.Eagerly, AppearanceUiState.Loading)

        private val effectChannel = Channel<AppearanceEffect>(Channel.BUFFERED)
        val effects: Flow<AppearanceEffect> = effectChannel.receiveAsFlow()

        /** The settings before the last reset, for its "Undo"; in memory, as the snackbar does not outlive the page. */
        private var beforeReset: AppearanceSettings? = null

        fun onEvent(event: AppearanceEvent) {
            viewModelScope.launch {
                val saved = saveLook(event) ?: saveChatList(event) ?: saveMediaStyle(event)
                saved?.onFailure { effectChannel.trySend(AppearanceEffect.ShowError(it)) }
            }
        }

        /** Saves an [event] that changes how the app looks, or answers null for one that does not. */
        private suspend fun saveLook(event: AppearanceEvent): Outcome<Unit>? =
            when (event) {
                AppearanceEvent.Reset -> reset()
                AppearanceEvent.UndoReset -> beforeReset?.let { apply(it) }.also { beforeReset = null }
                is AppearanceEvent.SetThemeMode -> appearanceRepository.setThemeMode(event.themeMode)
                is AppearanceEvent.SetAmoled -> appearanceRepository.setAmoled(event.enabled)
                is AppearanceEvent.SetContrast -> appearanceRepository.setContrast(event.contrast)
                is AppearanceEvent.SetGroupBubbles -> appearanceRepository.setGroupBubbles(event.bubbles)
                is AppearanceEvent.SetChatHeaderStyle -> appearanceRepository.setChatHeaderStyle(event.style)
                is AppearanceEvent.SetShouts -> appearanceRepository.setShouts(event.show)
                is AppearanceEvent.SetColorTheme -> saveColorTheme(event.option)
                else -> null
            }

        private suspend fun saveColorTheme(option: ColorThemeOption): Outcome<Unit> =
            when (option) {
                ColorThemeOption.Wallpaper -> appearanceRepository.setColorSource(ColorSource.PhoneWallpaper)
                ColorThemeOption.ChatWallpaper -> appearanceRepository.setColorSource(ColorSource.ChatWallpaper)
                is ColorThemeOption.Palette -> appearanceRepository.setPalette(option.palette)
            }

        /** Saves an [event] about how the chat list looks. */
        private suspend fun saveChatList(event: AppearanceEvent): Outcome<Unit>? =
            when (event) {
                is AppearanceEvent.SetShowStories -> {
                    chatListSettingsRepository.setShowStories(event.show)
                }

                is AppearanceEvent.SetShowChatTypeIcons -> {
                    chatListSettingsRepository.setShowChatTypeIcons(event.show)
                }

                else -> {
                    null
                }
            }

        /** Saves the media viewer's chrome choice (Stage 7.0), which the viewer itself can switch too. */
        private suspend fun saveMediaStyle(event: AppearanceEvent): Outcome<Unit>? =
            when (event) {
                is AppearanceEvent.SetDouyinStyle -> mediaStyleRepository.setDouyinStyle(event.enabled)
                else -> null
            }

        private suspend fun reset(): Outcome<Unit> {
            val current = (uiState.value as? AppearanceUiState.Content)?.settings ?: return Outcome.Success(Unit)
            val saved = apply(AppearanceSettings())
            if (saved is Outcome.Success) {
                beforeReset = current
                effectChannel.trySend(AppearanceEffect.ResetDone)
            }
            return saved
        }

        /** Saves every setting of the look as [target] has it, stopping at the first that cannot be saved. */
        private suspend fun apply(target: AppearanceSettings): Outcome<Unit> {
            val writes: List<suspend () -> Outcome<Unit>> =
                listOf(
                    { appearanceRepository.setThemeMode(target.themeMode) },
                    { appearanceRepository.setAmoled(target.amoled) },
                    { appearanceRepository.setContrast(target.contrast) },
                    // A palette makes basic colors the source; the source after it says whether it stays so.
                    { appearanceRepository.setPalette(target.palette) },
                    { appearanceRepository.setColorSource(target.colorSource) },
                    { appearanceRepository.setChatTextScale(target.chat.textScale) },
                    { appearanceRepository.setBubbleCorners(target.chat.bubbleCorners) },
                    { appearanceRepository.setChatWallpaper(target.chat.wallpaper) },
                    { appearanceRepository.setGroupBubbles(target.chat.groupBubbles) },
                    { appearanceRepository.setWallpaperDimming(target.chat.wallpaperDimming) },
                    { appearanceRepository.setChatHeaderStyle(target.chat.headerStyle) },
                    { appearanceRepository.setShouts(target.chat.shouts) },
                )
            for (write in writes) {
                val saved = write()
                if (saved is Outcome.Failure) return saved
            }
            return Outcome.Success(Unit)
        }
    }

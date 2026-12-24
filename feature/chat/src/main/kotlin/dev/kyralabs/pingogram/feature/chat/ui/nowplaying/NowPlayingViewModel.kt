package dev.kyralabs.pingogram.feature.chat.ui.nowplaying

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.repository.PlaybackSpeed
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatPlayback
import dev.kyralabs.pingogram.feature.chat.ui.player.NowPlaying
import dev.kyralabs.pingogram.feature.chat.ui.player.lines
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * What the player pill shows (NA-01): [title] over [subtitle] (a voice message's sender over its chat, a song's title
 * over its performer), whether it [isPlaying], whether the chat has a voice message or song before it ([hasPrevious])
 * and after it ([hasNext]), and the [speed] of speech; null for songs, which play at 1×.
 */
@Immutable
internal data class NowPlayingPill(
    val title: UiText,
    val subtitle: UiText?,
    val isPlaying: Boolean,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    val speed: PlaybackSpeed?,
)

/**
 * The player pill's state: message [messageId] of chat [chatId], which its two lines open, its [pill], and its
 * [progress] (0–1, read in the draw phase only).
 */
@Immutable
internal data class NowPlayingState(
    val chatId: Long,
    val messageId: Long,
    val pill: NowPlayingPill,
    val progress: () -> Float,
    /** Stage 8.9: a song's title opens the vinyl player, not the chat. */
    val isSong: Boolean = false,
)

/** What the user does with the player pill. */
internal enum class NowPlayingEvent {
    PlayPause,
    Previous,
    Next,
    Stop,
    ChangeSpeed,

    /** Opens the chat at the message that plays; the pill's host does, as it navigates. */
    Open,
}

/**
 * The player pill's view model (NA-01): what the app's one [ChatPlayback] plays ([state]), and what the pill does with
 * it, through the same commands as the media notification ([ChatPlayback.remote]). It owns nothing: a pill that goes
 * leaves what plays as it is.
 */
@HiltViewModel
class NowPlayingViewModel
    @Inject
    internal constructor(
        private val playback: ChatPlayback,
    ) : ViewModel() {
        /** What plays, from any chat; null while nothing does. */
        internal val state: StateFlow<NowPlayingState?> =
            playback.nowPlaying
                .map { it?.toState() }
                .distinctUntilChanged()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

        internal fun onEvent(event: NowPlayingEvent) {
            val controls = playback.remote
            when (event) {
                NowPlayingEvent.PlayPause -> {
                    if (playback.nowPlaying.value?.isPlaying == true) controls.onPause() else controls.onPlay()
                }

                NowPlayingEvent.Previous -> {
                    controls.onPrevious()
                }

                NowPlayingEvent.Next -> {
                    controls.onNext()
                }

                NowPlayingEvent.Stop -> {
                    controls.onStop()
                }

                NowPlayingEvent.ChangeSpeed -> {
                    controls.onChangeSpeed()
                }

                NowPlayingEvent.Open -> {
                    // Stage 8.9: a song opens the vinyl player; the pill's host opens the chat otherwise.
                    playback.openMusicPlayer()
                }
            }
        }

        private companion object {
            /** Keeps the state across a configuration change. */
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }

/** The pill's state for what plays: its two lines, and speech's speed. */
private fun NowPlaying.toState(): NowPlayingState {
    val lines = lines()
    return NowPlayingState(
        chatId = chatId,
        messageId = messageId,
        pill =
            NowPlayingPill(
                title = lines.title,
                subtitle = lines.subtitle,
                isPlaying = isPlaying,
                hasPrevious = hasPrevious,
                hasNext = hasNext,
                speed =
                    if (kind == NowPlaying.Kind.Song) {
                        null
                    } else {
                        PlaybackSpeed.entries.firstOrNull { it.factor == speed } ?: PlaybackSpeed.Normal
                    },
            ),
        progress = progress,
        isSong = kind == NowPlaying.Kind.Song,
    )
}

package dev.kyralabs.pingogram.feature.chat.ui.nowplaying

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.repository.MusicFavourite
import dev.kyralabs.pingogram.core.domain.repository.MusicPlayMode
import dev.kyralabs.pingogram.core.ui.music.MusicPlayerRequests
import dev.kyralabs.pingogram.core.ui.music.MusicPlayerTrack
import dev.kyralabs.pingogram.core.ui.music.MusicVinylPlayer
import dev.kyralabs.pingogram.feature.chat.ui.ChatPlayback
import dev.kyralabs.pingogram.feature.chat.ui.player.NowPlaying
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Stage 8.9: the full-screen vinyl player over the whole app, shown while [ChatPlayback.musicOpen] — a song
 * tapped in a chat, the pill's title, or a favourite. Closing it leaves the music playing; the pill and the
 * media notification keep controlling it.
 */
@Composable
fun MusicPlayerHost(
    modifier: Modifier = Modifier,
    viewModel: MusicPlayerViewModel = hiltViewModel(),
) {
    val open by viewModel.open.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.notice.collect { snackbar.showSnackbar(it) }
    }
    BackHandler(enabled = open) { viewModel.close() }
    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = open && state != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            state?.let { current ->
                MusicVinylPlayer(
                    title = current.title,
                    performer = current.performer,
                    coverFileId = current.coverFileId,
                    isPlaying = current.isPlaying,
                    isFavourite = current.isFavourite,
                    progress = current.progress,
                    durationSeconds = (current.durationMillis / 1000).toInt(),
                    mode = current.mode,
                    queue = current.queue,
                    favourites = current.favouriteTracks,
                    onClose = viewModel::close,
                    onPlayPause = viewModel::playPause,
                    onPrevious = viewModel::previous,
                    onNext = viewModel::next,
                    onSeek = viewModel::seek,
                    onCycleMode = viewModel::cycleMode,
                    onToggleFavourite = viewModel::toggleFavourite,
                    onPlayQueue = viewModel::playQueue,
                    onPlayFavourite = viewModel::playFavourite,
                    onRemoveFavourite = viewModel::removeFavourite,
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

internal data class MusicPlayerState(
    val title: String,
    val performer: String,
    val coverFileId: Int?,
    val isPlaying: Boolean,
    val isFavourite: Boolean,
    val progress: () -> Float,
    val durationMillis: Long,
    val mode: MusicPlayMode,
    val queue: List<MusicPlayerTrack>,
    val favouriteTracks: List<MusicPlayerTrack>,
    val favourites: List<MusicFavourite>,
)

@HiltViewModel
class MusicPlayerViewModel
    @Inject
    internal constructor(
        private val playback: ChatPlayback,
    ) : ViewModel() {
        internal val open: StateFlow<Boolean> = playback.musicOpen

        init {
            viewModelScope.launch {
                MusicPlayerRequests.requests.collect { (chatId, messageId) ->
                    playback.playMusicMessage(chatId, messageId)
                }
            }
        }
        internal val notice = playback.musicNotice

        internal val state: StateFlow<MusicPlayerState?> =
            combine(
                playback.nowPlaying,
                playback.queue,
                playback.mode,
                playback.favourites,
            ) { now, queue, mode, favourites ->
                now?.takeIf { it.kind == NowPlaying.Kind.Song }?.let { song ->
                    MusicPlayerState(
                        title = song.title.orEmpty(),
                        performer = song.performer.orEmpty(),
                        coverFileId = song.coverFileId,
                        isPlaying = song.isPlaying,
                        isFavourite =
                            favourites.any { it.chatId == song.chatId && it.messageId == song.messageId },
                        progress = song.progress,
                        durationMillis = song.durationMillis,
                        mode = mode,
                        queue =
                            queue.map { message ->
                                val audio = (message.content as? MessageContent.Audio)?.audio
                                MusicPlayerTrack(
                                    key = "q-${message.chatId}-${message.id}",
                                    title = audio?.title?.ifBlank { audio.fileName }.orEmpty(),
                                    performer = audio?.performer.orEmpty(),
                                    durationSeconds = audio?.duration ?: 0,
                                    coverFileId = audio?.albumCoverThumbnail?.file?.id,
                                    isCurrent = message.id == song.messageId && message.chatId == song.chatId,
                                )
                            },
                        favouriteTracks =
                            favourites.map { favourite ->
                                MusicPlayerTrack(
                                    key = "f-${favourite.chatId}-${favourite.messageId}",
                                    title = favourite.title,
                                    performer = favourite.performer,
                                    durationSeconds = favourite.durationSeconds,
                                    coverFileId = favourite.coverFileId,
                                    isCurrent =
                                        favourite.chatId == song.chatId &&
                                            favourite.messageId == song.messageId,
                                )
                            },
                        favourites = favourites,
                    )
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

        internal fun close() = playback.closeMusicPlayer()

        internal fun playPause() {
            if (playback.nowPlaying.value?.isPlaying == true) {
                playback.remote.onPause()
            } else {
                playback.remote.onPlay()
            }
        }

        internal fun previous() = playback.remote.onPrevious()

        internal fun next() = playback.remote.onNext()

        internal fun seek(fraction: Float) {
            val duration = playback.nowPlaying.value?.durationMillis ?: return
            playback.remote.onSeek((fraction * duration).toLong())
        }

        internal fun cycleMode() = playback.cycleMode()

        internal fun toggleFavourite() = playback.toggleFavouriteCurrent()

        internal fun playQueue(index: Int) = playback.playQueueIndex(index)

        internal fun playFavourite(index: Int) {
            state.value?.favourites?.getOrNull(index)?.let(playback::playFavourite)
        }

        internal fun removeFavourite(index: Int) {
            state.value?.favourites?.getOrNull(index)?.let(playback::removeFavourite)
        }
    }

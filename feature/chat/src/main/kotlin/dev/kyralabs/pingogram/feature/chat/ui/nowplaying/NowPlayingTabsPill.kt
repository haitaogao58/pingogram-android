package dev.kyralabs.pingogram.feature.chat.ui.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.component.isCompactWindow
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * The player pill on the tabs (NA-01, `docs/DESIGN_SYSTEM.md` §6 "Player pill"), for the app's shell to place above
 * the floating navigation bar or at the bottom of a pane: what plays, from any chat, while [visible]. It grows up from
 * its bottom and shrinks back down on the motion scheme's default spatial spring, `spacing.small` above what is below
 * it; its place gives it its margin at the sides ([modifier]). [onHeight] hears the height it takes meanwhile, in
 * pixels, for the tabs' content to clear it. Its two lines go to [onOpen] with the chat and the message. It shows
 * Previous if [previous]: a pane as narrow as a phone in portrait passes false, as a compact window does.
 */
@Composable
fun NowPlayingTabsPill(
    visible: Boolean,
    onOpen: (chatId: Long, messageId: Long) -> Unit,
    onHeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
    previous: Boolean = !isCompactWindow(),
) {
    val viewModel: NowPlayingViewModel = hiltViewModel()
    val playing by viewModel.state.collectAsStateWithLifecycle()
    TabsPill(playing.takeIf { visible }, viewModel::onEvent, onOpen, onHeight, modifier, previous)
}

/** The tabs' pill of what [playing] says plays; null shows none, shrinking away as the last one. */
@Composable
internal fun TabsPill(
    playing: NowPlayingState?,
    onEvent: (NowPlayingEvent) -> Unit,
    onOpen: (chatId: Long, messageId: Long) -> Unit,
    onHeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
    previous: Boolean = !isCompactWindow(),
) {
    val last = remember { mutableStateOf(playing) }
    SideEffect { if (playing != null) last.value = playing }
    val shown = playing ?: last.value
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = playing != null,
        modifier = modifier.onSizeChanged { onHeight(it.height) },
        enter = expandVertically(motion.defaultSpatialSpec(), Alignment.Bottom) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec(), Alignment.Bottom) + fadeOut(motion.fastEffectsSpec()),
    ) {
        shown?.let { state ->
            NowPlayingBar(
                pill = state.pill,
                progress = state.progress,
                onEvent = { event ->
                    if (event == NowPlayingEvent.Open && !state.isSong) onOpen(state.chatId, state.messageId)
                    onEvent(event)
                },
                modifier = Modifier.padding(bottom = MaterialTheme.spacing.small),
                previous = previous,
            )
        }
    }
}

/**
 * The tabs' pill with a sample voice message playing, for the app shell's goldens and previews, which have no player
 * to play one: [NowPlayingTabsPill] as it shows one while [visible], telling [onHeight] the pixels it takes, with
 * Previous if [previous].
 */
@Composable
fun NowPlayingTabsPillSample(
    visible: Boolean,
    onHeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
    previous: Boolean = !isCompactWindow(),
) {
    TabsPill(SampleVoice.takeIf { visible }, onEvent = {}, onOpen = { _, _ -> }, onHeight, modifier, previous)
}

/** How far the sample voice message played. */
private const val SAMPLE_PROGRESS = 0.4f

private val SampleVoice =
    NowPlayingState(chatId = 0, messageId = 0, NowPlayingSamples.voice, progress = { SAMPLE_PROGRESS })

package dev.kyralabs.pingogram.feature.chat.ui.nowplaying


import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.domain.repository.PlaybackSpeed
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.core.ui.component.isCompactWindow
import dev.kyralabs.pingogram.core.ui.glass.GlassProgressRing
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatGlassIconButton
import dev.kyralabs.pingogram.feature.chat.ui.chatGlass
import dev.kyralabs.pingogram.feature.chat.ui.content.SpeedChip

/**
 * The player pill (NA-01) of the voice message, round video message or song in the player while its message is not on
 * the screen, styled as Listen to posts' bar: a tonal strip on `surfaceContainerHigh` with `large` corners. Play or
 * Pause leads on a tonal icon button that morphs as it is pressed, ringed by how far it played, which reads [progress]
 * (0–1) in the draw phase only, so playing recomposes nothing; then [NowPlayingPill.title] in `labelLarge` over
 * [NowPlayingPill.subtitle] in `bodySmall`, which open the chat at the message; the speed chip of speech; Previous
 * if [previous] (from medium width on: compact windows and panes as narrow keep it in the media controls only), Next
 * and Stop as icon buttons, Previous
 * and Next disabled where the chat has none, left to right in every language. From 150% font size on, the
 * controls after the titles take a row of their own, so that the titles keep the width. Screen readers hear a pane,
 * "Now playing", with its labelled buttons.
 */
@Composable
internal fun NowPlayingBar(
    pill: NowPlayingPill,
    progress: () -> Float,
    onEvent: (NowPlayingEvent) -> Unit,
    modifier: Modifier = Modifier,
    // Phones in portrait leave the titles too little width for Previous, which the media controls keep.
    previous: Boolean = !isCompactWindow(),
) {
    val pane = stringResource(R.string.now_playing_pane)
    val stacked = LocalDensity.current.fontScale >= STACKED_FONT_SCALE
    Column(
        modifier
            .fillMaxWidth()
            // Liquid glass (stage 2): the now-playing bar refracts the messages behind it.
            .chatGlass(
                shape = MaterialTheme.shapes.large,
                tint = GlassTint.Surface,
            )
            .semantics { paneTitle = pane }
            .padding(start = MaterialTheme.spacing.small),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlayPause(pill.isPlaying, progress) { onEvent(NowPlayingEvent.PlayPause) }
            Titles(pill, Modifier.weight(1f)) { onEvent(NowPlayingEvent.Open) }
            if (!stacked) Controls(pill, previous, onEvent)
        }
        if (stacked) {
            Row(
                Modifier.align(Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) { Controls(pill, previous, onEvent) }
        }
    }
}

/** Play or Pause on a tonal button, in a ring of how far it played. */
@Composable
private fun PlayPause(
    isPlaying: Boolean,
    progress: () -> Float,
    onClick: () -> Unit,
) {
    Box(contentAlignment = Alignment.Center) {
        ChatGlassIconButton(onClick = onClick) {
            Icon(
                painterResource(if (isPlaying) UiR.drawable.ic_pause_filled else UiR.drawable.ic_play_arrow_filled),
                contentDescription =
                    stringResource(if (isPlaying) R.string.now_playing_pause else R.string.now_playing_play),
            )
        }
        GlassProgressRing(progress = progress, modifier = Modifier.matchParentSize())
    }
}

/** Who sent it and where, or the song and its performer: a tap opens the chat at the message. */
@Composable
private fun Titles(
    pill: NowPlayingPill,
    modifier: Modifier,
    onOpen: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    Column(
        modifier
            .clickable(onClickLabel = stringResource(R.string.now_playing_open), onClick = onOpen)
            .padding(horizontal = spacing.medium, vertical = spacing.small),
    ) {
        Text(
            text = pill.title.resolve(),
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge,
        )
        // Stage 9.5: the subtitle line always occupies its height,
        // so a track with a performer and one without (or voice vs
        // song) cannot change the pill height and shove the chat.
        Text(
            text = pill.subtitle?.resolve() ?: " ",
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** The speed chip of speech, then Previous if [previous] and Next, left to right in every language, and Stop. */
@Composable
private fun Controls(
    pill: NowPlayingPill,
    previous: Boolean,
    onEvent: (NowPlayingEvent) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    pill.speed?.let { speed ->
        SpeedChip(
            visible = true,
            speed = speed,
            onChange = { onEvent(NowPlayingEvent.ChangeSpeed) },
            containerColor = colors.secondaryContainer,
            contentColor = colors.onSecondaryContainer,
        )
    }
    // Playback controls keep their order in right-to-left languages, as the media's time runs left to right.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row {
            if (previous) {
                PillButton(UiR.drawable.ic_skip_previous_filled, R.string.now_playing_previous, pill.hasPrevious) {
                    onEvent(NowPlayingEvent.Previous)
                }
            }
            PillButton(UiR.drawable.ic_skip_next_filled, R.string.now_playing_next, pill.hasNext) {
                onEvent(NowPlayingEvent.Next)
            }
        }
    }
    PillButton(UiR.drawable.ic_close, R.string.now_playing_stop) { onEvent(NowPlayingEvent.Stop) }
}

@Composable
private fun PillButton(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    ChatGlassIconButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(icon), contentDescription = stringResource(label))
    }
}

/** The font scale from which the controls take a row of their own. */
private const val STACKED_FONT_SCALE = 1.5f

/** Sample pills for previews and goldens. */
internal object NowPlayingSamples {
    val voice =
        NowPlayingPill(
            title = UiText.Plain("Ada Lovelace"),
            subtitle = UiText.Plain("Analytical Engine club"),
            isPlaying = true,
            hasPrevious = true,
            hasNext = true,
            speed = PlaybackSpeed.Faster,
        )
    val song =
        NowPlayingPill(
            title = UiText.Plain("Moonlight Sonata"),
            subtitle = UiText.Plain("Ludwig van Beethoven"),
            isPlaying = false,
            hasPrevious = true,
            hasNext = false,
            speed = null,
        )
}

@PingogramPreviews
@Composable
private fun NowPlayingBarVoicePreview() {
    PingogramPreview { NowPlayingBar(NowPlayingSamples.voice, progress = { 0.4f }, onEvent = {}) }
}

@PingogramPreviews
@Composable
private fun NowPlayingBarSongPreview() {
    PingogramPreview { NowPlayingBar(NowPlayingSamples.song, progress = { 0.75f }, onEvent = {}) }
}

package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassProgressBar

/**
 * The slider's track with what is buffered drawn over its inactive part.
 * Stage 9.4: the track is the shared liquid-glass progress bar
 * (canonical-glass capsule, glowing played fill, buffered segment at
 * lower alpha), read in composition so only the bar recomposes.
 */
@Composable
internal fun BufferedTrack(
    state: SliderState,
    buffered: () -> Float,
) {
    GlassProgressBar(
        progress = { state.value.coerceIn(0f, 1f) },
        buffered = buffered,
        height = 12.dp,
    )
}

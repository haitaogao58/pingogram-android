package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialLoadingIndicator as LoadingIndicator
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused

/**
 * Material 3 Expressive's indeterminate [LoadingIndicator], held still while the animations around it are paused
 * ([LocalAnimationsPaused]): a determinate one at a set progress takes its place, so it neither morphs nor leaves a
 * gap, and it morphs again once they go on.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PausableLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = LoadingIndicatorDefaults.indicatorColor,
) {
    if (animationsPaused()) {
        LoadingIndicator(progress = HeldProgress, modifier = modifier, color = color)
    } else {
        LoadingIndicator(modifier = modifier, color = color)
    }
}

/**
 * Material 3 Expressive's indeterminate [CircularWavyProgressIndicator], held still while the animations around it are
 * paused ([LocalAnimationsPaused]): a flat determinate arc takes its place, and it turns again once they go on.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PausableCircularWavyProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = WavyProgressIndicatorDefaults.indicatorColor,
    trackColor: Color = WavyProgressIndicatorDefaults.trackColor,
) {
    if (animationsPaused()) {
        CircularWavyProgressIndicator(
            progress = HeldProgress,
            modifier = modifier,
            color = color,
            trackColor = trackColor,
            amplitude = Flat,
        )
    } else {
        CircularWavyProgressIndicator(modifier = modifier, color = color, trackColor = trackColor)
    }
}

/** Whether the animations around the caller are paused, read through a derived state: a pause recomposes it alone. */
@Composable
private fun animationsPaused(): Boolean {
    val paused = LocalAnimationsPaused.current
    return remember(paused) { derivedStateOf(paused) }.value
}

/** Where a held indicator stands: a quarter, a shape and an arc that read as an indicator, not as done or empty. */
private val HeldProgress: () -> Float = { 0.25f }

private val Flat: (Float) -> Float = { 0f }

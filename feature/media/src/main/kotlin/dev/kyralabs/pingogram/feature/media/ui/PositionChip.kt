package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * "3 of 120" on a liquid-glass pill (stage 6.1: Half-tier refraction of the recorded page,
 * canonical TopBar tint), `labelLarge` with tabular figures, a chip's height
 * (`FilterChipDefaults.Height`), so it reads as a counter over any photo.
 */
@Composable
internal fun PositionChip(text: String) {
    val onOverlay = MaterialTheme.pingogramColors.onMediaOverlay
    Text(
        text = text,
        modifier =
            Modifier
                .padding(end = MaterialTheme.spacing.small)
                .canonicalGlass(shape = CircleShape, tint = GlassTint.TopBar, sampling = GlassSampling.Half)
                .heightIn(min = FilterChipDefaults.Height)
                .wrapContentHeight()
                .padding(horizontal = MaterialTheme.spacing.medium),
        color = onOverlay,
        maxLines = 1,
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
    )
}


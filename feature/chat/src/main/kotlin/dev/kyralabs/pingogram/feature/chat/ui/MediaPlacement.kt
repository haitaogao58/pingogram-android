package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntRect

/**
 * Where a media bubble's media lies, in the bubble's pixels, as its layout last placed it.
 * Snapshot state read in the draw phase, so a change redraws the bubble only.
 *
 * Stage 5.1: the flat container painted around the media (`backgroundAroundMedia`,
 * alpha 0.88, no refraction) is gone — media bubbles take the same liquid-glass
 * surface as text bubbles, so nothing paints around the placement any more; the
 * placement itself stays for the layout.
 */
@Stable
internal class MediaPlacement {
    var rect by mutableStateOf(IntRect.Zero)
}

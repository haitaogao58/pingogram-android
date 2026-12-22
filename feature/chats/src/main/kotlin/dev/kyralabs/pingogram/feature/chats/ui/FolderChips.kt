package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The folder tabs' colors and chip shapes (FolderTabs, docs/DESIGN_SYSTEM.md §13.3).

/**
 * The tabs' colors in the floating bar, as the floating navigation bar's tabs (`docs/DESIGN_SYSTEM.md` §13.3): the
 * chips at rest without a container, their labels in `onSurfaceVariant` on the bar's `surfaceContainerHigh`, the
 * selected chip a tinted pill, `secondaryContainer` / `onSecondaryContainer`.
 */
@Composable
internal fun folderButtonColors(): ToggleButtonColors {
    val scheme = MaterialTheme.colorScheme
    return ToggleButtonDefaults.colors(
        containerColor = Color.Transparent,
        // Stage 4.3: onSurface (was onSurfaceVariant) — unselected
        // labels over the glass shell were low-contrast in the
        // owner's recording.
        contentColor = scheme.onSurface,
        // Stage 1: transparent — the selected chip's container is the liquid-glass pill drawn
        // behind it (FolderButton), translucent and refracting, not solid lavender.
        // Stage 4.2b check: unselected containerColor above is likewise transparent, so no
        // second tint layer ever covers the glass, checked or not.
        checkedContainerColor = Color.Transparent,
        checkedContentColor = scheme.onSecondaryContainer,
    )
}

/**
 * The folder chips (`docs/DESIGN_SYSTEM.md` §13.3): apart rather than connected, at rest with the shape scale's
 * `small` corners, which shape the pressed state of a chip without a container, the selected one a full pill, morphing
 * on press.
 */
@Composable
internal fun chipShapes(): ToggleButtonShapes =
    ToggleButtonShapes(
        shape = MaterialTheme.shapes.small,
        pressedShape = MaterialTheme.shapes.extraSmall,
        checkedShape = CircleShape,
    )

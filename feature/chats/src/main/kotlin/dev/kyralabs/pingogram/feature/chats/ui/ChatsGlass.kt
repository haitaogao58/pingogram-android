package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical
import dev.kyralabs.pingogram.core.ui.glass.GlassIconButton
import dev.kyralabs.pingogram.core.ui.glass.liquidGlass

// Liquid glass for global search and the New chat screen (stage 2): the search field is a glass
// capsule, the selected tab a glass pill, rows glass cards and back a glass circle, all sampling
// the content behind them through the app backdrop, in the bottom bar's glass material with a
// readable tint (stage 1.2: thin near-white glass on a flat light background reads as nothing).

/** A glass surface of the search / New chat screens: clipped to [shape], refracting the backdrop. */
@Composable
internal fun Modifier.chatsGlass(
    shape: Shape,
    tint: Color = GlassCanonical.surfaceTint(MaterialTheme.colorScheme),
    refractionScale: Float = GlassCanonical.REFRACTION_SCALE,
    // Search/new-chat surfaces float over the list: real refraction by
    // default; a surface that lands in page content passes false and
    // gets the translucent in-page glass instead.
    sampleBackdrop: Boolean = true,
    compactSample: Boolean = false,
): Modifier =
    clip(shape).liquidGlass(
        shape = shape,
        tint = tint,
        refractionScale = refractionScale,
        sampleBackdrop = sampleBackdrop,
        edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
        compactSample = compactSample,
    )

/** A round glass icon button of [size] centred in the standard 48 dp touch target. */
@Composable
internal fun ChatsGlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 40.dp,
    tint: Color = GlassCanonical.surfaceTint(MaterialTheme.colorScheme),
    contentColor: Color = Color.Unspecified,
    // Header/search circles float: real refraction at compact sampling.
    // A button inside a list row passes false (translucent in-page glass).
    sampleBackdrop: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.size(48.dp), contentAlignment = Alignment.Center) {
        GlassIconButton(
            onClick = onClick,
            enabled = enabled,
            size = size,
            tint = tint,
            contentColor = contentColor,
            shape = CircleShape,
            sampleBackdrop = sampleBackdrop,
            edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
            compactSample = true,
            content = content,
        )
    }
}

package dev.kyralabs.pingogram.feature.chat.ui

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
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass

// Liquid glass for the conversation (stage 2): every button and floating surface of the chat page is
// glass, sampling the messages scrolling behind it through the app backdrop (LocalGlassBackdrop).
// Surfaces in a separate window (bottom sheets, dropdown popups) cannot sample that backdrop, so
// they pass sampleBackdrop = false and get the translucent tint + highlight fallback instead.
//
// Tints are deliberately readable (stage 1.2 lesson: thin near-white glass on a flat light
// background reads as nothing): secondaryContainer at a real alpha, so the silhouette shows on the
// sheet and over the wallpaper while the refraction still bends what is behind.

/** The chat page's glass surface: clipped to [shape], refracting the backdrop unless [sampleBackdrop] is off. */
@Composable
internal fun Modifier.chatGlass(
    shape: Shape,
    tint: Color = GlassCanonical.surfaceTint(MaterialTheme.colorScheme),
    sampleBackdrop: Boolean = true,
    refractionScale: Float = 1f,
): Modifier =
    clip(shape).canonicalGlass(
        shape = shape,
        tint = tint,
        sampleBackdrop = sampleBackdrop,
        refractionScale = refractionScale,
    )

/**
 * A round glass icon button of [size] centred in the standard 48 dp touch target, so replacing a
 * Material icon button with glass moves nothing around it. [tint] defaults to the chat glass tint.
 */
@Composable
internal fun ChatGlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 40.dp,
    tint: Color = GlassCanonical.surfaceTint(MaterialTheme.colorScheme),
    contentColor: Color = Color.Unspecified,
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
            content = content,
        )
    }
}

/**
 * A message bubble on the canonical glass entry (stage 4.2): the bar's
 * own material, only the shape and the bubble's semantic container tint
 * differ. [sampleBackdrop] stays off — a scrolling list of per-bubble
 * lenses would drop frames — so the bubble is the bar's surface recipe
 * (thin tint, sheen, highlight rim on the exact outline) with no grey
 * outline stroke and no hand-drawn fake highlight.
 */
@Composable
internal fun Modifier.chatGlassBubble(
    container: Color,
    shape: Shape,
): Modifier =
    canonicalGlass(
        shape = shape,
        tint = container.copy(alpha = container.alpha * BUBBLE_ALPHA),
        sampleBackdrop = false,
    )

/** How opaque a bubble's container stays: translucent glass, still readable over a wallpaper. */
private const val BUBBLE_ALPHA = 0.86f

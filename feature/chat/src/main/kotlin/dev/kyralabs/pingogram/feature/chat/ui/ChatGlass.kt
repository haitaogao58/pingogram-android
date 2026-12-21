package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical
import dev.kyralabs.pingogram.core.ui.glass.GlassIconButton
import dev.kyralabs.pingogram.core.ui.glass.liquidGlass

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
    // Small floating pills/circles pass true for half-resolution
    // sampling; the composer and other large capsules keep canonical.
    compactSample: Boolean = false,
): Modifier =
    clip(shape).liquidGlass(
        shape = shape,
        tint = tint,
        sampleBackdrop = sampleBackdrop,
        refractionScale = refractionScale,
        // Independent-window surfaces (sheets/menus, sampleBackdrop =
        // false) get the in-page edge so the silhouette reads over the
        // scrim; refracting floaters keep the canonical white rim only.
        edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
        compactSample = compactSample,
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
            edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
            compactSample = true,
            content = content,
        )
    }
}

/**
 * A message bubble's glass feel without per-bubble refraction (a scrolling list of drawBackdrop
 * surfaces would drop frames): the bubble's [container] colour at a translucent alpha so the
 * wallpaper and sheet show through a little, a top sheen, and a bright rim with a soft outline
 * under it. Drawn once per bubble in its draw phase, cached by size and shape.
 */
@Composable
internal fun Modifier.chatGlassBubble(
    container: Color,
    shape: Shape,
): Modifier {
    val edge = MaterialTheme.colorScheme.outline
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path =
            Path().apply {
                when (outline) {
                    is Outline.Rectangle -> addRect(outline.rect)
                    is Outline.Rounded -> addRoundRect(outline.roundRect)
                    is Outline.Generic -> addPath(outline.path)
                }
            }
        val sheen =
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.16f),
                0.4f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.05f),
            )
        onDrawBehind {
            clipPath(path) {
                drawRect(container.copy(alpha = container.alpha * BUBBLE_ALPHA))
                drawRect(sheen)
            }
            // The rim: a white highlight just inside the edge, over a whisper of outline so the
            // bubble keeps its silhouette on a near-white sheet.
            drawPath(path, edge.copy(alpha = 0.22f), style = Stroke(width = 1.dp.toPx()))
            drawPath(
                path,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.65f),
                        Color.White.copy(alpha = 0.18f),
                        Color.White.copy(alpha = 0.45f),
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
}

/** How opaque a bubble's container stays: translucent glass, still readable over a wallpaper. */
private const val BUBBLE_ALPHA = 0.86f

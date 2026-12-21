package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassIconButton
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass

// Liquid glass for global search and the New chat screen (stage 2): the search field is a glass
// capsule, the selected tab a glass pill, rows glass cards and back a glass circle, all sampling
// the content behind them through the app backdrop, in the bottom bar's glass material.
//
// Stage 4.2b: tint is a semantic GlassTint role and sampling a GlassSampling tier (Half by
// default for this floating chrome); no raw colour, alpha or refraction scale crosses here.

/** A glass surface of the search / New chat screens: clipped to [shape], refracting the backdrop. */
@Composable
internal fun Modifier.chatsGlass(
    shape: Shape,
    tint: GlassTint = GlassTint.Surface,
    sampling: GlassSampling = GlassSampling.Half,
): Modifier =
    clip(shape).canonicalGlass(shape = shape, tint = tint, sampling = sampling)

/** A round glass icon button of [size] centred in the standard 48 dp touch target. */
@Composable
internal fun ChatsGlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 40.dp,
    tint: GlassTint = GlassTint.Surface,
    contentColor: Color = Color.Unspecified,
    sampling: GlassSampling = GlassSampling.Half,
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
            sampling = sampling,
            content = content,
        )
    }
}

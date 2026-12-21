package dev.kyralabs.pingogram.core.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Stage 4.1: the floating selection/viewer toolbars are liquid glass, like
 * the navigation bar — one glass pill refracting what scrolls behind it
 * (canonical thin tint, highlight rim, sheen), never an opaque vibrant
 * container reading as a mask over the content. The Material
 * HorizontalFloatingToolbar still lays the actions out; its container is
 * transparent over this pill.
 *
 * [sampleBackdrop] is on where the caller sits outside a recorded content
 * layer (chat list, conversation). Where no recording of what is behind
 * exists (media viewer over the photo), it is off and the pill is the
 * translucent fallback: a thin tint the photo still shows through, with
 * the same rim and sheen — never opaque.
 */
@Composable
fun Modifier.glassToolbarPill(
    sampleBackdrop: Boolean = true,
    tint: Color = Color.Unspecified,
): Modifier {
    val shape = RoundedCornerShape(50)
    return clip(shape).liquidGlass(
        shape = shape,
        tint = if (tint == Color.Unspecified) {
            GlassCanonical.surfaceTint(MaterialTheme.colorScheme)
        } else {
            tint
        },
        sampleBackdrop = sampleBackdrop,
        edgeAlpha = 0.35f,
    )
}

/**
 * One action on a glass toolbar pill: the icon itself on the glass, no
 * second flat disc under it. The press still squashes like every glass
 * button (droplet scale + inner shadow), the touch target stays 48 dp,
 * and [contentColor] carries semantics such as `error` for delete.
 */
@Composable
fun GlassToolbarIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentColor: Color = Color.Unspecified,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.size(48.dp), contentAlignment = Alignment.Center) {
        GlassIconButton(
            onClick = onClick,
            enabled = enabled,
            size = 42.dp,
            tint = Color.Transparent,
            contentColor = contentColor,
            // The pill already refracts the backdrop; the button does not
            // sample it a second time through its own disc.
            sampleBackdrop = false,
            content = content,
        )
    }
}

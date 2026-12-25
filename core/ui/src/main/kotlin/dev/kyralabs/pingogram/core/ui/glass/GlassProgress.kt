package dev.kyralabs.pingogram.core.ui.glass

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Stage 9.4 (owner: 所有可以滑动的进度条包括不可以滑动的进度条都要加上
 * 液态玻璃的那种效果，还有进度条上面的圆形拖动按钮也需要): the one
 * liquid-glass progress bar for non-draggable progress (media, audio,
 * downloads, catch-up). The track is a canonical-glass capsule (thin
 * tint, true refraction, zero stroke — the floating bar's recipe), the
 * played part a glowing fill inside it, and the round knob at the fill
 * end a glass disc (stage 9.3 disc rule: no white ring on small discs).
 * Draggable bars are [GlassSlider] / GlassMaterialSlider, which share
 * this track-and-disc look.
 *
 * [progress] and [buffered] are lambdas so callers can pass snapshot
 * readers; only this bar recomposes as they move.
 */
@Composable
fun GlassProgressBar(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    buffered: (() -> Float)? = null,
    height: Dp = 8.dp,
    fillColor: Color = Color.Unspecified,
    showKnob: Boolean = false,
) {
    val fill = if (fillColor == Color.Unspecified) MaterialTheme.colorScheme.primary else fillColor
    val fraction = progress().coerceIn(0f, 1f)
    val bufferedFraction = buffered?.invoke()?.coerceIn(0f, 1f) ?: 0f
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().height(maxOf(height, if (showKnob) 20.dp else height)),
        contentAlignment = Alignment.CenterStart,
    ) {
        val trackWidth = maxWidth
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(50))
                .canonicalGlass(shape = RoundedCornerShape(50), sampling = GlassSampling.Fallback),
        ) {
            if (bufferedFraction > fraction) {
                Box(
                    Modifier
                        .fillMaxWidth(bufferedFraction)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(fill.copy(alpha = 0.35f)),
                )
            }
            if (fraction > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                listOf(fill.copy(alpha = 0.85f), fill.copy(alpha = 0.95f)),
                            ),
                        ),
                )
            }
        }
        if (showKnob) {
            Box(
                Modifier
                    .offset(x = (trackWidth * fraction - 10.dp).coerceIn(0.dp, trackWidth - 20.dp))
                    .size(20.dp)
                    .clip(CircleShape)
                    .canonicalGlass(
                        shape = CircleShape,
                        tint = GlassTint.Selected,
                        sampling = GlassSampling.Fallback,
                    ),
            )
        }
    }
}

/**
 * Stage 9.4: the round counterpart — a glass disc with the progress arc
 * drawn over it (download rings, now-playing ring). The disc is
 * canonical glass with the stage 9.3 small-disc rim, so no white ring;
 * the arc keeps the caller's accent/track colours.
 */
@Composable
fun GlassProgressRing(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    trackColor: Color = Color.Unspecified,
    strokeWidth: Dp = 3.dp,
) {
    val arc = if (color == Color.Unspecified) MaterialTheme.colorScheme.primary else color
    val track = if (trackColor == Color.Unspecified) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    } else {
        trackColor
    }
    Box(modifier.clip(CircleShape).canonicalGlass(shape = CircleShape, sampling = GlassSampling.Fallback)) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            val sweep = 360f * progress().coerceIn(0f, 1f)
            if (sweep > 0f) {
                drawArc(
                    color = arc,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
    }
}

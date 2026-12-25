package dev.kyralabs.pingogram.core.ui.glass

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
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
    // Stage 9.5 (owner: 界面乱跳的比较多，就是整体界面……都有进度条):
    // the bar used to read progress in composition and lay the fill
    // and knob out by fraction, so every playback tick recomposed and
    // re-laid-out the bar — and toggling the knob (video scrub start)
    // changed the container height 6dp -> 20dp, shoving the chrome
    // around it. Now the container height is fixed whether the knob
    // shows or not, the fill is painted in the draw phase and the
    // knob moved in the layer phase: a progress tick redraws this
    // bar only and never touches layout.
    var widthPx by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(maxOf(height, 20.dp))
            .onSizeChanged { widthPx = it.width.toFloat() },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(50))
                .canonicalGlass(shape = RoundedCornerShape(50), sampling = GlassSampling.Fallback)
                .drawWithContent {
                    drawContent()
                    val fraction = progress().coerceIn(0f, 1f)
                    val bufferedFraction = buffered?.invoke()?.coerceIn(0f, 1f) ?: 0f
                    if (bufferedFraction > fraction) {
                        drawRect(
                            color = fill.copy(alpha = 0.35f),
                            size = Size(size.width * bufferedFraction, size.height),
                        )
                    }
                    if (fraction > 0f) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                listOf(fill.copy(alpha = 0.85f), fill.copy(alpha = 0.95f)),
                            ),
                            size = Size(size.width * fraction, size.height),
                        )
                    }
                },
        )
        Box(
            Modifier
                .size(20.dp)
                .graphicsLayer {
                    val fraction = progress().coerceIn(0f, 1f)
                    val knobPx = 20.dp.toPx()
                    translationX = (widthPx * fraction - knobPx / 2f)
                        .coerceIn(0f, (widthPx - knobPx).coerceAtLeast(0f))
                    alpha = if (showKnob) 1f else 0f
                }
                .clip(CircleShape)
                .canonicalGlass(
                    shape = CircleShape,
                    tint = GlassTint.Selected,
                    sampling = GlassSampling.Fallback,
                ),
        )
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

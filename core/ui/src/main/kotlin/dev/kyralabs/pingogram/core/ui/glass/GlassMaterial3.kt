package dev.kyralabs.pingogram.core.ui.glass

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator as MaterialLinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator as MaterialLoadingIndicator
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface as MaterialSurface
import androidx.compose.material3.Tab as MaterialTab
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon

/**
 * Stage 3.2 (owner: "所有组件都要玻璃", performance first): the classes the
 * stage 3.1 audit left out — [MaterialSurface] cards/panels, loading and
 * wavy progress indicators, [MaterialTab], [MaterialHorizontalDivider] —
 * join the glass pipeline through the same import-alias route, Material
 * names kept at the call sites.
 *
 * Performance contract: nothing here samples the backdrop. Every surface is
 * the cheap translucent fallback of [liquidGlass] (`sampleBackdrop = false`:
 * a tint rect whose alpha is scaled by the tint slider, the sheen gradient
 * and the highlight rim, all driven by the one [GlassParams] slider set),
 * never a per-card `drawBackdrop` lens. A list of cards or a screen of
 * loading indicators therefore costs a few rects and strokes per item, the
 * same order as the solid Material fill it replaces; only the floating bar
 * and the hand-placed floating controls refract for real.
 */

/** Base alpha of a glass [MaterialSurface] tint before the tint slider.
 * Stage 3.9 round 2: lowered from 0.55 (grey-plastic territory, cf.
 * [ROW_TINT_ALPHA] = 0.15 for rows). A surface is a panel/card above the
 * page, so it stays more solid than a row for text readability, but
 * 0.55 of solid surface hid the aurora entirely. Rollback: this constant. */
private const val SURFACE_TINT_ALPHA = 0.30f

/**
 * Dialog-grade surfaces (the caller asked for tonal elevation, e.g. an
 * `AlertDialogDefaults` container inside a `BasicAlertDialog`) keep the
 * dialog opacity of [GlassMaterialAlertDialog] so text stays readable over
 * the scrim; everything else is a translucent card/panel.
 */
private const val DIALOG_TINT_ALPHA = 0.82f

@Composable
private fun surfaceTint(color: Color, tonalElevation: Dp): Color {
    val base = if (color == Color.Unspecified) MaterialTheme.colorScheme.surface else color
    val cap = if (tonalElevation > 0.dp) DIALOG_TINT_ALPHA else SURFACE_TINT_ALPHA
    // A color the caller already made translucent (media overlay, a page
    // color) keeps its own alpha up to the cap; the tint slider then scales
    // it inside drawGlassSurface, as everywhere else.
    return base.copy(alpha = minOf(base.alpha, cap))
}

@Composable
private fun surfaceContentColor(color: Color, contentColor: Color): Color {
    if (contentColor != Color.Unspecified) return contentColor
    if (color == Color.Unspecified || color == Color.Transparent) return LocalContentColor.current
    val forColor = contentColorFor(color)
    return if (forColor == Color.Unspecified) LocalContentColor.current else forColor
}

/**
 * Glass [MaterialSurface]: the caller's semantic [color] becomes a
 * translucent tint of the same hue (alpha capped at [SURFACE_TINT_ALPHA],
 * then scaled by the tint slider), with the unified sheen/highlight rim.
 * The caller's [shape] is respected (search capsules, circles and segmented
 * corners are deliberate); a caller that named no shape gets the unified
 * [GlassRowShape] rounded rectangle, as the stage 3.1 rows and cards did.
 * Tonal elevation is dropped (the glass tint replaces the tonal
 * surface); an explicit shadow elevation is forwarded, since a caller
 * that asked for one used to have it silently swallowed. A
 * [Color.Transparent]
 * container stays transparent (no glass stacked on an already-glass or
 * deliberately invisible container).
 */
@Composable
fun GlassMaterialSurface(
    modifier: Modifier = Modifier,
    shape: Shape = GlassRowShape,
    color: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    content: @Composable () -> Unit,
) {
    MaterialSurface(
        modifier = modifier.glassSurface(shape, color, tonalElevation),
        shape = shape,
        color = Color.Transparent,
        contentColor = surfaceContentColor(color, contentColor),
        tonalElevation = 0.dp,
        shadowElevation = shadowElevation,
        border = border,
        content = content,
    )
}

/** Clickable glass [MaterialSurface]; see the plain overload. */
@Composable
fun GlassMaterialSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = GlassRowShape,
    color: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    MaterialSurface(
        onClick = onClick,
        modifier = modifier.glassSurface(shape, color, tonalElevation),
        enabled = enabled,
        shape = shape,
        color = Color.Transparent,
        contentColor = surfaceContentColor(color, contentColor),
        tonalElevation = 0.dp,
        shadowElevation = shadowElevation,
        border = border,
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
private fun Modifier.glassSurface(shape: Shape, color: Color, tonalElevation: Dp): Modifier =
    if (color == Color.Transparent) {
        this
    } else {
        clip(shape).liquidGlass(
            shape = shape,
            tint = surfaceTint(color, tonalElevation),
            sampleBackdrop = false,
            edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
        )
    }

/**
 * Glass loading indicator: the morphing polygon sits on a cheap glass disc
 * (translucent selected tint, sheen, highlight rim; no backdrop sampling).
 * The disc is sized by the indicator itself inside a centring [Box], so a
 * caller modifier that fills the width, pads, aligns, weights or animates
 * the item keeps its layout meaning and never stretches the disc; a caller
 * size still bounds the indicator exactly as before. The indicator's own
 * [color] is untouched (in-button indicators keep the button's content
 * color); the disc follows the tint/sheen/highlight sliders.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GlassMaterialLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = LoadingIndicatorDefaults.indicatorColor,
    polygons: List<RoundedPolygon> = LoadingIndicatorDefaults.IndeterminateIndicatorPolygons,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .clip(CircleShape)
                .liquidGlass(
                    shape = CircleShape,
                    tint = GlassCanonical.selectedTint(MaterialTheme.colorScheme),
                    sampleBackdrop = false,
                    edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
                ),
        ) {
            MaterialLoadingIndicator(color = color, polygons = polygons)
        }
    }
}

/** Determinate glass loading indicator; see the indeterminate overload. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GlassMaterialLoadingIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = LoadingIndicatorDefaults.indicatorColor,
    polygons: List<RoundedPolygon> = LoadingIndicatorDefaults.DeterminateIndicatorPolygons,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .clip(CircleShape)
                .liquidGlass(
                    shape = CircleShape,
                    tint = GlassCanonical.selectedTint(MaterialTheme.colorScheme),
                    sampleBackdrop = false,
                    edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
                ),
        ) {
            MaterialLoadingIndicator(progress = progress, color = color, polygons = polygons)
        }
    }
}

/**
 * Glass wavy progress: a cheap glass pill is drawn behind the wave within
 * the indicator's own bounds (no extra layout node, no backdrop sampling),
 * so fill/weight/padding/semantics modifiers keep their meaning. The wave
 * and track colors are the caller's (audio/checklist accents and the
 * recording meter's transparent track are semantics, not decoration); the
 * pill tint, sheen and highlight rim follow the glass sliders.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GlassMaterialLinearWavyProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = WavyProgressIndicatorDefaults.indicatorColor,
    trackColor: Color = WavyProgressIndicatorDefaults.trackColor,
    stroke: Stroke = WavyProgressIndicatorDefaults.linearIndicatorStroke,
    trackStroke: Stroke = WavyProgressIndicatorDefaults.linearTrackStroke,
    gapSize: Dp = WavyProgressIndicatorDefaults.LinearIndicatorTrackGapSize,
    stopSize: Dp = WavyProgressIndicatorDefaults.LinearTrackStopIndicatorSize,
    wavelength: Dp = WavyProgressIndicatorDefaults.LinearIndeterminateWavelength,
    waveSpeed: Dp = WavyProgressIndicatorDefaults.LinearIndeterminateWavelength,
) {
    MaterialLinearWavyProgressIndicator(
        modifier = modifier.glassProgressPill(),
        color = color,
        trackColor = trackColor,
        stroke = stroke,
        trackStroke = trackStroke,
        gapSize = gapSize,
        // Material's indeterminate overload has no stopSize; the wrapper
        // keeps the parameter so call sites compile unchanged.
        wavelength = wavelength,
        waveSpeed = waveSpeed,
    )
}

/** Determinate glass wavy progress; see the indeterminate overload. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GlassMaterialLinearWavyProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = WavyProgressIndicatorDefaults.indicatorColor,
    trackColor: Color = WavyProgressIndicatorDefaults.trackColor,
    stroke: Stroke = WavyProgressIndicatorDefaults.linearIndicatorStroke,
    trackStroke: Stroke = WavyProgressIndicatorDefaults.linearTrackStroke,
    gapSize: Dp = WavyProgressIndicatorDefaults.LinearIndicatorTrackGapSize,
    stopSize: Dp = WavyProgressIndicatorDefaults.LinearTrackStopIndicatorSize,
    amplitude: (Float) -> Float = WavyProgressIndicatorDefaults.indicatorAmplitude,
    wavelength: Dp = WavyProgressIndicatorDefaults.LinearDeterminateWavelength,
    waveSpeed: Dp = WavyProgressIndicatorDefaults.LinearDeterminateWavelength,
) {
    MaterialLinearWavyProgressIndicator(
        progress = progress,
        modifier = modifier.glassProgressPill(),
        color = color,
        trackColor = trackColor,
        stroke = stroke,
        trackStroke = trackStroke,
        gapSize = gapSize,
        stopSize = stopSize,
        amplitude = amplitude,
        wavelength = wavelength,
        waveSpeed = waveSpeed,
    )
}

@Composable
private fun Modifier.glassProgressPill(): Modifier {
    val shape = RoundedCornerShape(50)
    return clip(shape).liquidGlass(
        shape = shape,
        tint = MaterialTheme.colorScheme.surface.copy(alpha = ROW_TINT_ALPHA),
        sampleBackdrop = false,
        edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
    )
}

/**
 * Glass tab. The one production tab row (global search) already carries its
 * selected state as a glass pill indicator that follows the pager in the
 * layout phase; painting a second glass background on the selected tab
 * itself would double the tint, outline the whole tab slot instead of the
 * label, and jump discretely while the indicator slides. The tab therefore
 * passes through unchanged and the glass lives in the row's indicator,
 * which is where a tab's selected surface belongs.
 */
@Composable
fun GlassMaterialTab(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    text: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    selectedContentColor: Color = Color.Unspecified,
    unselectedContentColor: Color = Color.Unspecified,
    interactionSource: MutableInteractionSource? = null,
) {
    MaterialTab(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        text = text,
        icon = icon,
        selectedContentColor = selectedContentColor,
        unselectedContentColor = unselectedContentColor,
        interactionSource = interactionSource,
    )
}

/** Content-slot glass tab; see the text/icon overload. */
@Composable
fun GlassMaterialTab(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selectedContentColor: Color = Color.Unspecified,
    unselectedContentColor: Color = Color.Unspecified,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    MaterialTab(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        selectedContentColor = selectedContentColor,
        unselectedContentColor = unselectedContentColor,
        interactionSource = interactionSource,
        content = content,
    )
}

/**
 * Glass divider: the caller's line color at an alpha that follows the tint
 * slider (floored, so a functional divider never vanishes at tint 0), with
 * a sheen highlight that brightens towards the middle and follows the
 * sheen/highlight sliders. One rect and one gradient; no backdrop sampling,
 * no extra layout beyond the line's own height. A fully transparent color
 * stays invisible.
 */
@Composable
fun GlassMaterialHorizontalDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = DividerDefaults.Thickness,
    color: Color = DividerDefaults.color,
) {
    val params = GlassSettings.params
    Box(
        modifier
            .height(thickness)
            .drawBehind {
                if (color.alpha <= 0f) return@drawBehind
                val alphaFactor = (0.45f + 0.55f * params.tintScale).coerceIn(0.45f, 1f)
                drawRect(color.copy(alpha = color.alpha * alphaFactor))
                val sheenAlpha = (params.sheen + 0.10f * params.highlight).coerceIn(0f, 0.6f)
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0f),
                            Color.White.copy(alpha = sheenAlpha),
                            Color.White.copy(alpha = 0f),
                        ),
                        startX = 0f,
                        endX = size.width,
                    ),
                )
                // A hairline of light along the top edge, the divider's
                // share of the glass highlight rim.
                drawLine(
                    color = Color.White.copy(alpha = (0.35f * params.highlight).coerceIn(0f, 0.7f)),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 1f,
                )
            },
    )
}

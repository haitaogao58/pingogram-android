// Liquid Glass material for every button in the app, ported from AiYuPlayer
// (the owner's music player), built on the same environment as the KernelSU
// Manager liquid-glass source package: miuix-blur's Backdrop pipeline
// (layerBackdrop + drawBackdrop) with the vendored liquid effects in
// glass.liquid — vibrancy (saturation 1.5) and the AGSL rounded-rect SDF
// lens refraction with chromatic dispersion (adapted from
// Kyant0/AndroidLiquidGlass, Apache 2.0).
//
// First law (learned in AiYuPlayer v1.4.x): never stack a highlight layer,
// a deepened tint or a blur over the glass surface — it eats the refraction.
// The surface stays thin (tint alpha ~0.05, sheen <= 0.13), sampling stays
// full-resolution (downscaleFactor = 1f, no blur by default).
//
// The app background records itself as the backdrop; each glass button
// refracts the slice behind it. Pressing squashes the button like a
// droplet (layerBlock keeps the backdrop screen-aligned while it swells),
// deepens refraction/dispersion and fades in an inner shadow.
// Below API 33 (no AGSL) buttons fall back to translucent gradient glass.

package dev.kyralabs.pingogram.core.ui.glass

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kyralabs.pingogram.core.ui.glass.liquid.InnerShadow
import dev.kyralabs.pingogram.core.ui.glass.liquid.innerShadow
import dev.kyralabs.pingogram.core.ui.glass.liquid.lens
import dev.kyralabs.pingogram.core.ui.glass.liquid.vibrancy
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

/** The recorded app background that glass buttons refract. */
@Stable
class GlassBackdrop(val layerBackdrop: LayerBackdrop)

val LocalGlassBackdrop = compositionLocalOf<GlassBackdrop?> { null }

/**
 * The app's Q-elastic spring specs (stage 1.2, owner direction; stage 2
 * naturalised): presses, indicators and expansions overshoot a little and
 * settle with a soft bounce instead of a linear tween. [press] for button
 * squash, [pop] for indicators/shortcuts appearing, [slide] for indicators
 * travelling between tabs/folders.
 *
 * The specs are getters, not constants: damping follows the user's
 * "Q弹强度" slider ([GlassParams.bounce], Appearance page) live. At the
 * natural default ([NATURAL_BOUNCE]) damping is press 0.65 / pop 0.68 /
 * slide 0.70; slider at 0 is critically damped (~1.0, no bounce), pulled
 * to 1 it is very elastic (~0.35). The bounce is read without snapshot
 * observation (see [damping]): a spec is a value handed to an animation,
 * not composition state, so dragging the slider must not recompose every
 * caller that merely mentions a spring (folder chips, list item motion,
 * pop transitions). The next animation started after the drag picks the
 * new damping up; one already running keeps the spec it started with,
 * which is what an animation spec means anyway.
 */
object GlassSprings {
    /** The "Q弹强度" slider value that gives the natural damping below. */
    const val NATURAL_BOUNCE = 0.5f

    val pressDamping: Float get() = damping(natural = 0.65f)
    val popDamping: Float get() = damping(natural = 0.68f)
    val slideDamping: Float get() = damping(natural = 0.70f)

    val press get() = spring<Float>(dampingRatio = pressDamping, stiffness = 520f)
    val pop get() = spring<Float>(dampingRatio = popDamping, stiffness = 320f)
    val slide get() = spring<Float>(dampingRatio = slideDamping, stiffness = 340f)

    // Stage 3.4 motion, modelled on KernelSU Manager (tiann/KernelSU
    // manager Compose UI) as the owner directed. KSU's pager navigation
    // spring (PR #3492, MainPagerState.springAnimateToPage) is
    // stiffness 322.2 / dampingRatio 0.9; its liquid bottom bar
    // (ui/component/miuix/animation/DampedDragAnimation.kt +
    // InteractiveHighlight.kt, adapted from Kyant0/AndroidLiquidGlass)
    // runs value spring(1f, 1000f), velocity spring(0.5f, 300f),
    // pressProgress spring(1f, 1000f), scaleX spring(0.6f, 250f),
    // scaleY spring(0.7f, 250f). The Q弹 slider still scales damping
    // around these naturals; navigation damping is floored so a page
    // never bounces past its rest position (miuix-nav clampOvershoot).
    /** Page enter (centre expand / cover): KSU pager spring. */
    val navEnter get() = spring<Float>(dampingRatio = damping(0.9f).coerceAtLeast(0.82f), stiffness = 322.2f)
    /** Page exit / pop: same family, a touch faster so touch frees at once. */
    val navExit get() = spring<Float>(dampingRatio = damping(0.92f).coerceAtLeast(0.85f), stiffness = 400f)
    // Stage 3.5 (owner: 线性！线性！线性！): the centre unfold itself runs
    // at one uniform speed. A spring's velocity peaks early and tails off,
    // so the band raced then crawled — read on device as 线性流畅 sometimes,
    // 卡几帧 other times. The unfold/fold is a linear tween; KSU springs
    // stay on press/indicator/popup where elasticity is the point.
    /** Centre unfold, uniform speed start to finish. */
    const val NAV_ENTER_MS = 300
    const val NAV_EXIT_MS = 260
    val navLinearEnter get() = tween<Float>(durationMillis = NAV_ENTER_MS, easing = LinearEasing)
    /** Centre fold, uniform speed, a touch shorter so touch frees at once. */
    val navLinearExit get() = tween<Float>(durationMillis = NAV_EXIT_MS, easing = LinearEasing)
    /** Press in: KSU/Kyant pressProgress, critically damped and fast. */
    val pressIn get() = spring<Float>(dampingRatio = damping(0.9f), stiffness = 1000f)
    /** Press release: KSU/Kyant InteractiveHighlight spring(0.5f, 300f). */
    val pressOut get() = spring<Float>(dampingRatio = damping(0.55f), stiffness = 300f)
    /** Bottom-bar indicator leading edge (miuix GlassMotion lead). */
    val indicatorLead get() = spring<Float>(dampingRatio = damping(0.7f), stiffness = 250f)
    /** Bottom-bar indicator trailing edge: slower, stretches the capsule. */
    val indicatorTrail get() = spring<Float>(dampingRatio = damping(0.75f), stiffness = 160f)
    /** Menu/sheet/dialog pop-in. */
    val popupEnter get() = spring<Float>(dampingRatio = damping(0.82f), stiffness = 380f)
    val popupExit get() = spring<Float>(dampingRatio = damping(0.9f), stiffness = 500f)
    /** List item placement (KSU pager/tab spring family). */
    val itemPlacement get() = spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = damping(0.9f), stiffness = 322.2f)

    /** Maps the 0..1 bounce slider onto a damping ratio around [natural]. */
    private fun damping(natural: Float): Float {
        // Without read observation: callers read these getters in
        // composition (animateFloatAsState specs, transition builders,
        // ItemMotion), and a subscribed read recomposed all of them on
        // every bounce-slider frame for a spec most were not even
        // re-reading (ItemMotion is remembered). Same pattern the bottom
        // bar indicator and GlassSlider already used locally.
        val bounce = Snapshot.withoutReadObservation { GlassSettings.params.bounce }.coerceIn(0f, 1f)
        return if (bounce <= NATURAL_BOUNCE) {
            // 0 -> critically damped (1.0, no overshoot), natural at the default.
            1f + (natural - 1f) * (bounce / NATURAL_BOUNCE)
        } else {
            // Default -> natural, pulled full -> very elastic (0.35).
            natural + (0.35f - natural) * ((bounce - NATURAL_BOUNCE) / (1f - NATURAL_BOUNCE))
        }
    }
}

/** User-tunable liquid-glass parameters (Settings page), applied app-wide. */
data class GlassParams(
    val refractionHeight: Float = 24f, // AiYuPlayer default
    val refractionAmount: Float = 28f,
    val chromaticAberration: Float = 0.5f,
    val highlight: Float = 1f,
    val tintScale: Float = 1f,
    val sheen: Float = 0.13f,
    val blur: Float = 0f,
    val saturation: Float = 1.5f,
    // "Q弹强度" 0..1 (stage 2): drives every GlassSprings damping ratio;
    // the default is the natural档 (see GlassSprings.NATURAL_BOUNCE).
    val bounce: Float = GlassSprings.NATURAL_BOUNCE,
    // "背景强度" 0..1.5 (stage 2.3): strength of the visible aurora
    // wallpaper layer in-page glass refracts (GlassBackdropBackground).
    // Default is clearly visible; 0 turns it back to a plain surface.
    val backgroundStrength: Float = 0.30f,
    // Custom-background blur (AiYuPlayer bg_blur), default 0 = original image.
    val backgroundBlur: Float = 0f,
) {
    /**
     * Every field clamped to its Appearance slider's range (NaN/infinite
     * fall back to the default). Persisted values from an older build, a
     * hand-edited preference or a slider overshoot can therefore never
     * push the lens/aurora maths outside the ranges it was tuned for.
     */
    fun sanitized(): GlassParams {
        val d = GlassParams()
        fun Float.clamp(range: ClosedFloatingPointRange<Float>, fallback: Float): Float =
            if (isFinite()) coerceIn(range.start, range.endInclusive) else fallback
        return copy(
            refractionHeight = refractionHeight.clamp(0f..48f, d.refractionHeight),
            refractionAmount = refractionAmount.clamp(0f..56f, d.refractionAmount),
            chromaticAberration = chromaticAberration.clamp(0f..1.5f, d.chromaticAberration),
            highlight = highlight.clamp(0f..2f, d.highlight),
            tintScale = tintScale.clamp(0f..3f, d.tintScale),
            sheen = sheen.clamp(0f..0.4f, d.sheen),
            blur = blur.clamp(0f..12f, d.blur),
            saturation = saturation.clamp(0.5f..2.5f, d.saturation),
            bounce = bounce.clamp(0f..1f, d.bounce),
            backgroundStrength = backgroundStrength.clamp(0f..1.5f, d.backgroundStrength),
            backgroundBlur = backgroundBlur.clamp(0f..30f, d.backgroundBlur),
        )
    }
}

object GlassSettings {
    private var paramsState by mutableStateOf(GlassParams())

    /** The live parameters; every write is range-checked ([GlassParams.sanitized]). */
    var params: GlassParams
        get() = paramsState
        set(value) {
            paramsState = value.sanitized()
        }

    /** Custom background image (AiYuPlayer background_uri), null = aurora. */
    var backgroundUri by mutableStateOf<Uri?>(null)

    fun setBackground(context: Context, uri: Uri?) {
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        backgroundUri = uri
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("background_uri", uri?.toString()).apply()
    }

    /**
     * Loads the persisted parameters (same `gp_*` keys and defaults as
     * AiYuPlayer). Called once from the activity before the first frame;
     * the settings UI (stage 1) writes through [save].
     */
    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val d = GlassParams()
        // Stage 2.5 defaults migration, narrowed (stage 3.9 round 2):
        // the old cut rewrote six keys unconditionally, so a user who had
        // tuned refraction/sheen/saturation before the version key existed
        // lost those settings on the first load after it shipped. Only
        // keys that were never set get the current default written, and
        // the one default that actually changed (background strength
        // 0.45 -> 0.30) is migrated only where the stored value is still
        // exactly the old default; a deliberate 0.45 is indistinguishable
        // from the old default and moves with it, everything else the
        // user set survives.
        if (prefs.getInt("gp_defaults_v", 0) < 26) {
            val editor = prefs.edit()
            fun putIfUnset(key: String, value: Float) {
                if (!prefs.contains(key)) editor.putFloat(key, value)
            }
            putIfUnset("gp_refraction_height", d.refractionHeight)
            putIfUnset("gp_refraction_amount", d.refractionAmount)
            putIfUnset("gp_tint_scale", d.tintScale)
            putIfUnset("gp_sheen", d.sheen)
            putIfUnset("gp_saturation", d.saturation)
            if (!prefs.contains("gp_background_strength") ||
                prefs.getFloat("gp_background_strength", d.backgroundStrength) == 0.45f
            ) {
                editor.putFloat("gp_background_strength", d.backgroundStrength)
            }
            editor.putInt("gp_defaults_v", 26).apply()
        }
        params = GlassParams(
            refractionHeight = prefs.getFloat("gp_refraction_height", d.refractionHeight),
            refractionAmount = prefs.getFloat("gp_refraction_amount", d.refractionAmount),
            chromaticAberration = prefs.getFloat("gp_chromatic", d.chromaticAberration),
            highlight = prefs.getFloat("gp_highlight", d.highlight),
            tintScale = prefs.getFloat("gp_tint_scale", d.tintScale),
            sheen = prefs.getFloat("gp_sheen", d.sheen),
            blur = prefs.getFloat("gp_blur", d.blur),
            saturation = prefs.getFloat("gp_saturation", d.saturation),
            bounce = prefs.getFloat("gp_bounce", d.bounce),
            backgroundStrength = prefs.getFloat("gp_background_strength", d.backgroundStrength),
            backgroundBlur = prefs.getFloat("bg_blur", d.backgroundBlur),
        )
        backgroundUri = prefs.getString("background_uri", null)?.let { Uri.parse(it) }
    }

    /** Persists [params]; call after the settings sliders change it. */
    fun save(context: Context) {
        val gp = params
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putFloat("gp_refraction_height", gp.refractionHeight)
            .putFloat("gp_refraction_amount", gp.refractionAmount)
            .putFloat("gp_chromatic", gp.chromaticAberration)
            .putFloat("gp_highlight", gp.highlight)
            .putFloat("gp_tint_scale", gp.tintScale)
            .putFloat("gp_sheen", gp.sheen)
            .putFloat("gp_blur", gp.blur)
            .putFloat("gp_saturation", gp.saturation)
            .putFloat("gp_bounce", gp.bounce)
            .putFloat("gp_background_strength", gp.backgroundStrength)
            .putFloat("bg_blur", gp.backgroundBlur)
            .apply()
    }

    private const val PREFS_NAME = "liquid_glass"
}

/**
 * The canonical liquid-glass preset (stage 2, owner direction): the floating
 * navigation bar's glass is the ideal, so its parameters are the one preset
 * every glass surface in the app uses — no per-page tint/alpha tuning.
 * [surfaceTint] is the bar pill (`surfaceContainerHigh` at 0.05),
 * [selectedTint] its selected indicator (`secondaryContainer` at 0.32),
 * [primaryTint] the same recipe for filled primary actions (white label),
 * refraction/dispersion/highlight come from [GlassSettings.params] at
 * [REFRACTION_SCALE] with the white highlight edge.
 *
 * The one deliberate addition in-page is a whisper of outline
 * ([IN_PAGE_EDGE_ALPHA], stage 2.1 thinned from 0.85: at 0.85 with a
 * guaranteed grey surface under it the owner's screenshot read as solid
 * grey plastic, nothing like the bar). The bar itself passes edgeAlpha 0
 * and stays byte-for-byte the approved original. Functional opacity
 * exceptions (the folder bar muting rows scrolling under it) say so at
 * the call site and stay thin.
 */
/** Stage 3.1 (owner): every settings/profile row and card is the same
 * rounded rectangle — no segmented square/round mix. */
val GlassRowShape: Shape = RoundedCornerShape(20.dp)

object GlassCanonical {
    const val SURFACE_TINT_ALPHA = 0.05f
    const val SELECTED_TINT_ALPHA = 0.32f
    const val PRIMARY_TINT_ALPHA = 0.5f
    const val REFRACTION_SCALE = 1f
    // Restored from 0 (stage 3.x drift): a whisper of outline (drawn at
    // 0.55x this) plus the soft bottom shade, so in-page glass keeps a
    // silhouette on the light theme without the solid grey-plastic read
    // of the old 0.85. Only in-page/fallback surfaces pass this; the
    // floating bar and other refracting floaters keep edgeAlpha = 0,
    // byte-for-byte the approved canonical look.
    const val IN_PAGE_EDGE_ALPHA = 0.30f

    fun surfaceTint(colors: ColorScheme): Color =
        colors.surfaceContainerHigh.copy(alpha = SURFACE_TINT_ALPHA)

    fun selectedTint(colors: ColorScheme): Color =
        colors.secondaryContainer.copy(alpha = SELECTED_TINT_ALPHA)

    fun primaryTint(colors: ColorScheme): Color =
        colors.primary.copy(alpha = PRIMARY_TINT_ALPHA)
}

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
    val layerBackdrop = rememberLayerBackdrop()
    return remember(layerBackdrop) { GlassBackdrop(layerBackdrop) }
}

/**
 * Stage 3.5 first-tap warmup: the first chat opened used to stutter a few
 * frames, every time — the AGSL lens/vibrancy programs compile on first
 * draw, and that draw was the chat's first frame, inside the unfold.
 * This draws tiny glass chips over their own recorded backdrop shortly
 * after launch, so the programs are compiled while the list idles, not
 * on the owner's first tap.
 *
 * Stage 3.9 round 2 rework of its side effects:
 * - Three chips cover every lens program a real surface can pick: the
 *   canonical pressed chip (7-tap dispersion), a compact pressed chip
 *   (3-tap RGB dispersion, which even a chromatic slider at 0 reaches
 *   through the press term) and a compact resting chip (the plain lens
 *   when the slider sits at 0, the 3-tap program otherwise). Warming
 *   only two left one program to compile on a real first press.
 * - The whole warmup box carries the near-invisible alpha, not just the
 *   chips: the recorded aurora behind them used to paint at full alpha
 *   (a visible rectangle wherever the page content did not cover the
 *   corner). The alpha layer sits outside the recording, so the sampled
 *   backdrop the chips refract is still full-strength.
 * - The box is sized so each chip's canonical 40 dp sampling padding
 *   stays inside its own recorded backdrop; before, the padding reached
 *   past the 112x48 dp box and sampled outside the recording.
 * - The backdrop is its own (the call site sits outside every
 *   [LocalGlassBackdrop] provider); it is removed with the chips after
 *   the warmup window and records nothing but this box.
 */
@Composable
fun GlassShaderWarmup(modifier: Modifier = Modifier) {
    var warmed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Just after the first frames settle — early enough that a tap
        // inside the first second is already warm, late enough not to
        // compete with startup composition.
        kotlinx.coroutines.delay(150)
        warmed = true
        kotlinx.coroutines.delay(1200)
        warmed = false
    }
    if (!warmed) return
    val backdrop = rememberGlassBackdrop()
    Box(
        modifier
            .size(width = 336.dp, height = 136.dp)
            .alpha(0.02f),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().glassContentSource(backdrop))
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Canonical pressed variant: pressProgress 1 turns
                // depthEffect on and adds the press dispersion, so the
                // 7-tap program a real press runs compiles here. Sized
                // past the auto-compact area threshold so it really runs
                // the canonical tier. The inner shadow compiles its blur
                // path with it.
                Box(
                    Modifier
                        .size(width = 160.dp, height = 56.dp)
                        .liquidGlass(pressProgress = { 1f })
                        .innerShadow(shape = RoundedCornerShape(50)) {
                            InnerShadow(
                                radius = 8.dp,
                                color = Color.Black.copy(alpha = 0.18f),
                                alpha = 1f,
                            )
                        },
                )
                // Compact pressed variant: the 3-tap RGB dispersion
                // program at half-resolution sampling.
                Box(
                    Modifier
                        .size(40.dp)
                        .liquidGlass(pressProgress = { 1f }, compactSample = true),
                )
                // Compact resting variant: the plain lens program when
                // the user's chromatic slider sits at 0.
                Box(
                    Modifier
                        .size(40.dp)
                        .liquidGlass(compactSample = true),
                )
            }
        }
    }
}

/**
 * Stage 2.6 floating layer: a screen records its scrolling content with
 * [glassContentSource] and its controls sit in a sibling overlay sampling
 * that recording via [LocalGlassBackdrop] — the floating bar's exact
 * position relationship, repeated per screen. Aurora is painted into the
 * recording so the sampled scene matches the visible one.
 */
@Composable
fun Modifier.glassContentSource(backdrop: GlassBackdrop): Modifier =
    // Order matters (stage 3.9 round 2): layerBackdrop records what is
    // drawn after it in the chain, so the recording must come first and
    // the aurora inside it. The old order painted the aurora outside the
    // recording — visible on screen, absent from the sampled scene — so
    // overlay glass refracted the content over a missing wallpaper and
    // its rim ghosted against the visible aurora. Same order as
    // GlassBackdropBackground's recorded layer.
    glassBackdropSource(backdrop).glassAuroraBackground()

/** Marks the app background as the backdrop source for glass buttons. */
fun Modifier.glassBackdropSource(backdrop: GlassBackdrop): Modifier =
    layerBackdrop(backdrop.layerBackdrop)

/**
 * The background layer in-page glass refracts — and, since stage 2.3, the
 * app's visible liquid-glass wallpaper.
 *
 * Owner screenshots stage2/2.1/2.2: grey plastic, blue plastic, then
 * "还是没有变动跟之前差不多" — pale lavender flat capsules. The bar
 * refracts strongly in the same screenshots (list text bends at its
 * rim), so the pipeline was never the problem: in-page pieces sat over
 * a near-white flat sheet, and refracting a flat colour is invisible.
 * AiYuPlayer solved this in v1.3.1 with a background that itself has
 * visible saturated structure — mint/violet/coral/blue glows plus
 * hard-edged spots, rings and a diagonal band, because the lens needs
 * sharp colour boundaries to bend.
 *
 * Stage 2.3 copies that structure here (same hues as the player) at
 * clearly visible strength, and ContentSheet drops to mostly
 * transparent, so the aurora is the real visible background of every
 * page and in-page glass refracts the same scene the eye sees — the
 * bar's position relationship, finally with something to refract.
 * Strength is the owner's "背景强度" slider
 * ([GlassParams.backgroundStrength], default 0.85, 0 = plain surface).
 */

/** Decodes the custom background sampled to at most 1440x3200, streamed (see rememberCustomBackground). */
// Stage 3.2 perf: one shared decode. Every screen's glassContentSource used
// to decode the full-resolution custom background again (4+ copies in RAM).
private var customBackgroundCacheUri: Uri? = null
private var customBackgroundFailedUri: Uri? = null
private var customBackgroundCache by mutableStateOf<ImageBitmap?>(null)

@Composable
private fun rememberCustomBackground(): ImageBitmap? {
    val context = LocalContext.current
    val uri = GlassSettings.backgroundUri
    LaunchedEffect(uri) {
        if (uri == customBackgroundCacheUri && (uri == null || customBackgroundCache != null)) {
            return@LaunchedEffect
        }
        customBackgroundCacheUri = uri
        // Two-pass streaming decode (G7): bounds first, then a sampled decode
        // capped at 1440x3200 — never the whole file in RAM (readBytes) and
        // never a full-resolution bitmap. A failure is told to the user once
        // per image instead of silently falling back to the aurora.
        val decoded = if (uri == null) null else withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, bounds)
                }
                check(bounds.outWidth > 0 && bounds.outHeight > 0) { "undecodable background image" }
                var sample = 1
                while (bounds.outWidth / sample > 1440 || bounds.outHeight / sample > 3200) sample *= 2
                context.contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(
                        input, null,
                        BitmapFactory.Options().apply { inSampleSize = sample },
                    )?.asImageBitmap()
                }
            }.getOrNull()
        }
        // A slower decode of a previous image must not land after the
        // user already picked another one (or restored the aurora).
        if (customBackgroundCacheUri != uri) return@LaunchedEffect
        customBackgroundCache = decoded
        if (uri != null && decoded == null && customBackgroundFailedUri != uri) {
            customBackgroundFailedUri = uri
            android.widget.Toast.makeText(
                context,
                dev.kyralabs.pingogram.core.ui.R.string.glass_background_load_failed,
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
    }
    return if (uri == null) null else customBackgroundCache
}

private fun DrawScope.drawCustomBackground(bitmap: ImageBitmap, blurDp: Float) {
    // Original image, centre-crop, no scrim/darkening (owner rule).
    // Only ever called to render a CustomBackgroundCache entry, never
    // per frame; the blur is baked into that entry.
    val scale = maxOf(size.width / bitmap.width, size.height / bitmap.height)
    val srcW = (size.width / scale).toInt().coerceIn(1, bitmap.width)
    val srcH = (size.height / scale).toInt().coerceIn(1, bitmap.height)
    val srcX = (bitmap.width - srcW) / 2
    val srcY = (bitmap.height - srcH) / 2
    if (blurDp > 0.05f) {
        // Blur by rendering the crop small and blitting it back up with
        // filtering (stage 3.9 round 2). The old path allocated a fresh
        // Paint + BlurMaskFilter on every call — and BlurMaskFilter
        // blurs only the alpha mask, so the interior of an opaque photo
        // stayed sharp whatever the slider said. The downscale factor
        // grows with the requested blur; two filtered passes (down, up)
        // read as a soft photographic blur at wallpaper scale.
        val factor = (1f + blurDp * 0.35f).coerceAtMost(8f)
        val smallW = (size.width / factor).toInt().coerceAtLeast(1)
        val smallH = (size.height / factor).toInt().coerceAtLeast(1)
        val small = ImageBitmap(smallW, smallH)
        CanvasDrawScope().draw(
            this, layoutDirection, Canvas(small),
            Size(smallW.toFloat(), smallH.toFloat()),
        ) {
            drawImage(
                image = bitmap,
                srcOffset = IntOffset(srcX, srcY),
                srcSize = IntSize(srcW, srcH),
                dstSize = IntSize(smallW, smallH),
                filterQuality = FilterQuality.High,
            )
        }
        drawImage(
            image = small,
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            filterQuality = FilterQuality.High,
        )
    } else {
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(srcX, srcY),
            srcSize = IntSize(srcW, srcH),
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        )
    }
}

@Composable
fun GlassBackdropBackground(backdrop: GlassBackdrop, modifier: Modifier = Modifier, visible: Boolean = true) {
    val custom = rememberCustomBackground()
    // One recorded aurora layer (stage 3.9 round 2). layerBackdrop both
    // draws its content to the screen and records it for sampling, so
    // the old outer-visible + inner-recorded pair painted the aurora
    // twice on screen (over-concentrated where nothing covered it) and
    // visible = false still showed the inner copy — the flag only
    // removed the outer one. Now the single layer is the visible
    // wallpaper and the sampled scene at once, which is also what keeps
    // them matching. visible = false (the app paints the visible aurora
    // inside its content recording instead) puts a zero-alpha layer
    // outside the recording: the screen draw is skipped by compositing
    // while the recording inside still runs at full strength.
    Box(
        modifier
            .graphicsLayer { alpha = if (visible) 1f else 0f }
            .glassBackdropSource(backdrop)
            .cachedAuroraBackground(custom),
    ) {}
}

/** Paints the same aurora visibly (stage 2.4: inside the content recording, so the bar refracts it too). */
@Composable
fun Modifier.glassAuroraBackground(): Modifier {
    val custom = rememberCustomBackground()
    return cachedAuroraBackground(custom)
}

/**
 * Stage 3.2 perf: the aurora is ten full-screen radial gradients; painting
 * them into every backdrop recording every frame was ~30 full-screen
 * gradient passes at 120 Hz. Rasterise once into a bitmap and blit it.
 *
 * Glass/perf pass (bug 13): the bitmap is now shared by every aurora layer
 * in the app (the background recording, the visible page aurora, each
 * screen's content recording used to hold a full-screen bitmap apiece,
 * ~18 MB each at 1440x3200), rasterised at half resolution (soft glows;
 * the ring/band edges the lens bends stay, a touch softer) and without
 * the background strength baked in: the glows are rasterised once at
 * maximum strength over transparency and blitted with
 * alpha = strength / max over the base gradient, so dragging the
 * "背景强度" slider is a draw-phase alpha change, never a full-screen
 * re-rasterisation. A custom background is likewise pre-rendered once
 * (centre-crop + blur, blur quantised to 2 dp steps while dragging) into
 * the shared cache instead of a scaled, mask-filtered draw per layer per
 * frame. Entries are keyed by width and reused while at least as tall as
 * asked (top crop of the same picture), capped at a few widths so a
 * rail pane and the full window do not thrash each other.
 */
@Composable
private fun Modifier.cachedAuroraBackground(custom: ImageBitmap?): Modifier {
    val colors = MaterialTheme.colorScheme
    return drawWithCache {
        val w = size.width.toInt().coerceAtLeast(1)
        val h = size.height.toInt().coerceAtLeast(1)
        if (custom != null) {
            // Snapshot read in the cache block: a blur change re-renders
            // the one shared bitmap, not every layer's draw.
            val blurQ = (GlassSettings.params.backgroundBlur / 2f).toInt() * 2f
            val entry = CustomBackgroundCache.entry(custom, w, h, blurQ) { entryW, entryH ->
                ImageBitmap(entryW, entryH).also { fresh ->
                    CanvasDrawScope().draw(
                        this, layoutDirection, Canvas(fresh),
                        Size(entryW.toFloat(), entryH.toFloat()),
                    ) {
                        drawCustomBackground(custom, blurQ)
                    }
                }
            }
            onDrawBehind {
                drawImage(
                    image = entry.bitmap,
                    srcSize = IntSize(w, h.coerceAtMost(entry.bitmap.height)),
                    dstSize = IntSize(w, h),
                )
            }
        } else {
            val entry = AuroraBitmapCache.entry(colors, w, h) { entryW, entryH ->
                val bitmapW = ((entryW + 1) / 2).coerceAtLeast(1)
                val bitmapH = ((entryH + 1) / 2).coerceAtLeast(1)
                ImageBitmap(bitmapW, bitmapH).also { fresh ->
                    CanvasDrawScope().draw(
                        Density(density * 0.5f, fontScale), layoutDirection, Canvas(fresh),
                        Size(bitmapW.toFloat(), bitmapH.toFloat()),
                    ) {
                        drawAuroraGlows(AURORA_MAX_STRENGTH)
                    }
                }
            }
            onDrawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(colors.surface, colors.surfaceContainer),
                    ),
                )
                // Draw-phase read: dragging the strength slider redraws
                // with a new blit alpha; the bitmap is untouched.
                val strength = GlassSettings.params.backgroundStrength.coerceIn(0f, AURORA_MAX_STRENGTH)
                if (strength > 0.01f) {
                    val srcH = (entry.bitmap.height.toLong() * h / entry.height)
                        .toInt().coerceIn(1, entry.bitmap.height)
                    drawImage(
                        image = entry.bitmap,
                        srcSize = IntSize(entry.bitmap.width, srcH),
                        dstSize = IntSize(w, h),
                        alpha = (strength / AURORA_MAX_STRENGTH).coerceIn(0f, 1f),
                    )
                }
            }
        }
    }
}

/** The "背景强度" slider's top end; the aurora bitmap is rasterised at it. */
private const val AURORA_MAX_STRENGTH = 1.5f

/** One shared aurora bitmap: [bitmap] is the half-resolution glow layer for a [width]x[height] box. */
private class AuroraEntry(
    val width: Int,
    val height: Int,
    val colors: ColorScheme,
    val bitmap: ImageBitmap,
)

/** Estimated ARGB_8888 footprint of a cached bitmap, for the byte budgets below. */
private fun ImageBitmap.estimatedBytes(): Long = width.toLong() * height.toLong() * 4L

/**
 * The app-wide aurora bitmaps [cachedAuroraBackground] blits (see its doc).
 *
 * Stage 3.9 round 2: entries are guarded by a lock (draw can arrive from
 * more than one window's render thread, and the old unsynchronised list
 * could corrupt or double-render under rotation/split-screen churn),
 * kept in LRU order (a hit moves to the back instead of FIFO evicting
 * the entry every screen is using), and bounded by a byte budget as
 * well as a count: three half-resolution full-screen entries at
 * 1440x3200 are ~14 MB, so the budget holds the working set (full
 * window + rail pane + one rotation size) without letting split-screen
 * size churn accumulate bitmaps. The newest entry is always kept, even
 * if it alone exceeds the budget.
 */
private object AuroraBitmapCache {
    private const val MAX_ENTRIES = 3
    private const val MAX_BYTES = 16L * 1024 * 1024
    private val entries = mutableListOf<AuroraEntry>()

    fun entry(
        colors: ColorScheme,
        width: Int,
        height: Int,
        render: (Int, Int) -> ImageBitmap,
    ): AuroraEntry = synchronized(entries) {
        val hit = entries.firstOrNull {
            it.width == width && it.height >= height && it.colors == colors
        }
        if (hit != null) {
            entries.remove(hit)
            entries += hit
            return hit
        }
        val fresh = AuroraEntry(width, height, colors, render(width, height))
        entries.removeAll { it.width == width }
        entries += fresh
        while (entries.size > 1 &&
            (entries.size > MAX_ENTRIES ||
                entries.sumOf { it.bitmap.estimatedBytes() } > MAX_BYTES)
        ) {
            entries.removeAt(0)
        }
        fresh
    }
}

/** One shared pre-rendered custom background (crop + blur) for a [width]x[height] box. */
private class CustomEntry(
    val source: ImageBitmap,
    val width: Int,
    val height: Int,
    val blurQ: Float,
    val bitmap: ImageBitmap,
)

/**
 * The app-wide custom-background bitmaps [cachedAuroraBackground] blits.
 * Same lock/LRU/byte-budget discipline as [AuroraBitmapCache]; entries
 * here are full-resolution, so one 1440x3200 entry is ~18 MB and the
 * budget deliberately holds little more than the current window plus a
 * pane size — dragging the blur slider re-renders in place (same width
 * replaces) instead of accumulating a bitmap per blur step.
 */
private object CustomBackgroundCache {
    private const val MAX_ENTRIES = 3
    private const val MAX_BYTES = 40L * 1024 * 1024
    private val entries = mutableListOf<CustomEntry>()

    fun entry(
        source: ImageBitmap,
        width: Int,
        height: Int,
        blurQ: Float,
        render: (Int, Int) -> ImageBitmap,
    ): CustomEntry = synchronized(entries) {
        val hit = entries.firstOrNull {
            it.source === source && it.width == width && it.height >= height && it.blurQ == blurQ
        }
        if (hit != null) {
            entries.remove(hit)
            entries += hit
            return hit
        }
        val fresh = CustomEntry(source, width, height, blurQ, render(width, height))
        entries.removeAll { it.width == width }
        entries += fresh
        while (entries.size > 1 &&
            (entries.size > MAX_ENTRIES ||
                entries.sumOf { it.bitmap.estimatedBytes() } > MAX_BYTES)
        ) {
            entries.removeAt(0)
        }
        fresh
    }
}

/**
 * The aurora's glow layer alone, over transparency, at [strength]: the
 * base surface gradient is drawn per frame under the blit (one cheap
 * rect), so the cached bitmap carries only what the strength slider
 * scales. See [cachedAuroraBackground].
 */
private fun DrawScope.drawAuroraGlows(strength: Float) {
    val w = size.width
    val h = size.height
    if (strength <= 0.01f) return
    // AiYuPlayer's hues: Mint / Violet / Coral / sky blue.
    val mint = Color(0xFF5EEAD4)
    val violet = Color(0xFFA78BFA)
    val coral = Color(0xFFFB7185)
    val blue = Color(0xFF38BDF8)
    fun glow(color: Color, center: Offset, radius: Float, alpha: Float) {
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to color.copy(alpha = (alpha * strength).coerceIn(0f, 1f)),
                    0.65f to color.copy(alpha = (alpha * 0.55f * strength).coerceIn(0f, 1f)),
                    1f to Color.Transparent,
                ),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
    }
    // Saturated glows in every region a glass piece can sit:
    // header/folder bar (top), action rows (upper third),
    // search and list rows (middle), bottom bar zone.
    glow(mint, Offset(w * 0.02f, h * 0.02f), w * 0.95f, 0.30f)
    glow(violet, Offset(w * 1.02f, h * 0.08f), w * 0.90f, 0.28f)
    glow(coral, Offset(w * 0.0f, h * 0.42f), w * 0.95f, 0.24f)
    glow(blue, Offset(w * 1.05f, h * 0.58f), w * 0.90f, 0.25f)
    glow(violet, Offset(w * 0.10f, h * 0.88f), w * 0.95f, 0.26f)
    glow(mint, Offset(w * 0.95f, h * 1.02f), w * 0.90f, 0.25f)
    // Hard-edged shapes: sharp boundaries for the lens to bend
    // (player v1.3.1). A smooth gradient refracts invisibly.
    glow(mint, Offset(w * 0.80f, h * 0.17f), w * 0.22f, 0.20f)
    glow(violet, Offset(w * 0.14f, h * 0.30f), w * 0.16f, 0.20f)
    glow(blue, Offset(w * 0.90f, h * 0.70f), w * 0.18f, 0.20f)
    glow(coral, Offset(w * 0.08f, h * 0.76f), w * 0.19f, 0.18f)
    // Ring, upper-left of centre.
    drawCircle(
        color = violet.copy(alpha = (0.16f * strength).coerceIn(0f, 1f)),
        radius = w * 0.30f,
        center = Offset(w * 0.06f, h * 0.52f),
        style = Stroke(width = 3.dp.toPx()),
    )
    // Diagonal coral band across the lower middle.
    withTransform({
        rotate(degrees = -16f, pivot = Offset(w * 0.5f, h * 0.66f))
    }) {
        drawRect(
            brush = Brush.horizontalGradient(
                listOf(
                    coral.copy(alpha = (0.14f * strength).coerceIn(0f, 1f)),
                    Color.Transparent,
                )
            ),
            topLeft = Offset(-w * 0.2f, h * 0.62f),
            size = Size(w * 1.1f, h * 0.075f),
        )
    }
}

private fun DrawScope.drawGlassSurface(tint: Color, press: Float) {
    val p = GlassSettings.params
    // No opaque body under the tint (stage 3.9 round 2 removed the dead
    // body parameter: every caller passed Transparent, so the stage 1.2
    // outline body it described never painted — the silhouette on flat
    // backgrounds comes from drawGlassHighlight's edge instead, and a
    // filled body would eat the refraction, first law).
    drawRect(tint.copy(alpha = (tint.alpha * p.tintScale).coerceIn(0f, 1f)))
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = (p.sheen + 0.07f * press).coerceIn(0f, 1f)),
            0.45f to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.03f),
        )
    )
}

private fun DrawScope.drawGlassHighlight(shape: Shape, press: Float, edge: Color, edgeAlpha: Float = 0.85f) {
    val h = GlassSettings.params.highlight
    val cornerRadiusPx = (shape as? CornerBasedShape)
        ?.topStart?.toPx(size, this)
        ?.coerceAtMost(size.minDimension / 2f)
        ?: size.minDimension / 2f
    // Stage 1.1/1.2: a white highlight alone is invisible on the light theme's
    // near-white surfaces, and outlineVariant there is near-white too (owner
    // screenshots: folder capsule / header circles looked like bare icons/text).
    // The silhouette is the darker outline role at a readable alpha, plus a
    // soft bottom shade inside the rim (a drop shadow would be clipped by the
    // clip(shape) every caller applies before liquidGlass).
    if (edgeAlpha > 0f) {
        val edgeInset = 0.75.dp.toPx()
        drawRoundRect(
            color = edge.copy(alpha = 0.55f * edgeAlpha),
            topLeft = Offset(edgeInset, edgeInset),
            size = androidx.compose.ui.geometry.Size(size.width - 2 * edgeInset, size.height - 2 * edgeInset),
            cornerRadius = CornerRadius(
                (cornerRadiusPx - edgeInset).coerceAtLeast(0f),
                (cornerRadiusPx - edgeInset).coerceAtLeast(0f),
            ),
            style = Stroke(width = 1.dp.toPx()),
        )
        val shadeInset = 2.25.dp.toPx()
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                0.55f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.16f * edgeAlpha),
            ),
            topLeft = Offset(shadeInset, shadeInset),
            size = androidx.compose.ui.geometry.Size(size.width - 2 * shadeInset, size.height - 2 * shadeInset),
            cornerRadius = CornerRadius(
                (cornerRadiusPx - shadeInset).coerceAtLeast(0f),
                (cornerRadiusPx - shadeInset).coerceAtLeast(0f),
            ),
            style = Stroke(width = 2.dp.toPx()),
        )
    }
    // AiYuPlayer drawGlassHighlight verbatim (v1.4.3: 1.5dp white rim
    // 1.0 -> 0.35 -> 0.75, no inset): stage2.5's ambient dark rim +
    // thickness band + resting inner shadow were not player-verified.
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = (1f * h).coerceIn(0f, 1f)),
                Color.White.copy(alpha = (0.35f * h).coerceIn(0f, 1f)),
                Color.White.copy(alpha = (0.75f * h).coerceIn(0f, 1f)),
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        ),
        cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
        style = Stroke(width = 1.5.dp.toPx()),
    )
}

/** [shape]'s outline as a clip path for this draw scope's size. */
private fun DrawScope.shapePath(shape: Shape): androidx.compose.ui.graphics.Path {
    val outline = shape.createOutline(size, layoutDirection, this)
    return androidx.compose.ui.graphics.Path().apply {
        when (outline) {
            is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(outline.rect)
            is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(outline.roundRect)
            is androidx.compose.ui.graphics.Outline.Generic -> addPath(outline.path)
        }
    }
}

/**
 * The liquid-glass surface. [pressProgress] (0 resting, 1 pressed) is read
 * in the draw phase; [pressScaleX]/[pressScaleY] are the droplet squash at
 * full press.
 *
 * Sampling tiers (stage 3.9 round 2): canonical surfaces — the floating
 * bar capsule, large floating capsules and panels — sample at full
 * resolution with the 7-tap dispersion spectrum, byte-for-byte the
 * approved look. Small surfaces sample compact: half resolution, padding
 * graded to the refraction amount, 3-tap RGB dispersion. A surface is
 * compact when the caller passes [compactSample] or when it is simply
 * small (area at most ~90x90 dp and short side at most 64 dp — FABs,
 * the bar's indicator, chips, icon circles, small panels), so a caller
 * that forgets the flag no longer leaks a full-resolution 7-tap lens
 * into a 40 dp circle. The bar capsule (368x56 dp) and the composer
 * capsule stay canonical by area.
 */
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(50),
    // Unspecified resolves to the canonical bar-pill tint (GlassCanonical).
    tint: Color = Color.Unspecified,
    pressProgress: () -> Float = { 0f },
    pressScaleX: Float = 1f,
    pressScaleY: Float = 1f,
    sampleBackdrop: Boolean = true,
    // Canonical refraction (GlassCanonical); the bar and in-page glass match.
    refractionScale: Float = GlassCanonical.REFRACTION_SCALE,
    // In-page显形 edge over the canonical white highlight. Refracting
    // floaters keep the canonical white rim only (edgeAlpha 0, the bar
    // owner-approved as-is); a non-sampling surface defaults to the
    // in-page edge so its silhouette reads on flat backgrounds instead
    // of depending on every caller remembering to pass it.
    edgeAlpha: Float = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
    // Small floating surfaces (header/folder/chat icon circles, the
    // selected folder chip, the slider thumb): sample at half resolution
    // with padding graded to the refraction amount instead of the
    // canonical 40 dp full-resolution area. The rim, sheen and tint are
    // still drawn full-resolution over it, so the silhouette stays crisp
    // and only the refracted slice softens a touch. Small surfaces are
    // graded compact automatically (see the doc above); the flag forces
    // it for a larger surface the caller knows is cheap to soften.
    compactSample: Boolean = false,
): Modifier = composed {
    val backdrop = LocalGlassBackdrop.current
    // Stage 3.2 perf: GlassParams is read inside the draw-phase lambdas
    // below, not in composition — dragging a slider used to recompose
    // every glass component in the tree (1194 call sites).
    val edge = MaterialTheme.colorScheme.outline
    val resolvedTint =
        if (tint == Color.Unspecified) GlassCanonical.surfaceTint(MaterialTheme.colorScheme) else tint
    // The chain is remembered on its value inputs (stage 3.9 round 2):
    // composed{} used to rebuild the whole modifier chain on every
    // recomposition of every caller. pressProgress is read through
    // updated state so a fresh lambda identity does not rebuild it, and
    // the draw-phase lambdas always see the latest one.
    val currentPress by rememberUpdatedState(pressProgress)
    remember(
        backdrop, shape, resolvedTint, sampleBackdrop, refractionScale,
        edgeAlpha, compactSample, edge, pressScaleX, pressScaleY,
    ) {
        if (sampleBackdrop && backdrop != null && Build.VERSION.SDK_INT >= 33) {
            // Stage 2.1: exactly the floating bar's code path, nothing stacked
            // under or over it. In-page glass samples the background backdrop
            // (a sibling layer it is not inside, see GlassBackdropBackground),
            // the bar samples the content backdrop from outside it — same
            // position relationship, same drawBackdrop, same parameters.
            Modifier.drawBackdrop(
                backdrop = backdrop.layerBackdrop,
                shape = { shape },
                effects = {
                    val gp = GlassSettings.params
                    val press = currentPress().coerceIn(0f, 1f)
                    val amountDp = (gp.refractionAmount + 14f * press) * refractionScale
                    // Auto-grade small surfaces compact (see the doc on
                    // liquidGlass): size is this surface's layout size in
                    // px, density converts the tier thresholds.
                    val compact = compactSample ||
                        (size.minDimension <= 64.dp.toPx() &&
                            size.width / density * (size.height / density) <= 8192f)
                    padding = maxOf(
                        padding,
                        if (compact) {
                            (amountDp * 1.15f + 4f).coerceIn(16f, 32f).dp.toPx()
                        } else {
                            40.dp.toPx()
                        },
                    )
                    vibrancy(gp.saturation)
                    if (compact) {
                        // Half resolution even when the user's blur is on
                        // (stage 3.9 round 2: the blur branch used to skip
                        // the downscale entirely, so raising blur made
                        // compact surfaces full-resolution again). The
                        // blur radius is halved because the effect now
                        // runs in the downscaled layer's pixel space;
                        // downscaleFactor is forced after blur() in case
                        // it set a smaller factor of its own, and kept
                        // if it set a larger one.
                        downscaleFactor = 2f
                        if (gp.blur > 0.05f) {
                            val blurPx = gp.blur.dp.toPx() / 2f
                            blur(blurPx, blurPx)
                        }
                        if (downscaleFactor < 2f) downscaleFactor = 2f
                    } else if (gp.blur > 0.05f) {
                        blur(gp.blur.dp.toPx(), gp.blur.dp.toPx())
                    }
                    lens(
                        refractionHeight = gp.refractionHeight.dp.toPx(),
                        refractionAmount = amountDp.dp.toPx(),
                        depthEffect = press > 0.01f, // AiYuPlayer
                        // Dispersion grading (stage 3.9 round 2). Canonical
                        // surfaces keep the AiYuPlayer recipe — slider
                        // value plus 0.5 at full press, 7 taps — with the
                        // total capped at 1.0: past that the spectrum
                        // fringe breaks into separate colour bands at the
                        // rim. The slider and the persisted value still
                        // run to 1.5 (no settings migration, no snap-back
                        // while dragging); only the effective lens value
                        // saturates, and the canonical default path
                        // (0.5 resting, 1.0 pressed) is unchanged. Compact
                        // surfaces run the 3-tap RGB split at a reduced
                        // strength, capped at 0.6.
                        chromaticAberration = if (compact) {
                            (gp.chromaticAberration * 0.6f + 0.3f * press)
                                .coerceAtMost(0.6f)
                        } else {
                            (gp.chromaticAberration + 0.5f * press)
                                .coerceAtMost(1.0f)
                        },
                        dispersionTaps = if (compact) 3 else 7,
                    )
                },
                layerBlock = {
                    val press = currentPress().coerceIn(0f, 1f)
                    scaleX = 1f + (pressScaleX - 1f) * press
                    scaleY = 1f + (pressScaleY - 1f) * press
                },
                onDrawSurface = {
                    drawGlassSurface(
                        resolvedTint,
                        currentPress().coerceIn(0f, 1f),
                    )
                },
                onDrawFront = {
                    drawGlassHighlight(shape, currentPress().coerceIn(0f, 1f), edge, edgeAlpha)
                },
            )
        } else {
            // Fallback glass for API < 33 or lightweight buttons.
            Modifier
                .graphicsLayer {
                    val press = currentPress().coerceIn(0f, 1f)
                    scaleX = 1f + (pressScaleX - 1f) * press
                    scaleY = 1f + (pressScaleY - 1f) * press
                }
                .drawBehind {
                    val press = currentPress().coerceIn(0f, 1f)
                    clipPath(shapePath(shape)) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.14f),
                                    Color.White.copy(alpha = 0.04f),
                                    Color.Black.copy(alpha = 0.04f),
                                )
                            )
                        )
                        drawGlassSurface(
                            resolvedTint,
                            press,
                        )
                    }
                    drawGlassHighlight(shape, press, edge, edgeAlpha)
                }
        }
    }
}

// ---------------------------------------------------------------------------
// Glass button components — used for every button in the app.
// ---------------------------------------------------------------------------

/**
 * The droplet press progress for a glass button, driven straight from the
 * interaction stream into an [Animatable] read in the draw/layer phase:
 * pressing never recomposes the button (the old collectIsPressedAsState
 * path recomposed the whole button, costly inside lists), and the spring
 * spec is read when the press happens, so dragging the "Q弹强度" slider
 * does not recompose every glass button either.
 */
@Composable
private fun rememberGlassPress(interactionSource: MutableInteractionSource): () -> Float {
    val pressAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(interactionSource) {
        var job: Job? = null
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    job?.cancel()
                    job = scope.launch { pressAnim.animateTo(1f, GlassSprings.pressIn) }
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    job?.cancel()
                    job = scope.launch { pressAnim.animateTo(0f, GlassSprings.pressOut) }
                }
            }
        }
    }
    return { pressAnim.value }
}

@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
    // Unspecified resolves to the theme's onSurface (light/dark aware).
    contentColor: Color = Color.Unspecified,
    shape: Shape = RoundedCornerShape(50),
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    sampleBackdrop: Boolean = true,
    refractionScale: Float = GlassCanonical.REFRACTION_SCALE,
    edgeAlpha: Float = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
    compactSample: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberGlassPress(interactionSource)
    val resolvedContentColor =
        if (contentColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else contentColor
    CompositionLocalProvider(LocalContentColor provides resolvedContentColor) {
        Row(
            modifier = modifier
                .alpha(if (enabled) 1f else 0.45f)
                .clip(shape)
                .liquidGlass(
                    shape = shape,
                    tint = tint,
                    pressProgress = press,
                    pressScaleX = 1.045f,
                    pressScaleY = 0.965f,
                    sampleBackdrop = sampleBackdrop,
                    refractionScale = refractionScale,
                    edgeAlpha = edgeAlpha,
                    compactSample = compactSample,
                )
                .innerShadow(shape = shape) {
                    InnerShadow(
                        radius = 8.dp * press(),
                        color = Color.Black.copy(alpha = 0.18f),
                        alpha = press(),
                    )
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { role = Role.Button }
                .defaultMinSize(minHeight = 44.dp)
                .padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content,
        )
    }
}

@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 42.dp,
    tint: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    shape: Shape = CircleShape,
    sampleBackdrop: Boolean = true,
    refractionScale: Float = GlassCanonical.REFRACTION_SCALE,
    edgeAlpha: Float = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
    compactSample: Boolean = false,
    // Stage 3.3: a button gated by a reveal animation (the pull shortcuts)
    // is disabled until it has mostly appeared but must not dim while it
    // fades in; it passes 1f and lets the reveal's own alpha speak.
    disabledAlpha: Float = 0.45f,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberGlassPress(interactionSource)
    val resolvedContentColor =
        if (contentColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else contentColor
    CompositionLocalProvider(LocalContentColor provides resolvedContentColor) {
        Box(
            modifier = modifier
                .size(size)
                .alpha(if (enabled) 1f else disabledAlpha)
                .clip(shape)
                .liquidGlass(
                    shape = shape,
                    tint = tint,
                    pressProgress = press,
                    pressScaleX = 1.12f,
                    pressScaleY = 1.12f,
                    sampleBackdrop = sampleBackdrop,
                    refractionScale = refractionScale,
                    edgeAlpha = edgeAlpha,
                    compactSample = compactSample,
                )
                .innerShadow(shape = shape) {
                    InnerShadow(
                        radius = 7.dp * press(),
                        color = Color.Black.copy(alpha = 0.18f),
                        alpha = press(),
                    )
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { role = Role.Button },
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

@Composable
fun GlassChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    // Unspecified resolves to primaryContainer at alpha 0.45.
    selectedTint: Color = Color.Unspecified,
    fontSize: androidx.compose.ui.unit.TextUnit = 15.sp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    // Chips sit in page content (often in rows): translucent glass with
    // the in-page edge by default; a floating chip passes true.
    sampleBackdrop: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    GlassButton(
        onClick = onClick,
        modifier = modifier,
        tint = when {
            !selected -> GlassCanonical.surfaceTint(colors)
            selectedTint == Color.Unspecified -> GlassCanonical.selectedTint(colors)
            else -> selectedTint
        },
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        contentPadding = contentPadding,
        sampleBackdrop = sampleBackdrop,
        edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
        compactSample = true,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Box(Modifier.size(6.dp))
        }
        Text(
            label,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = fontSize,
            maxLines = 1,
        )
    }
}

/** A non-clickable liquid-glass panel (header, mini player, banners). */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    tint: Color = Color.Unspecified,
    sampleBackdrop: Boolean = true,
    edgeAlpha: Float = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
    // A small floating panel passes true for half-resolution sampling;
    // large panels keep the canonical full-resolution sample.
    compactSample: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .liquidGlass(
                shape = shape,
                tint = tint,
                sampleBackdrop = sampleBackdrop,
                edgeAlpha = edgeAlpha,
                compactSample = compactSample,
            )
    ) {
        content()
    }
}

/**
 * KernelSU-style floating liquid-glass bottom navigation bar: a glass
 * capsule with a mint glass indicator that springs between items.
 */
@Composable
fun GlassBottomBar(
    // Painter, not ImageVector: this codebase draws icons from drawable resources.
    items: List<Pair<String, Painter>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .liquidGlass(shape = shape)
            .padding(5.dp)
    ) {
        val itemWidth = maxWidth / items.size
        val itemWidthPx = with(LocalDensity.current) { itemWidth.toPx() }
        // Stage 3.4, KSU BottomBarMiuix / DampedDragAnimation model, with
        // the trailing edge actually wired (stage 3.9 round 2:
        // GlassSprings.indicatorTrail was defined but never used, and the
        // stretch was faked from the lead's velocity). Two Animatable
        // edges travel to the selected slot: the lead on the faster
        // spring, the trail on the slower one, and the capsule spans
        // from the trailing edge to the leading edge, so it stretches
        // liquidly in the direction of travel and settles back to exactly
        // one slot at rest — same resting position and size as before.
        // Both edges are read in the layer phase, so travel never
        // recomposes or relayouts the bar (the old offset{IntOffset}
        // read the animation in the layout phase and relaid out the
        // whole bar every frame of the slide).
        val indicatorLead = remember { Animatable(selectedIndex.toFloat()) }
        val indicatorTrail = remember { Animatable(selectedIndex.toFloat()) }
        LaunchedEffect(selectedIndex) {
            val leadSpec = Snapshot.withoutReadObservation {
                GlassSprings.indicatorLead
            }
            val trailSpec = Snapshot.withoutReadObservation {
                GlassSprings.indicatorTrail
            }
            launch { indicatorLead.animateTo(selectedIndex.toFloat(), leadSpec) }
            indicatorTrail.animateTo(selectedIndex.toFloat(), trailSpec)
        }
        Box(
            modifier = Modifier
                .width(itemWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    val left = minOf(indicatorLead.value, indicatorTrail.value)
                    val right = maxOf(indicatorLead.value, indicatorTrail.value) + 1f
                    val stretch = (right - left - 1f).coerceAtLeast(0f)
                    // Centre the spanned capsule on the slot it is laid
                    // out in (slot 0), then scale it to the span. At rest
                    // this is translationX = selected * itemWidth,
                    // scaleX = 1: the canonical resting geometry.
                    translationX = (left + right) / 2f * itemWidthPx - itemWidthPx / 2f
                    scaleX = 1f + stretch
                    scaleY = 1f - (stretch * 0.35f).coerceAtMost(0.22f)
                }
                .clip(shape)
                .liquidGlass(
                    shape = shape,
                    tint = GlassCanonical.selectedTint(MaterialTheme.colorScheme),
                    // The capsule above is the canonical full-resolution
                    // surface; the indicator nested inside it samples
                    // compact (half resolution, 3-tap dispersion) instead
                    // of stacking a second canonical lens on the bar.
                    compactSample = true,
                )
        )
        Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            items.forEachIndexed { index, (label, icon) ->
                val selected = index == selectedIndex
                val colors = MaterialTheme.colorScheme
                val contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(shape)
                        .clickable(
                            interactionSource = remember(index) { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                        ) { onSelect(index) }
                        .semantics { role = Role.Tab },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.12f else 1f,
                        animationSpec = GlassSprings.pop,
                        label = "glassBottomBarIcon",
                    )
                    Icon(
                        icon, contentDescription = label, tint = contentColor,
                        modifier = Modifier.size(19.dp).graphicsLayer {
                            scaleX = iconScale; scaleY = iconScale
                        },
                    )
                    Text(
                        label,
                        color = contentColor,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

/**
 * Liquid-glass progress slider (iOS 26 style): a glass capsule track with a
 * glowing mint fill and a droplet thumb that swells while dragging.
 */
@Composable
fun GlassSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    // The span guard used to floor at 1f, which shrank the fill of every
    // sub-1 range (sheen 0..0.4, bounce 0..1) towards the left edge.
    val fraction = ((value - valueRange.start) /
        (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f))
        .coerceIn(0f, 1f)
    // The gesture block below is keyed only by the range, so it must read
    // the callbacks through updated state: capturing the first
    // composition's onValueChange meant a later drag copied a stale
    // GlassParams base and silently reverted the other sliders.
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    // Keyed by the bounce value (stage 3.9 round 2): the unkeyed
    // remember froze the damping at first composition, so dragging the
    // "Q弹强度" slider never changed this slider's own spring. Reading
    // bounce here recomposes the sliders on the Appearance page while it
    // drags — they are already recomposing from the params read above
    // them — and a running animation picks the new spec up on retarget.
    val bounce = GlassSettings.params.bounce
    val trackSpec = remember(bounce) {
        spring<androidx.compose.ui.unit.Dp>(dampingRatio = GlassSprings.slideDamping, stiffness = 500f)
    }
    val thumbSpec = remember(bounce) {
        spring<Float>(dampingRatio = GlassSprings.popDamping, stiffness = 500f)
    }
    val trackHeight by animateDpAsState(
        targetValue = if (dragging) 18.dp else 12.dp,
        animationSpec = trackSpec,
        label = "glassSliderTrack",
    )
    val thumbScale by animateFloatAsState(
        targetValue = if (dragging) 1.3f else 1f,
        animationSpec = thumbSpec,
        label = "glassSliderThumb",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value, valueRange)
                setProgress { target ->
                    currentOnValueChange(target.coerceIn(valueRange.start, valueRange.endInclusive))
                    currentOnFinished()
                    true
                }
            }
            // One gesture detector with direction locking, replacing the
            // old tap + horizontal-drag pair: inside a vertical scroll a
            // downward swipe starting on the slider used to fire the tap
            // detector first, changing (and persisting) the parameter
            // while the user only meant to scroll. Now nothing changes
            // until the touch proves horizontal (past touch slop, more
            // horizontal than vertical) or ends as a tap; a vertical
            // start is left unconsumed for the scroll and changes
            // nothing.
            .pointerInput(valueRange) {
                glassSliderGestures(
                    valueRange = valueRange,
                    onValueChange = { currentOnValueChange(it) },
                    onFinished = { currentOnFinished() },
                    setDragging = { dragging = it },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val trackWidth = maxWidth
        // Glass track: full-width and many on the Appearance page, so the
        // translucent in-page glass (tint, sheen, highlight rim, in-page
        // edge) instead of a backdrop lens per slider.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(50))
                .liquidGlass(
                    shape = RoundedCornerShape(50),
                    sampleBackdrop = false,
                    edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
                )
        ) {
            // Glowing fill.
            Box(
                modifier = Modifier
                    .width(trackWidth * fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.95f),
                            )
                        )
                    )
            )
        }
        // Droplet thumb. Positioned by layer translation, not offset:
        // the fraction changes every drag frame and offset would relayout
        // the thumb (and remeasure the track box) each time.
        val trackWidthPx = with(LocalDensity.current) { trackWidth.toPx() }
        val thumbRadiusPx = with(LocalDensity.current) { 15.dp.toPx() }
        Box(
            modifier = Modifier
                .size(30.dp)
                .graphicsLayer {
                    translationX = (trackWidthPx * fraction - thumbRadiusPx)
                        .coerceIn(0f, (trackWidthPx - thumbRadiusPx * 2f).coerceAtLeast(0f))
                    scaleX = thumbScale
                    scaleY = thumbScale
                }
                .clip(CircleShape)
                // The droplet thumb keeps real refraction (it is the
                // piece the finger reads as liquid), at compact sampling.
                .liquidGlass(
                    shape = CircleShape,
                    tint = GlassCanonical.selectedTint(MaterialTheme.colorScheme),
                    compactSample = true,
                )
        )
    }
}

/**
 * [GlassSlider]'s gesture loop: one detector with direction locking.
 * Nothing changes until the touch proves horizontal (past touch slop,
 * more horizontal than vertical) or ends as a tap within slop; a
 * vertical start is left unconsumed for the scrolling parent and
 * changes (and persists) nothing — the old tap + drag pair fired the
 * tap detector while the user only meant to scroll past the slider.
 */
private suspend fun PointerInputScope.glassSliderGestures(
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onFinished: () -> Unit,
    setDragging: (Boolean) -> Unit,
) {
    fun update(x: Float) {
        val f = (x / size.width).coerceIn(0f, 1f)
        onValueChange(valueRange.start + f * (valueRange.endInclusive - valueRange.start))
    }
    awaitPointerEventScope {
        while (true) {
            val down = awaitFirstDown(requireUnconsumed = false)
            val slop = viewConfiguration.touchSlop
            var locked = false
            var vertical = false
            var change = down
            var released = false
            while (change.pressed) {
                val event = awaitPointerEvent()
                val next = event.changes.firstOrNull { it.id == down.id } ?: break
                change = next
                if (!change.pressed) {
                    released = event.type == PointerEventType.Release
                    break
                }
                if (locked) {
                    change.consume()
                    update(change.position.x)
                } else if (!vertical) {
                    val dx = change.position.x - down.position.x
                    val dy = change.position.y - down.position.y
                    val absDx = if (dx < 0f) -dx else dx
                    val absDy = if (dy < 0f) -dy else dy
                    if (absDy > slop && absDy >= absDx) {
                        vertical = true
                    } else if (absDx > slop) {
                        locked = true
                        setDragging(true)
                        change.consume()
                        update(change.position.x)
                    }
                }
            }
            when {
                locked -> {
                    setDragging(false)
                    onFinished()
                }
                // A tap: press and release within touch slop, not
                // consumed by a scrolling parent.
                !vertical && released && !change.isConsumed -> {
                    update(change.position.x)
                    onFinished()
                }
                else -> Unit
            }
        }
    }
}

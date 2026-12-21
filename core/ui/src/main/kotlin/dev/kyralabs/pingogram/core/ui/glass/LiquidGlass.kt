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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
 * to 1 it is very elastic (~0.35). Reading [GlassSettings.params] in the
 * getter means composable callers recompose with the new spec as the
 * slider moves.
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
        val bounce = GlassSettings.params.bounce.coerceIn(0f, 1f)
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
)

object GlassSettings {
    var params by mutableStateOf(GlassParams())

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
        // Stage 2.5 defaults migration: persisted stage<=2.4 defaults
        // (lens 24/28, sheen 0.13, saturation 1.5, bg 0.45) would mask
        // the Kyant-tightened defaults forever; reset those five once.
        if (prefs.getInt("gp_defaults_v", 0) < 26) {
            prefs.edit()
                .putFloat("gp_refraction_height", d.refractionHeight)
                .putFloat("gp_refraction_amount", d.refractionAmount)
                .putFloat("gp_tint_scale", d.tintScale)
                .putFloat("gp_sheen", d.sheen)
                .putFloat("gp_saturation", d.saturation)
                .putFloat("gp_background_strength", d.backgroundStrength)
                .putInt("gp_defaults_v", 26)
                .apply()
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
    const val IN_PAGE_EDGE_ALPHA = 0f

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
 * This draws one tiny glass chip over its own recorded backdrop shortly
 * after launch (nearly invisible, bottom corner), so the programs are
 * compiled while the list idles, not on the owner's first tap.
 */
@Composable
fun GlassShaderWarmup(modifier: Modifier = Modifier) {
    var warmed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Let the first frames settle; warm during idle, not startup.
        kotlinx.coroutines.delay(600)
        warmed = true
        kotlinx.coroutines.delay(1200)
        warmed = false
    }
    if (!warmed) return
    val backdrop = rememberGlassBackdrop()
    Box(modifier.size(48.dp)) {
        Box(Modifier.fillMaxSize().glassAuroraBackground().glassBackdropSource(backdrop))
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            Box(
                Modifier
                    .size(40.dp)
                    .alpha(0.02f)
                    .liquidGlass(),
            )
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
    glassAuroraBackground().glassBackdropSource(backdrop)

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

/** Decodes the custom background like AiYuPlayer AppBackground (full res, sample only past 4320x7680). */
// Stage 3.2 perf: one shared decode. Every screen's glassContentSource used
// to decode the full-resolution custom background again (4+ copies in RAM).
private var customBackgroundCacheUri: Uri? = null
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
        customBackgroundCache = if (uri == null) null else withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val bytes = input.readBytes()
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / sample > 4320 || bounds.outHeight / sample > 7680) sample *= 2
                    BitmapFactory.decodeByteArray(
                        bytes, 0, bytes.size,
                        BitmapFactory.Options().apply { inSampleSize = sample },
                    )?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
    return if (uri == null) null else customBackgroundCache
}

private fun DrawScope.drawCustomBackground(bitmap: ImageBitmap, blurDp: Float) {
    // Original image, centre-crop, no scrim/darkening (owner rule).
    val scale = maxOf(size.width / bitmap.width, size.height / bitmap.height)
    val srcW = (size.width / scale).toInt().coerceIn(1, bitmap.width)
    val srcH = (size.height / scale).toInt().coerceIn(1, bitmap.height)
    val srcX = (bitmap.width - srcW) / 2
    val srcY = (bitmap.height - srcH) / 2
    if (blurDp > 0.05f) {
        val paint = android.graphics.Paint().apply {
            isFilterBitmap = true
            maskFilter = android.graphics.BlurMaskFilter(blurDp.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        drawContext.canvas.nativeCanvas.drawBitmap(
            bitmap.asAndroidBitmap(),
            android.graphics.Rect(srcX, srcY, srcX + srcW, srcY + srcH),
            android.graphics.RectF(0f, 0f, size.width, size.height),
            paint,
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
    // Painted twice, deliberately: the recorded layer is what in-page
    // glass samples, the outer drawBehind is what the eye sees. Stage
    // 2.3's first cut painted only inside the recording and the aurora
    // never reached the screen (self-check pixels: uniform near-white),
    // while buttons sampled the hidden colours flat — the same trap as
    // stage 2.1's blue plastic. Same drawing both times, so sampled
    // scene and visible scene match, as the floating bar's do.
    Box(
        if (visible) modifier.cachedAuroraBackground(custom) else modifier
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .glassBackdropSource(backdrop)
                .cachedAuroraBackground(custom)
        )
    }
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
 * gradient passes at 120 Hz. Rasterise once into a bitmap (rebuilt only
 * when size/theme/strength changes — snapshot reads inside drawWithCache
 * invalidate the cache, not composition) and blit it. Same pixels.
 */
@Composable
private fun Modifier.cachedAuroraBackground(custom: ImageBitmap?): Modifier {
    val colors = MaterialTheme.colorScheme
    // Stage 3.3 pull perf: drawWithCache re-runs whenever the size changes,
    // and a pull-down header used to shrink the recorded list box every
    // frame — re-rasterising ten full-screen gradients into a fresh bitmap
    // per frame. Keep the bitmap in a holder and reuse it while the width,
    // theme and strength hold and it is at least as tall as asked: the
    // aurora is soft glows, drawing its top crop at a shorter height is the
    // same picture. It is rebuilt only when it must grow or its inputs change.
    val holder = remember { AuroraBitmapHolder() }
    return drawWithCache {
        val strength = GlassSettings.params.backgroundStrength.coerceIn(0f, 1.5f)
        val bgBlur = GlassSettings.params.backgroundBlur
        if (custom != null) {
            onDrawBehind { drawAurora(colors, strength, custom, bgBlur) }
        } else {
            val w = size.width.toInt().coerceAtLeast(1)
            val h = size.height.toInt().coerceAtLeast(1)
            val cached = holder.bitmap
            val bitmap =
                if (
                    cached != null && holder.width == w && holder.height >= h &&
                    holder.colors == colors && holder.strength == strength && holder.bgBlur == bgBlur
                ) {
                    cached
                } else {
                    ImageBitmap(w, h).also { fresh ->
                        CanvasDrawScope().draw(this, layoutDirection, Canvas(fresh), size) {
                            drawAurora(colors, strength, null, bgBlur)
                        }
                        holder.bitmap = fresh
                        holder.width = w
                        holder.height = h
                        holder.colors = colors
                        holder.strength = strength
                        holder.bgBlur = bgBlur
                    }
                }
            onDrawBehind {
                drawImage(
                    image = bitmap,
                    srcSize = IntSize(size.width.toInt().coerceAtMost(bitmap.width), size.height.toInt().coerceAtMost(bitmap.height)),
                    dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                )
            }
        }
    }
}

/** The aurora bitmap [cachedAuroraBackground] reuses across size changes (stage 3.3). */
private class AuroraBitmapHolder {
    var bitmap: ImageBitmap? = null
    var width: Int = 0
    var height: Int = 0
    var colors: ColorScheme? = null
    var strength: Float = Float.NaN
    var bgBlur: Float = Float.NaN
}

private fun DrawScope.drawAurora(
    colors: ColorScheme,
    strength: Float,
    custom: ImageBitmap? = null,
    bgBlur: Float = 0f,
) {
    if (custom != null) {
        drawCustomBackground(custom, bgBlur)
        return
    }
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.verticalGradient(
            listOf(colors.surface, colors.surfaceContainer),
        )
    )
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
            size = androidx.compose.ui.geometry.Size(w * 1.1f, h * 0.075f),
        )
    }
}

private fun DrawScope.drawGlassSurface(tint: Color, press: Float, body: Color = Color.Transparent) {
    val p = GlassSettings.params
    // Stage 1.2: a whisper of the outline role in the body, so glass on a flat
    // near-white background has a silhouette at all (owner screenshots: buttons
    // read as bare icons/text). Callers with edgeAlpha 0 (the navigation bar,
    // owner-approved as-is) pass no body and are unchanged.
    if (body != Color.Transparent) drawRect(body)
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
    // In-page显形 edge over the canonical white highlight; 0 keeps the
    // original white-only highlight (navigation bar, owner-approved as-is).
    edgeAlpha: Float = GlassCanonical.IN_PAGE_EDGE_ALPHA,
): Modifier = composed {
    val backdrop = LocalGlassBackdrop.current
    // Stage 3.2 perf: GlassParams is read inside the draw-phase lambdas
    // below, not in composition — dragging a slider used to recompose
    // every glass component in the tree (1194 call sites).
    val edge = MaterialTheme.colorScheme.outline
    val resolvedTint =
        if (tint == Color.Unspecified) GlassCanonical.surfaceTint(MaterialTheme.colorScheme) else tint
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
                val press = pressProgress().coerceIn(0f, 1f)
                padding = maxOf(padding, 40.dp.toPx())
                vibrancy(gp.saturation)
                if (gp.blur > 0.05f) {
                    blur(gp.blur.dp.toPx(), gp.blur.dp.toPx())
                } else {
                    downscaleFactor = 1f
                }
                lens(
                    refractionHeight = gp.refractionHeight.dp.toPx(),
                    refractionAmount = (gp.refractionAmount + 14f * press).dp.toPx() * refractionScale,
                    depthEffect = press > 0.01f, // AiYuPlayer
                    chromaticAberration = gp.chromaticAberration + 0.5f * press, // AiYuPlayer
                )
            },
            layerBlock = {
                val press = pressProgress().coerceIn(0f, 1f)
                scaleX = 1f + (pressScaleX - 1f) * press
                scaleY = 1f + (pressScaleY - 1f) * press
            },
            onDrawSurface = {
                drawGlassSurface(
                    resolvedTint,
                    pressProgress().coerceIn(0f, 1f),
                    body = Color.Transparent,
                )
            },
            onDrawFront = {
                drawGlassHighlight(shape, pressProgress().coerceIn(0f, 1f), edge, edgeAlpha)
            },
        )
    } else {
        // Fallback glass for API < 33 or lightweight buttons.
        Modifier
            .graphicsLayer {
                val press = pressProgress().coerceIn(0f, 1f)
                scaleX = 1f + (pressScaleX - 1f) * press
                scaleY = 1f + (pressScaleY - 1f) * press
            }
            .drawBehind {
                val press = pressProgress().coerceIn(0f, 1f)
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
                    body = Color.Transparent,
                )
                }
                drawGlassHighlight(shape, press, edge, edgeAlpha)
            }
    }
}

// ---------------------------------------------------------------------------
// Glass button components — used for every button in the app.
// ---------------------------------------------------------------------------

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
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressAnim = remember { Animatable(0f) }
    LaunchedEffect(pressed) {
        pressAnim.animateTo(if (pressed) 1f else 0f, if (pressed) GlassSprings.pressIn else GlassSprings.pressOut)
    }
    val press: () -> Float = { pressAnim.value }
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
    // Stage 3.3: a button gated by a reveal animation (the pull shortcuts)
    // is disabled until it has mostly appeared but must not dim while it
    // fades in; it passes 1f and lets the reveal's own alpha speak.
    disabledAlpha: Float = 0.45f,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressAnim = remember { Animatable(0f) }
    LaunchedEffect(pressed) {
        pressAnim.animateTo(if (pressed) 1f else 0f, if (pressed) GlassSprings.pressIn else GlassSprings.pressOut)
    }
    val press: () -> Float = { pressAnim.value }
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
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .liquidGlass(shape = shape, tint = tint, sampleBackdrop = sampleBackdrop)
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
        // Stage 3.4, KSU BottomBarMiuix / DampedDragAnimation model: the
        // indicator is one Animatable driven by the lead spring; its
        // velocity stretches the capsule (trailing-edge lag) and squashes
        // it vertically, read in the layer phase so travel never
        // recomposes the bar. Spec read without observation (stage 3.2).
        val indicator = remember { Animatable(selectedIndex.toFloat()) }
        LaunchedEffect(selectedIndex) {
            val spec = androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
                GlassSprings.indicatorLead
            }
            indicator.animateTo(selectedIndex.toFloat(), spec)
        }
        Box(
            modifier = Modifier
                .offset {
                    androidx.compose.ui.unit.IntOffset(
                        x = (itemWidth * indicator.value).roundToPx(), y = 0,
                    )
                }
                .width(itemWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    val stretch = (kotlin.math.abs(indicator.velocity) * 0.10f).coerceAtMost(0.22f)
                    scaleX = 1f + stretch
                    scaleY = 1f - stretch * 0.35f
                }
                .clip(shape)
                .liquidGlass(
                    shape = shape,
                    tint = GlassCanonical.selectedTint(MaterialTheme.colorScheme),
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
    val fraction = ((value - valueRange.start) /
        (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f))
        .coerceIn(0f, 1f)
    val trackSpec = remember {
        Snapshot.withoutReadObservation {
            spring<androidx.compose.ui.unit.Dp>(dampingRatio = GlassSprings.slideDamping, stiffness = 500f)
        }
    }
    val thumbSpec = remember {
        Snapshot.withoutReadObservation {
            spring<Float>(dampingRatio = GlassSprings.popDamping, stiffness = 500f)
        }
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
            .pointerInput(valueRange) {
                fun update(x: Float) {
                    val f = (x / size.width).coerceIn(0f, 1f)
                    onValueChange(
                        valueRange.start + f * (valueRange.endInclusive - valueRange.start)
                    )
                }
                detectTapGestures { offset ->
                    update(offset.x)
                    onValueChangeFinished()
                }
            }
            .pointerInput(valueRange) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        onValueChange(
                            valueRange.start +
                                f * (valueRange.endInclusive - valueRange.start)
                        )
                    },
                    onDragEnd = {
                        dragging = false
                        onValueChangeFinished()
                    },
                    onDragCancel = {
                        dragging = false
                        onValueChangeFinished()
                    },
                ) { change, _ ->
                    change.consume()
                    val f = (change.position.x / size.width).coerceIn(0f, 1f)
                    onValueChange(
                        valueRange.start + f * (valueRange.endInclusive - valueRange.start)
                    )
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val trackWidth = maxWidth
        // Glass track.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(50))
                .liquidGlass(shape = RoundedCornerShape(50))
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
        // Droplet thumb.
        Box(
            modifier = Modifier
                .offset(x = (trackWidth * fraction - 15.dp).coerceIn(0.dp, trackWidth - 30.dp))
                .size(30.dp)
                .graphicsLayer {
                    scaleX = thumbScale
                    scaleY = thumbScale
                }
                .clip(CircleShape)
                .liquidGlass(
                    shape = CircleShape,
                    tint = GlassCanonical.selectedTint(MaterialTheme.colorScheme),
                )
        )
    }
}

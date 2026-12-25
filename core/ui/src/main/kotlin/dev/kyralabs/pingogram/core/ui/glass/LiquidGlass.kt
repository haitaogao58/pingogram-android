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
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kyralabs.pingogram.core.ui.glass.liquid.InnerShadow
import dev.kyralabs.pingogram.core.ui.glass.liquid.innerShadow
import dev.kyralabs.pingogram.core.ui.glass.liquid.lens
import dev.kyralabs.pingogram.core.ui.glass.liquid.vibrancy
import dev.kyralabs.pingogram.core.ui.image.gaussianBlur
import dev.kyralabs.pingogram.core.ui.theme.PingogramColors
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

/** The recorded app background that glass buttons refract. */
@Stable
class GlassBackdrop(val layerBackdrop: LayerBackdrop)

val LocalGlassBackdrop = compositionLocalOf<GlassBackdrop?> { null }

/** Stage 5.5: true inside a modal window (sheet/dialog). In-window rows default to Half
 * refraction, but a separate window cannot sample the activity recording reliably, so
 * glassBody forces the Fallback recipe there; the modal container itself (Menu/Sheet/
 * Dialog tint) draws a blurred wallpaper snapshot instead (see glassBody). */
val LocalGlassModalSurface = compositionLocalOf { false }

/**
 * Stage 6.5: a snapshot of the current conversation's wallpaper, provided
 * inside a chat (see ConversationModalSnapshotProvider) so modal glass
 * (menu/sheet/dialog containers, which cannot sample the activity
 * recording from their own window) blurs the chat's own wallpaper as its
 * body instead of the global one. Null outside a chat: the global
 * wallpaper snapshot is used, as before.
 */
val LocalGlassModalSnapshot = compositionLocalOf<ImageBitmap?> { null }

/**
 * Stage 6.6 (owner: 这个液态玻璃不能穿透这一层, 模糊呀, 要不然看上去
 * 很丑): true inside a floating overlay layer whose glass carries its
 * own text over live content — the long-press message menu (action
 * groups, delete group, quick-reaction pill and its buttons). Such
 * glass samples the sharp recording, so with the 背景模糊 slider low
 * (default 0) the messages behind read straight through the menu text.
 * Frosted glass keeps the canonical tint/rim/lens but its sampled
 * scene is blurred at least [FROSTED_MIN_BLUR_DP] (the same 16dp the
 * conversation behind the menu is blurred by, so inside and outside
 * the menu are one frosted scene), plus the owner's 背景模糊 on top,
 * capped at 24dp like every sampling blur. Bubble tints are exempt:
 * they keep 消息模糊 alone, so the lifted message itself is unchanged.
 * Separate-window modal containers (Menu/Sheet/Dialog tints) do not
 * need this: their snapshot body is already blurred 16dp+.
 */
val LocalGlassFrosted = compositionLocalOf { false }

/** Minimum sampling blur (dp) of frosted overlay glass; see [LocalGlassFrosted]. */
internal const val FROSTED_MIN_BLUR_DP = 16f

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

    // Stage 4.0: page transitions are not springs and not defined here —
    // PageMotion.kt owns the one page clock (320ms soft ease-out, enter = exit).
    // The springs below are only where elasticity is the point: press,
    // the bottom-bar indicator, small popups, list item placement.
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
            // Default -> natural, pulled full -> very elastic. Stage
            // 5.7: 0.35 read as "no effect" on the owner device (press
            // squash is only 3%), so full pull now lands at 0.18 and
            // the press scale below grows with the slider too.
            natural + (0.18f - natural) * ((bounce - NATURAL_BOUNCE) / (1f - NATURAL_BOUNCE))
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
    // "消息模糊" 0..24dp (stage 5.6 cap; was 40) (stage 4.6, owner: 消息上的模糊要可以调节):
    // blur radius applied to the wallpaper sampled behind message
    // bubbles only, so a patterned wallpaper (the owner's maths-formula
    // one) softens behind the bubble instead of cutting through the
    // text. Default 14dp visibly softens the pattern while the bubble
    // stays liquid glass (refraction, dispersion, rim); 0 = sharp
    // wallpaper through the same glass.
    val messageBlur: Float = 14f,
    // "置顶栏底色" 0..0.85 (stage 6.4, owner: 群组置顶栏背景完全透明且无法调节):
    // the pinned bar used the bar pill's 0.05 surface tint, invisible over
    // a busy wallpaper; its own opacity, default readable, refraction kept.
    val pinnedBarOpacity: Float = 0.42f,
    // "白边强度" 0..2 (stage 6.5, owner: 全局液态玻璃的白边要可以调):
    // multiplier on the canonical rim highlight alpha. Default 1 is
    // exactly the bar's rim as before; 0 removes the white edge, 2
    // doubles it (alphas clamp at 1). The highlight slider still scales
    // the same rim; this is the owner's dedicated white-edge knob.
    val rimIntensity: Float = 1f,
)

object GlassSettings {
    var params by mutableStateOf(GlassParams())

    /** Custom background image (AiYuPlayer background_uri), null = aurora. */
    var backgroundUri by mutableStateOf<Uri?>(null)

    /**
     * Stage 5.7: local conversation wallpapers picked from the album,
     * keyed by chat id (0 = the default for every conversation).
     * Telegram only lets a private/secret chat carry its own background
     * (SetChatBackground), so groups/channels had no way to set an album
     * photo at all (owner: 对话壁纸设定不了相册照片) — these live on the
     * device, apply at once, and never touch the global wallpaper.
     */
    var chatWallpaperUris by mutableStateOf<Map<Long, String>>(emptyMap())
        private set

    /** The local album wallpaper for [chatId], else the default one. */
    fun chatWallpaperUri(chatId: Long): String? =
        chatWallpaperUris[chatId] ?: chatWallpaperUris[0L]

    fun setChatWallpaper(context: Context, chatId: Long, uri: Uri?) {
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        chatWallpaperUris = if (uri == null) {
            chatWallpaperUris - chatId
        } else {
            chatWallpaperUris + (chatId to uri.toString())
        }
        val edit = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (uri == null) edit.remove("chat_wallpaper_$chatId")
        else edit.putString("chat_wallpaper_$chatId", uri.toString())
        edit.apply()
    }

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
            blur = prefs.getFloat("gp_blur", d.blur).coerceIn(0f, 12f),
            saturation = prefs.getFloat("gp_saturation", d.saturation),
            bounce = prefs.getFloat("gp_bounce", d.bounce),
            backgroundStrength = prefs.getFloat("gp_background_strength", d.backgroundStrength),
            backgroundBlur = prefs.getFloat("bg_blur", d.backgroundBlur).coerceIn(0f, 20f),
            messageBlur = prefs.getFloat("gp_message_blur", d.messageBlur).coerceIn(0f, 24f),
            pinnedBarOpacity = prefs.getFloat("gp_pinned_opacity", d.pinnedBarOpacity).coerceIn(0f, 0.85f),
            rimIntensity = prefs.getFloat("gp_rim_intensity", d.rimIntensity).coerceIn(0f, 2f),
        )
        backgroundUri = prefs.getString("background_uri", null)?.let { Uri.parse(it) }
        chatWallpaperUris = prefs.all.entries.mapNotNull { (key, value) ->
            val id = key.removePrefix("chat_wallpaper_").toLongOrNull()
            if (key.startsWith("chat_wallpaper_") && id != null && value is String) id to value else null
        }.toMap()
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
            .putFloat("gp_message_blur", gp.messageBlur)
            .putFloat("gp_pinned_opacity", gp.pinnedBarOpacity)
            .putFloat("gp_rim_intensity", gp.rimIntensity)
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
 * Stage 4.2 (owner): the bar is the one standard, everywhere — no
 * in-page outline addition. The grey edge / white rim variants other
 * surfaces had (stage 4.1's in-page edge alpha) read cheap next to the
 * bar and are deleted: every glass surface draws exactly the bar's
 * highlight (see drawGlassHighlight) over the same thin tint and lens.
 * Stage 4.2b (sister review): the entry is locked — callers name a
 * [GlassTint] role and a [GlassSampling] tier, never a raw colour, an
 * alpha, a refraction scale or a press value (press lives only on
 * [canonicalGlassInteractive]). Alpha recipes are internal to the role.
 */
/** Stage 3.1 (owner): every settings/profile row and card is the same
 * rounded rectangle — no segmented square/round mix. */
val GlassRowShape: Shape = RoundedCornerShape(20.dp)

object GlassCanonical {
    const val SURFACE_TINT_ALPHA = 0.05f
    const val SELECTED_TINT_ALPHA = 0.32f
    const val PRIMARY_TINT_ALPHA = 0.5f
    const val REFRACTION_SCALE = 1f

    fun surfaceTint(colors: ColorScheme): Color =
        colors.surfaceContainerHigh.copy(alpha = SURFACE_TINT_ALPHA)

    fun selectedTint(colors: ColorScheme): Color =
        colors.secondaryContainer.copy(alpha = SELECTED_TINT_ALPHA)

    fun primaryTint(colors: ColorScheme): Color =
        colors.primary.copy(alpha = PRIMARY_TINT_ALPHA)
}

/**
 * How much backdrop a glass surface samples (stage 4.2b). True sampling
 * is explicit opt-in: the default everywhere is [Fallback], so a new
 * surface cannot silently add a per-item lens to a scrolling list.
 *
 * [Full] is the floating navigation bar alone (pill + selected
 * indicator, full-resolution, byte-identical to the canonical bar).
 * [Half] is the floating chrome around it — folder bar shell and its
 * selected chip, top bars, composer pill, FABs, in-window floating
 * toolbars/pills and selected chips — and, since stage 4.3, the
 * chat-list rows (owner: every conversation row liquid glass like
 * the bar; they sample the static aurora backdrop, never the list
 * recording they sit in) — sampling at half resolution per
 * axis (`downscaleFactor = 2`). [Fallback] is everything else
 * repeated, small or in a separate window (cards, bubbles, settings
 * rows, chips, menus, sheets, dialogs): the same surface recipe and
 * rim, no lens. Separate-window surfaces cannot sample the recording
 * in the activity window at all, so modal sheets/dialogs/menus stay
 * [Fallback] even though they are modal.
 */
enum class GlassSampling { Full, Half, Fallback }

/**
 * The semantic tint roles a glass surface may name (stage 4.2b). The
 * hue and alpha recipe of each role is internal ([resolve]); callers
 * cannot pass an arbitrary [Color] or alpha around the bar's recipe.
 * Roles were induced from the call sites that existed at 4.2: near
 * duplicate alphas of one hue (0.25/0.28/0.35/0.38 secondaryContainer,
 * 0.85/0.88 dialog surfaces, …) consolidate onto the one role alpha.
 * Bubble roles resolve from the theme's bubble colours (own / other /
 * selected / channel / the eight sender hues, vivid and tinted) at the
 * bubble alpha, so sender hues survive the lock.
 */
enum class GlassTint {
    /** The bar pill: surfaceContainerHigh at the canonical thin alpha. */
    Surface,
    /** surfaceContainerHighest at the canonical thin alpha (header discs). */
    SurfaceHighest,
    /** The bar's selected indicator: secondaryContainer. */
    Selected,
    /** A strongly selected chip/button: secondaryContainer, deeper. */
    SelectedStrong,
    PrimaryContainer,
    PrimaryContainerStrong,
    TertiaryContainer,
    /** Filled primary: primary at the canonical primary alpha. */
    Primary,
    PrimarySoft,
    /** Destructive container: errorContainer. */
    Error,
    /** Badge-grade error fill. */
    ErrorStrong,
    /** Dropdown/menu group surface (separate window, fallback). */
    Menu,
    /** Bottom-sheet surface (separate window, fallback). */
    Sheet,
    /** Dialog surface (separate window, fallback). */
    Dialog,
    /** Snackbar/tooltip inverse surface. */
    Inverse,
    /** List row / settings row surface. */
    Row,
    /** Chat-list row surface (stage 4.3): true Half-tier refraction of
     * the aurora backdrop like the bar, so the tint stays thinner than
     * [Row]'s fallback veil — the sampled aurora is the body, this only
     * lifts text contrast over it. */
    ChatRow,
    /** Card / panel surface (a Material Surface container). */
    Card,
    /** Top-bar / header strip surface. */
    TopBar,
    /** Composer pill / search header panel surface. */
    Panel,
    /** Pinned-messages bar (stage 6.4): surface at the user's 置顶栏底色 opacity. */
    PinnedBar,
    /** No tint: rim and sheen only (a button on an already-glass pill). */
    Transparent,
    BubbleOwn,
    BubbleOther,
    BubbleSelected,
    BubbleChannel,
    BubbleHueVivid0, BubbleHueVivid1, BubbleHueVivid2, BubbleHueVivid3,
    BubbleHueVivid4, BubbleHueVivid5, BubbleHueVivid6, BubbleHueVivid7,
    BubbleHueTinted0, BubbleHueTinted1, BubbleHueTinted2, BubbleHueTinted3,
    BubbleHueTinted4, BubbleHueTinted5, BubbleHueTinted6, BubbleHueTinted7,
    ;

    internal val isBubble: Boolean get() = ordinal >= BubbleOwn.ordinal

    internal fun resolve(scheme: ColorScheme, bubbles: PingogramColors?): Color {
        // Stage 6.7 (owner: 暗色模式还存在很多假液态玻璃): the thick
        // roles were calibrated on light schemes, where surface is
        // near-white and a 0.35–0.62 veil still lets the lens show.
        // In a dark scheme the same alphas are near-black (or deep
        // container) slabs that bury the refraction — rows, cards,
        // panels, the folder shell and modal bodies read as flat
        // grey plates. Dark alphas step down so the sampled scene
        // stays the body; text contrast is carried by the dark-dimmed
        // global wallpaper (drawAurora) and the frosted modal snapshot.
        // Surface / SurfaceHighest / Selected are untouched: they are
        // the floating bar pill and its indicator, whose dark look is
        // the canonical standard and must not move.
        val dark = scheme.surface.luminance() < 0.5f
        fun a(light: Float, darkAlpha: Float) = if (dark) darkAlpha else light
        return when (this) {
        Surface -> GlassCanonical.surfaceTint(scheme)
        SurfaceHighest -> scheme.surfaceContainerHighest.copy(alpha = GlassCanonical.SURFACE_TINT_ALPHA)
        Selected -> GlassCanonical.selectedTint(scheme)
        SelectedStrong -> scheme.secondaryContainer.copy(alpha = a(0.55f, 0.42f))
        PrimaryContainer -> scheme.primaryContainer.copy(alpha = GlassCanonical.SELECTED_TINT_ALPHA)
        PrimaryContainerStrong -> scheme.primaryContainer.copy(alpha = a(0.6f, 0.45f))
        TertiaryContainer -> scheme.tertiaryContainer.copy(alpha = a(0.6f, 0.45f))
        Primary -> GlassCanonical.primaryTint(scheme)
        PrimarySoft -> scheme.primary.copy(alpha = 0.38f)
        Error -> scheme.errorContainer.copy(alpha = a(0.45f, 0.38f))
        ErrorStrong -> scheme.error.copy(alpha = 0.85f)
        Menu -> scheme.surface.copy(alpha = a(0.52f, 0.42f)) // stage 5.5: over blurred wallpaper snapshot
        Sheet -> scheme.surface.copy(alpha = a(0.58f, 0.46f)) // stage 6.0: thicker over the snapshot so nothing behind reads through
        Dialog -> scheme.surface.copy(alpha = a(0.58f, 0.46f)) // stage 5.5: over blurred wallpaper snapshot
        Inverse -> scheme.inverseSurface.copy(alpha = a(0.82f, 0.62f))
        Row -> scheme.surface.copy(alpha = a(0.38f, 0.22f))
        ChatRow -> scheme.surface.copy(alpha = 0.16f) // stage 4.4: thinner, aurora shows through the row face
        Card -> scheme.surface.copy(alpha = a(0.55f, 0.34f))
        TopBar -> scheme.surface.copy(alpha = a(0.35f, 0.22f))
        Panel -> scheme.surfaceContainerHigh.copy(alpha = a(0.62f, 0.40f))
        PinnedBar -> scheme.surface.copy(alpha = GlassSettings.params.pinnedBarOpacity.coerceIn(0f, 0.85f))
        Transparent -> Color.Transparent
        BubbleOwn -> bubbles!!.outgoingBubble.container.copy(alpha = a(BUBBLE_TINT_ALPHA, 0.58f))
        BubbleOther -> bubbles!!.incomingBubble.container.copy(alpha = a(BUBBLE_TINT_ALPHA, 0.58f))
        BubbleSelected -> bubbles!!.selectedBubble.container.copy(alpha = a(BUBBLE_TINT_ALPHA, 0.58f))
        BubbleChannel -> bubbles!!.channelPostBubble.container.copy(alpha = a(BUBBLE_TINT_ALPHA, 0.58f))
        else -> {
            val hues = bubbles!!.senderHues
            val vivid = ordinal < BubbleHueTinted0.ordinal
            val index = ordinal - if (vivid) BubbleHueVivid0.ordinal else BubbleHueTinted0.ordinal
            val container = if (vivid) hues[index].vivid.container else hues[index].tinted.container
            container.copy(alpha = a(BUBBLE_TINT_ALPHA, 0.58f))
        }
        }
    }

    companion object {
        /** How opaque a bubble's container stays: translucent glass, still readable over a wallpaper. */
        internal const val BUBBLE_TINT_ALPHA = 0.66f // stage 4.6: thinner so the blurred, refracted wallpaper is the bubble body

        /** The sender-hue bubble role for [index] (0..7), vivid or tinted. */
        fun bubbleHue(index: Int, vivid: Boolean): GlassTint =
            entries[(if (vivid) BubbleHueVivid0.ordinal else BubbleHueTinted0.ordinal) + index.mod(8)]
    }
}

/**
 * Classifies a Material container colour (the GlassMaterial mirrors
 * receive `ButtonColors`/`CardColors`/… from their callers) onto the
 * nearest [GlassTint] role by hue, so the mirrors cannot smuggle an
 * arbitrary colour or alpha into the glass either. An unspecified or
 * transparent container takes [fallback]; an unrecognised hue also
 * takes [fallback] rather than inventing a recipe.
 */
internal fun glassTintRole(container: Color?, scheme: ColorScheme, fallback: GlassTint): GlassTint {
    if (container == null || container == Color.Unspecified || container.alpha == 0f) return fallback
    fun same(role: Color) = container.copy(alpha = 1f) == role.copy(alpha = 1f)
    return when {
        same(scheme.primary) -> GlassTint.Primary
        same(scheme.primaryContainer) -> GlassTint.PrimaryContainerStrong
        same(scheme.secondaryContainer) -> GlassTint.SelectedStrong
        same(scheme.tertiaryContainer) -> GlassTint.TertiaryContainer
        same(scheme.error) -> GlassTint.ErrorStrong
        same(scheme.errorContainer) -> GlassTint.Error
        same(scheme.surface) -> GlassTint.Row
        same(scheme.surfaceContainer) -> GlassTint.Card
        same(scheme.surfaceContainerLow) -> GlassTint.Card
        same(scheme.surfaceContainerLowest) -> GlassTint.Card
        same(scheme.surfaceContainerHigh) -> GlassTint.Panel
        same(scheme.surfaceContainerHighest) -> GlassTint.Panel
        same(scheme.inverseSurface) -> GlassTint.Inverse
        else -> fallback
    }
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
        // Recording layer outside, aurora inside it (stage 4.2b, see
        // glassContentSource): the warmup chip must sample the aurora
        // for the lens programs to compile on the real path.
        Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).glassAuroraBackground())
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            Box(
                Modifier
                    .size(40.dp)
                    .alpha(0.02f)
                    .canonicalGlass(sampling = GlassSampling.Full),
            )
            // Stage 4.3: the Half tier (folder shell, composer, chat
            // rows) is a different downscale variant; warm it too so
            // the first chat/settings entry does not compile it.
            Box(
                Modifier
                    .size(40.dp)
                    .alpha(0.02f)
                    .canonicalGlass(sampling = GlassSampling.Half),
            )
            // Stage 4.6: bubbles sample at Half with the message-blur
            // radius; warm that blur variant too.
            Box(
                Modifier
                    .size(40.dp)
                    .alpha(0.02f)
                    .canonicalGlass(tint = GlassTint.BubbleOther, sampling = GlassSampling.Half),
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
    // Stage 4.2b order fix: the recording layer must be the OUTER
    // modifier and the aurora inside it. Modifier chains apply
    // outside-in, and layerBackdrop records what is drawn after it in
    // the chain (its content); with the aurora first it was painted
    // outside the recording, so glass sampling this backdrop refracted
    // the content over an empty background instead of the aurora the
    // eye sees — the same order GlassBackdropBackground already used
    // for its inner recording box.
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
    val cappedBlur = blurDp.coerceIn(0f, 24f)
    if (cappedBlur > 0.05f) {
        // Stage 5.6: BlurMaskFilter only blurs the alpha mask, so an
        // opaque wallpaper smeared into horizontal streaks. Stage 6.5
        // (owner: 壁纸模糊拉大变马赛克方块, 模糊逻辑错了): the 5.6
        // replacement shrank the crop to its final tiny size in ONE
        // filtered draw. A single bilinear step from full size to
        // 1/19 samples only a 2x2 texel neighbourhood per output
        // pixel, so the small bitmap is aliased point samples, and
        // drawing it back up shows those samples as a mosaic of
        // squares instead of a smooth blur. Real blur here is:
        // (1) halve the crop repeatedly with filtering (each step is
        // a proper 2x2 average, together a mip chain), (2) a true
        // Gaussian pass on the small bitmap, sigma growing with the
        // slider, (3) filtered upscale. Bigger value = smaller
        // bitmap + wider sigma, monotonic, no squares, no streaks.
        // The small bitmap is rebuilt only when image/blur/size change.
        val factor = (1f + cappedBlur * 0.9f).coerceIn(1f, 19f)
        val smallW = (size.width / factor).toInt().coerceAtLeast(8)
        val smallH = (size.height / factor).toInt().coerceAtLeast(8)
        val key = "${System.identityHashCode(bitmap)}:${bitmap.width}x${bitmap.height}:$srcX,$srcY,$srcW,$srcH:$smallW,$smallH:${(cappedBlur * 10f).toInt()}"
        val cachedSmall = WallpaperBlurCache.bitmap?.takeIf { !it.isRecycled }
        // Stage 6.6 (owner: 长按点转发直接闪退): the chat modal snapshot
        // comes from GraphicsLayer.toImageBitmap(), a HARDWARE bitmap.
        // The mip chain below draws the source into software bitmaps,
        // and a software canvas rejects a hardware source with
        // "Software rendering doesn't support hardware bitmaps" — thrown
        // in the draw phase the first time a modal container (forward
        // sheet, delete dialog, reply-in-another-chat sheet) blurred
        // the snapshot as its body, killing the app. The long-press
        // menu itself never hit it (in-window Half sampling, no
        // snapshot), which is why only 转发 crashed. Convert hardware
        // sources to a software copy before the chain, and never let
        // a blur failure take the app down: fall back to the sharp
        // image under the modal tint and log it.
        val small: android.graphics.Bitmap? = try {
            if (WallpaperBlurCache.key == key && cachedSmall != null) {
                cachedSmall
        } else {
            val paint = android.graphics.Paint().apply { isFilterBitmap = true }
            val rawSource = bitmap.asAndroidBitmap()
            val source = when {
                rawSource.isRecycled -> throw IllegalStateException("wallpaper bitmap recycled")
                rawSource.config == android.graphics.Bitmap.Config.HARDWARE ->
                    rawSource.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                        ?: throw IllegalStateException("hardware wallpaper copy failed")
                else -> rawSource
            }
            // (1) Mip chain: halve until one more halving would pass
            // the target, then draw to the exact small size.
            var cur: android.graphics.Bitmap? = null
            var curW = srcW
            var curH = srcH
            while (curW / 2 >= smallW && curH / 2 >= smallH && curW / 2 >= 8 && curH / 2 >= 8) {
                val nextW = curW / 2
                val nextH = curH / 2
                val next = android.graphics.Bitmap.createBitmap(
                    nextW, nextH, android.graphics.Bitmap.Config.ARGB_8888,
                )
                val canvas = android.graphics.Canvas(next)
                val from = cur
                if (from == null) {
                    canvas.drawBitmap(
                        source,
                        android.graphics.Rect(srcX, srcY, srcX + srcW, srcY + srcH),
                        android.graphics.RectF(0f, 0f, nextW.toFloat(), nextH.toFloat()),
                        paint,
                    )
                } else {
                    canvas.drawBitmap(
                        from, null,
                        android.graphics.RectF(0f, 0f, nextW.toFloat(), nextH.toFloat()),
                        paint,
                    )
                    from.recycle()
                }
                cur = next
                curW = nextW
                curH = nextH
            }
            var bmp = android.graphics.Bitmap.createBitmap(
                smallW, smallH, android.graphics.Bitmap.Config.ARGB_8888,
            )
            val canvas = android.graphics.Canvas(bmp)
            val from = cur
            if (from == null) {
                canvas.drawBitmap(
                    source,
                    android.graphics.Rect(srcX, srcY, srcX + srcW, srcY + srcH),
                    android.graphics.RectF(0f, 0f, smallW.toFloat(), smallH.toFloat()),
                    paint,
                )
            } else {
                canvas.drawBitmap(
                    from, null,
                    android.graphics.RectF(0f, 0f, smallW.toFloat(), smallH.toFloat()),
                    paint,
                )
                from.recycle()
            }
            // (2) True Gaussian on the small bitmap. Skipped while the
            // small bitmap is still large (tiny blur values, where the
            // mip chain alone is already smooth and a full Gaussian
            // would cost main-thread time on every slider step).
            if (smallW <= 384) {
                val sigma = (cappedBlur * 0.28f).coerceIn(0.8f, 6f)
                val pixels = IntArray(smallW * smallH)
                bmp.getPixels(pixels, 0, smallW, 0, 0, smallW, smallH)
                val blurred = android.graphics.Bitmap.createBitmap(
                    gaussianBlur(pixels, smallW, smallH, sigma),
                    smallW, smallH, android.graphics.Bitmap.Config.ARGB_8888,
                )
                bmp.recycle()
                bmp = blurred
            }
            WallpaperBlurCache.key = key
            WallpaperBlurCache.bitmap = bmp
            bmp
        }
        } catch (e: Exception) {
            Log.w("BGlass", "wallpaper blur failed; drawing sharp under the tint", e)
            null
        }
        if (small != null) {
            val paint = android.graphics.Paint().apply { isFilterBitmap = true }
            // Overscan slightly so the softened edges never show a hard
            // transparent rim inside the page.
            val over = cappedBlur.dp.toPx()
            drawContext.canvas.nativeCanvas.drawBitmap(
                small,
                null,
                android.graphics.RectF(-over, -over, size.width + over, size.height + over),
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
    } else {
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(srcX, srcY),
            srcSize = IntSize(srcW, srcH),
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        )
    }
}

/** Single-entry cache for the downscaled blurred wallpaper (stage 5.6). Main thread only. */
private object WallpaperBlurCache {
    var key: String? = null
    var bitmap: android.graphics.Bitmap? = null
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
fun Modifier.glassAuroraBackground(useGlobalWallpaper: Boolean = true): Modifier {
    // Stage 4.8: the custom background is the global wallpaper — every
    // scene except the inside of a conversation, which keeps its own
    // chat wallpaper (ChatScreen passes false and gets plain aurora).
    val custom = if (useGlobalWallpaper) rememberCustomBackground() else null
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
    // Stage 4.3: the holder is process-wide, not per composition. Every
    // pushed page paints its own aurora root, and a fresh holder made
    // each destination rasterise ten full-screen gradients into a new
    // bitmap in its first transition frame — the click-then-stall the
    // owner felt on entering a chat or a settings page (Back was
    // smooth: nothing new composes). Pages now blit the shared bitmap.
    val holder = AuroraBitmapCache.holder
    // Stage 5.7: read in composition, not only inside drawWithCache —
    // the owner dragged 壁纸模糊 and saw nothing change; subscribing
    // here guarantees a fresh modifier (and redraw) per slider step.
    val strength = GlassSettings.params.backgroundStrength.coerceIn(0f, 1.5f)
    val bgBlur = GlassSettings.params.backgroundBlur.coerceIn(0f, 20f)
    return drawWithCache {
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

/** Process-wide aurora bitmap cache (stage 4.3, see [cachedAuroraBackground]). Main thread only. */
private object AuroraBitmapCache {
    val holder = AuroraBitmapHolder()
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
        // Stage 6.7 (owner: 暗色模式有黑印 + 很多假液态玻璃): the
        // global wallpaper was never dimmed for dark theme, so a light
        // photo stayed light while every tint, veil and label flipped
        // dark — near-black veils smeared grey over it, white labels
        // vanished on it, and sampled glass read as flat grey/white
        // plates instead of refracting a dark scene. Dark theme dims
        // the global wallpaper like chat wallpapers already dim
        // (ChatWallpaperLayer darkThemeDimming); light theme draws the
        // original image untouched. This is the one drawing both the
        // eye and the backdrop recording share, so sampled and visible
        // scenes stay identical.
        if (colors.surface.luminance() < 0.5f) {
            drawRect(Color.Black.copy(alpha = 0.42f))
        }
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
    // Stage 4.4 (owner: 对话列表没有背景，验证不了): the glows below
    // were multiplied by the default backgroundStrength 0.30, landing
    // at ~0.08 alpha — near-white, so the chat list read as having no
    // background at all and the rows' true refraction had nothing
    // visible to bend. The recipe itself is stronger now (same hues,
    // same places, every page alike — the chat page's included); the
    // user's strength slider still scales it, and dark themes take a
    // smaller boost since saturated colour already reads over a dark
    // surface (no neon).
    val boost = if (colors.surface.luminance() < 0.5f) 1.35f else 1.9f
    // AiYuPlayer's hues: Mint / Violet / Coral / sky blue.
    val mint = Color(0xFF5EEAD4)
    val violet = Color(0xFFA78BFA)
    val coral = Color(0xFFFB7185)
    val blue = Color(0xFF38BDF8)
    fun glow(color: Color, center: Offset, radius: Float, alpha: Float) {
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to color.copy(alpha = (alpha * strength * boost).coerceIn(0f, 1f)),
                    0.65f to color.copy(alpha = (alpha * 0.55f * strength * boost).coerceIn(0f, 1f)),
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
        color = violet.copy(alpha = (0.16f * strength * boost).coerceIn(0f, 1f)),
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
                    coral.copy(alpha = (0.14f * strength * boost).coerceIn(0f, 1f)),
                    Color.Transparent,
                )
            ),
            topLeft = Offset(-w * 0.2f, h * 0.62f),
            size = androidx.compose.ui.geometry.Size(w * 1.1f, h * 0.075f),
        )
    }
}

private fun DrawScope.drawGlassSurface(
    tint: Color,
    press: Float,
    body: Color = Color.Transparent,
    // Stage 4.2b: the fallback (unsampled) surface weakens its sheen —
    // the full-strength top band over a flat tint read as grey plastic
    // (white ~0.14 at the old stacked gradient, ~0.06 now). Sampled
    // surfaces (the bar above all) keep the canonical sheen untouched.
    fallback: Boolean = false,
    // Stage 4.2b: opt-in directional bottom shade for light floating
    // surfaces (folder bar, top bar, toolbar pill) whose outline would
    // otherwise rely on a grey edge. The bar passes 0 and is unchanged.
    elevationHint: Float = 0f,
) {
    val p = GlassSettings.params
    // No outline-coloured body (stage 4.2): the bar passes none, so
    // nothing else does either.
    if (body != Color.Transparent) drawRect(body)
    drawRect(tint.copy(alpha = (tint.alpha * p.tintScale).coerceIn(0f, 1f)))
    drawRect(
        brush = Brush.verticalGradient(
            // Stage 4.1: gentler sheen — the full-strength top band behind
            // row text read as an embossed ghost of the glyphs.
            0f to Color.White.copy(
                alpha = ((p.sheen * if (fallback) 0.45f else 0.65f) + 0.07f * press).coerceIn(0f, 1f),
            ),
            0.5f to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.02f),
        )
    )
    if (elevationHint > 0f) {
        drawRect(
            brush = Brush.verticalGradient(
                0.65f to Color.Transparent,
                1f to Color.Black.copy(alpha = (0.07f * elevationHint).coerceIn(0f, 1f)),
            )
        )
    }
}

/**
 * The highlight rim (stage 4.2: exactly the floating navigation bar's
 * white rim gradient, no grey outline stroke, no bottom shade, no
 * softened in-page variant), with the stage 4.2b geometry adaptation
 * inside the one implementation so callers cannot tune it per surface:
 *
 * - Rim width is `min(1.5dp, cornerRadius * 0.12)`, the radius derived
 *   from the shape's outline. The bar's pill radius (half its height)
 *   and every large-radius surface keep the canonical 1.5dp; a small
 *   corner (checkbox 7dp, tooltip 12dp) gets a proportionally thinner
 *   rim instead of a fat white frame.
 * - A long, small-corner surface (a wide bubble, a square card, a
 *   full-width row: corner radius well under half the short side)
 *   takes an edge-normal highlight — top edge strong, sides weak,
 *   bottom medium — instead of the bar's diagonal gradient, which on
 *   a long rectangle pools in two corners and leaves the long edges
 *   uneven. Full pills/circles (radius = half the short side, the bar
 *   included) keep the diagonal exactly.
 * - The edge-normal rim is inset by half its width, so the stroke
 *   sits inside the shape instead of being half-clipped by the
 *   caller's clip on edge-hugging rows. The diagonal (bar) rim keeps
 *   its exact original geometry, centred on the outline.
 */
private fun DrawScope.drawGlassHighlight(shape: Shape, press: Float) {
    // Stage 6.5: 白边强度 multiplies the rim alpha; default 1 keeps the
    // canonical bar rim byte-identical.
    val h = GlassSettings.params.highlight * GlassSettings.params.rimIntensity.coerceIn(0f, 2f)
    val outline = shape.createOutline(size, layoutDirection, this)
    val cornerRadius = when (outline) {
        is androidx.compose.ui.graphics.Outline.Rounded -> maxOf(
            outline.roundRect.topLeftCornerRadius.x,
            outline.roundRect.topRightCornerRadius.x,
            outline.roundRect.bottomRightCornerRadius.x,
            outline.roundRect.bottomLeftCornerRadius.x,
        )
        else -> 0f
    }
    // Stage 9.3 (owner screenshot: 顶栏圆钮一圈白边, 有一块遮挡):
    // on a small near-square surface (the 36-48dp header circles) the
    // canonical 1.5dp diagonal rim wraps the whole disc at full
    // strength and reads as a white outline ring, unlike the long
    // bar pill where the gradient pools at the ends. Geometry
    // adaptation, same family as the small-corner rule below: discs
    // take a thinner, weaker rim so the button is tint + refraction
    // with no drawn ring. The bar pill and its indicator are long
    // (aspect > 1.6) and keep the canonical rim byte-identical.
    val disc = size.minDimension <= 56.dp.toPx() &&
        maxOf(size.width, size.height) <= size.minDimension * 1.25f &&
        cornerRadius >= size.minDimension * 0.35f
    val rimWidth = if (disc) {
        0.6f.dp.toPx()
    } else {
        minOf(1.5f.dp.toPx(), cornerRadius * 0.12f).coerceAtLeast(0.5f.dp.toPx())
    }
    val rimScale = if (disc) 0.4f else 1f
    val edgeNormal = cornerRadius < size.minDimension * 0.35f &&
        maxOf(size.width, size.height) > size.minDimension * 1.6f
    val brush = if (edgeNormal) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = (1f * h * rimScale).coerceIn(0f, 1f)),
                Color.White.copy(alpha = (0.35f * h * rimScale).coerceIn(0f, 1f)),
                Color.White.copy(alpha = (0.75f * h * rimScale).coerceIn(0f, 1f)),
            ),
            startY = 0f,
            endY = size.height,
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = (1f * h * rimScale).coerceIn(0f, 1f)),
                Color.White.copy(alpha = (0.35f * h * rimScale).coerceIn(0f, 1f)),
                Color.White.copy(alpha = (0.75f * h * rimScale).coerceIn(0f, 1f)),
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
    }
    drawPath(
        path = shapePath(shape, insetPx = if (edgeNormal) rimWidth / 2f else 0f),
        brush = brush,
        style = Stroke(width = rimWidth),
    )
}

/**
 * [shape]'s outline as a clip path for this draw scope's size, shrunk
 * by [insetPx] on every side when positive (the outline is recomputed
 * at the smaller size and translated in, so corner radii shrink with
 * it instead of the path being scaled).
 */
private fun DrawScope.shapePath(
    shape: Shape,
    insetPx: Float = 0f,
): androidx.compose.ui.graphics.Path {
    val outlineSize =
        if (insetPx > 0f) {
            Size(
                (size.width - insetPx * 2f).coerceAtLeast(0f),
                (size.height - insetPx * 2f).coerceAtLeast(0f),
            )
        } else {
            size
        }
    val outline = shape.createOutline(outlineSize, layoutDirection, this)
    return androidx.compose.ui.graphics.Path().apply {
        when (outline) {
            is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(outline.rect)
            is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(outline.roundRect)
            is androidx.compose.ui.graphics.Outline.Generic -> addPath(outline.path)
        }
        if (insetPx > 0f) translate(Offset(insetPx, insetPx))
    }
}

/**
 * Stage 4.2 (owner: 悬浮底栏源码是最完美的液态玻璃，克隆它的源码和接口
 * 直接接入别的组件), locked at stage 4.2b (sister review): the one
 * static glass entry for the whole app — the floating navigation bar
 * pill's own material. Callers pass [shape], a semantic [tint] role
 * and an explicit [sampling] tier; there is no colour, alpha,
 * refraction or press parameter to tune per component. The bar itself
 * is `canonicalGlass(pillShape, GlassTint.Surface, GlassSampling.Full)`
 * and its indicator the same with [GlassTint.Selected]; every other
 * surface is the same implementation at its tier. [elevationHint]
 * (default off, the bar never passes it) adds the directional bottom
 * shade light floating surfaces use instead of a grey edge.
 *
 * This function is the complete implementation (stage 4.2b): there is
 * no forwarding layer and no second same-signature implementation —
 * the press-carrying variant is [canonicalGlassInteractive], which
 * shares the one private body below.
 */
fun Modifier.canonicalGlass(
    shape: Shape = RoundedCornerShape(50),
    tint: GlassTint = GlassTint.Surface,
    sampling: GlassSampling = GlassSampling.Fallback,
    elevationHint: Float = 0f,
): Modifier = glassBody(
    shape = shape,
    tint = tint,
    sampling = sampling,
    elevationHint = elevationHint,
    pressProgress = { 0f },
    pressScaleX = 1f,
    pressScaleY = 1f,
)

/**
 * The interactive glass entry (stage 4.2b): [canonicalGlass] plus the
 * droplet press. Press parameters exist only here, so a static surface
 * cannot be given press behaviour and a button cannot bypass the
 * tint/sampling lock. [pressProgress] (0 resting, 1 pressed) is read
 * in the draw phase; [pressScaleX]/[pressScaleY] are the squash at
 * full press.
 */
fun Modifier.canonicalGlassInteractive(
    shape: Shape = RoundedCornerShape(50),
    tint: GlassTint = GlassTint.Surface,
    sampling: GlassSampling = GlassSampling.Half,
    elevationHint: Float = 0f,
    pressProgress: () -> Float = { 0f },
    pressScaleX: Float = 1f,
    pressScaleY: Float = 1f,
): Modifier = glassBody(
    shape = shape,
    tint = tint,
    sampling = sampling,
    elevationHint = elevationHint,
    pressProgress = pressProgress,
    pressScaleX = pressScaleX,
    pressScaleY = pressScaleY,
)

/**
 * The bar pill's glass implementation, the single body behind
 * [canonicalGlass] and [canonicalGlassInteractive]. Refraction is the
 * internal canonical scale; [GlassSampling.Half] truly downsamples
 * (half resolution per axis), [GlassSampling.Full] is the bar's
 * full-resolution path unchanged.
 */
@Suppress("LongParameterList") // The one glass body: shape, role, tier, shade and the press triple.
private fun Modifier.glassBody(
    shape: Shape,
    tint: GlassTint,
    sampling: GlassSampling,
    elevationHint: Float,
    pressProgress: () -> Float,
    pressScaleX: Float,
    pressScaleY: Float,
): Modifier = composed {
    val backdrop = LocalGlassBackdrop.current
    val inModal = LocalGlassModalSurface.current
    val frosted = LocalGlassFrosted.current
    val effectiveSampling = if (inModal) GlassSampling.Fallback else sampling
    // Stage 5.5 modal glass: menus/sheets/dialogs live in separate windows and cannot
    // sample the recording layer, so their container draws the same global wallpaper
    // (or aurora) blurred as its body — snapshot glass, canonical tint/sheen/rim on top.
    val isModalTint = tint == GlassTint.Menu || tint == GlassTint.Sheet || tint == GlassTint.Dialog
    val modalWallpaper = if (isModalTint) rememberCustomBackground() else null
    // Stage 6.5: inside a chat the modal body is the chat's own
    // wallpaper snapshot, not the global one (owner: 长按菜单糊的是
    // 全局壁纸, 不是当前聊天背景, 割裂).
    val modalSnapshot = if (isModalTint) LocalGlassModalSnapshot.current else null
    val modalColors = MaterialTheme.colorScheme
    // Stage 3.2 perf: GlassParams is read inside the draw-phase lambdas
    // below, not in composition — dragging a slider used to recompose
    // every glass component in the tree (1194 call sites).
    val resolvedTint = tint.resolve(
        MaterialTheme.colorScheme,
        // Bubble roles read the theme's bubble colours; other roles
        // must not require PingogramTheme (previews, tests).
        if (tint.isBubble) MaterialTheme.pingogramColors else null,
    )
    if (effectiveSampling != GlassSampling.Fallback && backdrop != null && Build.VERSION.SDK_INT >= 33) {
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
                vibrancy(gp.saturation)
                // Stage 4.6: message bubbles add the owner's 消息模糊
                // radius on top of the global glass blur, applied to the
                // sampled wallpaper layer only — bubble text/media are
                // drawn after, sharp. Read here in the draw phase, so
                // the slider applies live without recomposing the list.
                // Stage 5.6 (owner: 背景模糊和消息模糊要分开): bubbles
                // take 消息模糊 alone, every other surface takes 背景模糊
                // alone — the old sum coupled the two sliders. Both are
                // capped at sane radii; past ~24dp the sampled layer
                // smears into streaks instead of softening.
                val blurRadius = if (tint.isBubble) {
                    gp.messageBlur.coerceIn(0f, 24f)
                } else if (frosted) {
                    // Stage 6.6: frosted overlay glass (long-press menu)
                    // never samples sharp, whatever the 背景模糊 slider
                    // says — the floor keeps the text behind illegible,
                    // the slider still adds on top. Same effects chain
                    // and texel rules as stage 6.5, only the radius
                    // grows; padding below already covers it.
                    (FROSTED_MIN_BLUR_DP + gp.blur.coerceIn(0f, 12f)).coerceAtMost(24f)
                } else {
                    gp.blur.coerceIn(0f, 12f)
                }
                // Stage 6.5 (owner: 消息模糊异常有拉伸, 滚动时气泡内
                // 壁纸纵向拉伸/错位): the effect order was blur() first
                // (which raises padding to its kernel reach and sets
                // downscaleFactor adaptively for its kernel), then
                // downscaleFactor forced to 2 for the Half tier. The
                // blur chain and the recording scale then disagreed:
                // the kernel steps were computed for one texel size
                // and sampled at another, so the sampled wallpaper
                // smeared/stretched instead of sitting aligned behind
                // the bubble while scrolling. Now padding is raised
                // up front to cover lens reach + blur reach (a raise
                // after blur re-runs the block and can rebuild the
                // chain mid-scroll), the Half factor is preset before
                // blur so blur() adapts from it, and nothing overrides
                // downscaleFactor after blur: blur, lens (which divides
                // its uniforms by the final factor) and the recording
                // all share one texel size, so the slice behind a
                // bubble is the wallpaper at that exact place.
                padding = maxOf(
                    padding,
                    40.dp.toPx(),
                    gp.refractionAmount.dp.toPx(),
                    blurRadius.dp.toPx(),
                )
                if (effectiveSampling == GlassSampling.Half) {
                    downscaleFactor = 2f
                } else if (blurRadius <= 0.05f) {
                    downscaleFactor = 1f
                }
                if (blurRadius > 0.05f) {
                    blur(blurRadius.dp.toPx(), blurRadius.dp.toPx())
                }
                lens(
                    refractionHeight = gp.refractionHeight.dp.toPx(),
                    refractionAmount = (gp.refractionAmount + 14f * press).dp.toPx() *
                        GlassCanonical.REFRACTION_SCALE,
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
                    elevationHint = elevationHint,
                )
            },
            onDrawFront = {
                drawGlassHighlight(shape, pressProgress().coerceIn(0f, 1f))
            },
        )
    } else {
        // Fallback glass for API < 33, the Fallback tier, or no backdrop.
        Modifier
            .graphicsLayer {
                val press = pressProgress().coerceIn(0f, 1f)
                scaleX = 1f + (pressScaleX - 1f) * press
                scaleY = 1f + (pressScaleY - 1f) * press
            }
            .drawBehind {
                val press = pressProgress().coerceIn(0f, 1f)
                clipPath(shapePath(shape)) {
                    if (isModalTint) {
                        val gp = GlassSettings.params
                        if (modalSnapshot != null) {
                            drawCustomBackground(modalSnapshot, (16f + gp.backgroundBlur.coerceIn(0f, 12f)).coerceAtMost(24f))
                        } else if (modalWallpaper != null) {
                            drawCustomBackground(modalWallpaper, (16f + gp.backgroundBlur.coerceIn(0f, 12f)).coerceAtMost(24f))
                        } else {
                            drawAurora(modalColors, gp.backgroundStrength.coerceIn(0f, 1.5f), null, 20f)
                        }
                    }
                    // Stage 4.2: the fallback is the bar's surface recipe
                    // only (thin tint + sheen + canonical rim) — no extra
                    // white/black gradient stacked under it. Stage 4.2b:
                    // its sheen is weakened (see drawGlassSurface).
                    drawGlassSurface(
                        resolvedTint,
                        press,
                        body = Color.Transparent,
                        fallback = !isModalTint,
                        elevationHint = elevationHint,
                    )
                }
                drawGlassHighlight(shape, press)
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
    tint: GlassTint = GlassTint.Surface,
    // Unspecified resolves to the theme's onSurface (light/dark aware).
    contentColor: Color = Color.Unspecified,
    shape: Shape = RoundedCornerShape(50),
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    // Floating buttons sample at the Half tier; a button in a sheet or
    // dialog (separate window) passes Fallback explicitly.
    sampling: GlassSampling = GlassSampling.Half,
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
                .canonicalGlassInteractive(
                    shape = shape,
                    tint = tint,
                    sampling = sampling,
                    pressProgress = press,
                    pressScaleX = 1f + 0.03f + 0.07f * GlassSettings.params.bounce.coerceIn(0f, 1f),
                    pressScaleY = 1f - 0.03f - 0.05f * GlassSettings.params.bounce.coerceIn(0f, 1f),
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
    tint: GlassTint = GlassTint.Surface,
    contentColor: Color = Color.Unspecified,
    shape: Shape = CircleShape,
    sampling: GlassSampling = GlassSampling.Half,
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
                .canonicalGlassInteractive(
                    shape = shape,
                    tint = tint,
                    sampling = sampling,
                    pressProgress = press,
                    pressScaleX = 1f + 0.03f + 0.07f * GlassSettings.params.bounce.coerceIn(0f, 1f),
                    pressScaleY = 1f - 0.03f - 0.05f * GlassSettings.params.bounce.coerceIn(0f, 1f),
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
    fontSize: androidx.compose.ui.unit.TextUnit = 15.sp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
) {
    val colors = MaterialTheme.colorScheme
    GlassButton(
        onClick = onClick,
        modifier = modifier,
        tint = if (selected) GlassTint.Selected else GlassTint.Surface,
        // Stage 6.7: Half true refraction like FilterChip; a Fallback
        // chip in dark theme read as a flat tinted plate.
        sampling = GlassSampling.Half,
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
    tint: GlassTint = GlassTint.Surface,
    sampling: GlassSampling = GlassSampling.Half,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .canonicalGlass(shape = shape, tint = tint, sampling = sampling)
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
            // A bottom bar is the canonical Full tier, like the
            // floating navigation bar pill itself.
            .canonicalGlass(shape = shape, sampling = GlassSampling.Full)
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
                .canonicalGlass(
                    shape = shape,
                    tint = GlassTint.Selected,
                    sampling = GlassSampling.Full,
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
 *
 * Stage 9.5 (owner: 其实是界面乱跳的比较多，就是整体界面……都有进度条):
 * the layout is fixed — 40dp tall, 12dp track, 30dp thumb — whatever the
 * finger or the value does. The fill is painted in the draw phase and
 * the thumb moved/scaled in the layer phase, so a drag (or a playback
 * tick feeding [value]) redraws this slider only and never re-lays-out
 * itself or the page around it. The old BoxWithConstraints +
 * fraction-width fill + offset thumb re-laid-out on every frame, and
 * the track height animation (12 -> 18dp) pushed its neighbours.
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
    // Stage 9.4 (owner: 拖动进度条的时候，会乱跳): while the finger is
    // down the thumb follows this local drag fraction, never the
    // external value. Writing a glass parameter recomposes every glass
    // surface in the app, so the external value lags a frame or more
    // behind the finger and the thumb snapped back and forth between
    // the finger and the stale value. The external value still updates
    // live (the preview follows), it just cannot move the thumb until
    // the drag ends and the value settles.
    // Stage 9.5: "settles" is now literal — the drag fraction is kept
    // after the finger lifts until the external value catches up to it
    // (or a short timeout), instead of clearing at once and snapping
    // the thumb back to the stale value for a frame or two.
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    // Stage 5.6: pointerInput below is keyed only by valueRange, so the
    // gesture lambdas captured the FIRST onValueChange — which closed
    // over the params snapshot from first composition. Dragging one
    // slider then wrote copy() from that stale snapshot and rolled
    // every other slider back (owner: 拖背景模糊消息模糊跟着变).
    // Always invoke the latest callbacks.
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    // Stage 9.4: the span was coerced to at least 1, so every range
    // narrower than 1 (顶部光泽 0..0.4, 置顶栏底色 0..0.85) put the
    // thumb at value/1 of the track while the finger mapped x/width
    // onto the real range — the thumb chased the finger at the wrong
    // ratio and jumped. Divide by the real span.
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val externalFraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    LaunchedEffect(dragFraction, externalFraction, dragging) {
        val held = dragFraction
        if (held != null && !dragging) {
            if (kotlin.math.abs(externalFraction - held) < 0.01f) {
                dragFraction = null
            } else {
                kotlinx.coroutines.delay(350)
                if (!dragging) dragFraction = null
            }
        }
    }
    val fractionState = rememberUpdatedState(dragFraction ?: externalFraction)
    val thumbSpec = remember {
        Snapshot.withoutReadObservation {
            spring<Float>(dampingRatio = GlassSprings.popDamping, stiffness = 500f)
        }
    }
    val thumbScale by animateFloatAsState(
        targetValue = if (dragging) 1.3f else 1f,
        animationSpec = thumbSpec,
        label = "glassSliderThumb",
    )
    val trackScale by animateFloatAsState(
        targetValue = if (dragging) 1.5f else 1f,
        animationSpec = thumbSpec,
        label = "glassSliderTrack",
    )
    var widthPx by remember { mutableFloatStateOf(0f) }
    val fillColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .pointerInput(valueRange) {
                fun update(x: Float) {
                    val f = (x / size.width).coerceIn(0f, 1f)
                    dragFraction = f
                    currentOnValueChange(valueRange.start + f * span)
                }
                detectTapGestures { offset ->
                    update(offset.x)
                    currentOnValueChangeFinished()
                }
            }
            .pointerInput(valueRange) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        dragFraction = f
                        currentOnValueChange(valueRange.start + f * span)
                    },
                    onDragEnd = {
                        dragging = false
                        currentOnValueChangeFinished()
                    },
                    onDragCancel = {
                        dragging = false
                        currentOnValueChangeFinished()
                    },
                ) { change, _ ->
                    change.consume()
                    val f = (change.position.x / size.width).coerceIn(0f, 1f)
                    dragFraction = f
                    currentOnValueChange(valueRange.start + f * span)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        // Glass track, fixed 12dp; it swells by layer scale while
        // dragging instead of by layout height.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .graphicsLayer { scaleY = trackScale }
                .clip(RoundedCornerShape(50))
                .canonicalGlass(shape = RoundedCornerShape(50), sampling = GlassSampling.Fallback)
                .drawWithContent {
                    drawContent()
                    val fraction = fractionState.value
                    if (fraction > 0f) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                listOf(
                                    fillColor.copy(alpha = 0.85f),
                                    fillColor.copy(alpha = 0.95f),
                                ),
                            ),
                            size = androidx.compose.ui.geometry.Size(size.width * fraction, size.height),
                        )
                    }
                },
        )
        // Droplet thumb, moved in the layer phase only.
        Box(
            modifier = Modifier
                .size(30.dp)
                .graphicsLayer {
                    val thumbPx = 30.dp.toPx()
                    translationX = (widthPx * fractionState.value - thumbPx / 2f)
                        .coerceIn(0f, (widthPx - thumbPx).coerceAtLeast(0f))
                    scaleX = thumbScale
                    scaleY = thumbScale
                }
                .clip(CircleShape)
                .canonicalGlass(
                    shape = CircleShape,
                    tint = GlassTint.Selected,
                    // A 30 dp thumb refracting with a 28 dp lens fringes;
                    // the droplet is fallback glass with a clean rim.
                    sampling = GlassSampling.Fallback,
                ),
        )
    }
}

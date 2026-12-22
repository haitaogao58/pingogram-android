package dev.kyralabs.pingogram.feature.chat.ui.wallpaper

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import dev.kyralabs.pingogram.core.ui.component.ContentSheet
import dev.kyralabs.pingogram.core.ui.glass.LocalGlassBackdrop
import dev.kyralabs.pingogram.core.ui.glass.LocalGlassModalSnapshot
import dev.kyralabs.pingogram.core.ui.glass.glassBackdropSource
import dev.kyralabs.pingogram.core.ui.glass.rememberGlassBackdrop
import dev.kyralabs.pingogram.core.ui.theme.WallpaperBarColors
import dev.kyralabs.pingogram.core.ui.theme.isDarkTheme
import dev.kyralabs.pingogram.core.ui.theme.wallpaperBarColors
import dev.kyralabs.pingogram.core.ui.glass.GlassSettings
import dev.kyralabs.pingogram.core.ui.wallpaper.ChatWallpaperLayer
import dev.kyralabs.pingogram.core.ui.wallpaper.LocalPhotoWallpaperLayer
import dev.kyralabs.pingogram.core.ui.wallpaper.WallpaperFrame
import dev.kyralabs.pingogram.core.ui.wallpaper.rememberWallpaperFrame
import dev.kyralabs.pingogram.core.ui.wallpaper.wallpaperFrame
import kotlin.math.ceil
import kotlin.math.floor

/**
 * The conversation's wallpaper, which `ChatRoute` provides from [ChatWallpaperViewModel]; the theme-color one alone
 * where nothing provides it (previews, screenshot tests).
 */
internal val LocalConversationWallpaper = compositionLocalOf { ConversationWallpaper() }

/**
 * The wallpaper behind the conversation's bars and messages (`docs/DESIGN_SYSTEM.md` §6 "Chat appearance"): the chat's
 * own, else the account's for the theme dimmed as Chat appearance says in dark theme, else the theme-color one. In
 * [frame], the conversation's window, it draws its part of the window's wallpaper; [blurred], the copy behind the top
 * bar, with its [wash]; [placeholder], what shows until a photo is drawn where no theme-color wallpaper is chosen.
 */
@Composable
internal fun ConversationWallpaperLayer(
    modifier: Modifier = Modifier,
    frame: WallpaperFrame? = null,
    blurred: Boolean = false,
    placeholder: Color = Color.Unspecified,
    wash: Color = Color.Unspecified,
) {
    val conversation = LocalConversationWallpaper.current
    val shown = conversation.forTheme(isDarkTheme())
    // Stage 5.7: a local album wallpaper wins over Telegram's — it is
    // the only way groups/channels (and anyone who just wants a photo
    // without uploading) can set one. Clearing it falls back here.
    val local = GlassSettings.chatWallpaperUri(conversation.chatId)
    if (local != null) {
        LocalPhotoWallpaperLayer(local, shown.darkThemeDimming, modifier, frame, blurred, placeholder, wash)
    } else {
        ChatWallpaperLayer(shown.wallpaper, shown.darkThemeDimming, modifier, frame, blurred, placeholder, wash)
    }
}

/**
 * How a conversation shows over its Telegram wallpaper (`docs/DESIGN_SYSTEM.md` §13.5, owner decisions 2026-11-21 and
 * 2026-11-22): the wallpaper fills the window ([frame]), the top bar shows it blurred under the theme's washed surface
 * ([bar]), in the conversation's colors, and the composer floats over it.
 */
@Immutable
internal class ConversationBackdrop(
    val frame: WallpaperFrame,
    val bar: WallpaperBarColors,
)

/** The conversation's [ConversationBackdrop]; null where it has no Telegram wallpaper, which keeps today's look. */
@Composable
internal fun rememberConversationBackdrop(): ConversationBackdrop? {
    val dark = isDarkTheme()
    val conversation = LocalConversationWallpaper.current
    val shown = conversation.forTheme(dark)
    val local = GlassSettings.chatWallpaperUri(conversation.chatId)
    val frame = rememberWallpaperFrame()
    val bar = wallpaperBarColors(dark)
    return remember(shown.wallpaper, local, frame, bar) {
        if (shown.wallpaper != null || local != null) ConversationBackdrop(frame, bar) else null
    }
}

/** The [ConversationBackdrop] the conversation's parts draw for; null for today's look. */
internal val LocalConversationBackdrop = staticCompositionLocalOf<ConversationBackdrop?> { null }

/**
 * [content] given the conversation's backdrop ([rememberConversationBackdrop]): where it has a Telegram wallpaper, in
 * the window's [WallpaperFrame], with [LocalConversationBackdrop] set for the parts below; elsewhere as today. The
 * status bar's icons stay the theme's.
 */
@Composable
internal fun ConversationBackdropBox(
    modifier: Modifier,
    content: @Composable (ConversationBackdrop?) -> Unit,
) {
    val backdrop = rememberConversationBackdrop()
    Box(modifier.then(backdrop?.let { Modifier.wallpaperFrame(it.frame) } ?: Modifier)) {
        CompositionLocalProvider(LocalConversationBackdrop provides backdrop) { content(backdrop) }
    }
}

/**
 * Over a Telegram wallpaper, what shows behind the top bar: the wallpaper blurred and washed (the wash in the same
 * layer, in a photo's one draw), from the window's top to the end of the messages' sheet's rounded corners
 * ([innerPadding]'s top, as `ContentSheet` places the sheet), the only place it shows, so the messages read as a
 * rounded container below the bar. Clipped in the draw phase, so a collapsing bar redraws it without recomposing. Below
 * the bar's bottom only the two corners keep it: between them the sheet's opaque wallpaper covers every pixel, so the
 * copy is clipped out there (whole pixels inside the sheet, one clear of its top edge and of its corners, so nothing it
 * showed changes), with rect clips, which the GPU applies without a mask (`docs/PERFORMANCE.md`, "Overdraw").
 */
@Composable
private fun ConversationBarBackdrop(innerPadding: PaddingValues) {
    val backdrop = LocalConversationBackdrop.current ?: return
    val corner = MaterialTheme.shapes.extraLarge.topStart
    // Until a photo is drawn, the bar's color without a wallpaper, not the window's.
    val placeholder = MaterialTheme.colorScheme.surfaceContainer
    ConversationWallpaperLayer(
        Modifier.fillMaxSize().drawWithContent {
            val barBottom = innerPadding.calculateTopPadding().toPx()
            val radius = corner.toPx(size, this)
            clipRect(bottom = barBottom + radius) {
                clipRect(
                    left = ceil(radius) + 1,
                    top = ceil(barBottom) + 1,
                    right = floor(size.width - radius) - 1,
                    bottom = size.height,
                    clipOp = ClipOp.Difference,
                ) { this@drawWithContent.drawContent() }
            }
        },
        backdrop.frame,
        // Stage 5.8 (owner: 顶栏胶囊与圆钮扁平无折射): sharp, unwashed
        // wallpaper behind the bar. The old blurred+washed copy was what
        // the capsule/buttons sampled, and refracting a pre-blurred wash
        // is invisible — flat tint. Sharp pattern bends at their rims.
        blurred = false,
        placeholder = placeholder,
        wash = Color.Unspecified,
    )
}

/**
 * The top bar's slot: over a wallpaper, [content] clear over the washed blur ([ConversationBarBackdrop]), in the
 * theme's `onSurface`; elsewhere as today, on `surfaceContainer`.
 */
@Composable
internal fun ConversationBarSlot(content: @Composable (barColor: Color) -> Unit) {
    val backdrop = LocalConversationBackdrop.current
    content(if (backdrop == null) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent)
}

/**
 * The messages' `ContentSheet` on the conversation's wallpaper (`docs/DESIGN_SYSTEM.md` §6, §13.5): the chat's own, the
 * account's or the theme-color one, in a layer of its own so scrolling neither composes nor redraws it. Over a Telegram
 * wallpaper the sheet and its surround are clear: it shows its part of the window's wallpaper sharp, and the wallpaper
 * blurred behind the top bar and its rounded corners ([ConversationBarBackdrop]). The wallpaper is opaque, so nothing
 * is drawn under it (`docs/PERFORMANCE.md`, "Overdraw"); a photo shows the sheet's `surface` in its place until it is
 * drawn, and if it cannot be, never the window's color.
 */
@Composable
internal fun ConversationSheet(
    innerPadding: PaddingValues,
    modifier: Modifier,
    content: @Composable BoxScope.(contentPadding: PaddingValues) -> Unit,
) {
    val backdrop = LocalConversationBackdrop.current
    val colors = MaterialTheme.colorScheme
    // Stage 4.6: a wallpaper-only glass backdrop. Message bubbles sample
    // this recording (Half tier, blurred by the 消息模糊 slider) for real
    // liquid-glass refraction of the wallpaper behind them; it must not
    // be the screen recording the bubbles themselves sit in, or they
    // would sample themselves. The top bar / composer keep sampling the
    // screen backdrop from their Scaffold slots, outside this provider.
    val wallpaperBackdrop = rememberGlassBackdrop()
    ConversationBarBackdrop(innerPadding)
    ContentSheet(
        innerPadding,
        modifier,
        color = if (backdrop != null) Color.Transparent else colors.surface,
        surround = if (backdrop != null) Color.Transparent else colors.surfaceContainer,
    ) { contentPadding ->
        // The recording wraps the wallpaper layer (the GlassBackdropBackground
        // shape): the layer's own draw is what bubbles sample.
        Box(Modifier.matchParentSize().glassBackdropSource(wallpaperBackdrop)) {
            ConversationWallpaperLayer(Modifier.fillMaxSize(), backdrop?.frame, placeholder = colors.surface)
        }
        CompositionLocalProvider(LocalGlassBackdrop provides wallpaperBackdrop) {
            content(contentPadding)
        }
    }
}

/**
 * Stage 6.5: provides a snapshot of this conversation's wallpaper for
 * modal glass ([LocalGlassModalSnapshot]). Menus, sheets and dialogs
 * live in separate windows and cannot sample the activity recording, so
 * their container blurs a wallpaper snapshot as its body; that snapshot
 * was always the global wallpaper, which read as a foreign image over a
 * chat with its own wallpaper (owner: 长按菜单背景割裂). Here the chat
 * wallpaper layer is drawn once into a small offscreen layer shortly
 * after the chat settles (never in the enter frames) and captured;
 * modal containers in this chat then blur that. Until the capture lands
 * (or if it fails) the snapshot is null and modal glass keeps the
 * global snapshot, as before. Recaptured when the wallpaper, the local
 * album photo or the theme changes; the old snapshot stays until the
 * new one lands, so no modal flashes the global image in between.
 */
@Composable
internal fun ConversationModalSnapshotProvider(content: @Composable () -> Unit) {
    val conversation = LocalConversationWallpaper.current
    val dark = isDarkTheme()
    val local = GlassSettings.chatWallpaperUri(conversation.chatId)
    var snapshot by remember { mutableStateOf<ImageBitmap?>(null) }
    var capturing by remember(conversation, local, dark) { mutableStateOf(true) }
    val layer = rememberGraphicsLayer()
    LaunchedEffect(conversation, local, dark) {
        // After the enter slide and the wallpaper image's first load;
        // the same image the visible layer shows, from Coil's cache.
        kotlinx.coroutines.delay(450)
        withFrameNanos { }
        withFrameNanos { }
        // Stage 6.6 (owner: 长按点转发直接闪退): toImageBitmap() is a
        // HARDWARE bitmap; modal glass blurs it through software
        // canvases (drawCustomBackground's mip chain), which reject
        // hardware sources and crashed the first modal sheet (the
        // forward picker). Hand over a software copy instead — the
        // capture is 90x195dp, the copy is cheap and one-off. A failed
        // capture leaves the snapshot null and modal glass keeps the
        // global wallpaper body, as before; log it either way.
        runCatching {
            val captured = layer.toImageBitmap().asAndroidBitmap()
            snapshot = if (captured.config == Bitmap.Config.HARDWARE) {
                captured.copy(Bitmap.Config.ARGB_8888, false)?.asImageBitmap()
            } else {
                captured.asImageBitmap()
            }
        }.onFailure { Log.w("BGlass", "modal snapshot capture failed; global body kept", it) }
        capturing = false
    }
    Box {
        if (capturing) {
            Box(
                Modifier
                    .size(width = 90.dp, height = 195.dp)
                    .alpha(0f)
                    .drawWithContent {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    },
            ) {
                ConversationWallpaperLayer(Modifier.fillMaxSize())
            }
        }
        CompositionLocalProvider(LocalGlassModalSnapshot provides snapshot) { content() }
    }
}

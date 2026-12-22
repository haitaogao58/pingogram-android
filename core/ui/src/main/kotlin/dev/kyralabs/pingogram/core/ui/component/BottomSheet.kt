package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.LocalGlassModalSurface
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass

/**
 * Material's [ModalBottomSheet], which never rises behind the status bar: every sheet of the app goes through it.
 *
 * material3 1.5 lays a modal sheet out in an edge-to-edge window of its own and pads only its content by the status
 * bar, so a tall sheet's surface reached the top of the screen, the status bar's icons over it. Here the sheet lays
 * out below the status bar (and a display cutout at the top), so expanded it stops there, as it did before. Everything
 * else is Material's, unchanged.
 *
 * The status bar is the screen's ([LocalScreenTopInset]), not that of the window the sheet is called from: a dialog
 * destination's window is only as tall as its content, which is the sheet's own window, so it lies in the middle of
 * the screen with no inset at all.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PingogramBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberBottomSheetState(SheetValue.Hidden),
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit,
) = PingogramBottomSheet(
    onDismissRequest = onDismissRequest,
    topInset = LocalScreenTopInset.current ?: WindowInsets.safeDrawing.only(WindowInsetsSides.Top),
    modifier = modifier,
    sheetState = sheetState,
    properties = properties,
    content = content,
)

/** [PingogramBottomSheet] kept below [topInset]: the status bar in the app, a fixed inset in tests. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PingogramBottomSheet(
    onDismissRequest: () -> Unit,
    topInset: WindowInsets,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberBottomSheetState(SheetValue.Hidden),
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        // Outside Material's own modifiers: its anchors count from below the inset, so expanded the sheet stops there
        // and hidden it is still off screen; the content's top inset is consumed here.
        // Stage 5.5 modal glass: sheets are a separate window and cannot sample
        // the backdrop, so the container draws a blurred wallpaper snapshot
        // (GlassTint.Sheet in glassBody); content rows are marked modal so they
        // do not try to sample from the wrong window.
        modifier = Modifier.windowInsetsPadding(topInset).then(modifier)
            .canonicalGlass(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                tint = GlassTint.Sheet,
                sampling = GlassSampling.Fallback,
            ),
        containerColor = Color.Transparent,
        sheetState = sheetState,
        properties = properties,
        content = {
            CompositionLocalProvider(LocalGlassModalSurface provides true) { content() }
        },
    )
}

/**
 * The top of the screen that sheets stay below: the status bar and a display cutout of the activity's window, which
 * covers the screen. `PingogramTheme` provides it where it is first applied, in the activity's composition, and
 * windows composed from there (dialogs, sheets) inherit it. Null outside the theme.
 */
val LocalScreenTopInset: ProvidableCompositionLocal<WindowInsets?> = staticCompositionLocalOf { null }

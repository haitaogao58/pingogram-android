package dev.kyralabs.pingogram.feature.chats.ui.downloads

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialPlainTooltip as PlainTooltip
import dev.kyralabs.pingogram.core.ui.glass.GlassToolbarIconButton
import dev.kyralabs.pingogram.core.ui.glass.glassToolbarPill
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale
import dev.kyralabs.pingogram.core.ui.theme.toolbarSlideSpec
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.preview.DownloadsPreviewStates

/**
 * The selection toolbar (`docs/DESIGN_SYSTEM.md` §6 "Downloads", Selection): at the bottom center, a liquid-glass
 * pill ([glassToolbarPill], stage 4.1; it samples the app background backdrop the page's in-page glass uses) with
 * Pause and Resume while a selected file allows each, "Remove from downloads" and "Delete from phone" in `error`,
 * each named by its label and in a tooltip. It rises on the toolbar spring ([toolbarSlideSpec], stage 4.1b), as the
 * chat list's does, and shrinks with a predictive back ([backProgress], 0 to 1).
 */
@Composable
internal fun DownloadsSelectionToolbar(
    selection: DownloadsSelectionState?,
    backProgress: () -> Float,
    onEvent: (DownloadsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val risePx = with(LocalDensity.current) { 24.dp.roundToPx() }
    AnimatedContent(
        targetState = selection,
        modifier =
            modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = FloatingToolbarDefaults.ScreenOffset)
                .predictiveBackScale(backProgress),
        transitionSpec = {
            slideInVertically(toolbarSlideSpec) { risePx } + fadeIn(tween(160)) togetherWith
                slideOutVertically(toolbarSlideSpec) { risePx } + fadeOut(tween(120)) using
                null
        },
        contentAlignment = Alignment.BottomCenter,
        label = "downloadsSelectionToolbar",
        // Only entering and leaving selection mode animates; the buttons change in place, and the leaving toolbar
        // keeps the last selection's as it slides away.
        contentKey = { it != null },
    ) { shown ->
        if (shown == null) return@AnimatedContent
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = Modifier.glassToolbarPill(),
            colors =
                FloatingToolbarDefaults.vibrantFloatingToolbarColors(
                    toolbarContainerColor = Color.Transparent,
                    toolbarContentColor = MaterialTheme.colorScheme.onSurface,
                ),
        ) {
            if (shown.canPause) {
                ToolbarButton(R.string.downloads_pause, UiR.drawable.ic_pause_filled) {
                    onEvent(DownloadsEvent.SetSelectedPaused(paused = true))
                }
            }
            if (shown.canResume) {
                ToolbarButton(R.string.downloads_resume, UiR.drawable.ic_play_arrow_filled) {
                    onEvent(DownloadsEvent.SetSelectedPaused(paused = false))
                }
            }
            ToolbarButton(R.string.downloads_remove_from_downloads, UiR.drawable.ic_remove_done) {
                onEvent(DownloadsEvent.RemoveSelected(deleteFromPhone = false))
            }
            ToolbarButton(
                R.string.downloads_delete_from_phone,
                UiR.drawable.ic_delete,
                tint = MaterialTheme.colorScheme.error,
            ) { onEvent(DownloadsEvent.RemoveSelected(deleteFromPhone = true)) }
        }
    }
}

/** One of the toolbar's actions: its [icon] in [tint], named by its [label] and in a tooltip. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolbarButton(
    @StringRes label: Int,
    @DrawableRes icon: Int,
    tint: Color = LocalContentColor.current,
    onClick: () -> Unit,
) {
    val text = stringResource(label)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(text) } },
        state = rememberTooltipState(),
    ) {
        GlassToolbarIconButton(onClick = onClick, contentColor = tint) {
            Icon(painterResource(icon), contentDescription = text, tint = tint)
        }
    }
}

@PingogramPreviews
@Composable
private fun DownloadsSelectionToolbarPreview() {
    PingogramPreview {
        DownloadsSelectionToolbar(
            selection = DownloadsPreviewStates.selecting.selection,
            backProgress = { 0f },
            onEvent = {},
        )
    }
}

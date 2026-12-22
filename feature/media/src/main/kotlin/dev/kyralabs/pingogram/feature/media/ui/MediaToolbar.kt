package dev.kyralabs.pingogram.feature.media.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialLoadingIndicator as LoadingIndicator
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialPlainTooltip as PlainTooltip
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.GlassToolbarIconButton
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.glass.glassToolbarPill
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.feature.media.R

/**
 * The viewer's actions on the current item (`docs/DESIGN_SYSTEM.md` §6, media viewer; owner decision D20): an
 * liquid-glass pill ([glassToolbarPill], stage 4.1; Half-tier refraction of the pages, recorded as the backdrop since stage 6.1), at the bottom center below the caption, within thumb's
 * reach and clear of the media. Round icon buttons whose shape morphs while pressed, each named by its label for screen
 * readers and in a [PlainTooltip] on a long press or hover:
 *
 * - **Forward** where TDLib allows it ([MediaActions.canForward]; never protected content): the forward sheet;
 * - **Share** and **Save** where Telegram lets the content leave it ([MediaActions.canSave]);
 * - **More**, a menu ([DropdownMenuPopup]) with "Show in chat" and, for a photo ([photoFileId]) that may leave
 *   Telegram, "Copy" and "Make a sticker" (boards 14a, 14b), and for a video "Speed" ([speed], whose item opens the
 *   speeds in the menu's place); then, in a group of its own in `error`, "Delete" where
 *   TDLib allows it ([MediaActions.canDelete]), which asks first (owner decision 2026-11-15, board 25: deleting is
 *   destructive and rare, so it leaves the toolbar).
 *
 * The button whose action waits for the item's file (More for Copy) shows the download's progress ([file], a
 * determinate wavy indicator) instead of its icon, or a loading indicator while the file is copied into the gallery;
 * meanwhile Share, Save and Copy are disabled. Screen readers hear what each button does and that it is under way.
 */
@Composable
internal fun ViewerToolbar(
    actions: MediaActions,
    photoFileId: Int?,
    file: ItemFile?,
    speed: Float?,
    onEvent: (MediaViewerEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val idle = actions.pending == null
    HorizontalFloatingToolbar(
        expanded = true,
        modifier =
            modifier.glassToolbarPill(
                sampling = GlassSampling.Half,
                tint = GlassTint.TopBar,
            ),
        colors =
            FloatingToolbarDefaults.standardFloatingToolbarColors(
                toolbarContainerColor = Color.Transparent,
                toolbarContentColor = MaterialTheme.colorScheme.onSurface,
            ),
    ) {
        if (actions.canForward) {
            ToolbarButton(
                icon = UiR.drawable.ic_forward,
                label = stringResource(R.string.media_forward),
                onClick = { onEvent(MediaViewerEvent.Forward) },
            )
        }
        if (actions.canSave) {
            ToolbarButton(
                icon = UiR.drawable.ic_share,
                label = stringResource(R.string.media_share),
                onClick = { onEvent(MediaViewerEvent.Share) },
                enabled = idle,
                pending = Pending(actions.pending == MediaAction.Share, stringResource(R.string.media_share_pending)),
                file = file,
            )
            ToolbarButton(
                icon = UiR.drawable.ic_download,
                label = stringResource(R.string.media_save),
                onClick = { onEvent(MediaViewerEvent.Save) },
                enabled = idle,
                pending = Pending(actions.pending == MediaAction.Save, stringResource(R.string.media_save_pending)),
                file = file,
            )
        }
        MoreMenu(
            photoFileId = photoFileId?.takeIf { actions.canSave },
            canDelete = actions.canDelete,
            speed = speed,
            copyEnabled = idle,
            copyPending = Pending(actions.pending == MediaAction.Copy, stringResource(R.string.media_copy_pending)),
            file = file,
            onEvent = onEvent,
        )
    }
}

/**
 * More, and the menu it opens: "Show in chat", then for a photo that may leave Telegram ([photoFileId]) "Copy"
 * (disabled unless [copyEnabled]) and "Make a sticker"; and where [canDelete], "Delete" in `error` in a second group.
 * The groups ([DropdownMenuGroup]) and their items take the expressive menu's shapes; choosing an item closes it.
 */
@Suppress("LongParameterList") // What the menu offers, the state of Copy, and where its choices go.
@Composable
private fun MoreMenu(
    photoFileId: Int?,
    canDelete: Boolean,
    speed: Float?,
    copyEnabled: Boolean,
    copyPending: Pending,
    file: ItemFile?,
    onEvent: (MediaViewerEvent) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var showsSpeeds by rememberSaveable { mutableStateOf(false) }
    val close = {
        expanded = false
        showsSpeeds = false
    }
    Box {
        ToolbarButton(
            icon = UiR.drawable.ic_more_vert,
            label = stringResource(R.string.media_more),
            onClick = { expanded = true },
            pending = copyPending,
            file = file,
        )
        DropdownMenuPopup(expanded = expanded, onDismissRequest = close) {
            val choose = { event: MediaViewerEvent ->
                close()
                onEvent(event)
            }
            if (showsSpeeds && speed != null) {
                SpeedPage(speed, onBack = { showsSpeeds = false }, onPick = { choose(MediaViewerEvent.SetSpeed(it)) })
                return@DropdownMenuPopup
            }
            val groups = if (canDelete) 2 else 1
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = groups), modifier = Modifier.canonicalGlass(shape = MenuDefaults.groupShape(index = 0, count = groups).shape, tint = GlassTint.Menu, sampling = GlassSampling.Fallback), containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp) {
                EverydayItems(photoFileId, copyEnabled, hasSpeed = speed != null, choose)
                if (speed != null) SpeedItem(speed, index = everydayCount(photoFileId, hasSpeed = true) - 1, count = everydayCount(photoFileId, hasSpeed = true)) { showsSpeeds = true }
            }
            if (canDelete) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 1, count = groups), modifier = Modifier.canonicalGlass(shape = MenuDefaults.groupShape(index = 1, count = groups).shape, tint = GlassTint.Menu, sampling = GlassSampling.Fallback), containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp) {
                    MenuItem(
                        icon = UiR.drawable.ic_delete,
                        label = stringResource(R.string.media_delete),
                        index = 0,
                        count = 1,
                        destructive = true,
                    ) { choose(MediaViewerEvent.Delete) }
                }
            }
        }
    }
}

/** The More menu's first group: "Show in chat", and for a photo that may leave Telegram "Copy" and "Make a sticker". */
@Composable
private fun EverydayItems(
    photoFileId: Int?,
    copyEnabled: Boolean,
    hasSpeed: Boolean,
    choose: (MediaViewerEvent) -> Unit,
) {
    // A video's "Speed" follows in the same group; a photo has no speed. Stage 7.0:
    // "切换到抖音版" is always last in this group (the douyin chrome's menu switches back).
    val base =
        if (photoFileId != null) {
            PHOTO_MENU_SIZE
        } else {
            1
        }
    val count = base + 1 + if (hasSpeed) 1 else 0
    MenuItem(
        icon = UiR.drawable.ic_chat,
        label = stringResource(R.string.media_show_in_chat),
        index = 0,
        count = count,
    ) { choose(MediaViewerEvent.ShowInChat) }
    if (photoFileId != null) {
        MenuItem(
            icon = UiR.drawable.ic_content_copy,
            label = stringResource(R.string.media_copy),
            index = 1,
            count = count,
            enabled = copyEnabled,
        ) { choose(MediaViewerEvent.Copy) }
        MenuItem(
            icon = UiR.drawable.ic_mood,
            label = stringResource(R.string.media_make_sticker),
            index = 2,
            count = count,
        ) { choose(MediaViewerEvent.MakeSticker(photoFileId)) }
    }
    MenuItem(
        icon = UiR.drawable.ic_favorite_filled,
        label = "切换到抖音版",
        index = base,
        count = count,
    ) { choose(MediaViewerEvent.ToggleMediaStyle) }
}

/** "Speed", with the current [speed] at its end, after "Show in chat": it shows the speeds instead. */
@Composable
private fun SpeedItem(
    speed: Float,
    index: Int,
    count: Int,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        onClick = onClick,
        text = { Text(stringResource(R.string.media_speed)) },
        shape = MenuDefaults.itemShape(index, count).shape,
        leadingIcon = { Icon(painter = painterResource(UiR.drawable.ic_tune), contentDescription = null) },
        trailingContent = { Text(speedText(speed)) },
        colors = MenuDefaults.itemColors().copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
    )
}

/** The speeds in More's place: "Speed" with a back arrow, which shows More's items again, then [SpeedItems]. */
@Composable
private fun SpeedPage(
    speed: Float,
    onBack: () -> Unit,
    onPick: (Float) -> Unit,
) {
    val count = PlaybackSpeeds.size + 1
    val back = stringResource(R.string.media_speed_back)
    // The arrow names the item for screen readers: "Back to more options, Speed".
    DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1), modifier = Modifier.canonicalGlass(shape = MenuDefaults.groupShape(index = 0, count = 1).shape, tint = GlassTint.Menu, sampling = GlassSampling.Fallback), containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp) {
        DropdownMenuItem(
            onClick = onBack,
            text = { Text(stringResource(R.string.media_speed)) },
            shape = MenuDefaults.itemShape(0, count).shape,
            leadingIcon = { Icon(painterResource(UiR.drawable.ic_arrow_back), contentDescription = back) },
            colors = MenuDefaults.itemColors().copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
        )
        SpeedItems(current = speed, first = 1, count = count, onPick = onPick)
    }
}

/** An item of the More menu, [index] of [count]: its [icon] and [label], in `error` where [destructive]. */
@Suppress("LongParameterList") // What the item shows, where it is in the group, and what it does.
@Composable
private fun MenuItem(
    @DrawableRes icon: Int,
    label: String,
    index: Int,
    count: Int,
    enabled: Boolean = true,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val error = MaterialTheme.colorScheme.error
    DropdownMenuItem(
        onClick = onClick,
        text = { Text(label) },
        shape = MenuDefaults.itemShape(index, count).shape,
        leadingIcon = { Icon(painter = painterResource(icon), contentDescription = null) },
        enabled = enabled,
        colors =
            if (destructive) {
                MenuDefaults.itemColors(textColor = error, leadingIconColor = error).copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent)
            } else {
                MenuDefaults.itemColors().copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent)
            },
    )
}

/** Whether an action waits for the item's file ([isPending]), and what screen readers hear meanwhile ([label]). */
private class Pending(
    val isPending: Boolean,
    val label: String,
)

/**
 * A button of the toolbar: its [icon], named [label] for screen readers and in a tooltip; or while [pending], how far
 * its file is ([PendingIndicator]).
 */
@Suppress("LongParameterList") // What the button shows and says, whether it can be used, and its pending state.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolbarButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    pending: Pending? = null,
    file: ItemFile? = null,
) {
    val isPending = pending?.isPending == true
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        GlassToolbarIconButton(
            onClick = onClick,
            modifier =
                Modifier.semantics {
                    contentDescription = label
                    if (isPending) stateDescription = pending.label
                },
            enabled = enabled,
        ) {
            if (isPending) {
                PendingIndicator(file)
            } else {
                Icon(painter = painterResource(icon), contentDescription = null)
            }
        }
    }
}

/**
 * The download of the file an action waits for, [file]: a determinate wavy indicator while it downloads, or a
 * loading indicator once it is on the device (the copy into the gallery runs).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PendingIndicator(file: ItemFile?) {
    val size = Modifier.size(MaterialTheme.sizes.inlineProgressIndicator)
    val lookup = LocalFileProgress.current
    when (val state = file?.state) {
        // The progress is read where it is drawn (LocalFileProgress): a download's updates compose nothing.
        is FileState.Downloading -> {
            CircularWavyProgressIndicator(progress = { progressOf(file.id, state, lookup) }, modifier = size)
        }

        is FileState.NotDownloaded, null -> {
            CircularWavyProgressIndicator(progress = { 0f }, modifier = size)
        }

        is FileState.Downloaded -> {
            LoadingIndicator(size)
        }
    }
}

@PingogramPreviews
@Composable
private fun ViewerToolbarPreview() {
    PingogramPreview {
        ViewerToolbar(
            actions = MediaActions(canForward = true, canSave = true, canDelete = true),
            photoFileId = 1,
            file = null,
            speed = null,
            onEvent = {},
        )
    }
}

/** "Show in chat", "Copy" and "Make a sticker". */
private const val PHOTO_MENU_SIZE = 3

/** Items in the More menu's first group: everyday items + "切换到抖音版" + Speed where [hasSpeed]. */
private fun everydayCount(
    photoFileId: Int?,
    hasSpeed: Boolean,
): Int = (if (photoFileId != null) PHOTO_MENU_SIZE else 1) + 1 + if (hasSpeed) 1 else 0

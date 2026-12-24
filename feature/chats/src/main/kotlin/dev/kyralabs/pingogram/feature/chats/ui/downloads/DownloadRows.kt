package dev.kyralabs.pingogram.feature.chats.ui.downloads

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialIconButton as IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSegmentedListItem as SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.kyralabs.pingogram.core.domain.model.DownloadKind
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.Minithumbnail
import dev.kyralabs.pingogram.core.ui.component.FullTextDialog
import dev.kyralabs.pingogram.core.ui.component.SelectableLeading
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.LocalGlassFrosted
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.image.BlurredMinithumbnail
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * A file of the Downloads page (`docs/DESIGN_SYSTEM.md` §6 "Downloads"): its picture's blurred minithumbnail or its
 * kind's symbol, its name, its chat with its progress or, once downloaded, its size and when it finished, and while
 * it downloads pause or resume inside a ring at its progress. A tap shows it in its chat; screen readers hear it as
 * one item with pause or resume, "Remove from downloads" and "Delete from phone" as its custom actions.
 *
 * Stage 8.1: while it downloads, a cancel button beside pause/resume stops the download for real and takes it
 * off the list. A long press opens its menu (cancel download, show in chat, the full file name, select); in
 * selection mode ([selectionMode]) a tap or long press selects or deselects it instead. [selected], it takes the
 * list item's selected colors and shape and its picture morphs into the check. Screen readers hear it as a
 * check box then.
 */
@Composable
internal fun DownloadFileRow(
    row: DownloadRow,
    shapes: ListItemShapes,
    selected: Boolean,
    selectionMode: Boolean,
    onEvent: (DownloadsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val name = row.entry.name.ifEmpty { stringResource(row.entry.kind.label) }
    val amount = row.amount(context)
    val detail = row.detail(amount)
    val description = row.description(name, amount)
    val showInChat = stringResource(R.string.downloads_show_in_chat)
    val toggle = stringResource(if (row.entry.isPaused) R.string.downloads_resume else R.string.downloads_pause)
    val setPaused = { onEvent(DownloadsEvent.SetPaused(row.fileId, !row.entry.isPaused)) }
    val select = {
        haptics.performHapticFeedback(if (selected) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
        onEvent(DownloadsEvent.ToggleSelected(row))
    }
    val actions = rowActions(row, toggle, select, onEvent)
    val tap = if (selectionMode) select else ({ onEvent(DownloadsEvent.Open(row)) })
    var menuExpanded by remember(row.fileId) { mutableStateOf(false) }
    var showFullName by remember(row.fileId) { mutableStateOf(false) }
    val longPress =
        if (selectionMode) {
            select
        } else {
            {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                menuExpanded = true
            }
        }
    SegmentedListItem(
        onClick = tap,
        shapes = if (selected) shapes.copy(shape = shapes.selectedShape) else shapes,
        modifier =
            modifier.rowSemantics(
                description = description,
                checked = selected.takeIf { selectionMode },
                tapLabel = showInChat.takeUnless { selectionMode },
                onTap = tap,
                actions = actions,
            ),
        onLongClick = longPress,
        colors = selectedColors(selected),
        leadingContent = { DownloadPreview(row, selected) },
        supportingContent = {
            Text(
                text = detail,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.userContent,
            )
        },
        trailingContent =
            if (row.entry.isCompleted) {
                null
            } else {
                {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PauseResumeButton(row, toggle, setPaused)
                        CancelDownloadButton { onEvent(DownloadsEvent.Cancel(row.fileId)) }
                    }
                }
            },
    ) {
        Text(
            text = name,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
            style = MaterialTheme.typography.bodyLarge.userContent,
        )
    }
    DownloadRowMenu(
        expanded = menuExpanded,
        canCancel = !row.entry.isCompleted,
        fullName = row.entry.name.takeIf { it.isNotEmpty() },
        onDismiss = { menuExpanded = false },
        onCancel = {
            menuExpanded = false
            onEvent(DownloadsEvent.Cancel(row.fileId))
        },
        onShowInChat = {
            menuExpanded = false
            onEvent(DownloadsEvent.Open(row))
        },
        onShowFullName = {
            menuExpanded = false
            showFullName = true
        },
        onSelect = {
            menuExpanded = false
            select()
        },
    )
    if (showFullName && row.entry.name.isNotEmpty()) {
        FullTextDialog(
            title = stringResource(R.string.downloads_show_full_file_name),
            text = row.entry.name,
            copyLabel = stringResource(R.string.downloads_copy_file_name),
            onCopy = {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText(row.entry.name, row.entry.name))
                showFullName = false
            },
            onClose = { showFullName = false },
        )
    }
}

/** Stage 8.1: the row's cancel button, a glass icon button beside pause/resume; stops the download at once. */
@Composable
private fun CancelDownloadButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
        Icon(
            painterResource(UiR.drawable.ic_close),
            contentDescription = stringResource(R.string.downloads_cancel_download),
        )
    }
}

/**
 * Stage 8.1: a download row's long-press menu: cancel download (while it downloads), show in chat, the full
 * file name where it has one, and select. One frosted canonical-glass group, as the shared media menu (7.9).
 */
@Composable
private fun DownloadRowMenu(
    expanded: Boolean,
    canCancel: Boolean,
    fullName: String?,
    onDismiss: () -> Unit,
    onCancel: () -> Unit,
    onShowInChat: () -> Unit,
    onShowFullName: () -> Unit,
    onSelect: () -> Unit,
) {
    val items =
        buildList {
            if (canCancel) add(Triple(R.string.downloads_cancel_download, UiR.drawable.ic_close, onCancel))
            add(Triple(R.string.downloads_show_in_chat, UiR.drawable.ic_chat, onShowInChat))
            if (fullName != null) {
                add(Triple(R.string.downloads_show_full_file_name, UiR.drawable.ic_description, onShowFullName))
            }
            add(Triple(R.string.downloads_select, UiR.drawable.ic_check_circle, onSelect))
        }
    CompositionLocalProvider(LocalGlassFrosted provides true) {
        DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismiss) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 0, count = 1),
                modifier =
                    Modifier.canonicalGlass(
                        shape = MenuDefaults.groupShape(index = 0, count = 1).shape,
                        tint = GlassTint.Menu,
                        sampling = GlassSampling.Fallback,
                    ),
                containerColor = Color.Transparent,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                items.forEachIndexed { index, (label, icon, onClick) ->
                    DropdownMenuItem(
                        onClick = onClick,
                        text = { Text(stringResource(label)) },
                        shape = MenuDefaults.itemShape(index, items.size).shape,
                        leadingIcon = { Icon(painter = painterResource(icon), contentDescription = null) },
                        colors =
                            MenuDefaults.itemColors().copy(
                                containerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                            ),
                    )
                }
            }
        }
    }
}

/** The row's second line: its chat, then its progress ("Paused · …" while paused) or its size and when it finished. */
@Composable
private fun DownloadRow.detail(amount: String): String =
    when {
        entry.isCompleted -> {
            stringResource(R.string.downloads_detail_finished, chatTitle, amount, finished)
        }

        entry.isPaused -> {
            val paused = stringResource(R.string.downloads_paused_progress, amount)
            stringResource(R.string.downloads_detail, chatTitle, paused)
        }

        else -> {
            stringResource(R.string.downloads_detail, chatTitle, amount)
        }
    }

/** The row as screen readers hear it: the file's [name], its chat, [amount] and whether it downloads. */
@Composable
private fun DownloadRow.description(
    name: String,
    amount: String,
): String =
    when {
        entry.isCompleted -> stringResource(R.string.downloads_a11y_downloaded, name, chatTitle, amount, finished)
        entry.isPaused -> stringResource(R.string.downloads_a11y_paused, name, chatTitle, amount)
        else -> stringResource(R.string.downloads_a11y_downloading, name, chatTitle, amount)
    }

/**
 * The row as screen readers hear it: one item named by its [description], tapped with [onTap] ([tapLabel] saying what
 * that does); in selection mode a check box, [checked] or not, else offering its [actions].
 */
private fun Modifier.rowSemantics(
    description: String,
    checked: Boolean?,
    tapLabel: String?,
    onTap: () -> Unit,
    actions: List<CustomAccessibilityAction>,
): Modifier =
    clearAndSetSemantics {
        contentDescription = description
        onClick(tapLabel) {
            onTap()
            true
        }
        if (checked != null) {
            role = Role.Checkbox
            toggleableState = ToggleableState(checked)
        } else {
            customActions = actions
        }
    }

/**
 * What screen readers offer on a row besides showing it in its chat: pause or resume ([toggle]) while it downloads,
 * then "Remove from downloads" and "Delete from phone", each asking first, and "Select" ([select]).
 */
@Composable
private fun rowActions(
    row: DownloadRow,
    toggle: String,
    select: () -> Unit,
    onEvent: (DownloadsEvent) -> Unit,
): List<CustomAccessibilityAction> {
    fun action(
        label: String,
        event: DownloadsEvent,
    ) = CustomAccessibilityAction(label) {
        onEvent(event)
        true
    }
    val cancel = stringResource(R.string.downloads_cancel_download)
    val remove = stringResource(R.string.downloads_remove_from_downloads)
    val delete = stringResource(R.string.downloads_delete_from_phone)
    return listOfNotNull(
        action(toggle, DownloadsEvent.SetPaused(row.fileId, !row.entry.isPaused)).takeUnless { row.entry.isCompleted },
        action(cancel, DownloadsEvent.Cancel(row.fileId)).takeUnless { row.entry.isCompleted },
        action(remove, DownloadsEvent.RemoveFile(row, deleteFromPhone = false)),
        action(delete, DownloadsEvent.RemoveFile(row, deleteFromPhone = true)),
        CustomAccessibilityAction(stringResource(R.string.downloads_select)) {
            select()
            true
        },
    )
}

/** The segmented list item's colors, or its selected colors in place of its resting ones while [selected]. */
@Composable
private fun selectedColors(selected: Boolean): ListItemColors {
    val colors = ListItemDefaults.segmentedColors()
    if (!selected) return colors
    return colors.copy(
        containerColor = colors.selectedContainerColor,
        contentColor = colors.selectedContentColor,
        leadingContentColor = colors.selectedLeadingContentColor,
        trailingContentColor = colors.selectedTrailingContentColor,
        supportingContentColor = colors.selectedSupportingContentColor,
    )
}

/**
 * The row's start, `avatarMedium` wide: a picture's thumbnail with `medium` corners, sharp over its blurred
 * minithumbnail once it is on the device, or the kind's symbol on a `primaryContainer` circle as files show in chats,
 * as wide; [selected], it morphs into the check as a selected avatar does ([SelectableLeading]). Decorative.
 */
@Composable
private fun DownloadPreview(
    row: DownloadRow,
    selected: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val entry = row.entry
    val hasPicture = entry.thumbnail != null || entry.minithumbnail != null
    SelectableLeading(
        selected = selected,
        size = MaterialTheme.sizes.avatarMedium,
        corner = if (hasPicture) MaterialTheme.shapes.medium.topStart else null,
    ) {
        if (hasPicture) {
            DownloadPicture(entry.thumbnail, entry.minithumbnail)
        } else {
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .background(colors.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(entry.kind.icon), contentDescription = null, tint = colors.onPrimaryContainer)
            }
        }
    }
}

/**
 * A file's picture in the row's box: its [minithumbnail] blurred (or `surfaceContainerHighest` without one), and its
 * [thumbnail] over it, decoded at the box's size, the media color filter on as for the conversation's photos.
 */
@Composable
private fun BoxScope.DownloadPicture(
    thumbnail: FileRef?,
    minithumbnail: Minithumbnail?,
) {
    val shape = MaterialTheme.shapes.medium
    val fallback = MaterialTheme.colorScheme.surfaceContainerHighest
    val picture = Modifier.matchParentSize().clip(shape)
    if (minithumbnail != null) {
        BlurredMinithumbnail(minithumbnail = minithumbnail, fallback = fallback, modifier = picture)
    } else {
        Box(picture.background(fallback))
    }
    if (thumbnail != null) {
        val sizePx = with(LocalDensity.current) { MaterialTheme.sizes.avatarMedium.roundToPx() }
        val context = LocalPlatformContext.current
        AsyncImage(
            model =
                remember(context, thumbnail.id, sizePx) {
                    ImageRequest
                        .Builder(context)
                        .data(TdlibFileImage(thumbnail.id))
                        .size(sizePx)
                        .build()
                },
            contentDescription = null,
            modifier = picture,
            contentScale = ContentScale.Crop,
            colorFilter = MaterialTheme.pingogramColors.mediaColorFilter,
        )
    }
}

/** Pause or resume ([label]) inside a ring at the file's progress, its wave still while paused. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PauseResumeButton(
    row: DownloadRow,
    label: String,
    onClick: () -> Unit,
) {
    val progress = row.progress
    Box(Modifier.size(WavyProgressIndicatorDefaults.CircularContainerSize), contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator(
            progress = { progress },
            modifier = Modifier.matchParentSize(),
            amplitude = if (row.entry.isPaused) Still else WavyProgressIndicatorDefaults.indicatorAmplitude,
        )
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            val icon = if (row.entry.isPaused) UiR.drawable.ic_play_arrow_filled else UiR.drawable.ic_pause_filled
            Icon(painterResource(icon), contentDescription = label)
        }
    }
}

/** What came of the file so far, from 0 to 1. */
private val DownloadRow.progress: Float
    get() =
        (state as? FileState.Downloading)?.progress
            ?: if (entry.size > 0) (entry.onPhone.toFloat() / entry.size).coerceIn(0f, 1f) else 0f

/** "1.2 MB of 4.5 MB" while it downloads or waits paused, its size once downloaded. */
private fun DownloadRow.amount(context: Context): String {
    val downloading = state as? FileState.Downloading
    val total = Formatter.formatShortFileSize(context, downloading?.size?.takeIf { it > 0 } ?: entry.size)
    if (entry.isCompleted) return total
    val done = Formatter.formatShortFileSize(context, downloading?.downloadedSize ?: entry.onPhone)
    return context.getString(R.string.downloads_progress, done, total)
}

/** What a file without a name is called. */
private val DownloadKind.label: Int
    get() =
        when (this) {
            DownloadKind.Photo -> R.string.downloads_kind_photo
            DownloadKind.Video -> R.string.downloads_kind_video
            DownloadKind.Animation -> R.string.downloads_kind_gif
            DownloadKind.Document -> R.string.downloads_kind_file
            DownloadKind.Audio -> R.string.downloads_kind_audio
            DownloadKind.VoiceNote -> R.string.downloads_kind_voice
            DownloadKind.VideoNote -> R.string.downloads_kind_video_note
        }

/** The symbol of a file without a picture, as the chat's documents and shared media show them. */
@get:DrawableRes
private val DownloadKind.icon: Int
    get() =
        when (this) {
            DownloadKind.Photo -> UiR.drawable.ic_image_filled
            DownloadKind.Video -> UiR.drawable.ic_video_file_filled
            DownloadKind.Animation -> UiR.drawable.ic_gif_box
            DownloadKind.Document -> UiR.drawable.ic_description_filled
            DownloadKind.Audio -> UiR.drawable.ic_audio_file_filled
            DownloadKind.VoiceNote -> UiR.drawable.ic_mic_filled
            DownloadKind.VideoNote -> UiR.drawable.ic_videocam
        }

/** A wave held flat. */
private val Still: (Float) -> Float = { 0f }

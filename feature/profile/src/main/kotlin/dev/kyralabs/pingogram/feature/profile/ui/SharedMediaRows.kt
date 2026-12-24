package dev.kyralabs.pingogram.feature.profile.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSegmentedListItem as SegmentedListItem
import androidx.compose.material3.Text
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextButton as TextButton
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialToggleButton as ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import dev.kyralabs.pingogram.core.domain.model.SharedMediaKind
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.component.FullTextDialog
import dev.kyralabs.pingogram.core.ui.component.ItemMotion
import dev.kyralabs.pingogram.core.ui.component.animateItem
import dev.kyralabs.pingogram.core.ui.component.fadingEdges
import dev.kyralabs.pingogram.core.ui.component.rememberTabScroll
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.LocalGlassFrosted
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.text.errorText
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.profile.R
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * A photo, video or GIF of the grid: its image square, cropped, in `extraSmall` corners with the album's gap between
 * cells (`sizes.mediaAlbumGap`), dimmed in dark theme like the conversation's media (§10), a video's length or "GIF"
 * on a label at its bottom end. One button for screen readers: "Video, 0:42, Mar 17". A tap opens it in the viewer;
 * a long press (stage 7.9) opens its menu ([SharedMediaItemMenu]: show in chat, the full file name where it has
 * one), with the long-press haptic.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LazyGridItemScope.MediaCell(
    item: SharedMediaItem.Media,
    cellSizePx: Int,
    motion: ItemMotion,
    onClick: () -> Unit,
    onShowInChat: () -> Unit,
) {
    val resources = LocalResources.current
    val haptics = LocalHapticFeedback.current
    val open = stringResource(R.string.profile_shared_media_open)
    val menuLabel = stringResource(R.string.profile_media_show_in_chat)
    var menuOpen by remember(item.messageId) { mutableStateOf(false) }
    var nameOpen by remember(item.messageId) { mutableStateOf(false) }
    val fileId =
        remember(item, cellSizePx) {
            item.photo?.fileIdFor(cellSizePx) ?: item.thumbnail?.imageFileId
        }
    Box(
        modifier =
            Modifier
                .animateItem(this, motion)
                .aspectRatio(1f)
                .padding(MaterialTheme.sizes.mediaAlbumGap / 2)
                .clip(MaterialTheme.shapes.extraSmall)
                .combinedClickable(
                    onClickLabel = open,
                    role = Role.Button,
                    onClick = onClick,
                    onLongClickLabel = menuLabel,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    },
                ).semantics {
                    contentDescription = item.description(resources)
                    customActions =
                        listOf(
                            CustomAccessibilityAction(menuLabel) {
                                onShowInChat()
                                true
                            },
                        )
                },
    ) {
        ProfileImage(
            fileId = fileId,
            sizePx = cellSizePx,
            modifier = Modifier.fillMaxSize(),
            colorFilter = MaterialTheme.pingogramColors.mediaColorFilter,
        )
        val label =
            when (item.kind) {
                MediaKind.Video -> item.duration
                MediaKind.Gif -> stringResource(R.string.profile_media_gifs)
                MediaKind.Photo -> null
            }
        if (label !=
            null
        ) {
            MediaLabel(label, Modifier.align(Alignment.BottomEnd).padding(MaterialTheme.spacing.extraSmall))
        }
        SharedMediaItemMenu(
            expanded = menuOpen,
            fullName = item.fileName,
            fullNameLabel = R.string.profile_media_show_full_name,
            fullNameIcon = UiR.drawable.ic_description,
            onDismiss = { menuOpen = false },
            onShowInChat = {
                menuOpen = false
                onShowInChat()
            },
            onShowFullName = {
                menuOpen = false
                nameOpen = true
            },
        )
    }
    if (nameOpen) {
        item.fileName?.let { name ->
            SharedMediaFullNameDialog(
                name = name,
                title = R.string.profile_media_show_full_name,
                copyLabel = R.string.profile_media_copy_file_name,
                onClose = { nameOpen = false },
            )
        }
    }
}

/** What screen readers hear for a cell of the grid. */
private fun SharedMediaItem.Media.description(resources: android.content.res.Resources): String =
    when (kind) {
        MediaKind.Photo -> resources.getString(R.string.profile_media_photo, date)
        MediaKind.Video -> resources.getString(R.string.profile_media_video, date, duration.orEmpty())
        MediaKind.Gif -> resources.getString(R.string.profile_media_gif, date)
    }

/** A label over media: `labelSmall` in `onMediaOverlay` on a pill of `mediaOverlay`, legible on any picture. */
@Composable
private fun MediaLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.pingogramColors
    Text(
        text = text,
        modifier =
            modifier
                .clearAndSetSemantics {}
                .background(colors.mediaOverlay, CircleShape)
                .padding(horizontal = MaterialTheme.spacing.small, vertical = MaterialTheme.spacing.extraSmall),
        color = colors.onMediaOverlay,
        maxLines = 1,
        style = MaterialTheme.typography.labelSmall,
    )
}

/**
 * A file, song or voice message: its kind's icon in a tonal circle (`secondaryContainer`, the list item's leading
 * avatar size), its name wrapping in full (stage 7.7), and its performer, length or size with the date; a tap opens
 * in the chat at its message, a long press (stage 7.9) opens its menu ([SharedMediaItemMenu]: show in chat, the
 * full file name where it has one — a voice message has none), with the long-press haptic.
 */
@Composable
internal fun FileRow(
    item: SharedMediaItem.File,
    shapes: androidx.compose.material3.ListItemShapes,
    onClick: () -> Unit,
    onShowInChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember(item.messageId) { mutableStateOf(false) }
    var nameOpen by remember(item.messageId) { mutableStateOf(false) }
    val size =
        remember(item.size) {
            android.text.format.Formatter
                .formatShortFileSize(context, item.size)
        }
    Box(modifier) {
        SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            colors = profileRowColors(),
            onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                menuOpen = true
            },
            onLongClickLabel = stringResource(R.string.profile_media_show_in_chat),
            leadingContent = { KindIcon(item.kind.icon) },
            supportingContent = {
                // Stage 7.7: names wrap in full; the row grows instead of truncating with an ellipsis.
                Text(
                    text = stringResource(R.string.profile_media_detail, item.detail ?: size, item.date),
                    style = MaterialTheme.typography.bodyMedium.userContent,
                )
            },
        ) {
            Text(
                text = item.title.resolve(),
                style = MaterialTheme.typography.bodyLarge.userContent,
            )
        }
        SharedMediaItemMenu(
            expanded = menuOpen,
            fullName = item.fileName,
            fullNameLabel = R.string.profile_media_show_full_name,
            fullNameIcon = UiR.drawable.ic_description,
            onDismiss = { menuOpen = false },
            onShowInChat = {
                menuOpen = false
                onShowInChat()
            },
            onShowFullName = {
                menuOpen = false
                nameOpen = true
            },
        )
    }
    if (nameOpen) {
        item.fileName?.let { name ->
            SharedMediaFullNameDialog(
                name = name,
                title = R.string.profile_media_show_full_name,
                copyLabel = R.string.profile_media_copy_file_name,
                onClose = { nameOpen = false },
            )
        }
    }
}

/**
 * A link: its title over its description and address, all wrapping in full (stage 7.7), with the link icon; a tap
 * opens it in the browser, a long press (stage 7.9) opens its menu ([SharedMediaItemMenu]: show in chat, the full
 * link), with the long-press haptic.
 */
@Composable
internal fun LinkRow(
    item: SharedMediaItem.Link,
    shapes: androidx.compose.material3.ListItemShapes,
    onClick: () -> Unit,
    onShowInChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember(item.messageId) { mutableStateOf(false) }
    var nameOpen by remember(item.messageId) { mutableStateOf(false) }
    Box(modifier) {
        SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            colors = profileRowColors(),
            onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                menuOpen = true
            },
            onLongClickLabel = stringResource(R.string.profile_media_show_in_chat),
            leadingContent = { KindIcon(UiR.drawable.ic_link) },
            supportingContent = {
                // Stage 7.7: the description and the link itself wrap in full, never truncated.
                Column {
                    Text(
                        text = stringResource(R.string.profile_media_detail, item.description, item.date),
                        style = MaterialTheme.typography.bodyMedium.userContent,
                    )
                    if (item.description != item.url) {
                        Text(
                            text = item.url,
                            style = MaterialTheme.typography.bodyMedium.userContent,
                        )
                    }
                }
            },
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge.userContent,
            )
        }
        SharedMediaItemMenu(
            expanded = menuOpen,
            fullName = item.url,
            fullNameLabel = R.string.profile_media_show_full_link,
            fullNameIcon = UiR.drawable.ic_link,
            onDismiss = { menuOpen = false },
            onShowInChat = {
                menuOpen = false
                onShowInChat()
            },
            onShowFullName = {
                menuOpen = false
                nameOpen = true
            },
        )
    }
    if (nameOpen) {
        SharedMediaFullNameDialog(
            name = item.url,
            title = R.string.profile_media_show_full_link,
            copyLabel = R.string.profile_media_copy_link,
            onClose = { nameOpen = false },
        )
    }
}

/**
 * A shared media item's long-press menu (stage 7.9), anchored to the item: "Show in chat" ([onShowInChat], which
 * opens the chat at the item's message, located and highlighted) and, where the item has a whole name or link
 * ([fullName]), [fullNameLabel] ([onShowFullName]). One frosted canonical-glass group ([GlassTint.Menu], thin tint,
 * true refraction, no outline), as the member menu.
 */
@Composable
private fun SharedMediaItemMenu(
    expanded: Boolean,
    fullName: String?,
    @androidx.annotation.StringRes fullNameLabel: Int,
    @DrawableRes fullNameIcon: Int,
    onDismiss: () -> Unit,
    onShowInChat: () -> Unit,
    onShowFullName: () -> Unit,
) {
    val items =
        buildList {
            add(Triple(R.string.profile_media_show_in_chat, UiR.drawable.ic_chat, onShowInChat))
            if (fullName != null) add(Triple(fullNameLabel, fullNameIcon, onShowFullName))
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

/**
 * The whole [name] (or link) of a shared media item (stage 7.9): the shared [FullTextDialog] of stage 7.7, titled
 * [title], copying through [copyPlainText] (Android 13 and later confirm the copy themselves) and closing.
 */
@Composable
private fun SharedMediaFullNameDialog(
    name: String,
    @androidx.annotation.StringRes title: Int,
    @androidx.annotation.StringRes copyLabel: Int,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    FullTextDialog(
        title = stringResource(title),
        text = name,
        copyLabel = stringResource(copyLabel),
        onCopy = {
            context.copyPlainText(name)
            onClose()
        },
        onClose = onClose,
    )
}

/** A row's icon in a tonal circle of `secondaryContainer`, as wide as a list item's leading avatar. Decorative. */
@Composable
private fun KindIcon(
    @DrawableRes icon: Int,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier =
            Modifier
                .size(
                    MaterialTheme.sizes.leadingIconContainer,
                ).background(colors.secondaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painter = painterResource(icon), contentDescription = null, tint = colors.onSecondaryContainer)
    }
}

private val FileKind.icon: Int
    get() =
        when (this) {
            FileKind.Document -> UiR.drawable.ic_description_filled
            FileKind.Music -> UiR.drawable.ic_audio_file_filled
            FileKind.Voice -> UiR.drawable.ic_mic_filled
        }

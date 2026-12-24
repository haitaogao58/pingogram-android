package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.material3.MenuDefaults

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import dev.kyralabs.pingogram.core.domain.model.SharedMediaKind
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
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
 * The tabs of the shared media: a connected [ButtonGroup] of [ToggleButton]s, as the chat list's folder tabs
 * (`docs/DESIGN_SYSTEM.md` §6 "Folder tabs"), in a horizontal scroll that brings the selected tab into view and fades
 * at its edges, so the group never overflows into its menu. The tabs switch what the page shows below them, as the
 * folder tabs switch the chat list; six of them fit a connected group (more would be a `PrimaryScrollableTabRow`), and
 * one style for tabs keeps the app consistent. The selected label is `labelLargeEmphasized`; unchecked buttons on
 * `surfaceContainerHighest`, a step above the page. Screen readers hear tabs. A profile with a Stories tab ([stories],
 * owner decision 2026-11-20) has it first; while it is selected, no media tab is.
 */
@Composable
internal fun SharedMediaTabRow(
    selected: SharedMediaKind,
    onSelect: (SharedMediaKind) -> Unit,
    modifier: Modifier = Modifier,
    margin: Dp = MaterialTheme.spacing.windowMarginCompact,
    stories: StoriesTab? = null,
) {
    val colors = ToggleButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
    // The Stories tab, where the profile has one, comes first; null stands for it.
    val tabs: List<SharedMediaKind?> = if (stories != null) listOf(null) + SharedMediaTabs else SharedMediaTabs
    val storiesLabel = stringResource(R.string.profile_stories)
    // The photos-and-videos tab carries its filter (stage 8.2): Photos/Videos show as that tab, its label saying
    // which, and tapping it opens the filter menu instead of selecting at once.
    val photosLabel =
        stringResource(
            when (selected) {
                SharedMediaKind.Videos -> R.string.profile_media_photos_videos_only
                SharedMediaKind.Photos -> R.string.profile_media_photos_photos_only
                else -> R.string.profile_media_photos
            },
        )
    val labels =
        tabs.map { kind ->
            when (kind) {
                null -> storiesLabel
                SharedMediaKind.PhotosAndVideos -> photosLabel
                else -> kind.label()
            }
        }
    val chosenTab =
        when (selected) {
            SharedMediaKind.Photos, SharedMediaKind.Videos -> SharedMediaKind.PhotosAndVideos
            else -> selected
        }
    val chosen = if (stories?.selected == true) null else chosenTab
    var filterOpen by remember { mutableStateOf(false) }
    val scroll = rememberTabScroll(tabs.size, selectedIndex = tabs.indexOf(chosen), margin)
    ButtonGroup(
        // Never measured: the group always fits in its scroll.
        overflowIndicator = {},
        modifier =
            modifier
                .fillMaxWidth()
                .fadingEdges(scroll.state)
                .horizontalScroll(scroll.state)
                .selectableGroup()
                .padding(horizontal = margin, vertical = MaterialTheme.spacing.extraSmall),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, kind ->
            val isSelected = kind == chosen
            customItem(
                buttonGroupContent = {
                    val interactionSource = remember { MutableInteractionSource() }
                    // The box anchors the photos-and-videos filter menu (stage 8.2) to its tab.
                    Box(Modifier.onPlaced { scroll.buttonBounds[index] = it.boundsInParent() }) {
                        ToggleButton(
                            checked = isSelected,
                            onCheckedChange = {
                                if (kind == SharedMediaKind.PhotosAndVideos) {
                                    filterOpen = true
                                } else {
                                    select(kind, stories, onSelect)
                                }
                            },
                            modifier =
                                Modifier
                                    .animateWidth(interactionSource)
                                    .semantics { role = Role.Tab },
                            shapes = connectedShapes(index, tabs.lastIndex),
                            colors = colors,
                            interactionSource = interactionSource,
                        ) {
                            val typography = MaterialTheme.typography
                            Text(
                                text = labels[index],
                                maxLines = 1,
                                style = if (isSelected) typography.labelLargeEmphasized else typography.labelLarge,
                            )
                        }
                        if (kind == SharedMediaKind.PhotosAndVideos) {
                            PhotosFilterMenu(
                                expanded = filterOpen,
                                selected = selected,
                                onDismiss = { filterOpen = false },
                                onPick = { filter ->
                                    filterOpen = false
                                    select(filter, stories, onSelect)
                                },
                            )
                        }
                    }
                },
                menuContent = { menu ->
                    DropdownMenuItem(
                        text = { Text(labels[index]) },
                        onClick = {
                            menu.dismiss()
                            if (kind == SharedMediaKind.PhotosAndVideos) {
                                filterOpen = true
                            } else {
                                select(kind, stories, onSelect)
                            }
                        },
                        colors = MenuDefaults.itemColors().copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
                    )
                },
            )
        }
    }
}

/** Selects tab [kind], or for null the [stories] tab, which a media tab's selection leaves. */
private fun select(
    kind: SharedMediaKind?,
    stories: StoriesTab?,
    onSelect: (SharedMediaKind) -> Unit,
) {
    stories?.onSelect(kind == null)
    if (kind != null) onSelect(kind)
}

@Composable
private fun connectedShapes(
    index: Int,
    lastIndex: Int,
): ToggleButtonShapes =
    when (index) {
        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
        lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
    }

/** The photos-and-videos tab's filter (stage 8.2): what [selected] narrows it to. */
private val PhotoFilters =
    listOf(
        Triple(
            SharedMediaKind.PhotosAndVideos,
            R.string.profile_media_filter_all,
            UiR.drawable.ic_photo_library_filled,
        ),
        Triple(SharedMediaKind.Videos, R.string.profile_media_filter_videos, UiR.drawable.ic_videocam),
        Triple(SharedMediaKind.Photos, R.string.profile_media_filter_photos, UiR.drawable.ic_image),
    )

/**
 * The photos-and-videos filter menu (stage 8.2), anchored to its tab: all, videos only or photos only, the current
 * one glass-highlighted with a check. One frosted canonical-glass group ([GlassTint.Menu], thin tint, true
 * refraction, no outline), as the shared media item menu (stage 7.9).
 */
@Composable
private fun PhotosFilterMenu(
    expanded: Boolean,
    selected: SharedMediaKind,
    onDismiss: () -> Unit,
    onPick: (SharedMediaKind) -> Unit,
) {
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
                PhotoFilters.forEachIndexed { index, (filter, label, icon) ->
                    val isCurrent = filter == selected
                    DropdownMenuItem(
                        onClick = { onPick(filter) },
                        text = {
                            Text(
                                stringResource(label),
                                style =
                                    if (isCurrent) {
                                        MaterialTheme.typography.labelLargeEmphasized
                                    } else {
                                        MaterialTheme.typography.labelLarge
                                    },
                            )
                        },
                        shape = MenuDefaults.itemShape(index, PhotoFilters.size).shape,
                        leadingIcon = { Icon(painter = painterResource(icon), contentDescription = null) },
                        trailingContent =
                            if (isCurrent) {
                                { Icon(painter = painterResource(UiR.drawable.ic_check), contentDescription = null) }
                            } else {
                                null
                            },
                        colors =
                            MenuDefaults.itemColors().copy(
                                containerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                            ),
                        modifier =
                            if (isCurrent) {
                                Modifier.canonicalGlass(
                                    shape = MenuDefaults.itemShape(index, PhotoFilters.size).shape,
                                    tint = GlassTint.Selected,
                                    sampling = GlassSampling.Fallback,
                                )
                            } else {
                                Modifier
                            },
                    )
                }
            }
        }
    }
}

@Composable
@ReadOnlyComposable
private fun SharedMediaKind.label(): String =
    stringResource(
        when (this) {
            SharedMediaKind.PhotosAndVideos -> R.string.profile_media_photos
            SharedMediaKind.Photos -> R.string.profile_media_photos_photos_only
            SharedMediaKind.Videos -> R.string.profile_media_photos_videos_only
            SharedMediaKind.Files -> R.string.profile_media_files
            SharedMediaKind.Links -> R.string.profile_media_links
            SharedMediaKind.Voice -> R.string.profile_media_voice
            SharedMediaKind.Music -> R.string.profile_media_music
            SharedMediaKind.Gifs -> R.string.profile_media_gifs
        },
    )

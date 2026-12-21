package dev.kyralabs.pingogram.feature.chats.ui.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialFilledTonalIconButton as FilledTonalIconButton
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialFilterChip as FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.Icon
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialIconButton as IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialPlainTooltip as PlainTooltip
import androidx.compose.material3.Scaffold
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSegmentedListItem as SegmentedListItem
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSnackbarHost as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTopAppBar as TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewParameter
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.ui.component.ContentSheet
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.component.EmptyState
import dev.kyralabs.pingogram.core.ui.component.rememberSelectionBack
import dev.kyralabs.pingogram.core.ui.illustration.Illustrations
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.errorText
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.preview.DownloadsPreviewStates
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.core.ui.glass.glassAuroraBackground

/**
 * The Downloads page (`REQUIREMENTS.md` "Downloads", `docs/DESIGN_SYSTEM.md` §6 "Downloads"): a small [TopAppBar]
 * with back ([onBack]), the title, "Pause all" or "Resume all" and More on `surfaceContainer`; below it on a rounded
 * `surface` sheet ([ContentSheet]), at most `contentMaxWidth` wide, the "Automatic download" row, the filter chips
 * and the chosen part's files as one segmented group ([DownloadFileRow]), more loading as its end comes near. Loading
 * is the delayed loading indicator, a part without files an empty state, a failure the error scene with "Try again".
 * Removing asks first in a [RemovalDialog].
 *
 * In selection mode the top bar shows close, "3 selected" and "Select all", and the [DownloadsSelectionToolbar] floats
 * at the bottom; back, predictive, leaves it.
 */
@Composable
internal fun DownloadsScreen(
    state: DownloadsUiState,
    onEvent: (DownloadsEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val selection = state.selection
    val backProgress = rememberSelectionBack(enabled = selection != null) { onEvent(DownloadsEvent.CloseSelection) }
    Scaffold(
        // Stage 4.0: the page root paints its own aurora, opaque, so the
        // whole page (background + foreground) slides as one layer.
        modifier = modifier.glassAuroraBackground(),
        // The sheet paints the top bar's container around itself (ContentSheet), so nothing lies under it.
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        topBar = { DownloadsTopBar(state, onEvent, onBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        ContentSheet(innerPadding, Modifier.consumeWindowInsets(innerPadding)) { contentPadding ->
            val column =
                Modifier
                    .widthIn(max = MaterialTheme.sizes.contentMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.spacing.windowMarginCompact)
            Column(
                modifier = Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AutomaticDownloadRow(onEvent, column)
                FilterRow(state, onEvent, column.padding(vertical = MaterialTheme.spacing.small))
                val body = Modifier.fillMaxWidth().weight(1f)
                val bottom = PaddingValues(bottom = contentPadding.calculateBottomPadding())
                when (val list = state.list) {
                    DownloadsList.Loading -> DownloadsLoading(body)
                    is DownloadsList.Failed -> DownloadsFailed(list, onEvent, body.padding(bottom))
                    DownloadsList.Empty -> NoDownloads(state.filter, body.padding(bottom))
                    is DownloadsList.Content -> DownloadsFiles(list, onEvent, body, column, bottom, selection)
                }
            }
            DownloadsSelectionToolbar(
                selection = selection,
                backProgress = { backProgress.value },
                onEvent = onEvent,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
    state.confirm?.let { RemovalDialog(it, onEvent) }
}

/**
 * The small top bar: back, "Downloads" in `titleLargeEmphasized`, "Pause all" or "Resume all" while offered, and More
 * with "Clear downloaded" while anything is downloaded; in selection mode close, "3 selected" and "Select all".
 */
@Composable
private fun DownloadsTopBar(
    state: DownloadsUiState,
    onEvent: (DownloadsEvent) -> Unit,
    onBack: () -> Unit,
) {
    val selection = state.selection
    TopAppBar(
        title = {
            if (selection != null) {
                SelectionTitle(selection)
            } else {
                Text(
                    text = stringResource(R.string.downloads_title),
                    modifier = Modifier.semantics { heading() },
                    maxLines = 1,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            }
        },
        navigationIcon = {
            if (selection != null) {
                CloseSelectionButton(onEvent)
            } else {
                IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        painter = painterResource(UiR.drawable.ic_arrow_back),
                        contentDescription = stringResource(R.string.downloads_back),
                    )
                }
            }
        },
        actions = {
            when {
                selection != null -> {
                    SelectAllButton(onEvent)
                }

                else -> {
                    state.bulkAction?.let { BulkActionButton(it, onEvent) }
                    if (state.counts.completed > 0) MoreMenu(onEvent)
                }
            }
        },
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
            ),
    )
}

/** "Pause all" or "Resume all" as a `FilledTonalIconButton` with its tooltip. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BulkActionButton(
    action: BulkAction,
    onEvent: (DownloadsEvent) -> Unit,
) {
    val pause = action == BulkAction.PauseAll
    val label = stringResource(if (pause) R.string.downloads_pause_all else R.string.downloads_resume_all)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        FilledTonalIconButton(
            onClick = { onEvent(DownloadsEvent.Bulk(action)) },
            shapes = IconButtonDefaults.shapes(),
        ) {
            val icon = if (pause) UiR.drawable.ic_pause_filled else UiR.drawable.ic_play_arrow_filled
            Icon(painterResource(icon), contentDescription = label)
        }
    }
}

/** "Automatic download", one segmented row ending in the chevron, opening Data and storage. */
@Composable
private fun AutomaticDownloadRow(
    onEvent: (DownloadsEvent) -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = { onEvent(DownloadsEvent.OpenAutomaticDownload) },
        shapes = ListItemDefaults.segmentedShapes(0, 1),
        modifier = modifier,
        leadingContent = {
            Box(
                modifier =
                    Modifier
                        .size(MaterialTheme.sizes.leadingIconContainer)
                        .background(colors.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(UiR.drawable.ic_download), null, tint = colors.onSecondaryContainer)
            }
        },
        supportingContent = { Text(stringResource(R.string.downloads_automatic_body)) },
        trailingContent = { Icon(painterResource(UiR.drawable.ic_chevron_right), contentDescription = null) },
    ) {
        Text(stringResource(R.string.downloads_automatic))
    }
}

/** "Downloading 3" and "Downloaded 14" as `FilterChip`s, one radio group. */
@Composable
private fun FilterRow(
    state: DownloadsUiState,
    onEvent: (DownloadsEvent) -> Unit,
    modifier: Modifier,
) {
    Row(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
        DownloadsFilter.entries.forEach { filter ->
            val label =
                when (filter) {
                    DownloadsFilter.Downloading -> {
                        stringResource(R.string.downloads_filter_downloading, state.counts.downloading)
                    }

                    DownloadsFilter.Downloaded -> {
                        stringResource(R.string.downloads_filter_downloaded, state.counts.completed)
                    }
                }
            FilterChip(
                selected = filter == state.filter,
                onClick = { onEvent(DownloadsEvent.ShowFilter(filter)) },
                label = { Text(label) },
                modifier = Modifier.semantics { role = Role.RadioButton },
                shapes = FilterChipDefaults.shapes(),
            )
        }
    }
}

/**
 * The part's files in one `LazyColumn`, keyed by file, each [row] wide, moving on the motion scheme's springs as files
 * come, go and finish; the next page is asked for as the end comes near. In selection mode the [selection]'s files
 * show selected, and the list ends above the selection toolbar.
 */
@Composable
private fun DownloadsFiles(
    content: DownloadsList.Content,
    onEvent: (DownloadsEvent) -> Unit,
    modifier: Modifier,
    row: Modifier,
    contentPadding: PaddingValues,
    selection: DownloadsSelectionState? = null,
) {
    val motionScheme = MaterialTheme.motionScheme
    val rows = content.rows
    val listState = rememberLazyListState()
    val currentOnEvent by rememberUpdatedState(onEvent)
    val hasMore by rememberUpdatedState(content.hasMore)
    LaunchedEffect(listState) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            // The row count, so that the next page, once come, asks again as its own end nears.
            layout.totalItemsCount.takeIf { hasMore && it > 0 && lastVisible >= it - 1 - LOAD_MORE_THRESHOLD }
        }.filterNotNull()
            .distinctUntilChanged()
            .collect { currentOnEvent(DownloadsEvent.ShowMore) }
    }
    // The toolbar and its offset from the bottom, and as much again above it.
    val toolbarSpace =
        FloatingToolbarDefaults.ContainerSize + FloatingToolbarDefaults.ScreenOffset +
            FloatingToolbarDefaults.ScreenOffset
    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding =
            if (selection != null) {
                PaddingValues(bottom = contentPadding.calculateBottomPadding() + toolbarSpace)
            } else {
                contentPadding
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        itemsIndexed(
            items = rows,
            key = { _, item -> item.fileId },
            contentType = { _, _ -> FILE_ROW },
        ) { index, item ->
            DownloadFileRow(
                row = item,
                shapes = ListItemDefaults.segmentedShapes(index, rows.size),
                selected = selection?.fileIds?.contains(item.fileId) == true,
                selectionMode = selection != null,
                onEvent = onEvent,
                modifier =
                    Modifier
                        .animateItem(
                            fadeInSpec = motionScheme.defaultEffectsSpec(),
                            placementSpec = motionScheme.defaultSpatialSpec(),
                            fadeOutSpec = motionScheme.fastEffectsSpec(),
                        ).then(row),
            )
        }
    }
}

/** The delayed loading indicator in the middle of the sheet, named for screen readers. */
@Composable
private fun DownloadsLoading(modifier: Modifier) {
    val description = stringResource(R.string.downloads_loading)
    Box(modifier, contentAlignment = Alignment.Center) {
        DelayedLoadingIndicator(Modifier.semantics { contentDescription = description })
    }
}

/** The part could not be loaded: the error scene, why, and "Try again". */
@Composable
private fun DownloadsFailed(
    failed: DownloadsList.Failed,
    onEvent: (DownloadsEvent) -> Unit,
    modifier: Modifier,
) {
    EmptyState(
        scene = Illustrations.s06,
        title = stringResource(R.string.downloads_error_title),
        body = errorText(failed.error),
        modifier = modifier,
        action = {
            Button(onClick = { onEvent(DownloadsEvent.Retry) }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.downloads_retry), style = MaterialTheme.typography.labelLargeEmphasized)
            }
        },
    )
}

/** The part has no files: the shared scene of a filter that leaves nothing (`docs/adr/0046-illustrations.md`). */
@Composable
private fun NoDownloads(
    filter: DownloadsFilter,
    modifier: Modifier,
) {
    val (title, body) =
        when (filter) {
            DownloadsFilter.Downloading -> {
                R.string.downloads_empty_downloading_title to R.string.downloads_empty_downloading_body
            }

            DownloadsFilter.Downloaded -> {
                R.string.downloads_empty_downloaded_title to R.string.downloads_empty_downloaded_body
            }
        }
    EmptyState(
        scene = Illustrations.s03,
        title = stringResource(title),
        body = stringResource(body),
        modifier = modifier,
    )
}

/** The content type of the list's rows. */
private const val FILE_ROW = "file"

/** How near the last file the page asks for more. */
private const val LOAD_MORE_THRESHOLD = 5

@PingogramPreviews
@Composable
private fun DownloadsScreenPreview(
    @PreviewParameter(DownloadsPreviewStates::class) state: DownloadsUiState,
) {
    PingogramPreview { DownloadsScreen(state = state, onEvent = {}, onBack = {}) }
}

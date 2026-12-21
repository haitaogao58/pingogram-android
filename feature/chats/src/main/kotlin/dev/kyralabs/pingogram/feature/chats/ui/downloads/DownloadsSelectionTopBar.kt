package dev.kyralabs.pingogram.feature.chats.ui.downloads

import androidx.compose.material3.ExperimentalMaterial3Api
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialFilledTonalIconButton as FilledTonalIconButton
import androidx.compose.material3.Icon
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialIconButton as IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialPlainTooltip as PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/** Selection mode's title: "3 selected" in `titleLarge`, announced as it changes. */
@Composable
internal fun SelectionTitle(selection: DownloadsSelectionState) {
    Text(
        text = pluralStringResource(R.plurals.downloads_selected, selection.count, selection.count),
        modifier =
            Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
        maxLines = 1,
        style = MaterialTheme.typography.titleLarge,
    )
}

/** Close, in the navigation slot: selection mode ends. */
@Composable
internal fun CloseSelectionButton(onEvent: (DownloadsEvent) -> Unit) {
    IconButton(onClick = { onEvent(DownloadsEvent.CloseSelection) }, shapes = IconButtonDefaults.shapes()) {
        Icon(
            painter = painterResource(UiR.drawable.ic_close),
            contentDescription = stringResource(R.string.downloads_close_selection),
        )
    }
}

/** "Select all" (`ic_select_all`) as a `FilledTonalIconButton` with its tooltip: every file of the part shown. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelectAllButton(onEvent: (DownloadsEvent) -> Unit) {
    val label = stringResource(R.string.downloads_select_all)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        FilledTonalIconButton(onClick = { onEvent(DownloadsEvent.SelectAll) }, shapes = IconButtonDefaults.shapes()) {
            Icon(painterResource(UiR.drawable.ic_select_all), contentDescription = label)
        }
    }
}

package dev.kyralabs.pingogram.feature.chat.ui.attach

import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.component.PingogramBottomSheet
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.glass.GlassIconButton
import dev.kyralabs.pingogram.feature.chat.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The composer's attach menu (`REQUIREMENTS.md` FR-C5; `docs/DESIGN_SYSTEM.md` §6 "Attach menu"): a
 * [PingogramBottomSheet] with the [options] in centred rows ([AttachOptions]).
 *
 * Choosing one hides the sheet on its spring, then [onPick] gets it. Dragging the sheet down, tapping the
 * scrim and the back gesture (Material's predictive back) dismiss it ([onDismiss]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AttachMenuSheet(
    options: ImmutableList<AttachOption>,
    onPick: (AttachOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState =
        rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    val currentOnPick by rememberUpdatedState(onPick)
    val choose: (AttachOption) -> Unit =
        remember(sheetState, scope) {
            { option -> scope.launch { sheetState.hide() }.invokeOnCompletion { currentOnPick(option) } }
        }
    PingogramBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        AttachOptions(
            options = options,
            onPick = choose,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.spacing.large)
                    .padding(bottom = MaterialTheme.spacing.extraLarge),
        )
    }
}

/**
 * The [options] as tiles of one width, the widest label's, wrapping into rows centred in the sheet (owner decision
 * 2026-12-04): all of them in sight, none behind a "More", and their labels whole, on two lines where one is wider
 * than the sheet (large font scales).
 */
@Composable
internal fun AttachOptions(
    options: ImmutableList<AttachOption>,
    onPick: (AttachOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    val labels = options.map { stringResource(it.label) }
    val tileWidth = rememberTileWidth(labels)
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.large),
    ) {
        options.forEachIndexed { index, option ->
            key(option) {
                AttachTile(
                    option = option,
                    label = labels[index],
                    onClick = { onPick(option) },
                    modifier = Modifier.width(tileWidth),
                )
            }
        }
    }
}

/** The widest of [labels] on one line in `labelLarge`, and at least a medium icon button's width. */
@Composable
private fun rememberTileWidth(labels: List<String>): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val buttonWidth = IconButtonDefaults.mediumContainerSize().width
    return remember(labels, style, measurer, density, buttonWidth) {
        val widest = labels.maxOfOrNull { measurer.measure(it, style, maxLines = 1).size.width } ?: 0
        maxOf(with(density) { widest.toDp() }, buttonWidth)
    }
}

/**
 * One option: a filled tonal icon button of the medium height, in the Expressive shapes that morph while pressed,
 * filling the tile's width, and the [label] below in `labelLarge`, wrapping rather than cut. Screen readers hear the
 * button by the label, once.
 */
@Composable
private fun AttachTile(
    option: AttachOption,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
    ) {
        // Liquid glass (stage 2): fallback-glass tile in the sheet (separate window).
        GlassIconButton(
            onClick = onClick,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(IconButtonDefaults.mediumContainerSize().height),
            size = IconButtonDefaults.mediumContainerSize().height,
            tint = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = GlassCanonical.SELECTED_TINT_ALPHA),
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = RoundedCornerShape(50),
            sampleBackdrop = false,
            edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
        ) {
            Icon(
                painter = painterResource(option.icon),
                contentDescription = label,
                modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
            )
        }
        Text(
            text = label,
            modifier = Modifier.clearAndSetSemantics {},
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

internal val AttachOption.label: Int
    @StringRes get() =
        when (this) {
            AttachOption.Gallery -> R.string.attach_gallery
            AttachOption.Camera -> R.string.attach_camera
            AttachOption.File -> R.string.attach_file
            AttachOption.Location -> R.string.attach_location
            AttachOption.Contact -> R.string.attach_contact
            AttachOption.Poll -> R.string.attach_poll
            AttachOption.Checklist -> R.string.attach_checklist
        }

private val AttachOption.icon: Int
    @DrawableRes get() =
        when (this) {
            AttachOption.Gallery -> UiR.drawable.ic_photo_library_filled
            AttachOption.Camera -> UiR.drawable.ic_photo_camera_filled
            AttachOption.File -> UiR.drawable.ic_description_filled
            AttachOption.Location -> UiR.drawable.ic_location_on_filled
            AttachOption.Contact -> UiR.drawable.ic_person_filled
            AttachOption.Poll -> UiR.drawable.ic_poll_filled
            AttachOption.Checklist -> UiR.drawable.ic_checklist
        }

@PingogramPreviews
@Preview(name = "Narrow", widthDp = NARROW_PREVIEW_WIDTH)
@Preview(name = "Narrow, font scale 200%", widthDp = NARROW_PREVIEW_WIDTH, fontScale = 2f)
@Preview(name = "Expanded", widthDp = EXPANDED_PREVIEW_WIDTH)
@Composable
private fun AttachOptionsPreview() {
    PingogramPreview {
        AttachOptions(
            options = AttachOption.entries.toImmutableList(),
            onPick = {},
            modifier = Modifier.fillMaxWidth().padding(MaterialTheme.spacing.large),
        )
    }
}

private const val NARROW_PREVIEW_WIDTH = 320
private const val EXPANDED_PREVIEW_WIDTH = 840

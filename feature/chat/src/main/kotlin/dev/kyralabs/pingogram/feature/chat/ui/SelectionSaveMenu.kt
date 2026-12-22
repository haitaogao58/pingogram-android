package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.material3.MenuDefaults

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialPlainTooltip as PlainTooltip
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.GlassToolbarIconButton
import dev.kyralabs.pingogram.feature.chat.R

/**
 * Save, where photos or videos are among the selection (`docs/DESIGN_SYSTEM.md` §6 "Selection mode"): one button that
 * opens a [DropdownMenu] with "Save to Downloads" and "Save to gallery", so the toolbar keeps its six buttons.
 */
@Composable
internal fun SaveMenuButton(onAction: (MessageAction) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(R.string.selection_action_save)
    Box {
        ToolbarTooltip(label) {
            GlassToolbarIconButton(onClick = { open = true }) {
                Icon(painter = painterResource(UiR.drawable.ic_download), contentDescription = label)
            }
        }
        // A popup window cannot sample the backdrop: fallback glass.
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier =
                Modifier.chatGlass(
                    shape = RoundedCornerShape(16.dp),
                    tint = GlassTint.Menu,
                    sampling = GlassSampling.Fallback,
                ),
            containerColor = Color.Transparent,
            shadowElevation = 0.dp,
        ) {
            listOf(MessageAction.SaveToDownloads, MessageAction.SaveToGallery).forEach { action ->
                DropdownMenuItem(
                    text = { Text(stringResource(action.label)) },
                    onClick = {
                        open = false
                        onAction(action)
                    },
                    leadingIcon = { Icon(painterResource(action.icon), contentDescription = null) },
                    colors = MenuDefaults.itemColors().copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
                )
            }
        }
    }
}

/** [content] with [label] in a [PlainTooltip] above it, on a long press or hover. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ToolbarTooltip(
    label: String,
    content: @Composable () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        content = content,
    )
}

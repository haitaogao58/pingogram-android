package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.component.PingogramBottomSheet
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialCheckbox
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chats.R
import kotlinx.collections.immutable.persistentListOf
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The add-to-folder sheet (stage 7.3), from the selection toolbar after a long press: the user's folders with a
 * check on each one the selected chats already belong to. Tapping a folder adds the chats to it, tapping a checked
 * one takes them out; the sheet stays open so several folders can be toggled, and dismissing it keeps what was
 * toggled. The sheet itself is the app's liquid-glass sheet ([PingogramBottomSheet]: canonical glass, thin tint,
 * no border); its rows follow the folder editor's picker rows — a checked row on `secondaryContainer`, no outline
 * of their own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddToFolderSheet(
    state: AddToFolderSheetState,
    onEvent: (ChatListEvent) -> Unit,
) {
    PingogramBottomSheet(
        onDismissRequest = { onEvent(ChatListEvent.CloseAddToFolder) },
        sheetState =
            rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        AddToFolderContent(state, onEvent)
    }
}

@Composable
private fun AddToFolderContent(
    state: AddToFolderSheetState,
    onEvent: (ChatListEvent) -> Unit,
) {
    LazyColumn(
        Modifier
            .fillMaxWidth()
            .padding(bottom = MaterialTheme.spacing.large),
    ) {
        item(key = TITLE) {
            Text(
                text = stringResource(R.string.chat_list_action_add_to_folder),
                modifier =
                    Modifier
                        .padding(horizontal = MaterialTheme.spacing.large)
                        .padding(bottom = MaterialTheme.spacing.medium)
                        .semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
        }
        if (state.folders.isEmpty()) {
            item(key = EMPTY) {
                Text(
                    text = stringResource(R.string.chat_list_add_to_folder_empty),
                    modifier = Modifier.padding(horizontal = MaterialTheme.spacing.large),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        items(state.folders, key = { it.id }) { folder ->
            FolderChoiceRow(
                folder = folder,
                enabled = state.busyFolderId == null,
            ) {
                onEvent(ChatListEvent.ToggleChatFolder(folder.id, inFolder = !folder.checked))
            }
        }
    }
}

/** One folder: its icon and name, and a checkbox; the whole row toggles it. */
@Composable
private fun FolderChoiceRow(
    folder: FolderChoice,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val shape = if (folder.checked) MaterialTheme.shapes.large else MaterialTheme.shapes.extraSmall
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = MaterialTheme.spacing.small)
                .clip(shape)
                .background(
                    if (folder.checked) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        Color.Transparent
                    },
                ).toggleable(
                    value = folder.checked,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = { onToggle() },
                ).alpha(if (enabled) 1f else 0.45f)
                .padding(horizontal = MaterialTheme.spacing.medium, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
        Icon(
            painter = painterResource(UiR.drawable.ic_folder),
            contentDescription = null,
        )
        Text(
            text = folder.title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge.userContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        GlassMaterialCheckbox(checked = folder.checked, onCheckedChange = null, enabled = enabled)
    }
}

private const val TITLE = "title"
private const val EMPTY = "empty"

@PingogramPreviews
@Composable
private fun AddToFolderSheetPreview() {
    PingogramPreview {
        AddToFolderContent(
            state =
                AddToFolderSheetState(
                    folders =
                        persistentListOf(
                            FolderChoice(id = 1, title = "Channels", checked = true),
                            FolderChoice(id = 2, title = "Work", checked = false),
                        ),
                ),
            onEvent = {},
        )
    }
}

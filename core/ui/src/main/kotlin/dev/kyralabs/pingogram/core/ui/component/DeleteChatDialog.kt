package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialAlertDialog as AlertDialog
import androidx.compose.material3.ButtonDefaults
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialCheckbox as Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextButton as TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.glass.GlassButton
import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.bidiIsolated
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.spacing
import kotlinx.collections.immutable.persistentListOf

/**
 * The confirmation before chats are deleted or left (`docs/DESIGN_SYSTEM.md` §6: an [AlertDialog] for destructive
 * confirmations only): "Delete chat?", "Leave group?", "Leave channel?" or "Delete 3 chats?", what that does, and the
 * confirm button in the `error` color. Where one chat may also be deleted for everyone, a check box offers it,
 * unchecked at first and kept across rotation; checking it on a group or channel turns "Leave" into "Delete".
 *
 * @param onConfirm called with whether the check box is checked.
 */
@Composable
fun DeleteChatDialog(
    dialog: DeleteDialog,
    onConfirm: (forEveryone: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var forEveryone by rememberSaveable(dialog) { mutableStateOf(false) }
    val texts = deleteDialogTexts(dialog)
    val single = dialog as? DeleteDialog.Single
    val forEveryoneLabel = single?.let { forEveryoneLabel(it) }
    val leaves = single?.kind == DeleteKind.LeaveGroup || single?.kind == DeleteKind.LeaveChannel
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            GlassButton(
                onClick = { onConfirm(forEveryone) },
                tint = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                contentColor = MaterialTheme.colorScheme.error,
                sampleBackdrop = false,
                edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
            ) {
                Text(
                    text =
                        stringResource(
                            if (leaves &&
                                !forEveryone
                            ) {
                                R.string.delete_chat_leave_confirm
                            } else {
                                R.string.delete_chat_confirm
                            },
                        ),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
        dismissButton = {
            GlassButton(onClick = onDismiss, sampleBackdrop = false, edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA) {
                Text(
                    text = stringResource(R.string.delete_chat_cancel),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
        icon = { Icon(painter = painterResource(R.drawable.ic_delete), contentDescription = null) },
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
        title = { Text(texts.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
                Text(texts.body)
                if (forEveryoneLabel != null) {
                    ForEveryoneCheckbox(
                        label = forEveryoneLabel,
                        checked = forEveryone,
                        onCheckedChange = { forEveryone = it },
                    )
                }
            }
        },
    )
}

/** The check box with its label, toggled as one, which screen readers read as one check box. */
@Composable
private fun ForEveryoneCheckbox(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

private class DeleteDialogTexts(
    val title: String,
    val body: String,
)

@Composable
@ReadOnlyComposable
private fun deleteDialogTexts(dialog: DeleteDialog): DeleteDialogTexts =
    when (dialog) {
        is DeleteDialog.Single -> {
            val name = dialog.title.resolve().bidiIsolated()
            when (dialog.kind) {
                DeleteKind.DeleteChat -> {
                    DeleteDialogTexts(
                        stringResource(R.string.delete_chat_title),
                        stringResource(R.string.delete_chat_body, name).bidiIsolated(),
                    )
                }

                DeleteKind.LeaveGroup -> {
                    DeleteDialogTexts(
                        stringResource(R.string.delete_chat_leave_group_title),
                        stringResource(R.string.delete_chat_leave_body, name).bidiIsolated(),
                    )
                }

                DeleteKind.LeaveChannel -> {
                    DeleteDialogTexts(
                        stringResource(R.string.delete_chat_leave_channel_title),
                        stringResource(R.string.delete_chat_leave_body, name).bidiIsolated(),
                    )
                }
            }
        }

        is DeleteDialog.Bulk -> {
            val count = dialog.chatIds.size
            DeleteDialogTexts(
                LocalResources.current.getQuantityString(R.plurals.delete_chat_many_title, count, count),
                stringResource(R.string.delete_chat_many_body),
            )
        }
    }

/** "Also delete for Ada", "Delete for all members" or "Delete for all subscribers"; null without the choice. */
@Composable
@ReadOnlyComposable
private fun forEveryoneLabel(dialog: DeleteDialog.Single): String? =
    when (dialog.forEveryone) {
        DeleteForEveryone.OtherUser -> {
            stringResource(R.string.delete_chat_for_user, dialog.title.resolve().bidiIsolated()).bidiIsolated()
        }

        DeleteForEveryone.AllMembers -> {
            stringResource(R.string.delete_chat_for_members)
        }

        DeleteForEveryone.AllSubscribers -> {
            stringResource(R.string.delete_chat_for_subscribers)
        }

        null -> {
            null
        }
    }

@PingogramPreviews
@Composable
private fun DeleteChatDialogPreview() {
    PingogramPreview {
        DeleteChatDialog(
            dialog = DeletePreviews.privateChat,
            onConfirm = {},
            onDismiss = {},
        )
    }
}

@PingogramPreviews
@Composable
private fun LeaveGroupDialogPreview() {
    PingogramPreview { DeleteChatDialog(dialog = DeletePreviews.leaveGroup, onConfirm = {}, onDismiss = {}) }
}

@PingogramPreviews
@Composable
private fun DeleteChatsDialogPreview() {
    PingogramPreview { DeleteChatDialog(dialog = DeletePreviews.chats, onConfirm = {}, onDismiss = {}) }
}

private object DeletePreviews {
    val privateChat =
        DeleteDialog.Single(4, UiText.Plain("Grace Hopper"), DeleteKind.DeleteChat, DeleteForEveryone.OtherUser)

    val leaveGroup = DeleteDialog.Single(3, UiText.Plain("Analytical Engine Club"), DeleteKind.LeaveGroup, null)

    val chats = DeleteDialog.Bulk(persistentListOf(2, 3, 4))
}

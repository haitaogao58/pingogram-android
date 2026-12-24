package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialAlertDialog as AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.component.windowMargin
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.feature.chat.R

/**
 * A file's full [name] (stage 7.7), as its bubble and the shared media rows truncate it: a glass [AlertDialog] with
 * the whole name wrapping over as many lines as it needs (selectable, scrolling where it is very long), "Copy file
 * name" and "Close". A tap outside it or Back closes it. It keeps the window's margins on both sides
 * ([windowMargin]), as [OpenLinkDialog] does.
 */
@Composable
internal fun FileNameDialog(
    name: String,
    onCopy: () -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.padding(horizontal = windowMargin()),
        confirmButton = {
            TextButton(onClick = onCopy, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.file_name_copy))
            }
        },
        dismissButton = {
            TextButton(onClick = onClose, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.link_dialog_close))
            }
        },
        title = { Text(stringResource(R.string.message_action_show_file_name)) },
        text = {
            SelectionContainer(Modifier.verticalScroll(rememberScrollState())) {
                Text(text = name, style = MaterialTheme.typography.bodyMedium.userContent)
            }
        },
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
    )
}

@PingogramPreviews
@Composable
private fun FileNameDialogPreview() {
    PingogramPreview {
        FileNameDialog(
            name = "S2 0963 a very long file name that its bubble truncates with an ellipsis.mp3",
            onCopy = {},
            onClose = {},
        )
    }
}

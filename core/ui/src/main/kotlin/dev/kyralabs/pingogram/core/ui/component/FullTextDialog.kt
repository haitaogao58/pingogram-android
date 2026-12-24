package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialAlertDialog as AlertDialog
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextButton as TextButton
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.userContent

/**
 * A whole [text] that its row or bubble truncates (a file name, a link; stages 7.7/7.9): a glass [AlertDialog]
 * titled [title] with the text wrapping over as many lines as it needs (selectable, scrolling where it is very
 * long), [copyLabel] ([onCopy]) and "Close". A tap outside it or Back closes it. It keeps the window's margins on
 * both sides ([windowMargin]).
 */
@Composable
fun FullTextDialog(
    title: String,
    text: String,
    copyLabel: String,
    onCopy: () -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.padding(horizontal = windowMargin()),
        confirmButton = {
            TextButton(onClick = onCopy, shapes = ButtonDefaults.shapes()) {
                Text(copyLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onClose, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.dialog_close))
            }
        },
        title = { Text(title) },
        text = {
            SelectionContainer(Modifier.verticalScroll(rememberScrollState())) {
                Text(text = text, style = MaterialTheme.typography.bodyMedium.userContent)
            }
        },
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
    )
}

@PingogramPreviews
@Composable
private fun FullTextDialogPreview() {
    PingogramPreview {
        FullTextDialog(
            title = "Show full file name",
            text = "S2 0963 a very long file name that its bubble truncates with an ellipsis.mp3",
            copyLabel = "Copy file name",
            onCopy = {},
            onClose = {},
        )
    }
}

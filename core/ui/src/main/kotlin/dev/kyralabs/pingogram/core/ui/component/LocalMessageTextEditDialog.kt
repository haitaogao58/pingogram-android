package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialAlertDialog as AlertDialog
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextButton as TextButton
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextField as TextField

/**
 * Stage 9.7: rewrite what someone else's message says on this device only, prefilled with the text
 * as shown. A glass dialog (canonical glass through [AlertDialog], thin tint, true refraction, no
 * added stroke); "恢复原样" clears the rewrite where there is one ([hasOverride]). Nothing is sent
 * to the server, the other person never sees it, and forwarding still sends the original.
 */
@Composable
fun LocalMessageTextEditDialog(
    initial: String,
    hasOverride: Boolean,
    onSave: (String) -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = windowMargin()),
        confirmButton = {
            TextButton(
                onClick = { onSave(text.trim()) },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text("取消")
            }
        },
        title = { Text("本地编辑这条消息") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "只在你这台手机上显示，对方和服务器都不知道，转发出去的还是原文。",
                    style = MaterialTheme.typography.bodySmall,
                )
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("消息文本") },
                    maxLines = 6,
                )
                if (hasOverride) {
                    TextButton(onClick = onRestore, shapes = ButtonDefaults.shapes()) {
                        Text("恢复原样", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
    )
}

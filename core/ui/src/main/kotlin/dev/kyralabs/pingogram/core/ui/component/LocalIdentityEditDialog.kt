package dev.kyralabs.pingogram.core.ui.component

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityOverride
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialAlertDialog as AlertDialog
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextButton as TextButton
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextField as TextField

/**
 * Stage 9.6: edit how another user looks on this device only — display name, avatar from the album,
 * bio. A glass dialog (canonical glass through [AlertDialog], thin tint, true refraction, no added
 * stroke); blank fields keep the real value, "恢复原样" clears the whole override. Nothing is sent
 * to the server and the other person never sees it.
 */
@Composable
fun LocalIdentityEditDialog(
    initial: LocalIdentityOverride,
    onSave: (LocalIdentityOverride) -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var name by remember(initial) { mutableStateOf(initial.name) }
    var bio by remember(initial) { mutableStateOf(initial.bio) }
    var avatarUri by remember(initial) { mutableStateOf(initial.avatarUri) }
    val pickAvatar =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                avatarUri = uri.toString()
            }
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = windowMargin()),
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        LocalIdentityOverride(
                            name = name.trim(),
                            bio = bio.trim(),
                            avatarUri = avatarUri.trim(),
                        ),
                    )
                },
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
        title = { Text("本地编辑信息") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "只在你这台手机上显示，对方和服务器都不知道。留空的项保持原样。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (avatarUri.isNotBlank()) {
                        AsyncImage(
                            model = avatarUri,
                            contentDescription = null,
                            modifier = Modifier.size(52.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    TextButton(
                        onClick = { pickAvatar.launch(arrayOf("image/*")) },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(if (avatarUri.isBlank()) "从相册选头像" else "换头像")
                    }
                    if (avatarUri.isNotBlank()) {
                        TextButton(onClick = { avatarUri = "" }, shapes = ButtonDefaults.shapes()) {
                            Text("去掉头像")
                        }
                    }
                }
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("显示名") },
                    singleLine = true,
                )
                TextField(
                    value = bio,
                    onValueChange = { bio = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("简介 / 签名") },
                    maxLines = 3,
                )
                if (!initial.isEmpty) {
                    TextButton(onClick = onRestore, shapes = ButtonDefaults.shapes()) {
                        Text("恢复原样", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
    )
}

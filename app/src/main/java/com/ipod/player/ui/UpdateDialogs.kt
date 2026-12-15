package com.ipod.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.ipod.player.data.UpdateRelease
import java.util.Locale

sealed interface UpdateDialog {
    data class Confirm(val release: UpdateRelease) : UpdateDialog
    data object Permission : UpdateDialog
    data class Message(val title: String, val message: String) : UpdateDialog
}

@Composable
fun UpdateDialogHost(
    dialog: UpdateDialog?,
    onDismiss: () -> Unit,
    onConfirmDownload: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    when (dialog) {
        null -> Unit
        is UpdateDialog.Confirm -> ConfirmUpdateDialog(
            release = dialog.release,
            onDismiss = onDismiss,
            onConfirm = onConfirmDownload,
        )

        UpdateDialog.Permission -> InstallPermissionDialog(
            onDismiss = onDismiss,
            onOpenSettings = onOpenSettings,
        )

        is UpdateDialog.Message -> UpdateMessageDialog(
            title = dialog.title,
            message = dialog.message,
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun ConfirmUpdateDialog(
    release: UpdateRelease,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Update to ${release.version}?",
                color = IpodColors.ScreenText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
            )
        },
        text = {
            Column {
                Text(
                    release.notes.ifBlank { "A new version of the iPod is available." },
                    color = IpodColors.ScreenDim,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier
                        .heightIn(max = 190.dp)
                        .verticalScroll(rememberScrollState()),
                )
                Spacer(Modifier.height(12.dp))
                val size = formatUpdateSize(release.sizeBytes)
                Text(
                    (if (size.isEmpty()) "" else "$size · ") +
                        "Installs in place. Your settings, playlists and " +
                        "Google sign-in stay on this device.",
                    color = IpodColors.ScreenText,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.SelectBottom),
            ) {
                Text("Download & Install")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.ScreenDim),
            ) {
                Text("Not Now")
            }
        },
        containerColor = IpodColors.ScreenBg,
        titleContentColor = IpodColors.ScreenText,
        textContentColor = IpodColors.ScreenText,
    )
}

@Composable
private fun InstallPermissionDialog(
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Allow App Installs",
                color = IpodColors.ScreenText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
            )
        },
        text = {
            Text(
                "Android needs your permission to install the update. Tap Open " +
                    "Settings, turn on \"Allow from this source\", then come " +
                    "back. The installer opens automatically and your settings " +
                    "and Google sign-in are kept.",
                color = IpodColors.ScreenDim,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        },
        confirmButton = {
            TextButton(
                onClick = onOpenSettings,
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.SelectBottom),
            ) {
                Text("Open Settings")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.ScreenDim),
            ) {
                Text("Not Now")
            }
        },
        containerColor = IpodColors.ScreenBg,
        titleContentColor = IpodColors.ScreenText,
        textContentColor = IpodColors.ScreenText,
    )
}

@Composable
private fun UpdateMessageDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                title,
                color = IpodColors.ScreenText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
            )
        },
        text = {
            Text(
                message,
                color = IpodColors.ScreenDim,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.SelectBottom),
            ) {
                Text("OK")
            }
        },
        containerColor = IpodColors.ScreenBg,
        titleContentColor = IpodColors.ScreenText,
        textContentColor = IpodColors.ScreenText,
    )
}

@Composable
fun UpdateProgressDialog(message: String, detail: String) {
    AlertDialog(
        onDismissRequest = {},
        title = {
            Text(
                message,
                color = IpodColors.ScreenText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
            )
        },
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = IpodColors.SelectBottom,
                    strokeWidth = 2.5.dp,
                )
                Text(
                    detail,
                    color = IpodColors.ScreenDim,
                    fontSize = 13.sp,
                )
            }
        },
        confirmButton = {},
        containerColor = IpodColors.ScreenBg,
        titleContentColor = IpodColors.ScreenText,
        textContentColor = IpodColors.ScreenText,
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    )
}

fun formatUpdateSize(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes >= 1024L * 1024L ->
        String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> "${(bytes + 1023L) / 1024L} KB"
}

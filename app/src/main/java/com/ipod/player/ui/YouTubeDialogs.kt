package com.ipod.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.ipod.player.data.Song
import com.ipod.player.data.YouTubePlaylist

sealed interface YouTubeDialog {
    data object ApiKey : YouTubeDialog
    data object Import : YouTubeDialog
    data object ApiKeyRequired : YouTubeDialog
    data object Search : YouTubeDialog
    data class Error(val message: String) : YouTubeDialog
    data class Delete(val playlist: YouTubePlaylist) : YouTubeDialog
    data class StreamError(val song: Song, val message: String) : YouTubeDialog
}

@Composable
fun YouTubeDialogHost(
    dialog: YouTubeDialog?,
    apiKey: String,
    busyMessage: String?,
    onDismiss: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onImport: (String) -> Unit,
    onDelete: (YouTubePlaylist) -> Unit,
    onSetApiKey: () -> Unit,
    onSearch: (String) -> Unit,
    onOpenExternal: (Song) -> Unit,
) {
    if (busyMessage != null) {
        BusyDialog(busyMessage)
        return
    }

    when (dialog) {
        null -> Unit
        YouTubeDialog.ApiKey -> ApiKeyDialog(
            currentKey = apiKey,
            onDismiss = onDismiss,
            onSave = onSaveApiKey,
        )

        YouTubeDialog.Import -> ImportDialog(
            onDismiss = onDismiss,
            onImport = onImport,
        )

        YouTubeDialog.Search -> SearchDialog(
            onDismiss = onDismiss,
            onSearch = onSearch,
        )

        YouTubeDialog.ApiKeyRequired -> MessageDialog(
            title = "API Key Needed",
            message = "Playlist import uses the official YouTube Data API. " +
                "Add a free API key first — it stays on this device.",
            confirmLabel = "Set API Key",
            onDismiss = onDismiss,
            onConfirm = {
                onDismiss()
                onSetApiKey()
            },
        )

        is YouTubeDialog.Error -> MessageDialog(
            title = "YouTube Music",
            message = dialog.message,
            confirmLabel = "OK",
            onDismiss = onDismiss,
        )

        is YouTubeDialog.Delete -> DeleteDialog(
            playlist = dialog.playlist,
            onDismiss = onDismiss,
            onDelete = { onDelete(dialog.playlist) },
        )

        is YouTubeDialog.StreamError -> MessageDialog(
            title = "Can't Play This Track",
            message = dialog.message,
            confirmLabel = "Open in YouTube Music",
            onDismiss = onDismiss,
            onConfirm = { onOpenExternal(dialog.song) },
        )
    }
}

@Composable
private fun ApiKeyDialog(
    currentKey: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val context = LocalContext.current
    var text by remember(currentKey) { mutableStateOf(currentKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "YouTube API Key",
                color = IpodColors.ScreenText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
            )
        },
        text = {
            Column {
                Text(
                    "Create a key in Google Cloud with the YouTube Data API v3 " +
                        "enabled, then paste it here. It is stored only on this device.",
                    color = IpodColors.ScreenDim,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("AIza…", fontSize = 13.sp) },
                    textStyle = TextStyle(fontSize = 13.sp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    colors = dialogFieldColors(),
                )
                TextButton(
                    onClick = { YouTubeLinks.openApiConsole(context) },
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text("Open Google Cloud Console", fontSize = 12.sp)
                }
                Text(
                    "Only public or unlisted playlists can be imported.",
                    color = IpodColors.ScreenDim,
                    fontSize = 11.sp,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(text) },
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.SelectBottom),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.ScreenDim),
            ) {
                Text("Cancel")
            }
        },
        containerColor = IpodColors.ScreenBg,
        titleContentColor = IpodColors.ScreenText,
        textContentColor = IpodColors.ScreenText,
    )
}

@Composable
private fun ImportDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Import Playlist",
                color = IpodColors.ScreenText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
            )
        },
        text = {
            Column {
                Text(
                    "Paste a YouTube Music playlist link. It must be public or unlisted.",
                    color = IpodColors.ScreenDim,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("…/playlist?list=PL…", fontSize = 12.sp) },
                    textStyle = TextStyle(fontSize = 13.sp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = dialogFieldColors(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Tip: Share → Copy link in YouTube Music.",
                    color = IpodColors.ScreenDim,
                    fontSize = 11.sp,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onImport(text) },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.SelectBottom),
            ) {
                Text("Import")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.ScreenDim),
            ) {
                Text("Cancel")
            }
        },
        containerColor = IpodColors.ScreenBg,
        titleContentColor = IpodColors.ScreenText,
        textContentColor = IpodColors.ScreenText,
    )
}

@Composable
private fun SearchDialog(
    onDismiss: () -> Unit,
    onSearch: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Search YouTube Music",
                color = IpodColors.ScreenText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
            )
        },
        text = {
            Column {
                Text(
                    "Search for a song, artist, or album. Tracks play right here in the iPod.",
                    color = IpodColors.ScreenDim,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Song or artist", fontSize = 13.sp) },
                    textStyle = TextStyle(fontSize = 13.sp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    colors = dialogFieldColors(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "No account or API key needed.",
                    color = IpodColors.ScreenDim,
                    fontSize = 11.sp,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSearch(text) },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.SelectBottom),
            ) {
                Text("Search")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.ScreenDim),
            ) {
                Text("Cancel")
            }
        },
        containerColor = IpodColors.ScreenBg,
        titleContentColor = IpodColors.ScreenText,
        textContentColor = IpodColors.ScreenText,
    )
}

@Composable
private fun MessageDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (() -> Unit)? = null,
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
                onClick = { onConfirm?.invoke() ?: onDismiss() },
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.SelectBottom),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = if (onConfirm != null) {
            {
                TextButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.ScreenDim),
                ) {
                    Text("Cancel")
                }
            }
        } else {
            null
        },
        containerColor = IpodColors.ScreenBg,
        titleContentColor = IpodColors.ScreenText,
        textContentColor = IpodColors.ScreenText,
    )
}

@Composable
private fun DeleteDialog(
    playlist: YouTubePlaylist,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Remove Playlist?",
                color = IpodColors.ScreenText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
            )
        },
        text = {
            Text(
                "\"${playlist.title}\" will be removed from the iPod. " +
                    "Nothing is deleted from YouTube.",
                color = IpodColors.ScreenDim,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        },
        confirmButton = {
            TextButton(
                onClick = onDelete,
                colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFB3261E)),
            ) {
                Text("Remove")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.ScreenDim),
            ) {
                Text("Cancel")
            }
        },
        containerColor = IpodColors.ScreenBg,
        titleContentColor = IpodColors.ScreenText,
        textContentColor = IpodColors.ScreenText,
    )
}

@Composable
private fun BusyDialog(message: String) {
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
                    "Talking to YouTube…",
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

@Composable
private fun dialogFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = IpodColors.ScreenText,
    unfocusedTextColor = IpodColors.ScreenText,
    cursorColor = IpodColors.SelectBottom,
    focusedBorderColor = IpodColors.SelectBottom,
    unfocusedBorderColor = IpodColors.ScreenDim,
    focusedPlaceholderColor = IpodColors.ScreenDim,
    unfocusedPlaceholderColor = IpodColors.ScreenDim,
)

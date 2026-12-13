package com.ipod.player.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ipod.player.data.Diag

/**
 * Shows the recent playback log on the iPod itself, with a Share action that
 * hands it to any messaging or email app. No computer or adb cable needed.
 */
@Composable
fun DiagnosticsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val report = remember { Diag.report(context) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Playback Diagnostics",
                color = IpodColors.ScreenText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
            )
        },
        text = {
            Text(
                report,
                color = IpodColors.ScreenDim,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { Diag.share(context) },
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.SelectBottom),
            ) {
                Text("Share")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = IpodColors.ScreenDim),
            ) {
                Text("Close")
            }
        },
        containerColor = IpodColors.ScreenBg,
        titleContentColor = IpodColors.ScreenText,
        textContentColor = IpodColors.ScreenText,
    )
}

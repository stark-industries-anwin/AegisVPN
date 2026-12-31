package com.aegisvpn.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.aegisvpn.app.model.Formatters
import com.aegisvpn.app.update.ReleaseInfo
import com.aegisvpn.app.update.UpdateState
import com.aegisvpn.app.ui.theme.CyanAccent
import com.aegisvpn.app.ui.theme.EmeraldPrimary
import com.aegisvpn.app.ui.theme.ObsidianBg
import com.aegisvpn.app.ui.theme.ObsidianBorder
import com.aegisvpn.app.ui.theme.ObsidianCardElevated
import com.aegisvpn.app.ui.theme.TextMuted
import com.aegisvpn.app.ui.theme.TextPrimary
import com.aegisvpn.app.ui.theme.TextSecondary
import java.io.File

@Composable
fun UpdateDialog(
    updateState: UpdateState,
    onDownload: (ReleaseInfo) -> Unit,
    onInstall: (File) -> Unit,
    onDismiss: () -> Unit
) {
    when (updateState) {
        is UpdateState.Available -> {
            val release = updateState.release
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ObsidianCardElevated,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Update Available", color = TextPrimary)
                    }
                },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "ANWIN VPN ${release.tagName} (${Formatters.bytes(release.apkSizeBytes)})",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                            color = CyanAccent
                        )
                        Text(
                            text = release.releaseNotes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { onDownload(release) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = ObsidianBg
                        )
                    ) {
                        Text("Download & Install")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Later", color = TextSecondary)
                    }
                }
            )
        }
        is UpdateState.Downloading -> {
            AlertDialog(
                onDismissRequest = {},
                containerColor = ObsidianCardElevated,
                title = { Text("Downloading ${updateState.release.tagName}…", color = TextPrimary) },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (updateState.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { updateState.progress },
                                modifier = Modifier.fillMaxWidth(),
                                color = EmeraldPrimary,
                                trackColor = ObsidianBorder
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = EmeraldPrimary,
                                trackColor = ObsidianBorder
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        val pct = (updateState.progress * 100).toInt()
                        Text(
                            text = "${Formatters.bytes(updateState.bytesDownloaded)} / ${Formatters.bytes(updateState.totalBytes)} ($pct%)",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                            color = TextMuted
                        )
                    }
                },
                confirmButton = {}
            )
        }
        is UpdateState.ReadyToInstall -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ObsidianCardElevated,
                title = { Text("Ready to Install", color = TextPrimary) },
                text = {
                    Text(
                        text = "ANWIN VPN ${updateState.release.tagName} has been downloaded and verified. Tap Install to upgrade.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                },
                confirmButton = {
                    Button(
                        onClick = { onInstall(updateState.apkFile) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = ObsidianBg
                        )
                    ) {
                        Text("Install Now")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextSecondary)
                    }
                }
            )
        }
        else -> Unit
    }
}

package com.convocraft.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.convocraft.app.updater.DownloadState
import com.convocraft.app.updater.ReleaseInfo

@Composable
fun UpdateDialog(
    currentVersion: String,
    release: ReleaseInfo,
    downloadState: DownloadState?,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onOpenReleasePage: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {
            // Don't dismiss while actively downloading.
            if (downloadState !is DownloadState.Progress) onDismiss()
        },
        title = {
            Text(
                text = "Update available",
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "ConvoCraft v${release.versionName} is ready. You're on v$currentVersion.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                if (release.releaseNotes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "What's new",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = release.releaseNotes.take(1200),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                when (downloadState) {
                    is DownloadState.Progress -> {
                        Spacer(modifier = Modifier.height(16.dp))
                        val total = downloadState.totalBytes
                        if (total > 0) {
                            LinearProgressIndicator(
                                progress = { downloadState.fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "${formatBytes(downloadState.bytesDownloaded)} / ${formatBytes(total)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Downloading… ${formatBytes(downloadState.bytesDownloaded)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    is DownloadState.Failed -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = downloadState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    is DownloadState.Completed -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Download complete. Tap Install to continue.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    null -> Unit
                }

                if (release.apkAsset == null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No APK asset was found on this release. Open the release page to download manually.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            when (downloadState) {
                is DownloadState.Progress -> {
                    OutlinedButton(onClick = {}, enabled = false) {
                        Text("Downloading…")
                    }
                }

                is DownloadState.Completed -> {
                    Button(onClick = onInstall) {
                        Text("Install")
                    }
                }

                is DownloadState.Failed -> {
                    Button(onClick = onDownload, enabled = release.apkAsset != null) {
                        Text("Retry download")
                    }
                }

                null -> {
                    if (release.apkAsset != null) {
                        Button(onClick = onDownload) {
                            Text("Download & install")
                        }
                    } else {
                        Button(onClick = onOpenReleasePage) {
                            Text("Open release page")
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (downloadState !is DownloadState.Progress) {
                TextButton(onClick = onDismiss) {
                    Text("Later")
                }
            }
        },
        shape = RoundedCornerShape(24.dp),
    )
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format("%.1f MB", mb)
        kb >= 1.0 -> String.format("%.0f KB", kb)
        else -> "$bytes B"
    }
}

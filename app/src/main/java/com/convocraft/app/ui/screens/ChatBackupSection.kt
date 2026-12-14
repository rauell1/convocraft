package com.convocraft.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.convocraft.app.data.backup.ChatBackupCrypto
import com.convocraft.app.viewmodel.ChatBackupUiState
import java.time.LocalDate

private enum class BackupAction { EXPORT, IMPORT }

/**
 * Settings card for moving chats between phones. The encrypted database cannot be copied
 * (its key stays in this phone's keystore), so this writes one password protected file.
 */
@Composable
fun ChatBackupSection(
    state: ChatBackupUiState,
    onExport: (Uri, CharArray) -> Unit,
    onImport: (Uri, CharArray) -> Unit,
) {
    var dialog by remember { mutableStateOf<BackupAction?>(null) }
    var pendingPassword by remember { mutableStateOf<CharArray?>(null) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }

    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val password = pendingPassword
        pendingPassword = null
        if (uri != null && password != null) onExport(uri, password) else password?.fill('\u0000')
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pendingImport = uri
            dialog = BackupAction.IMPORT
        }
    }

    SettingsSectionCard(
        title = "Chat backup",
        subtitle = "Chats are stored encrypted on this phone and are left out of Android backups. " +
            "Export them to a password protected file to keep a copy or move to a new phone.",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { dialog = BackupAction.EXPORT }, enabled = !state.busy) { Text("Export chats") }
            OutlinedButton(onClick = { openFile.launch(arrayOf("*/*")) }, enabled = !state.busy) { Text("Import") }
            if (state.busy) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        state.message?.let {
            Spacer(Modifier.height(10.dp))
            StatusMessage(message = it, success = state.success)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Keep the password safe: without it the file cannot be opened. Attached photos are not included.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    when (dialog) {
        BackupAction.EXPORT -> PasswordDialog(
            title = "Protect your backup",
            confirmLabel = "Choose where to save",
            needsConfirmation = true,
            onDismiss = { dialog = null },
            onConfirm = { password ->
                dialog = null
                pendingPassword = password
                createFile.launch("convocraft-backup-${LocalDate.now()}.ccbackup")
            },
        )
        BackupAction.IMPORT -> PasswordDialog(
            title = "Backup password",
            confirmLabel = "Restore",
            needsConfirmation = false,
            onDismiss = {
                dialog = null
                pendingImport = null
            },
            onConfirm = { password ->
                dialog = null
                val uri = pendingImport
                pendingImport = null
                if (uri != null) onImport(uri, password) else password.fill('\u0000')
            },
        )
        null -> Unit
    }
}

@Composable
private fun PasswordDialog(
    title: String,
    confirmLabel: String,
    needsConfirmation: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (CharArray) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val tooShort = needsConfirmation && password.length < ChatBackupCrypto.MIN_PASSWORD_LENGTH
    val mismatch = needsConfirmation && repeat != password
    val valid = password.isNotEmpty() && !tooShort && !mismatch

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    supportingText = if (needsConfirmation) {
                        { Text("At least ${ChatBackupCrypto.MIN_PASSWORD_LENGTH} characters") }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (needsConfirmation) {
                    OutlinedTextField(
                        value = repeat,
                        onValueChange = { repeat = it },
                        label = { Text("Repeat password") },
                        singleLine = true,
                        isError = repeat.isNotEmpty() && mismatch,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(password.toCharArray()) }, enabled = valid) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

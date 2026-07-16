package com.calltranscribe.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.calltranscribe.app.R
import com.calltranscribe.app.data.ConsentMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    consentMode: ConsentMode,
    retentionDays: Int,
    onConsentModeChange: (ConsentMode) -> Unit,
    onRetentionChange: (Int) -> Unit,
    onDeleteAllData: () -> Unit,
    onBack: () -> Unit,
) {
    var showDeleteDialog by remember { mutableStateOf(false) }
    var retentionInput by remember(retentionDays) { mutableStateOf(retentionDays.toString()) }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.delete_all_data)) },
            text = { Text("This will permanently delete all call history and transcripts from this device and the server.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteAllData()
                    showDeleteDialog = false
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Consent Mode",
                style = MaterialTheme.typography.titleMedium,
            )

            ConsentMode.entries.forEach { mode ->
                val label = when (mode) {
                    ConsentMode.ONE_PARTY -> stringResource(R.string.one_party_consent)
                    ConsentMode.ALL_PARTY -> stringResource(R.string.all_party_consent)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = consentMode == mode,
                            onClick = { onConsentModeChange(mode) },
                            role = Role.RadioButton,
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = consentMode == mode, onClick = null)
                    Text(text = label, modifier = Modifier.padding(start = 8.dp))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.retention_days),
                style = MaterialTheme.typography.titleMedium,
            )

            OutlinedTextField(
                value = retentionInput,
                onValueChange = { retentionInput = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )

            Button(
                onClick = {
                    retentionInput.toIntOrNull()?.let { days ->
                        if (days > 0) onRetentionChange(days)
                    }
                },
            ) {
                Text("Save Retention")
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Speech-to-Text",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "Native cellular call transcription via microphone capture and Deepgram speaker diarization. No Twilio number required — answer calls on your normal phone dialer.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = { showDeleteDialog = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.delete_all_data))
            }
        }
    }
}

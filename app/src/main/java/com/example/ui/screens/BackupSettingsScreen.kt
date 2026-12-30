package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AppSettings
import com.example.data.AudioFormatOption
import com.example.data.ThemeMode
import com.example.ui.FormatUtils
import com.example.ui.OperationStatus
import com.example.ui.RecordingsUiState

@Composable
fun BackupSettingsScreen(
    settings: AppSettings,
    libraryState: RecordingsUiState,
    operation: OperationStatus,
    onPickSyncFolder: () -> Unit,
    onSyncNow: () -> Unit,
    onClearSyncFolder: () -> Unit,
    onImportAudioFile: () -> Unit,
    onCreateBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onAudioFormatChange: (AudioFormatOption) -> Unit,
    onAutoStartToggle: (Boolean) -> Unit,
    onAutoStopToggle: (Boolean) -> Unit,
    onFloatingOverlayToggle: (Boolean) -> Unit,
    onCallPromptToggle: (Boolean) -> Unit,
    onConsentReminderToggle: (Boolean) -> Unit,
    onAutoEnrichToggle: (Boolean) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(
                    text = "Backup & Settings",
                    style = MaterialTheme.typography.headlineLarge,
                )
                Text(
                    text = "HyperOS folder sync, local ZIP archive, and audio options",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (operation.isBusy) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = operation.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            // Local Storage Overview
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Local Library Summary", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            StatBlock("Recordings", libraryState.allCount.toString())
                            StatBlock("Starred", libraryState.favoriteCount.toString())
                            StatBlock("Storage", FormatUtils.formatBytes(libraryState.totalBytes))
                        }
                        Text(
                            text = "Last ZIP backup: ${FormatUtils.formatBackupStamp(settings.lastBackupAt)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // HyperOS / System Folder Sync
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "HyperOS / System Call Folder Sync",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Text(
                            text = if (settings.syncFolderLabel != null) {
                                "Linked: ${settings.syncFolderLabel}\nLast synced: ${FormatUtils.formatBackupStamp(settings.lastSyncAt)}"
                            } else {
                                "Point to your Xiaomi Dialer recording folder (typically MIUI/sound_recorder/call_rec or Recordings/Call) to import incoming & outgoing calls automatically."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onPickSyncFolder,
                                enabled = !operation.isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pick_sync_folder_button"),
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (settings.syncFolderUri == null) "Choose Folder" else "Change")
                            }
                            if (settings.syncFolderUri != null) {
                                FilledTonalButton(
                                    onClick = onSyncNow,
                                    enabled = !operation.isBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("sync_now_button"),
                                ) {
                                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Sync Now")
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = onImportAudioFile,
                                enabled = !operation.isBusy,
                                modifier = Modifier.testTag("import_audio_file_button"),
                            ) {
                                Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Import Audio File")
                            }
                            if (settings.syncFolderUri != null) {
                                TextButton(onClick = onClearSyncFolder) {
                                    Text("Unlink")
                                }
                            }
                        }
                    }
                }
            }

            // ZIP Backup & Restore
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Backup,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Portable ZIP Backup & Restore", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "Saves every audio file plus a manifest.json with titles, phone numbers, directions, favorites, and notes to any folder or Google Drive via the Android file picker.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onCreateBackup,
                                enabled = !operation.isBusy && libraryState.allCount > 0,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("create_backup_button"),
                            ) {
                                Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Back Up ZIP")
                            }
                            OutlinedButton(
                                onClick = onRestoreBackup,
                                enabled = !operation.isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("restore_backup_button"),
                            ) {
                                Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Restore ZIP")
                            }
                        }
                    }
                }
            }

            // Recording Settings
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Audio Quality", style = MaterialTheme.typography.titleMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(AudioFormatOption.entries) { option ->
                                FilterChip(
                                    selected = settings.audioFormat == option,
                                    onClick = { onAudioFormatChange(option) },
                                    label = {
                                        Text(
                                            when (option) {
                                                AudioFormatOption.M4A_VOICE -> "Voice 48k"
                                                AudioFormatOption.M4A_STANDARD -> "Balanced 96k"
                                                AudioFormatOption.M4A_HQ -> "High 128k"
                                            },
                                        )
                                    },
                                )
                            }
                        }
                        Text(
                            text = "${settings.audioFormat.displayName} • ${settings.audioFormat.sampleRate / 1000} kHz mono",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        SettingToggleRow(
                            title = "Auto-Start on Incoming & Outgoing Calls",
                            subtitle = "Attempts to start recording when a call connects. Requires Phone State, Microphone, and ideally Floating Button permission.",
                            checked = settings.autoRecordAttemptEnabled,
                            onCheckedChange = onAutoStartToggle,
                            testTag = "settings_toggle_auto_start",
                        )
                        SettingToggleRow(
                            title = "Auto-Stop & Save on Call End",
                            subtitle = "Automatically stops and saves call-triggered recordings when the call disconnects.",
                            checked = settings.autoStopOnCallEnd,
                            onCheckedChange = onAutoStopToggle,
                            testTag = "settings_toggle_auto_stop",
                        )
                        SettingToggleRow(
                            title = "Floating Call-Screen Button + Timer",
                            subtitle = "Displays a draggable button over the call screen showing live recorded minutes and seconds.",
                            checked = settings.floatingOverlayEnabled,
                            onCheckedChange = onFloatingOverlayToggle,
                            testTag = "settings_toggle_floating_overlay",
                        )
                        SettingToggleRow(
                            title = "Call-State Notifications",
                            subtitle = "Show a one-tap manual recording prompt on calls and a sync reminder when calls end.",
                            checked = settings.callPromptNotificationEnabled,
                            onCheckedChange = onCallPromptToggle,
                            testTag = "toggle_call_prompts",
                        )
                        SettingToggleRow(
                            title = "Consent & Speakerphone Reminder",
                            subtitle = "Display legal consent guidance inside the manual recorder.",
                            checked = settings.consentReminderEnabled,
                            onCheckedChange = onConsentReminderToggle,
                            testTag = "toggle_consent_reminder",
                        )
                        SettingToggleRow(
                            title = "Match Caller from Call Log",
                            subtitle = "Optional. Uses READ_CALL_LOG if granted to attach recent number & direction after saving.",
                            checked = settings.autoEnrichFromCallLog,
                            onCheckedChange = onAutoEnrichToggle,
                            testTag = "toggle_call_log_enrich",
                        )
                    }
                }
            }

            // Appearance
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Appearance", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.themeMode == mode,
                                    onClick = { onThemeModeChange(mode) },
                                    label = { Text(mode.label) },
                                    modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBlock(label: String, value: String) {
    Column {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}

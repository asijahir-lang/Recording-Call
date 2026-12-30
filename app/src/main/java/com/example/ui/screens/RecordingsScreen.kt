package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.CallDirection
import com.example.data.RecordingEntity
import com.example.data.RecordingFilter
import com.example.playback.PlaybackState
import com.example.ui.FormatUtils
import com.example.ui.RecordingsUiState
import com.example.ui.components.DirectionAvatar
import com.example.ui.theme.LocalSemanticColors

@Composable
fun RecordingsScreen(
    uiState: RecordingsUiState,
    playback: PlaybackState,
    onSearchChange: (String) -> Unit,
    onFilterSelect: (RecordingFilter) -> Unit,
    onTogglePlay: (RecordingEntity) -> Unit,
    onOpenPlayer: (RecordingEntity) -> Unit,
    onToggleFavorite: (RecordingEntity) -> Unit,
    onRenameSave: (RecordingEntity, String, String) -> Unit,
    onCallerSave: (RecordingEntity, String, String, CallDirection) -> Unit,
    onShare: (RecordingEntity) -> Unit,
    onDeleteConfirm: (RecordingEntity) -> Unit,
    onGoRecord: () -> Unit,
    onGoSyncFolder: () -> Unit,
    onGoDeviceCheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editingTarget by remember { mutableStateOf<RecordingEntity?>(null) }
    var callerTarget by remember { mutableStateOf<RecordingEntity?>(null) }
    var deletingTarget by remember { mutableStateOf<RecordingEntity?>(null) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 16.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Call Library",
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    Text(
                        text = if (uiState.allCount == 0) {
                            "Local storage • Ready"
                        } else {
                            "${uiState.allCount} saved • ${uiState.favoriteCount} starred • ${FormatUtils.formatBytes(uiState.totalBytes)}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onGoDeviceCheck,
                    modifier = Modifier.testTag("library_device_check_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = "Open device compatibility report",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            // Search bar
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search contact, number, or notes") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                    )
                },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .testTag("recordings_search_input"),
            )

            // Filter chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(RecordingFilter.entries) { filter ->
                    FilterChip(
                        selected = uiState.activeFilter == filter,
                        onClick = { onFilterSelect(filter) },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}"),
                    )
                }
            }

            if (uiState.items.isEmpty()) {
                EmptyLibraryState(
                    hasAnyRecordings = uiState.allCount > 0,
                    onGoRecord = onGoRecord,
                    onGoSyncFolder = onGoSyncFolder,
                    onGoDeviceCheck = onGoDeviceCheck,
                    onClearFilter = {
                        onSearchChange("")
                        onFilterSelect(RecordingFilter.ALL)
                    },
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 4.dp,
                        bottom = 112.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(uiState.items, key = { it.id }) { recording ->
                        val isCurrent = playback.activeRecording?.id == recording.id
                        RecordingRowCard(
                            recording = recording,
                            isActive = isCurrent,
                            isPlaying = isCurrent && playback.isPlaying,
                            onTogglePlay = { onTogglePlay(recording) },
                            onOpenPlayer = { onOpenPlayer(recording) },
                            onToggleFavorite = { onToggleFavorite(recording) },
                            onRename = { editingTarget = recording },
                            onEditCaller = { callerTarget = recording },
                            onShare = { onShare(recording) },
                            onDelete = { deletingTarget = recording },
                        )
                    }
                }
            }
        }
    }

    editingTarget?.let { target ->
        RenameRecordingDialog(
            recording = target,
            onDismiss = { editingTarget = null },
            onSave = { title, notes ->
                onRenameSave(target, title, notes)
                editingTarget = null
            },
        )
    }

    callerTarget?.let { target ->
        EditCallerDialog(
            recording = target,
            onDismiss = { callerTarget = null },
            onSave = { phone, name, dir ->
                onCallerSave(target, phone, name, dir)
                callerTarget = null
            },
        )
    }

    deletingTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingTarget = null },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text("Delete recording?") },
            text = {
                Text("\"${target.title}\" and its local audio file will be permanently deleted from this device.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteConfirm(target)
                        deletingTarget = null
                    },
                    modifier = Modifier.testTag("confirm_delete_button"),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun RecordingRowCard(
    recording: RecordingEntity,
    isActive: Boolean,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    onOpenPlayer: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onEditCaller: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val semantic = LocalSemanticColors.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenPlayer)
            .testTag("recording_card_${recording.id}"),
        shape = RoundedCornerShape(18.dp),
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        tonalElevation = if (isActive) 2.dp else 0.dp,
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DirectionAvatar(direction = recording.directionEnum)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = recording.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (recording.phoneNumber.isNotBlank() && recording.phoneNumber != recording.title) {
                        Text(
                            text = recording.phoneNumber,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${FormatUtils.formatShortDate(recording.createdAt)} • ${FormatUtils.formatDuration(recording.durationMs)} • ${FormatUtils.formatBytes(recording.fileSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onTogglePlay,
                    modifier = Modifier.testTag("play_button_${recording.id}"),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause recording" else "Play recording",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("fav_button_${recording.id}"),
                ) {
                    Icon(
                        imageVector = if (recording.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = if (recording.isFavorite) "Remove favorite" else "Add favorite",
                        tint = if (recording.isFavorite) semantic.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("more_button_${recording.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More actions",
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Rename & Notes") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Caller Info") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEditCaller()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Share Audio") },
                            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                        )
                    }
                }
            }

            if (recording.notes.isNotBlank() || recording.lastBackedUpAt != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (recording.notes.isNotBlank()) {
                        Text(
                            text = recording.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    if (recording.lastBackedUpAt != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = semantic.verifiedContainer,
                        ) {
                            Text(
                                text = "Backed up",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.onVerifiedContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(
    hasAnyRecordings: Boolean,
    onGoRecord: () -> Unit,
    onGoSyncFolder: () -> Unit,
    onGoDeviceCheck: () -> Unit,
    onClearFilter: () -> Unit,
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_recordings)
    } else {
        null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp)
            .padding(bottom = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (!hasAnyRecordings) {
            AsyncImage(
                model = R.drawable.img_empty_recordings,
                contentDescription = "Empty call recordings illustration",
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .widthIn(max = 260.dp)
                    .fillMaxWidth(0.75f)
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(24.dp)),
            )
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "No recordings yet",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Record locally with the microphone or sync your Redmi Note 15 / HyperOS call recording folder. No sample files are fabricated.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onGoRecord,
                    modifier = Modifier.testTag("empty_start_record_button"),
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Record")
                }
                FilledTonalButton(
                    onClick = onGoSyncFolder,
                    modifier = Modifier.testTag("empty_sync_folder_button"),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sync Folder")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = onGoDeviceCheck,
                modifier = Modifier.testTag("empty_device_check_button"),
            ) {
                Text("Check Android 16 & HyperOS Compatibility")
            }
        } else {
            Text(
                text = "No matching recordings",
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Try a different search query or reset your active filter.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(onClick = onClearFilter) {
                Text("Reset Search & Filters")
            }
        }
    }
}

@Composable
private fun RenameRecordingDialog(
    recording: RecordingEntity,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var title by remember { mutableStateOf(recording.title) }
    var notes by remember { mutableStateOf(recording.notes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename & Notes") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_title_input"),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_notes_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, notes) },
                modifier = Modifier.testTag("rename_save_button"),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun EditCallerDialog(
    recording: RecordingEntity,
    onDismiss: () -> Unit,
    onSave: (String, String, CallDirection) -> Unit,
) {
    var phone by remember { mutableStateOf(recording.phoneNumber) }
    var contact by remember { mutableStateOf(recording.contactName) }
    var direction by remember { mutableStateOf(recording.directionEnum) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Caller Details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = contact,
                    onValueChange = { contact = it },
                    label = { Text("Contact Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf(CallDirection.INCOMING, CallDirection.OUTGOING, CallDirection.MANUAL)) { dir ->
                        FilterChip(
                            selected = direction == dir,
                            onClick = { direction = dir },
                            label = { Text(dir.label) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(phone, contact, direction) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

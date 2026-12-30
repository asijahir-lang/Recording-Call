package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.AppSettings
import com.example.data.CallDirection
import com.example.data.RecorderInputSource
import com.example.recording.ActiveRecordingState
import com.example.ui.FormatUtils
import com.example.ui.components.LiveWaveformVisualizer
import com.example.ui.theme.LocalSemanticColors

@Composable
fun RecordScreen(
    recordingState: ActiveRecordingState,
    settings: AppSettings,
    phoneStateGranted: Boolean,
    overlayGranted: Boolean,
    batteryUnrestricted: Boolean,
    notificationAccessGranted: Boolean,
    isOverlayVisible: Boolean,
    isMonitorRunning: Boolean,
    onStartRecording: (title: String, phone: String, contact: String, direction: CallDirection) -> Unit,
    onPauseRecording: () -> Unit,
    onResumeRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onInputSourceChange: (RecorderInputSource) -> Unit,
    onAutoStartToggle: (Boolean) -> Unit,
    onWaitForAnswerToggle: (Boolean) -> Unit,
    onAutoSpeakerphoneToggle: (Boolean) -> Unit,
    onFloatingOverlayToggle: (Boolean) -> Unit,
    onToggleCallMonitor: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenXiaomiPopups: () -> Unit,
    onOpenXiaomiAutostart: () -> Unit,
    onTogglePreviewOverlay: () -> Unit,
    onOpenDeviceCheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val semantic = LocalSemanticColors.current

    var title by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var direction by remember { mutableStateOf(CallDirection.MANUAL) }
    var permissionDeniedNote by remember { mutableStateOf<String?>(null) }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val micOk = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
        hasMicPermission = micOk
        if (micOk) {
            permissionDeniedNote = null
            onStartRecording(title, phone, contact, direction)
        } else {
            permissionDeniedNote = "Microphone permission is required to record audio locally."
        }
    }

    fun requestAndStart() {
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isEmpty()) {
            permissionDeniedNote = null
            onStartRecording(title, phone, contact, direction)
        } else {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    val statusDotColor by animateColorAsState(
        targetValue = when {
            recordingState.isRecording && !recordingState.isPaused -> semantic.recording
            recordingState.isRecording && recordingState.isPaused -> semantic.warning
            else -> MaterialTheme.colorScheme.outline
        },
        label = "rec_dot_color",
    )

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Manual Studio",
                            style = MaterialTheme.typography.headlineLarge,
                        )
                        Text(
                            text = "Foreground Microphone Capture • ${settings.audioFormat.extension.uppercase()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusDotColor),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    recordingState.isRecording && recordingState.isPaused -> "PAUSED"
                                    recordingState.isRecording -> "LIVE"
                                    else -> "READY"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            // Main Recorder Console Card
            item {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = FormatUtils.formatDuration(recordingState.elapsedMs),
                            style = MaterialTheme.typography.displayMedium,
                            color = if (recordingState.isRecording) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.testTag("record_timer_text"),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = when {
                                recordingState.isRecording -> recordingState.activeSourceLabel
                                    .ifBlank { settings.inputSource.label }
                                else -> settings.inputSource.label
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Spacer(modifier = Modifier.height(22.dp))

                        LiveWaveformVisualizer(
                            amplitudes = recordingState.waveformHistory,
                            isRecording = recordingState.isRecording,
                            isPaused = recordingState.isPaused,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(84.dp),
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        if (!recordingState.isRecording) {
                            Button(
                                onClick = ::requestAndStart,
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = semantic.recording,
                                    contentColor = MaterialTheme.colorScheme.surface,
                                ),
                                contentPadding = PaddingValues(horizontal = 32.dp, vertical = 16.dp),
                                modifier = Modifier
                                    .height(56.dp)
                                    .testTag("start_recording_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FiberManualRecord,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Start Recording",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilledTonalIconButton(
                                    onClick = {
                                        if (recordingState.isPaused) onResumeRecording()
                                        else onPauseRecording()
                                    },
                                    modifier = Modifier
                                        .size(58.dp)
                                        .testTag("pause_resume_recording_button"),
                                ) {
                                    Icon(
                                        imageVector = if (recordingState.isPaused) {
                                            Icons.Rounded.PlayArrow
                                        } else {
                                            Icons.Rounded.Pause
                                        },
                                        contentDescription = if (recordingState.isPaused) "Resume" else "Pause",
                                        modifier = Modifier.size(28.dp),
                                    )
                                }

                                Button(
                                    onClick = {
                                        onStopRecording()
                                        title = ""
                                        contact = ""
                                        phone = ""
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 16.dp),
                                    modifier = Modifier
                                        .height(58.dp)
                                        .testTag("stop_recording_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Stop & Save",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                }
                            }
                        }

                        permissionDeniedNote?.let { note ->
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Compact Live Call-Button Timer Strip shown alongside primary controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (recordingState.isRecording) onStopRecording()
                                    else requestAndStart()
                                },
                                modifier = Modifier.testTag("record_live_timer_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Timer,
                                    contentDescription = null,
                                    tint = if (recordingState.isRecording) semantic.recording else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (recordingState.isRecording) {
                                        "${FormatUtils.formatDuration(recordingState.elapsedMs)} recorded"
                                    } else {
                                        "Timer 00:00"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                            if (overlayGranted) {
                                FilledTonalButton(
                                    onClick = onTogglePreviewOverlay,
                                    modifier = Modifier.testTag("preview_floating_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Layers,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isOverlayVisible) "Hide Pill" else "Float Pill")
                                }
                            }
                        }
                    }
                }
            }

            // Auto-Start & Floating Call Screen Button Controls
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
                                imageVector = Icons.Rounded.PhoneInTalk,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Auto-Start & Call Screen Button",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-Start on Incoming & Outgoing Calls",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "Starts when a call connects and auto-saves when the call ends. Works best with Floating Button enabled.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = settings.autoRecordAttemptEnabled,
                                onCheckedChange = onAutoStartToggle,
                                modifier = Modifier.testTag("toggle_auto_start_calls"),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Start Only After Call Answered",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "Incoming starts when answered; outgoing waits for active call timer (enable Answer & Caller Access below).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = settings.waitForCallAnswer,
                                onCheckedChange = onWaitForAnswerToggle,
                                modifier = Modifier.testTag("toggle_wait_for_answer"),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-Speakerphone (Best-Effort)",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "Tries turning Speaker ON during calls so mic can hear both sides on Android 16 (HyperOS may still require manual tap).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = settings.autoSpeakerphoneEnabled,
                                onCheckedChange = onAutoSpeakerphoneToggle,
                                modifier = Modifier.testTag("toggle_auto_speakerphone"),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Floating Button with Live Timer",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "Shows a draggable button + live MM:SS timer alongside call screen buttons.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = settings.floatingOverlayEnabled,
                                onCheckedChange = onFloatingOverlayToggle,
                                modifier = Modifier.testTag("toggle_floating_overlay"),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onToggleCallMonitor,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("toggle_call_monitor_button"),
                            ) {
                                Text(if (isMonitorRunning) "Monitor ON" else "Start Monitor")
                            }
                            if (!overlayGranted) {
                                FilledTonalButton(
                                    onClick = onRequestOverlayPermission,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("enable_overlay_permission_button"),
                                ) {
                                    Text("Allow Overlay")
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = onTogglePreviewOverlay,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("test_overlay_card_button"),
                                ) {
                                    Text(if (isOverlayVisible) "Hide Pill" else "Test Pill")
                                }
                            }
                        }

                        // HyperOS 3 / Redmi Note 15 quick setup checklist
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "HyperOS 3 / Google Phone Checklist",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    text = "Phone State: ${if (phoneStateGranted) "OK" else "Needed"} • Overlay: ${if (overlayGranted) "OK" else "Needed"} • Answer/Caller: ${if (notificationAccessGranted) "OK" else "Needed"} • Battery: ${if (batteryUnrestricted) "Unrestricted" else "Restrict check"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "Enable Answer/Caller Access so outgoing calls start ONLY when answered and saved files automatically include caller number, date & time (no Call Log permission needed).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FilledTonalButton(
                                    onClick = onOpenNotificationAccess,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("enable_caller_access_button"),
                                ) {
                                    Text(
                                        if (notificationAccessGranted) "Answer & Caller Access: Enabled"
                                        else "Enable Answer & Caller Access",
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = onOpenXiaomiPopups,
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    ) {
                                        Text("Pop-up Perms", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = onOpenXiaomiAutostart,
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    ) {
                                        Text("Autostart", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = onOpenBatterySettings,
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    ) {
                                        Text("Battery", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Honest Android 16 Speakerphone & Consent Notice
            if (settings.consentReminderEnabled) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = semantic.warningContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = semantic.onWarningContainer,
                                modifier = Modifier
                                    .size(20.dp)
                                    .padding(top = 1.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Android 16 Cellular Capture Note",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = semantic.onWarningContainer,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "Direct call-line audio is blocked for third-party apps. Switch to speakerphone for two-way mic pickup and always inform participants before recording.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.onWarningContainer,
                                )
                                TextButton(
                                    onClick = onOpenDeviceCheck,
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.VerifiedUser,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("View Redmi Note 15 / HyperOS Report")
                                }
                            }
                        }
                    }
                }
            }

            // Input source selector
            if (!recordingState.isRecording) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Microphone Input Profile",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(RecorderInputSource.entries) { source ->
                                FilterChip(
                                    selected = settings.inputSource == source,
                                    onClick = { onInputSourceChange(source) },
                                    label = { Text(source.label) },
                                    modifier = Modifier.testTag("input_source_chip_${source.name.lowercase()}"),
                                )
                            }
                        }
                        Text(
                            text = settings.inputSource.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Optional metadata tags for the recording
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
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Tag This Recording (Optional)",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            OutlinedTextField(
                                value = title,
                                onValueChange = { title = it },
                                label = { Text("Title (auto-generated if blank)") },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("record_title_input"),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = contact,
                                    onValueChange = { contact = it },
                                    label = { Text("Contact Name") },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = phone,
                                    onValueChange = { phone = it },
                                    label = { Text("Number") },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(listOf(CallDirection.MANUAL, CallDirection.INCOMING, CallDirection.OUTGOING)) { dir ->
                                    FilterChip(
                                        selected = direction == dir,
                                        onClick = { direction = dir },
                                        label = { Text(dir.label) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

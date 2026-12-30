package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.compatibility.CapabilityItem
import com.example.compatibility.CapabilityLevel
import com.example.compatibility.DeviceCompatibilityReport
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalSemanticColors

@Composable
fun CompatibilityScreen(
    report: DeviceCompatibilityReport,
    isBusy: Boolean,
    onRunLiveProbe: () -> Unit,
    onPermissionsUpdated: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onGoSyncFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        onPermissionsUpdated()
    }

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_device_banner)
    } else {
        null
    }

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
                    text = "Device Compatibility",
                    style = MaterialTheme.typography.headlineLarge,
                )
                Text(
                    text = "Android 16 & Redmi Note 15 / HyperOS 3 Diagnostics",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Hero Diagnostic Banner
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(24.dp)),
                ) {
                    AsyncImage(
                        model = R.drawable.img_device_banner,
                        contentDescription = "Device compatibility acoustic banner",
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xE60B3540),
                                        Color(0x880B3540),
                                        Color(0x110B3540),
                                    ),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxWidth(0.76f)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0x33FFFFFF),
                        ) {
                            Text(
                                text = "API ${report.sdkInt} • Android ${report.androidRelease}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        Text(
                            text = "${report.manufacturer} ${report.model}",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                        )
                        val osLine = buildString {
                            if (!report.hyperOsVersion.isNullOrBlank()) {
                                append("HyperOS ${report.hyperOsVersion}")
                            } else if (!report.miuiVersion.isNullOrBlank()) {
                                append("MIUI ${report.miuiVersion}")
                            } else {
                                append("Codename: ${report.deviceCode}")
                            }
                            if (!report.regionCode.isNullOrBlank()) append(" • Region ${report.regionCode}")
                        }
                        Text(
                            text = osLine,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFD5E9EE),
                        )
                    }
                }
            }

            // Recommended Mode Card
            item {
                val semantic = LocalSemanticColors.current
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = report.recommendedModeTitle,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                label = if (report.directVoiceCallAvailable) "DIRECT" else "RESTRICTED",
                                level = if (report.directVoiceCallAvailable) {
                                    CapabilityLevel.SUPPORTED
                                } else {
                                    CapabilityLevel.LIMITED
                                },
                            )
                        }
                        Text(
                            text = report.recommendedModeDetail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = semantic.recordingContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Live Probe Result: ${report.directVoiceCallProbeResult}",
                                style = MaterialTheme.typography.labelMedium,
                                color = semantic.onRecordingContainer,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = onRunLiveProbe,
                                enabled = !isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("run_live_probe_button"),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Run Live Probe")
                            }
                            FilledTonalButton(
                                onClick = onGoSyncFolder,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Sync Folder")
                            }
                        }
                    }
                }
            }

            // Capability Checklist
            items(report.items, key = { it.id }) { item ->
                CapabilityCard(item)
            }

            // HyperOS 3 / Redmi Note 15 Regional Matrix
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Redmi Note 15 / HyperOS 3 Field Guide",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Text(
                            text = "This device must be tested physically on your exact ROM variant before claiming full call recording compatibility:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        RegionRow(
                            rom = "China (CN) & Xiaomi Dialer Global",
                            detail = "Native dialer supports silent auto/manual recording for all numbers. Save path: MIUI/sound_recorder/call_rec.",
                        )
                        RegionRow(
                            rom = "Global (Google Phone)",
                            detail = "Region-gated built-in recording with mandatory audible consent announcement.",
                        )
                        RegionRow(
                            rom = "EEA / Europe (EUXM)",
                            detail = "Built-in dialer recording disabled by GDPR/regional firmware policy. Use manual speakerphone capture.",
                        )
                    }
                }
            }

            // Permissions Control Panel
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
                        Text(
                            text = "Runtime Permissions",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        PermissionLine("Microphone (manual capture & probe)", report.recordAudioGranted)
                        PermissionLine("Phone State (call prompts)", report.phoneStateGranted)
                        PermissionLine("Contacts (display caller names)", report.contactsGranted)
                        PermissionLine("Call Log (optional, sideloaded APKs)", report.callLogGranted)
                        PermissionLine("Notifications (recording status)", report.notificationsGranted)
                        PermissionLine("Overlay Button (display over call screen)", report.overlayGranted)

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    val req = buildList {
                                        add(Manifest.permission.RECORD_AUDIO)
                                        add(Manifest.permission.READ_PHONE_STATE)
                                        add(Manifest.permission.READ_CONTACTS)
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            add(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    }
                                    permissionLauncher.launch(req.toTypedArray())
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("grant_core_permissions_button"),
                            ) {
                                Text("Grant Core")
                            }
                            OutlinedButton(
                                onClick = {
                                    permissionLauncher.launch(arrayOf(Manifest.permission.READ_CALL_LOG))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("grant_call_log_button"),
                            ) {
                                Text("Optional Call Log")
                            }
                        }
                        if (!report.overlayGranted) {
                            OutlinedButton(
                                onClick = onRequestOverlayPermission,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("device_enable_overlay_button"),
                            ) {
                                Text("Enable Floating Call-Screen Button")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CapabilityCard(item: CapabilityItem) {
    val semantic = LocalSemanticColors.current
    val (icon, tint, pillText) = when (item.status) {
        CapabilityLevel.SUPPORTED -> Triple(Icons.Rounded.CheckCircle, semantic.verified, "Supported")
        CapabilityLevel.LIMITED -> Triple(Icons.Rounded.WarningAmber, semantic.warning, "Limited")
        CapabilityLevel.BLOCKED -> Triple(Icons.Rounded.Block, semantic.recording, "Blocked")
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = pillText,
                tint = tint,
                modifier = Modifier
                    .size(22.dp)
                    .padding(top = 1.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    StatusPill(label = pillText, level = item.status)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RegionRow(rom: String, detail: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(10.dp),
    ) {
        Text(
            text = rom,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PermissionLine(label: String, granted: Boolean) {
    val semantic = LocalSemanticColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (granted) "Granted" else "Off",
            style = MaterialTheme.typography.labelMedium,
            color = if (granted) semantic.verified else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

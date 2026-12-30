package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.ExpandedPlayerSheet
import com.example.ui.components.MiniPlayerBar
import com.example.ui.screens.BackupSettingsScreen
import com.example.ui.screens.CompatibilityScreen
import com.example.ui.screens.RecordScreen
import com.example.ui.screens.RecordingsScreen

private data class NavItemSpec(
    val tab: AppTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val navItems = listOf(
    NavItemSpec(AppTab.RECORDINGS, Icons.Rounded.GraphicEq, Icons.Outlined.GraphicEq),
    NavItemSpec(AppTab.RECORD, Icons.Rounded.Mic, Icons.Outlined.Mic),
    NavItemSpec(AppTab.DEVICE, Icons.Rounded.VerifiedUser, Icons.Outlined.VerifiedUser),
    NavItemSpec(AppTab.BACKUP, Icons.Rounded.CloudUpload, Icons.Outlined.CloudUpload),
)

@Composable
fun SmartCallRecorderRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val libraryState by viewModel.recordingsUiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val activeRecording by viewModel.activeRecording.collectAsStateWithLifecycle()
    val isOverlayVisible by viewModel.isOverlayVisible.collectAsStateWithLifecycle()
    val isMonitorRunning by viewModel.isMonitorRunning.collectAsStateWithLifecycle()
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()
    val compatibility by viewModel.compatibility.collectAsStateWithLifecycle()
    val operation by viewModel.operation.collectAsStateWithLifecycle()
    val showPlayerSheet by viewModel.showPlayerSheet.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Back press from secondary tabs returns to Recordings library
    BackHandler(enabled = selectedTab != AppTab.RECORDINGS) {
        viewModel.selectTab(AppTab.RECORDINGS)
    }

    // Storage Access Framework launchers
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) viewModel.onSyncFolderPicked(uri)
    }

    val importAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importAudioFile(uri)
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) viewModel.createBackup(uri)
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.restoreBackup(uri)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (selectedTab == AppTab.RECORDINGS) {
                    FloatingActionButton(
                        onClick = { viewModel.selectTab(AppTab.RECORD) },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_record"),
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Open manual recorder")
                    }
                }
            },
            bottomBar = {
                if (!useNavRail) {
                    Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                        AnimatedVisibility(visible = playback.activeRecording != null) {
                            MiniPlayerBar(
                                playback = playback,
                                onTogglePlay = {
                                    playback.activeRecording?.let { viewModel.togglePlay(it) }
                                },
                                onExpand = { viewModel.openPlayerSheet() },
                                onClose = { viewModel.stopPlayback() },
                            )
                        }
                        NavigationBar(windowInsets = WindowInsets(0, 0, 0, 0)) {
                            navItems.forEach { item ->
                                val selected = selectedTab == item.tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(item.tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.tab.label,
                                        )
                                    },
                                    label = { androidx.compose.material3.Text(item.tab.label) },
                                    modifier = Modifier.testTag("nav_tab_${item.tab.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        navItems.forEach { item ->
                            val selected = selectedTab == item.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.tab.label,
                                    )
                                },
                                label = { androidx.compose.material3.Text(item.tab.label) },
                                modifier = Modifier.testTag("rail_tab_${item.tab.name.lowercase()}"),
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Box(modifier = Modifier.weight(1f)) {
                        when (selectedTab) {
                            AppTab.RECORDINGS -> RecordingsScreen(
                                uiState = libraryState,
                                playback = playback,
                                onSearchChange = viewModel::onSearchQueryChange,
                                onFilterSelect = viewModel::onFilterSelect,
                                onTogglePlay = viewModel::togglePlay,
                                onOpenPlayer = { viewModel.openPlayerSheet(it) },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onRenameSave = viewModel::renameRecording,
                                onCallerSave = viewModel::updateCallerInfo,
                                onShare = { rec ->
                                    viewModel.buildShareIntent(rec)?.let { intent ->
                                        context.startActivity(intent)
                                    }
                                },
                                onDeleteConfirm = viewModel::deleteRecording,
                                onGoRecord = { viewModel.selectTab(AppTab.RECORD) },
                                onGoSyncFolder = {
                                    viewModel.selectTab(AppTab.BACKUP)
                                    folderPickerLauncher.launch(null)
                                },
                                onGoDeviceCheck = { viewModel.selectTab(AppTab.DEVICE) },
                            )

                            AppTab.RECORD -> RecordScreen(
                                recordingState = activeRecording,
                                settings = settings,
                                phoneStateGranted = compatibility.phoneStateGranted,
                                overlayGranted = compatibility.overlayGranted,
                                batteryUnrestricted = viewModel.isBatteryUnrestricted(),
                                notificationAccessGranted = viewModel.isNotificationAccessEnabled(),
                                isOverlayVisible = isOverlayVisible,
                                isMonitorRunning = isMonitorRunning,
                                onStartRecording = viewModel::startManualRecording,
                                onPauseRecording = viewModel::pauseRecording,
                                onResumeRecording = viewModel::resumeRecording,
                                onStopRecording = viewModel::stopRecording,
                                onInputSourceChange = viewModel::setInputSource,
                                onAutoStartToggle = viewModel::setAutoRecordAttemptEnabled,
                                onWaitForAnswerToggle = viewModel::setWaitForCallAnswer,
                                onAutoSpeakerphoneToggle = viewModel::setAutoSpeakerphoneEnabled,
                                onFloatingOverlayToggle = viewModel::setFloatingOverlayEnabled,
                                onToggleCallMonitor = viewModel::toggleCallMonitor,
                                onRequestOverlayPermission = {
                                    context.startActivity(viewModel.buildOverlayPermissionIntent())
                                },
                                onOpenNotificationAccess = viewModel::openNotificationAccessSettings,
                                onOpenBatterySettings = viewModel::openBatterySettings,
                                onOpenXiaomiPopups = viewModel::openXiaomiOtherPermissions,
                                onOpenXiaomiAutostart = viewModel::openXiaomiAutostart,
                                onTogglePreviewOverlay = viewModel::togglePreviewOverlay,
                                onOpenDeviceCheck = { viewModel.selectTab(AppTab.DEVICE) },
                            )

                            AppTab.DEVICE -> CompatibilityScreen(
                                report = compatibility,
                                isBusy = operation.isBusy,
                                onRunLiveProbe = { viewModel.refreshCompatibility(runActiveProbe = true) },
                                onPermissionsUpdated = { viewModel.refreshCompatibility(runActiveProbe = false) },
                                onRequestOverlayPermission = {
                                    context.startActivity(viewModel.buildOverlayPermissionIntent())
                                },
                                onGoSyncFolder = { viewModel.selectTab(AppTab.BACKUP) },
                            )

                            AppTab.BACKUP -> BackupSettingsScreen(
                                settings = settings,
                                libraryState = libraryState,
                                operation = operation,
                                onPickSyncFolder = { folderPickerLauncher.launch(null) },
                                onSyncNow = viewModel::syncConfiguredFolder,
                                onClearSyncFolder = viewModel::clearSyncFolder,
                                onImportAudioFile = {
                                    importAudioLauncher.launch(arrayOf("audio/*"))
                                },
                                onCreateBackup = {
                                    createBackupLauncher.launch(FormatUtils.backupDefaultFileName())
                                },
                                onRestoreBackup = {
                                    restoreBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                                },
                                onAudioFormatChange = viewModel::setAudioFormat,
                                onAutoStartToggle = viewModel::setAutoRecordAttemptEnabled,
                                onAutoStopToggle = viewModel::setAutoStopOnCallEnd,
                                onFloatingOverlayToggle = viewModel::setFloatingOverlayEnabled,
                                onCallPromptToggle = viewModel::setCallPromptEnabled,
                                onConsentReminderToggle = viewModel::setConsentReminderEnabled,
                                onThemeModeChange = viewModel::setThemeMode,
                            )
                        }
                    }

                    if (useNavRail && playback.activeRecording != null) {
                        MiniPlayerBar(
                            playback = playback,
                            onTogglePlay = {
                                playback.activeRecording?.let { viewModel.togglePlay(it) }
                            },
                            onExpand = { viewModel.openPlayerSheet() },
                            onClose = { viewModel.stopPlayback() },
                        )
                    }
                }
            }
        }
    }

    if (showPlayerSheet && playback.activeRecording != null) {
        ExpandedPlayerSheet(
            playback = playback,
            onDismiss = viewModel::dismissPlayerSheet,
            onTogglePlay = {
                playback.activeRecording?.let { viewModel.togglePlay(it) }
            },
            onSeek = viewModel::seekPlayback,
            onSkipBy = viewModel::skipPlaybackBy,
            onCycleSpeed = viewModel::cyclePlaybackSpeed,
            onToggleFavorite = viewModel::toggleFavorite,
            onShare = { rec ->
                viewModel.buildShareIntent(rec)?.let { intent ->
                    context.startActivity(intent)
                }
            },
        )
    }
}

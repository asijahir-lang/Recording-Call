package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.SmartCallRecorderApp
import com.example.compatibility.DeviceCompatibilityReport
import com.example.data.AppSettings
import com.example.data.AudioFormatOption
import com.example.data.CallDirection
import com.example.data.RecorderInputSource
import com.example.data.RecordingEntity
import com.example.data.RecordingFilter
import com.example.data.RecordingSource
import com.example.data.ThemeMode
import com.example.compatibility.HyperOsHelper
import com.example.playback.PlaybackState
import com.example.recording.ActiveRecordingState
import com.example.recording.CallMonitorService
import com.example.recording.CallOverlayService
import com.example.recording.CallRecordingService
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class AppTab(val label: String) {
    RECORDINGS("Recordings"),
    RECORD("Record"),
    DEVICE("Device"),
    BACKUP("Backup"),
}

data class RecordingsUiState(
    val allCount: Int = 0,
    val favoriteCount: Int = 0,
    val totalBytes: Long = 0L,
    val searchQuery: String = "",
    val activeFilter: RecordingFilter = RecordingFilter.ALL,
    val items: List<RecordingEntity> = emptyList(),
)

data class OperationStatus(
    val isBusy: Boolean = false,
    val label: String = "",
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SmartCallRecorderApp
    private val repository = app.container.recordingRepository
    private val settingsRepo = app.container.settingsRepository
    private val backupManager = app.container.backupManager
    private val probe = app.container.compatibilityProbe
    private val audioPlayer = app.container.audioPlayer

    private val _selectedTab = MutableStateFlow(AppTab.RECORDINGS)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    private val _activeFilter = MutableStateFlow(RecordingFilter.ALL)

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings(),
    )

    val activeRecording: StateFlow<ActiveRecordingState> = CallRecordingService.state
    val isOverlayVisible: StateFlow<Boolean> = CallOverlayService.isVisible
    val isMonitorRunning: StateFlow<Boolean> = CallMonitorService.isRunning
    val playbackState: StateFlow<PlaybackState> = audioPlayer.state

    private val _compatibility = MutableStateFlow(probe.inspect(runActiveAudioProbe = false))
    val compatibility: StateFlow<DeviceCompatibilityReport> = _compatibility.asStateFlow()

    private val _operation = MutableStateFlow(OperationStatus())
    val operation: StateFlow<OperationStatus> = _operation.asStateFlow()

    private val _showPlayerSheet = MutableStateFlow(false)
    val showPlayerSheet: StateFlow<Boolean> = _showPlayerSheet.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    val recordingsUiState: StateFlow<RecordingsUiState> = combine(
        repository.recordingsFlow,
        _searchQuery,
        _activeFilter,
    ) { all, query, filter ->
        val filtered = all.filter { rec ->
            val matchesFilter = when (filter) {
                RecordingFilter.ALL -> true
                RecordingFilter.FAVORITES -> rec.isFavorite
                RecordingFilter.INCOMING -> rec.directionEnum == CallDirection.INCOMING
                RecordingFilter.OUTGOING -> rec.directionEnum == CallDirection.OUTGOING
                RecordingFilter.MIC -> rec.sourceEnum == RecordingSource.MICROPHONE
                RecordingFilter.IMPORTED -> rec.sourceEnum == RecordingSource.SYSTEM_IMPORT
            }
            val q = query.trim()
            val matchesQuery = q.isEmpty() ||
                rec.title.contains(q, ignoreCase = true) ||
                rec.phoneNumber.contains(q, ignoreCase = true) ||
                rec.contactName.contains(q, ignoreCase = true) ||
                rec.notes.contains(q, ignoreCase = true)
            matchesFilter && matchesQuery
        }

        RecordingsUiState(
            allCount = all.size,
            favoriteCount = all.count { it.isFavorite },
            totalBytes = all.sumOf { it.fileSizeBytes },
            searchQuery = query,
            activeFilter = filter,
            items = filtered,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = RecordingsUiState(),
    )

    init {
        viewModelScope.launch {
            CallRecordingService.state.collect { recState ->
                recState.lastError?.let { err ->
                    _snackbarEvents.tryEmit(err)
                    CallRecordingService.clearTransientMessages()
                }
                recState.lastSavedId?.let { _ ->
                    _snackbarEvents.tryEmit("Recording saved locally.")
                    CallRecordingService.clearTransientMessages()
                }
            }
        }
        viewModelScope.launch {
            audioPlayer.state.collect { pb ->
                pb.error?.let { _snackbarEvents.tryEmit(it) }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onFilterSelect(filter: RecordingFilter) {
        _activeFilter.value = filter
    }

    fun refreshCompatibility(runActiveProbe: Boolean = false) {
        viewModelScope.launch {
            if (runActiveProbe) {
                _operation.value = OperationStatus(isBusy = true, label = "Running live hardware probe...")
            }
            _compatibility.value = probe.inspect(runActiveAudioProbe = runActiveProbe)
            if (runActiveProbe) {
                _operation.value = OperationStatus()
                val report = _compatibility.value
                _snackbarEvents.tryEmit(
                    if (report.directVoiceCallAvailable) {
                        "Probe complete: Direct VOICE_CALL capture available."
                    } else {
                        "Probe complete: Direct VOICE_CALL blocked by Android ${report.androidRelease}."
                    },
                )
            }
        }
    }

    // Recording actions
    fun startManualRecording(
        title: String,
        phone: String,
        contact: String,
        direction: CallDirection,
    ) {
        val currentSettings = settings.value
        CallRecordingService.start(
            context = app,
            title = title,
            phone = phone,
            contact = contact,
            direction = direction,
            inputSource = currentSettings.inputSource,
            format = currentSettings.audioFormat,
        )
    }

    fun pauseRecording() = CallRecordingService.pause(app)
    fun resumeRecording() = CallRecordingService.resume(app)
    fun stopRecording() = CallRecordingService.stop(app)

    // Library actions
    fun toggleFavorite(recording: RecordingEntity) {
        viewModelScope.launch {
            repository.setFavorite(recording.id, !recording.isFavorite)
        }
    }

    fun renameRecording(recording: RecordingEntity, newTitle: String, newNotes: String) {
        viewModelScope.launch {
            repository.renameAndUpdateNotes(recording.id, newTitle, newNotes)
            _snackbarEvents.tryEmit("Recording updated.")
        }
    }

    fun updateCallerInfo(
        recording: RecordingEntity,
        phone: String,
        contactName: String,
        direction: CallDirection,
    ) {
        viewModelScope.launch {
            val resolved = contactName.ifBlank { repository.lookupContactName(phone) }
            repository.updateCallerInfo(recording.id, phone, resolved, direction)
            _snackbarEvents.tryEmit("Caller details updated.")
        }
    }

    fun deleteRecording(recording: RecordingEntity) {
        viewModelScope.launch {
            if (playbackState.value.activeRecording?.id == recording.id) {
                audioPlayer.stopAndClear()
                _showPlayerSheet.value = false
            }
            repository.deleteRecording(recording)
            _snackbarEvents.tryEmit("Recording deleted from device.")
        }
    }

    fun buildShareIntent(recording: RecordingEntity): Intent? {
        val file = File(recording.filePath)
        if (!file.exists()) {
            _snackbarEvents.tryEmit("Audio file not found on disk.")
            return null
        }
        return try {
            val authority = "${app.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(app, authority, file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = recording.mimeType.ifBlank { "audio/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, recording.title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(sendIntent, app.getString(R.string.share_chooser_title))
        } catch (e: Exception) {
            _snackbarEvents.tryEmit("Could not share recording: ${e.localizedMessage}")
            null
        }
    }

    // Playback actions
    fun togglePlay(recording: RecordingEntity) = audioPlayer.togglePlay(recording)
    fun pausePlayback() = audioPlayer.pause()
    fun resumePlayback() = audioPlayer.resume()
    fun seekPlayback(positionMs: Long) = audioPlayer.seekTo(positionMs)
    fun skipPlaybackBy(deltaMs: Long) = audioPlayer.skipBy(deltaMs)
    fun cyclePlaybackSpeed() = audioPlayer.cycleSpeed()
    fun stopPlayback() {
        audioPlayer.stopAndClear()
        _showPlayerSheet.value = false
    }

    fun openPlayerSheet(recording: RecordingEntity? = null) {
        if (recording != null && playbackState.value.activeRecording?.id != recording.id) {
            audioPlayer.startPlayback(recording)
        }
        _showPlayerSheet.value = true
    }

    fun dismissPlayerSheet() {
        _showPlayerSheet.value = false
    }

    // Import, Folder Sync, and Backup actions
    fun importAudioFile(uri: Uri) {
        viewModelScope.launch {
            _operation.value = OperationStatus(isBusy = true, label = "Importing audio file...")
            val result = repository.importSingleUri(uri)
            _operation.value = OperationStatus()
            result.onSuccess { rec ->
                _snackbarEvents.tryEmit("Imported \"${rec.title}\".")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Import failed.")
            }
        }
    }

    fun onSyncFolderPicked(uri: Uri) {
        viewModelScope.launch {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                app.contentResolver.takePersistableUriPermission(uri, flags)
            } catch (_: SecurityException) {
                // Continue with one-time access if provider does not persist
            }
            val label = uri.lastPathSegment
                ?.substringAfter(':')
                ?.ifBlank { uri.toString() }
                ?: "Selected folder"
            settingsRepo.setSyncFolder(uri.toString(), label)
            syncConfiguredFolder()
        }
    }

    fun syncConfiguredFolder() {
        viewModelScope.launch {
            val uriStr = settings.value.syncFolderUri
            if (uriStr.isNullOrBlank()) {
                _snackbarEvents.tryEmit("Select your HyperOS or system call recording folder first.")
                return@launch
            }
            _operation.value = OperationStatus(isBusy = true, label = "Scanning system call folder...")
            val result = repository.syncSystemFolder(Uri.parse(uriStr))
            settingsRepo.markSynced(System.currentTimeMillis())
            _operation.value = OperationStatus()
            _snackbarEvents.tryEmit(result.message)
        }
    }

    fun clearSyncFolder() {
        viewModelScope.launch {
            settingsRepo.setSyncFolder(null, null)
            _snackbarEvents.tryEmit("Linked folder removed.")
        }
    }

    fun createBackup(destinationUri: Uri) {
        viewModelScope.launch {
            _operation.value = OperationStatus(isBusy = true, label = "Creating ZIP backup...")
            val result = backupManager.createZipBackup(destinationUri)
            _operation.value = OperationStatus()
            result.onSuccess { res ->
                settingsRepo.markBackedUp(System.currentTimeMillis(), res.count)
                _snackbarEvents.tryEmit(res.message)
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Backup failed.")
            }
        }
    }

    fun restoreBackup(sourceUri: Uri) {
        viewModelScope.launch {
            _operation.value = OperationStatus(isBusy = true, label = "Restoring ZIP backup...")
            val result = backupManager.restoreZipBackup(sourceUri)
            _operation.value = OperationStatus()
            result.onSuccess { res ->
                _snackbarEvents.tryEmit(res.message)
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Restore failed.")
            }
        }
    }

    // Settings
    fun setAudioFormat(format: AudioFormatOption) {
        viewModelScope.launch { settingsRepo.setAudioFormat(format) }
    }

    fun setInputSource(source: RecorderInputSource) {
        viewModelScope.launch { settingsRepo.setInputSource(source) }
    }

    fun setCallPromptEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setCallPromptNotificationEnabled(enabled) }
    }

    fun setAutoRecordAttemptEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoRecordAttemptEnabled(enabled) }
    }

    fun setWaitForCallAnswer(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setWaitForCallAnswer(enabled) }
    }

    fun setAutoSpeakerphoneEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoSpeakerphoneEnabled(enabled) }
    }

    fun setFloatingOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setFloatingOverlayEnabled(enabled) }
    }

    fun setAutoStopOnCallEnd(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoStopOnCallEnd(enabled) }
    }

    fun togglePreviewOverlay() {
        if (!android.provider.Settings.canDrawOverlays(app)) {
            _snackbarEvents.tryEmit("Enable 'Display over other apps' first to show the floating call button.")
            return
        }
        if (CallOverlayService.isVisible.value) {
            CallOverlayService.hide(app)
        } else {
            CallOverlayService.show(
                context = app,
                direction = CallDirection.MANUAL,
                phoneNumber = "",
                autoStart = false,
                previewMode = true,
            )
            _snackbarEvents.tryEmit("Floating timer button active — drag it anywhere or tap to test.")
        }
    }

    fun toggleCallMonitor() {
        if (CallMonitorService.isRunning.value) {
            CallMonitorService.stop(app)
            _snackbarEvents.tryEmit("Call Monitor stopped.")
        } else {
            val started = CallMonitorService.start(app)
            _snackbarEvents.tryEmit(
                if (started) {
                    "Call Monitor active — ready for incoming & outgoing calls."
                } else {
                    "Grant Phone State & Notification permissions first."
                },
            )
        }
    }

    fun ensureCallMonitorRunningIfAllowed() {
        val report = compatibility.value
        val s = settings.value
        if ((s.autoRecordAttemptEnabled || s.floatingOverlayEnabled) &&
            report.phoneStateGranted &&
            !CallMonitorService.isRunning.value
        ) {
            CallMonitorService.start(app)
        }
    }

    fun isBatteryUnrestricted(): Boolean = HyperOsHelper.isBatteryOptimizationIgnored(app)

    fun isNotificationAccessEnabled(): Boolean =
        com.example.recording.CallNotificationListenerService.isNotificationAccessEnabled(app)

    fun openNotificationAccessSettings() = HyperOsHelper.openNotificationAccessSettings(app)

    fun openBatterySettings() {
        try {
            app.startActivity(HyperOsHelper.buildBatteryOptimizationIntent(app))
        } catch (_: Exception) {
            app.startActivity(HyperOsHelper.buildAppDetailsIntent(app))
        }
    }

    fun openXiaomiOtherPermissions() = HyperOsHelper.openXiaomiOtherPermissions(app)

    fun openXiaomiAutostart() = HyperOsHelper.openXiaomiAutostart(app)

    fun buildOverlayPermissionIntent(): Intent = HyperOsHelper.buildOverlayPermissionIntent(app)

    fun setConsentReminderEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setConsentReminderEnabled(enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    }

    override fun onCleared() {
        audioPlayer.release()
        super.onCleared()
    }
}

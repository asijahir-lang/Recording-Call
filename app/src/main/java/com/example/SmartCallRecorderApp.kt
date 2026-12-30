package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.compatibility.DeviceCompatibilityProbe
import com.example.data.AppDatabase
import com.example.data.BackupManager
import com.example.data.RecordingRepository
import com.example.data.SettingsRepository
import com.example.playback.AudioPlayerController

class AppContainer(application: Application) {
    val database: AppDatabase by lazy { AppDatabase.getInstance(application) }
    val recordingRepository: RecordingRepository by lazy {
        RecordingRepository(application, database.recordingDao())
    }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(application) }
    val backupManager: BackupManager by lazy { BackupManager(application, recordingRepository) }
    val compatibilityProbe: DeviceCompatibilityProbe by lazy {
        DeviceCompatibilityProbe(application)
    }
    val audioPlayer: AudioPlayerController by lazy { AudioPlayerController(application) }
}

class SmartCallRecorderApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return

            val recordingChannel = NotificationChannel(
                CHANNEL_RECORDING,
                getString(R.string.notif_channel_recording_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notif_channel_recording_desc)
                setShowBadge(false)
            }

            val promptChannel = NotificationChannel(
                CHANNEL_CALL_PROMPT,
                getString(R.string.notif_channel_call_prompt_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = getString(R.string.notif_channel_call_prompt_desc)
            }

            val monitorChannel = NotificationChannel(
                CHANNEL_CALL_MONITOR,
                "Call Monitor Service",
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = "Keeps incoming and outgoing call detection active on HyperOS"
                setShowBadge(false)
            }

            nm.createNotificationChannel(recordingChannel)
            nm.createNotificationChannel(promptChannel)
            nm.createNotificationChannel(monitorChannel)
        }
    }

    companion object {
        const val CHANNEL_RECORDING = "channel_active_recording"
        const val CHANNEL_CALL_PROMPT = "channel_call_prompt"
        const val CHANNEL_CALL_MONITOR = "channel_call_monitor"
    }
}

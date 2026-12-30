package com.example.recording

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.SmartCallRecorderApp
import com.example.data.AudioFormatOption
import com.example.data.CallDirection
import com.example.data.RecorderInputSource
import com.example.data.RecordingEntity
import com.example.data.RecordingSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ActiveRecordingState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val elapsedMs: Long = 0L,
    val currentAmplitude: Float = 0f,
    val waveformHistory: List<Float> = emptyList(),
    val activeSourceLabel: String = "",
    val activeTitle: String = "",
    val activePhone: String = "",
    val activeDirection: CallDirection = CallDirection.MANUAL,
    val autoStartedByCall: Boolean = false,
    val hasAudioSignal: Boolean = false,
    val lastError: String? = null,
    val lastSavedId: Long? = null,
)

class CallRecordingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaRecorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var tickerJob: Job? = null
    private var startTimeMs: Long = 0L
    private var accumulatedMs: Long = 0L
    private var currentTitle: String = ""
    private var currentPhone: String = ""
    private var currentContact: String = ""
    private var currentDirection: CallDirection = CallDirection.MANUAL
    private var currentFormat: AudioFormatOption = AudioFormatOption.M4A_STANDARD
    private var currentAutoStarted: Boolean = false
    private var maxObservedAmplitude: Int = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (!_state.value.isRecording) {
                    val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                    val phone = intent.getStringExtra(EXTRA_PHONE).orEmpty()
                    val contact = intent.getStringExtra(EXTRA_CONTACT).orEmpty()
                    val direction = CallDirection.fromNameSafe(intent.getStringExtra(EXTRA_DIRECTION))
                    val inputSource = RecorderInputSource.fromNameSafe(intent.getStringExtra(EXTRA_INPUT_SOURCE))
                    val format = AudioFormatOption.fromNameSafe(intent.getStringExtra(EXTRA_FORMAT))
                    val autoStarted = intent.getBooleanExtra(EXTRA_AUTO_STARTED, false)
                    startRecordingInternal(title, phone, contact, direction, inputSource, format, autoStarted)
                }
            }
            ACTION_PAUSE -> pauseRecording()
            ACTION_RESUME -> resumeRecording()
            ACTION_STOP -> stopRecordingAndSave()
            ACTION_STOP_IF_AUTO -> {
                if (_state.value.isRecording && _state.value.autoStartedByCall) {
                    stopRecordingAndSave()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startRecordingInternal(
        titleInput: String,
        phone: String,
        contact: String,
        direction: CallDirection,
        inputSource: RecorderInputSource,
        format: AudioFormatOption,
        autoStarted: Boolean,
    ) {
        currentAutoStarted = autoStarted
        val notification = buildNotification(isPaused = false)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isRecording = false,
                    lastError = "Android blocked microphone foreground service: ${e.localizedMessage ?: e.javaClass.simpleName}. Open the app to start recording.",
                )
            }
            stopSelf()
            return
        }

        val app = application as SmartCallRecorderApp
        val repo = app.container.recordingRepository
        currentFormat = format
        currentPhone = phone.trim()
        currentContact = contact.trim()
        currentDirection = direction

        val fallbackLabel = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date())
        currentTitle = titleInput.trim().ifBlank {
            when {
                currentContact.isNotBlank() -> currentContact
                currentPhone.isNotBlank() -> currentPhone
                else -> "Recording $fallbackLabel"
            }
        }

        val destFile = repo.newRecordingFile(format.extension)
        outputFile = destFile

        val candidates = buildList {
            when (inputSource) {
                RecorderInputSource.VOICE_RECOGNITION -> {
                    add(MediaRecorder.AudioSource.VOICE_RECOGNITION to "Voice Recognition Mic")
                    add(MediaRecorder.AudioSource.MIC to "Standard Microphone")
                }
                RecorderInputSource.VOICE_COMMUNICATION -> {
                    add(MediaRecorder.AudioSource.VOICE_COMMUNICATION to "Voice Communication Mic")
                    add(MediaRecorder.AudioSource.MIC to "Standard Microphone")
                }
                RecorderInputSource.MIC -> {
                    add(MediaRecorder.AudioSource.MIC to "Standard Microphone")
                    add(MediaRecorder.AudioSource.VOICE_RECOGNITION to "Voice Recognition Mic")
                }
            }
        }

        var startedLabel: String? = null
        var lastException: Exception? = null

        for ((sourceId, label) in candidates) {
            val recorder = createRecorder()
            try {
                recorder.setAudioSource(sourceId)
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioSamplingRate(format.sampleRate)
                recorder.setAudioEncodingBitRate(format.bitrate)
                recorder.setAudioChannels(1)
                recorder.setOutputFile(destFile.absolutePath)
                recorder.prepare()
                recorder.start()
                mediaRecorder = recorder
                startedLabel = label
                break
            } catch (e: Exception) {
                lastException = e
                try {
                    recorder.release()
                } catch (_: Exception) {
                    // ignore
                }
                if (destFile.exists()) destFile.delete()
            }
        }

        if (startedLabel == null || mediaRecorder == null) {
            _state.update {
                it.copy(
                    isRecording = false,
                    isPaused = false,
                    lastError = "Unable to start microphone recorder: ${lastException?.localizedMessage ?: "Audio hardware busy or restricted during call."}",
                )
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        accumulatedMs = 0L
        maxObservedAmplitude = 0
        startTimeMs = System.currentTimeMillis()
        _state.value = ActiveRecordingState(
            isRecording = true,
            isPaused = false,
            elapsedMs = 0L,
            currentAmplitude = 0f,
            waveformHistory = emptyList(),
            activeSourceLabel = startedLabel,
            activeTitle = currentTitle,
            activePhone = currentPhone,
            activeDirection = currentDirection,
            autoStartedByCall = currentAutoStarted,
            hasAudioSignal = false,
            lastError = null,
            lastSavedId = null,
        )
        startTicker()
    }

    private fun pauseRecording() {
        val recorder = mediaRecorder ?: return
        if (!_state.value.isRecording || _state.value.isPaused) return
        try {
            recorder.pause()
            accumulatedMs += System.currentTimeMillis() - startTimeMs
            tickerJob?.cancel()
            _state.update { it.copy(isPaused = true, currentAmplitude = 0f, elapsedMs = accumulatedMs) }
            val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification(isPaused = true))
        } catch (e: Exception) {
            _state.update { it.copy(lastError = "Could not pause: ${e.localizedMessage}") }
        }
    }

    private fun resumeRecording() {
        val recorder = mediaRecorder ?: return
        if (!_state.value.isRecording || !_state.value.isPaused) return
        try {
            recorder.resume()
            startTimeMs = System.currentTimeMillis()
            _state.update { it.copy(isPaused = false) }
            val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification(isPaused = false))
            startTicker()
        } catch (e: Exception) {
            _state.update { it.copy(lastError = "Could not resume: ${e.localizedMessage}") }
        }
    }

    private fun stopRecordingAndSave() {
        tickerJob?.cancel()
        val recorder = mediaRecorder
        mediaRecorder = null
        val file = outputFile
        outputFile = null

        val wasPaused = _state.value.isPaused
        val totalElapsed = if (wasPaused) {
            accumulatedMs
        } else {
            accumulatedMs + (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
        }

        var stopError: String? = null
        try {
            recorder?.stop()
        } catch (e: Exception) {
            stopError = "Recording stopped before audio frames were captured."
        } finally {
            try {
                recorder?.release()
            } catch (_: Exception) {
                // ignore
            }
        }

        val app = application as SmartCallRecorderApp
        val repo = app.container.recordingRepository

        if (file != null && file.exists() && file.length() > 0L && stopError == null) {
            val savedTitle = currentTitle
            val savedPhone = currentPhone
            val savedContact = currentContact
            val savedDir = currentDirection
            val savedMime = currentFormat.mimeType
            val stayedSilent = totalElapsed >= 3000L && maxObservedAmplitude < 250

            serviceScope.launch(Dispatchers.IO) {
                val measuredDuration = repo.extractDurationMs(file.absolutePath).takeIf { it > 0L }
                    ?: totalElapsed
                val resolvedContact = savedContact.ifBlank { repo.lookupContactName(savedPhone) }
                val id = repo.insertRecording(
                    RecordingEntity(
                        title = savedTitle,
                        phoneNumber = savedPhone,
                        contactName = resolvedContact,
                        direction = savedDir.name,
                        sourceType = RecordingSource.MICROPHONE.name,
                        filePath = file.absolutePath,
                        mimeType = savedMime,
                        durationMs = measuredDuration,
                        fileSizeBytes = file.length(),
                        createdAt = System.currentTimeMillis(),
                        isVerifiedAudio = !stayedSilent && measuredDuration > 0L && file.length() > 1024L,
                        notes = if (stayedSilent) {
                            "Silent audio detected: Android 16/HyperOS may block mic input during cellular calls without speakerphone."
                        } else {
                            ""
                        },
                        sourceSignature = "mic:${file.name}",
                    ),
                )
                _state.value = ActiveRecordingState(
                    lastSavedId = id,
                    lastError = if (stayedSilent) {
                        "Saved, but audio was silent — Android 16 / HyperOS muted the mic during the call. Try Speakerphone or Google Phone's More > Record."
                    } else {
                        null
                    },
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        } else {
            file?.delete()
            _state.value = ActiveRecordingState(
                lastError = stopError ?: "No audio was captured.",
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                val ampRaw = try {
                    mediaRecorder?.maxAmplitude ?: 0
                } catch (_: Exception) {
                    0
                }
                if (ampRaw > maxObservedAmplitude) {
                    maxObservedAmplitude = ampRaw
                }
                val normalized = (ampRaw / 24000f).coerceIn(0f, 1f)
                val elapsed = accumulatedMs + (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
                _state.update { current ->
                    val history = (current.waveformHistory + normalized).takeLast(48)
                    current.copy(
                        elapsedMs = elapsed,
                        currentAmplitude = normalized,
                        waveformHistory = history,
                        hasAudioSignal = maxObservedAmplitude >= 250,
                    )
                }
                delay(120L)
            }
        }
    }

    private fun createRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

    private fun buildNotification(isPaused: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_NAV_TARGET, MainActivity.NAV_RECORD)
        }
        val contentPending = PendingIntent.getActivity(
            this,
            10,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, CallRecordingService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            11,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, SmartCallRecorderApp.CHANNEL_RECORDING)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(
                if (isPaused) getString(R.string.recording_notif_paused)
                else getString(R.string.recording_notif_title),
            )
            .setContentText(
                if (currentAutoStarted) "Auto call recording active • Tap to open controls"
                else getString(R.string.recording_notif_text),
            )
            .setWhen(System.currentTimeMillis() - _state.value.elapsedMs)
            .setUsesChronometer(!isPaused)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPending)
            .addAction(
                android.R.drawable.ic_media_pause,
                getString(R.string.recording_notif_stop),
                stopPending,
            )
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        try {
            mediaRecorder?.release()
        } catch (_: Exception) {
            // ignore
        }
        mediaRecorder = null
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 4101
        const val ACTION_START = "com.example.recording.ACTION_START"
        const val ACTION_PAUSE = "com.example.recording.ACTION_PAUSE"
        const val ACTION_RESUME = "com.example.recording.ACTION_RESUME"
        const val ACTION_STOP = "com.example.recording.ACTION_STOP"
        const val ACTION_STOP_IF_AUTO = "com.example.recording.ACTION_STOP_IF_AUTO"

        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_PHONE = "extra_phone"
        const val EXTRA_CONTACT = "extra_contact"
        const val EXTRA_DIRECTION = "extra_direction"
        const val EXTRA_INPUT_SOURCE = "extra_input_source"
        const val EXTRA_FORMAT = "extra_format"
        const val EXTRA_AUTO_STARTED = "extra_auto_started"

        private val _state = MutableStateFlow(ActiveRecordingState())
        val state: StateFlow<ActiveRecordingState> = _state.asStateFlow()

        fun clearTransientMessages() {
            _state.update { it.copy(lastError = null, lastSavedId = null) }
        }

        fun start(
            context: Context,
            title: String,
            phone: String,
            contact: String,
            direction: CallDirection,
            inputSource: RecorderInputSource,
            format: AudioFormatOption,
            autoStarted: Boolean = false,
        ) {
            val intent = Intent(context, CallRecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_PHONE, phone)
                putExtra(EXTRA_CONTACT, contact)
                putExtra(EXTRA_DIRECTION, direction.name)
                putExtra(EXTRA_INPUT_SOURCE, inputSource.name)
                putExtra(EXTRA_FORMAT, format.name)
                putExtra(EXTRA_AUTO_STARTED, autoStarted)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun pause(context: Context) {
            context.startService(Intent(context, CallRecordingService::class.java).apply {
                action = ACTION_PAUSE
            })
        }

        fun resume(context: Context) {
            context.startService(Intent(context, CallRecordingService::class.java).apply {
                action = ACTION_RESUME
            })
        }

        fun stop(context: Context) {
            context.startService(Intent(context, CallRecordingService::class.java).apply {
                action = ACTION_STOP
            })
        }

        fun stopIfAutoStarted(context: Context) {
            if (_state.value.isRecording && _state.value.autoStartedByCall) {
                try {
                    context.startService(Intent(context, CallRecordingService::class.java).apply {
                        action = ACTION_STOP_IF_AUTO
                    })
                } catch (_: Exception) {
                    // ignore background restriction on OEM ROMs
                }
            }
        }
    }
}

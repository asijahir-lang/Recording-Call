package com.example.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import com.example.data.RecordingEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class PlaybackState(
    val activeRecording: RecordingEntity? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val error: String? = null,
)

class AudioPlayerController(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null
    private var focusRequest: AudioFocusRequest? = null

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    fun togglePlay(recording: RecordingEntity) {
        val current = _state.value
        if (current.activeRecording?.id == recording.id && mediaPlayer != null) {
            if (current.isPlaying) pause() else resume()
            return
        }
        startPlayback(recording)
    }

    fun startPlayback(recording: RecordingEntity) {
        releasePlayerOnly()
        val file = File(recording.filePath)
        if (!file.exists()) {
            _state.value = PlaybackState(
                activeRecording = recording,
                error = "Audio file was moved or deleted from local storage.",
            )
            return
        }

        requestAudioFocus()
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build(),
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    progressJob?.cancel()
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            positionMs = it.durationMs,
                        )
                    }
                    abandonAudioFocus()
                }
                setOnErrorListener { _, _, _ ->
                    progressJob?.cancel()
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            error = "Unable to decode this audio file.",
                        )
                    }
                    abandonAudioFocus()
                    true
                }
                prepare()
            }

            val speed = _state.value.playbackSpeed
            applySpeed(mp, speed)
            mp.start()
            mediaPlayer = mp
            _state.value = PlaybackState(
                activeRecording = recording,
                isPlaying = true,
                positionMs = 0L,
                durationMs = mp.duration.toLong().coerceAtLeast(recording.durationMs),
                playbackSpeed = speed,
                error = null,
            )
            startProgressLoop()
        } catch (e: Exception) {
            abandonAudioFocus()
            _state.value = PlaybackState(
                activeRecording = recording,
                error = "Playback failed: ${e.localizedMessage ?: "Unsupported format"}",
            )
        }
    }

    fun pause() {
        try {
            mediaPlayer?.pause()
            progressJob?.cancel()
            _state.update { it.copy(isPlaying = false) }
        } catch (_: Exception) {
            // ignore
        }
    }

    fun resume() {
        val mp = mediaPlayer ?: return
        requestAudioFocus()
        try {
            if (mp.currentPosition >= mp.duration - 150) {
                mp.seekTo(0)
            }
            mp.start()
            _state.update { it.copy(isPlaying = true, error = null) }
            startProgressLoop()
        } catch (_: Exception) {
            // ignore
        }
    }

    fun seekTo(positionMs: Long) {
        val mp = mediaPlayer ?: return
        val clamped = positionMs.coerceIn(0L, mp.duration.toLong().coerceAtLeast(0L))
        try {
            mp.seekTo(clamped.toInt())
            _state.update { it.copy(positionMs = clamped) }
        } catch (_: Exception) {
            // ignore
        }
    }

    fun skipBy(deltaMs: Long) {
        val currentPos = _state.value.positionMs
        seekTo(currentPos + deltaMs)
    }

    fun cycleSpeed() {
        val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val current = _state.value.playbackSpeed
        val nextIdx = (speeds.indexOfFirst { it == current } + 1) % speeds.size
        val next = speeds[nextIdx]
        mediaPlayer?.let { applySpeed(it, next) }
        _state.update { it.copy(playbackSpeed = next) }
    }

    fun stopAndClear() {
        releasePlayerOnly()
        abandonAudioFocus()
        _state.value = PlaybackState(playbackSpeed = _state.value.playbackSpeed)
    }

    fun release() {
        releasePlayerOnly()
        abandonAudioFocus()
    }

    private fun releasePlayerOnly() {
        progressJob?.cancel()
        progressJob = null
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
            // ignore
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
            // ignore
        }
        mediaPlayer = null
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer ?: break
                if (mp.isPlaying) {
                    _state.update {
                        it.copy(positionMs = mp.currentPosition.toLong().coerceAtLeast(0L))
                    }
                }
                delay(150L)
            }
        }
    }

    private fun applySpeed(mp: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val wasPlaying = mp.isPlaying
                mp.playbackParams = PlaybackParams().setSpeed(speed)
                if (!wasPlaying) mp.pause()
            } catch (_: Exception) {
                // ignore on devices rejecting speed changes
            }
        }
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setOnAudioFocusChangeListener { change ->
                    if (change == AudioManager.AUDIOFOCUS_LOSS ||
                        change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                    ) {
                        pause()
                    }
                }
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            focusRequest = null
        }
    }
}

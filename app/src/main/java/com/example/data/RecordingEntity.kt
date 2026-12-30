package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class CallDirection(val label: String) {
    INCOMING("Incoming"),
    OUTGOING("Outgoing"),
    MANUAL("Manual"),
    UNKNOWN("Unknown");

    companion object {
        fun fromNameSafe(raw: String?): CallDirection =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: UNKNOWN
    }
}

enum class RecordingSource(val label: String) {
    MICROPHONE("Mic / Speakerphone"),
    SYSTEM_IMPORT("System Import"),
    VOICE_CALL_SYSTEM("System Call Audio");

    companion object {
        fun fromNameSafe(raw: String?): RecordingSource =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MICROPHONE
    }
}

enum class AudioFormatOption(
    val displayName: String,
    val extension: String,
    val mimeType: String,
    val sampleRate: Int,
    val bitrate: Int,
) {
    M4A_STANDARD(
        displayName = "AAC (.m4a) — Balanced",
        extension = "m4a",
        mimeType = "audio/mp4",
        sampleRate = 44100,
        bitrate = 96000,
    ),
    M4A_VOICE(
        displayName = "AAC (.m4a) — Compact Voice",
        extension = "m4a",
        mimeType = "audio/mp4",
        sampleRate = 24000,
        bitrate = 48000,
    ),
    M4A_HQ(
        displayName = "AAC (.m4a) — High Quality",
        extension = "m4a",
        mimeType = "audio/mp4",
        sampleRate = 48000,
        bitrate = 128000,
    );

    companion object {
        fun fromNameSafe(raw: String?): AudioFormatOption =
            entries.firstOrNull { it.name == raw } ?: M4A_STANDARD
    }
}

enum class RecorderInputSource(
    val label: String,
    val description: String,
) {
    VOICE_RECOGNITION(
        label = "Voice Recognition Mic",
        description = "Cleaner speech pickup with reduced processing; ideal on speakerphone.",
    ),
    VOICE_COMMUNICATION(
        label = "Voice Communication",
        description = "Tuned for voice calls with acoustic echo handling where supported.",
    ),
    MIC(
        label = "Standard Microphone",
        description = "Broadest hardware compatibility across Android 16 devices.",
    );

    companion object {
        fun fromNameSafe(raw: String?): RecorderInputSource =
            entries.firstOrNull { it.name == raw } ?: MIC
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromNameSafe(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

enum class RecordingFilter(val label: String) {
    ALL("All"),
    FAVORITES("Favorites"),
    INCOMING("Incoming"),
    OUTGOING("Outgoing"),
    MIC("Mic"),
    IMPORTED("Imported"),
}

@Entity(
    tableName = "recordings",
    indices = [
        Index(value = ["createdAt"]),
        Index(value = ["sourceSignature"], unique = false),
    ],
)
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val phoneNumber: String = "",
    val contactName: String = "",
    val direction: String = CallDirection.MANUAL.name,
    val sourceType: String = RecordingSource.MICROPHONE.name,
    val filePath: String,
    val mimeType: String = "audio/mp4",
    val durationMs: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false,
    val notes: String = "",
    val isVerifiedAudio: Boolean = true,
    val sourceSignature: String = "",
    val lastBackedUpAt: Long? = null,
) {
    val directionEnum: CallDirection
        get() = CallDirection.fromNameSafe(direction)

    val sourceEnum: RecordingSource
        get() = RecordingSource.fromNameSafe(sourceType)

    val displayCaller: String
        get() = when {
            contactName.isNotBlank() -> contactName
            phoneNumber.isNotBlank() -> phoneNumber
            else -> title
        }
}

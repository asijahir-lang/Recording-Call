package com.example.recording

import com.example.data.CallDirection
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared formatting utilities so every saved call recording includes
 * caller number/name, date, and time in both its display title and filename.
 */
object CallNaming {

    private val PHONE_CANDIDATE_REGEX = Regex("""(\+?\d[\d\s\-()]{4,20}\d)""")
    private val SANITIZE_FILE_REGEX = Regex("""[^A-Za-z0-9+\-_.]""")

    fun formatDisplayTimestamp(epochMs: Long): String {
        val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        return sdf.format(Date(epochMs))
    }

    fun formatFileTimestamp(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
        return sdf.format(Date(epochMs))
    }

    fun extractPhoneNumber(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val trimmed = raw.trim()
        // Ignore pure durations like "00:12" or "1:04:05"
        if (trimmed.matches(Regex("""^\d{1,2}:\d{2}(:\d{2})?$"""))) return ""
        val match = PHONE_CANDIDATE_REGEX.find(trimmed) ?: return ""
        val cleaned = match.value.replace(Regex("""[\s\-()]"""), "")
        val digitCount = cleaned.count { it.isDigit() }
        return if (digitCount >= 5) cleaned else ""
    }

    fun buildCallDisplayTitle(
        userTitle: String,
        phoneNumber: String,
        contactName: String,
        direction: CallDirection,
        timestampMs: Long = System.currentTimeMillis(),
    ): String {
        val custom = userTitle.trim()
        if (custom.isNotBlank() &&
            !custom.equals("Outgoing Call", ignoreCase = true) &&
            !custom.equals("Incoming Call", ignoreCase = true) &&
            !custom.equals("Call Recording", ignoreCase = true) &&
            !custom.equals("Overlay Test", ignoreCase = true)
        ) {
            return custom
        }

        val stamp = formatDisplayTimestamp(timestampMs)
        val cleanPhone = phoneNumber.trim()
        val cleanContact = contactName.trim()

        val callerPart = when {
            cleanContact.isNotBlank() && cleanPhone.isNotBlank() && !cleanContact.equals(cleanPhone, ignoreCase = true) ->
                "$cleanContact ($cleanPhone)"
            cleanPhone.isNotBlank() -> cleanPhone
            cleanContact.isNotBlank() -> cleanContact
            else -> "${direction.label} Call"
        }
        return "$callerPart • $stamp"
    }

    fun buildCallFileBaseName(
        phoneNumber: String,
        contactName: String,
        direction: CallDirection,
        timestampMs: Long = System.currentTimeMillis(),
    ): String {
        val stamp = formatFileTimestamp(timestampMs)
        val dirTag = when (direction) {
            CallDirection.INCOMING -> "IN"
            CallDirection.OUTGOING -> "OUT"
            CallDirection.MANUAL -> "REC"
            CallDirection.UNKNOWN -> "CALL"
        }
        val identifier = phoneNumber.trim()
            .ifBlank { contactName.trim() }
            .ifBlank { direction.label }
            .replace(Regex("""\s+"""), "_")
            .replace(SANITIZE_FILE_REGEX, "")
            .take(28)
            .trim('_')
            .ifBlank { "call" }

        return "${dirTag}_${identifier}_$stamp"
    }
}

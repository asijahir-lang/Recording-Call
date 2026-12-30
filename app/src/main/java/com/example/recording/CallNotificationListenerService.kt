package com.example.recording

import android.app.Notification
import android.app.Person
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveDialerNotificationInfo(
    val packageName: String = "",
    val callerName: String = "",
    val phoneNumber: String = "",
    val isConnected: Boolean = false,
    val isRingingOrDialing: Boolean = false,
    val updatedAtMs: Long = 0L,
)

/**
 * Watches official dialer ongoing call notifications (Google Phone, Xiaomi/HyperOS dialer, etc.)
 * to accurately detect:
 *  1. The exact moment an OUTGOING call transitions from Dialing/Ringing to Answered/Connected
 *     (via Notification chronometer / active call text).
 *  2. The caller's contact name and phone number WITHOUT requiring restricted READ_CALL_LOG.
 */
class CallNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isServiceBound.value = true
        try {
            activeNotifications?.forEach { sbn ->
                processDialerNotification(sbn)
            }
        } catch (_: Exception) {
            // ignore
        }
    }

    override fun onListenerDisconnected() {
        _isServiceBound.value = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        processDialerNotification(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName in DIALER_PACKAGES) {
            val current = _activeCallInfo.value
            if (current.packageName == sbn.packageName) {
                clearActiveCallInfo()
            }
        }
    }

    private fun processDialerNotification(sbn: StatusBarNotification) {
        if (sbn.packageName !in DIALER_PACKAGES) return
        val notif = sbn.notification ?: return
        val extras = notif.extras ?: return

        val isOngoing = sbn.isOngoing || (notif.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val isCallCategory = notif.category == Notification.CATEGORY_CALL
        if (!isOngoing && !isCallCategory) return

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty().trim()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty().trim()

        // Extract person info on Android 9+ / CallStyle on Android 12+
        var personName = ""
        var personPhone = ""
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val callPerson = readCallPerson(notif)
            if (callPerson != null) {
                personName = callPerson.name?.toString().orEmpty().trim()
                val rawUri = callPerson.uri.orEmpty()
                if (rawUri.startsWith("tel:", ignoreCase = true)) {
                    personPhone = Uri.decode(rawUri.substringAfter(':')).trim()
                }
            }
            if (personName.isBlank() && personPhone.isBlank()) {
                val peopleList = readPeopleList(notif)
                peopleList.firstOrNull()?.let { p ->
                    personName = p.name?.toString().orEmpty().trim()
                    val rawUri = p.uri.orEmpty()
                    if (rawUri.startsWith("tel:", ignoreCase = true)) {
                        personPhone = Uri.decode(rawUri.substringAfter(':')).trim()
                    }
                }
            }
        }

        val combinedStatus = listOf(text, subText, bigText)
            .joinToString(" ")
            .lowercase()

        // Ignore missed call / voicemail summaries
        if (combinedStatus.contains("missed call") || combinedStatus.contains("voicemail")) {
            return
        }

        val phoneCandidates = listOf(personPhone, title, text, subText, bigText)
        val extractedPhone = phoneCandidates
            .firstNotNullOfOrNull { candidate ->
                CallNaming.extractPhoneNumber(candidate).takeIf { it.isNotBlank() }
            }
            .orEmpty()

        val nameCandidate = listOf(personName, title)
            .firstOrNull { candidate ->
                candidate.isNotBlank() &&
                    !candidate.equals("Ongoing call", ignoreCase = true) &&
                    !candidate.equals("Phone", ignoreCase = true) &&
                    CallNaming.extractPhoneNumber(candidate).isBlank()
            }
            .orEmpty()

        val showChronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val hasWhen = notif.`when` > 0L

        val isPendingState = PENDING_KEYWORDS.any { combinedStatus.contains(it) }
        val hasTimerText = TIMER_REGEX.containsMatchIn(combinedStatus)
        val hasConnectedKeyword = CONNECTED_KEYWORDS.any { combinedStatus.contains(it) }

        val isConnected = !isPendingState && (
            (showChronometer && hasWhen) ||
                hasTimerText ||
                hasConnectedKeyword
            )

        val prev = _activeCallInfo.value
        val finalPhone = extractedPhone.ifBlank { prev.phoneNumber }
        val finalName = nameCandidate.ifBlank { prev.callerName }

        val info = ActiveDialerNotificationInfo(
            packageName = sbn.packageName,
            callerName = finalName,
            phoneNumber = finalPhone,
            isConnected = isConnected,
            isRingingOrDialing = isPendingState && !isConnected,
            updatedAtMs = System.currentTimeMillis(),
        )
        _activeCallInfo.value = info

        if (isConnected) {
            onCallConnectedListener?.invoke(info)
        }
    }

    @Suppress("DEPRECATION")
    private fun readCallPerson(notif: Notification): Person? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notif.extras?.getParcelable("android.callPerson", Person::class.java)
            } else {
                notif.extras?.getParcelable("android.callPerson") as? Person
            }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun readPeopleList(notif: Notification): List<Person> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return emptyList()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notif.extras?.getParcelableArrayList(Notification.EXTRA_PEOPLE_LIST, Person::class.java)
                    .orEmpty()
            } else {
                notif.extras?.getParcelableArrayList<Person>(Notification.EXTRA_PEOPLE_LIST)
                    .orEmpty()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private val DIALER_PACKAGES = setOf(
            "com.google.android.dialer",
            "com.android.incallui",
            "com.xiaomi.phone",
            "com.android.contacts",
            "com.samsung.android.incallui",
        )

        private val PENDING_KEYWORDS = listOf(
            "dialing", "dialling", "calling", "ringing", "connecting",
            "incoming call", "কল করা", "ডায়াল", "ডায়াল", "রিং",
        )

        private val CONNECTED_KEYWORDS = listOf(
            "ongoing", "active call", "on hold", "in call", "চলমান", "কল চলছে",
        )

        private val TIMER_REGEX = Regex("""\b\d{1,2}:\d{2}(:\d{2})?\b""")

        private val _isServiceBound = MutableStateFlow(false)
        val isServiceBound: StateFlow<Boolean> = _isServiceBound.asStateFlow()

        private val _activeCallInfo = MutableStateFlow(ActiveDialerNotificationInfo())
        val activeCallInfo: StateFlow<ActiveDialerNotificationInfo> = _activeCallInfo.asStateFlow()

        var onCallConnectedListener: ((ActiveDialerNotificationInfo) -> Unit)? = null

        fun clearActiveCallInfo() {
            _activeCallInfo.value = ActiveDialerNotificationInfo()
        }

        fun isNotificationAccessEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ).orEmpty()
            if (flat.isBlank()) return false
            val target = ComponentName(context, CallNotificationListenerService::class.java)
            return flat.split(':').any { entry ->
                val cn = ComponentName.unflattenFromString(entry)
                cn == target
            }
        }

        fun buildSettingsIntent(context: Context): Intent {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                    putExtra(
                        Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        ComponentName(context, CallNotificationListenerService::class.java).flattenToString(),
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }
    }
}

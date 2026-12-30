package com.example.recording

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.SmartCallRecorderApp
import com.example.data.CallDirection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Monitors incoming and outgoing cellular calls when READ_PHONE_STATE is granted.
 *
 * State tracking:
 * - RINGING -> OFFHOOK  => CallDirection.INCOMING
 * - IDLE -> OFFHOOK     => CallDirection.OUTGOING
 * - Any -> IDLE         => Call ended (auto-stops call-started recording & hides floating pill)
 *
 * When the user enables Floating Call Button (SYSTEM_ALERT_WINDOW), launches CallOverlayService
 * showing a draggable live-timer button over the call screen. When Auto-Start is enabled and
 * Android 15/16 permits it via the visible overlay window, recording begins automatically;
 * otherwise the floating button and high-priority notification allow instant one-tap start.
 */
class CallStateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val rawNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER).orEmpty()

        val prefs = context.getSharedPreferences(PREFS_CALL_STATE, Context.MODE_PRIVATE)
        val previousState = prefs.getString(KEY_LAST_STATE, TelephonyManager.EXTRA_STATE_IDLE)
        val storedNumber = prefs.getString(KEY_LAST_NUMBER, "").orEmpty()
        val effectiveNumber = rawNumber.ifBlank { storedNumber }

        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                prefs.edit()
                    .putString(KEY_LAST_STATE, state)
                    .putString(KEY_DIRECTION, CallDirection.INCOMING.name)
                    .putString(KEY_LAST_NUMBER, effectiveNumber)
                    .apply()
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                val direction = resolveCallDirection(previousState)
                prefs.edit()
                    .putString(KEY_LAST_STATE, state)
                    .putString(KEY_DIRECTION, direction.name)
                    .putString(KEY_LAST_NUMBER, effectiveNumber)
                    .apply()
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                prefs.edit()
                    .putString(KEY_LAST_STATE, state)
                    .remove(KEY_DIRECTION)
                    .remove(KEY_LAST_NUMBER)
                    .apply()
            }
        }

        val resolvedDirection = CallDirection.fromNameSafe(
            prefs.getString(KEY_DIRECTION, CallDirection.MANUAL.name),
        )

        val pendingResult = goAsync()
        val app = context.applicationContext as? SmartCallRecorderApp
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                val settings = app?.container?.settingsRepository?.getSnapshot() ?: return@launch
                val canOverlay = Settings.canDrawOverlays(context)
                val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                } else {
                    true
                }

                val notifInfo = CallNotificationListenerService.activeCallInfo.value
                val callerPhone = effectiveNumber.ifBlank { notifInfo.phoneNumber }
                val callerName = notifInfo.callerName
                val hasNotifAccess = CallNotificationListenerService.isNotificationAccessEnabled(context)

                when (state) {
                    TelephonyManager.EXTRA_STATE_RINGING -> {
                        if (settings.floatingOverlayEnabled && canOverlay) {
                            CallOverlayService.show(
                                context = context,
                                direction = CallDirection.INCOMING,
                                phoneNumber = callerPhone,
                                contactName = callerName,
                                autoStart = false,
                                waitingForAnswer = true,
                                previewMode = false,
                            )
                        }
                        if (settings.callPromptNotificationEnabled && notifOk) {
                            postCallPromptNotification(context, CallDirection.INCOMING)
                        }
                    }

                    TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                        val isIncomingAnswered = resolvedDirection == CallDirection.INCOMING
                        val shouldStartNow = when {
                            !settings.autoRecordAttemptEnabled -> false
                            isIncomingAnswered -> true
                            !settings.waitForCallAnswer -> true
                            notifInfo.isConnected -> true
                            else -> false
                        }

                        if (settings.floatingOverlayEnabled && canOverlay) {
                            val waitingLabel = if (!isIncomingAnswered && settings.waitForCallAnswer && !hasNotifAccess) {
                                "TAP WHEN ANSWERED"
                            } else {
                                "WAITING ANSWER..."
                            }
                            CallOverlayService.show(
                                context = context,
                                direction = resolvedDirection,
                                phoneNumber = callerPhone,
                                contactName = callerName,
                                autoStart = shouldStartNow,
                                waitingForAnswer = !shouldStartNow,
                                waitingLabel = waitingLabel,
                                previewMode = false,
                            )
                        } else if (shouldStartNow) {
                            try {
                                CallRecordingService.start(
                                    context = context,
                                    title = "",
                                    phone = callerPhone,
                                    contact = callerName,
                                    direction = resolvedDirection,
                                    inputSource = settings.inputSource,
                                    format = settings.audioFormat,
                                    autoStarted = true,
                                )
                            } catch (_: Exception) {
                                // Android 14-16 background FGS restriction; fall back to notification prompt
                            }
                        }

                        if (settings.callPromptNotificationEnabled && notifOk &&
                            !CallRecordingService.state.value.isRecording
                        ) {
                            postCallPromptNotification(context, resolvedDirection)
                        }
                    }

                    TelephonyManager.EXTRA_STATE_IDLE -> {
                        if (settings.autoStopOnCallEnd) {
                            CallRecordingService.stopIfAutoStarted(context)
                        }
                        CallOverlayService.hide(context)
                        CallNotificationListenerService.clearActiveCallInfo()
                        cancelNotification(context, NOTIF_CALL_PROMPT)
                        if (settings.callPromptNotificationEnabled && notifOk &&
                            !settings.syncFolderUri.isNullOrBlank()
                        ) {
                            postCallEndedSyncNotification(context)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postCallPromptNotification(context: Context, direction: CallDirection) {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_NAV_TARGET, MainActivity.NAV_RECORD)
        }
        val pi = PendingIntent.getActivity(
            context,
            201,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(context, SmartCallRecorderApp.CHANNEL_CALL_PROMPT)
            .setSmallIcon(android.R.drawable.ic_menu_call)
            .setContentTitle("${direction.label} call detected — Record ready")
            .setContentText(context.getString(R.string.call_prompt_body))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.call_prompt_body)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_CALL_PROMPT, notif)
    }

    private fun postCallEndedSyncNotification(context: Context) {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_NAV_TARGET, MainActivity.NAV_BACKUP)
        }
        val pi = PendingIntent.getActivity(
            context,
            202,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(context, SmartCallRecorderApp.CHANNEL_CALL_PROMPT)
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentTitle(context.getString(R.string.call_ended_sync_title))
            .setContentText(context.getString(R.string.call_ended_sync_body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_CALL_ENDED, notif)
    }

    private fun cancelNotification(context: Context, id: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(id)
    }

    companion object {
        private const val PREFS_CALL_STATE = "call_state_tracker"
        private const val KEY_LAST_STATE = "last_state"
        private const val KEY_DIRECTION = "last_direction"
        private const val KEY_LAST_NUMBER = "last_number"
        private const val NOTIF_CALL_PROMPT = 4201
        private const val NOTIF_CALL_ENDED = 4202

        fun resolveCallDirection(previousState: String?): CallDirection {
            return if (previousState == TelephonyManager.EXTRA_STATE_RINGING) {
                CallDirection.INCOMING
            } else {
                CallDirection.OUTGOING
            }
        }
    }
}

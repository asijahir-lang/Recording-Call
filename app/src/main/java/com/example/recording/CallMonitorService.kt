package com.example.recording

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.SmartCallRecorderApp
import com.example.data.CallDirection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Keeps an active, reliable call-state listener alive while the user has enabled
 * Call Monitor on HyperOS 3 / Android 16 (where manifest BroadcastReceivers are often
 * throttled or prevented from calling startService() in the background).
 *
 * When a call rings or connects (INCOMING or OUTGOING), it immediately displays the
 * floating live-timer call button right above the dialer's bottom controls and triggers
 * auto-start recording when permitted.
 */
class CallMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var telephonyManager: TelephonyManager? = null
    private var telephonyCallback: Any? = null
    @Suppress("DEPRECATION")
    private var legacyListener: PhoneStateListener? = null
    private var lastCallState: Int = TelephonyManager.CALL_STATE_IDLE
    private var lastDirection: CallDirection = CallDirection.OUTGOING
    private var autoTriggeredForCurrentCall: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        CallNotificationListenerService.onCallConnectedListener = { info ->
            handleDialerCallConnected(info)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            unregisterListener()
            _isRunning.value = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val notif = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notif)
            }
        } catch (_: Exception) {
            _isRunning.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        registerListener()
        _isRunning.value = true
        return START_STICKY
    }

    private fun registerListener() {
        val tm = telephonyManager ?: return
        val hasPhoneState = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) return

        unregisterListener()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    handleCallState(state)
                }
            }
            try {
                tm.registerTelephonyCallback(mainExecutor, callback)
                telephonyCallback = callback
            } catch (_: Exception) {
                // ignore
            }
        } else {
            @Suppress("DEPRECATION")
            val listener = object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    handleCallState(state)
                }
            }
            try {
                @Suppress("DEPRECATION")
                tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                legacyListener = listener
            } catch (_: Exception) {
                // ignore
            }
        }
    }

    private fun unregisterListener() {
        val tm = telephonyManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (telephonyCallback as? TelephonyCallback)?.let {
                try {
                    tm.unregisterTelephonyCallback(it)
                } catch (_: Exception) {
                    // ignore
                }
            }
            telephonyCallback = null
        } else {
            @Suppress("DEPRECATION")
            legacyListener?.let {
                try {
                    tm.listen(it, PhoneStateListener.LISTEN_NONE)
                } catch (_: Exception) {
                    // ignore
                }
            }
            legacyListener = null
        }
    }

    private fun handleDialerCallConnected(info: ActiveDialerNotificationInfo) {
        if (lastCallState != TelephonyManager.CALL_STATE_OFFHOOK) return
        if (autoTriggeredForCurrentCall) return
        if (CallRecordingService.state.value.isRecording) return

        val app = applicationContext as? SmartCallRecorderApp ?: return
        scope.launch {
            val settings = app.container.settingsRepository.getSnapshot()
            if (!settings.autoRecordAttemptEnabled) return@launch
            autoTriggeredForCurrentCall = true
            val canOverlay = Settings.canDrawOverlays(this@CallMonitorService)
            triggerRecordingStart(
                direction = lastDirection,
                phoneNumber = info.phoneNumber,
                contactName = info.callerName,
                settings = settings,
                canOverlay = canOverlay,
            )
        }
    }

    private fun handleCallState(state: Int) {
        if (state == lastCallState) return
        val prev = lastCallState
        lastCallState = state

        val app = applicationContext as? SmartCallRecorderApp ?: return
        scope.launch {
            val settings = app.container.settingsRepository.getSnapshot()
            val canOverlay = Settings.canDrawOverlays(this@CallMonitorService)
            val notifInfo = CallNotificationListenerService.activeCallInfo.value
            val hasNotifAccess = CallNotificationListenerService.isNotificationAccessEnabled(this@CallMonitorService)

            when (state) {
                TelephonyManager.CALL_STATE_RINGING -> {
                    lastDirection = CallDirection.INCOMING
                    autoTriggeredForCurrentCall = false
                    if (settings.floatingOverlayEnabled && canOverlay) {
                        CallOverlayService.show(
                            context = this@CallMonitorService,
                            direction = CallDirection.INCOMING,
                            phoneNumber = notifInfo.phoneNumber,
                            contactName = notifInfo.callerName,
                            autoStart = false,
                            waitingForAnswer = true,
                            previewMode = false,
                        )
                    }
                }

                TelephonyManager.CALL_STATE_OFFHOOK -> {
                    val isIncomingAnswered = prev == TelephonyManager.CALL_STATE_RINGING
                    lastDirection = if (isIncomingAnswered) {
                        CallDirection.INCOMING
                    } else {
                        CallDirection.OUTGOING
                    }

                    // INCOMING answered (RINGING -> OFFHOOK) starts immediately.
                    // OUTGOING waits until dialer notification confirms the remote party answered
                    // whenever waitForCallAnswer is enabled.
                    val shouldStartNow = when {
                        !settings.autoRecordAttemptEnabled -> false
                        isIncomingAnswered -> true
                        !settings.waitForCallAnswer -> true
                        notifInfo.isConnected -> true
                        else -> false
                    }

                    if (shouldStartNow && !autoTriggeredForCurrentCall) {
                        autoTriggeredForCurrentCall = true
                        triggerRecordingStart(
                            direction = lastDirection,
                            phoneNumber = notifInfo.phoneNumber,
                            contactName = notifInfo.callerName,
                            settings = settings,
                            canOverlay = canOverlay,
                        )
                    } else if (settings.floatingOverlayEnabled && canOverlay) {
                        val waitingLabel = if (!isIncomingAnswered && settings.waitForCallAnswer && !hasNotifAccess) {
                            "TAP WHEN ANSWERED"
                        } else {
                            "WAITING ANSWER..."
                        }
                        CallOverlayService.show(
                            context = this@CallMonitorService,
                            direction = lastDirection,
                            phoneNumber = notifInfo.phoneNumber,
                            contactName = notifInfo.callerName,
                            autoStart = false,
                            waitingForAnswer = true,
                            waitingLabel = waitingLabel,
                            previewMode = false,
                        )
                    }
                }

                TelephonyManager.CALL_STATE_IDLE -> {
                    autoTriggeredForCurrentCall = false
                    if (settings.autoStopOnCallEnd) {
                        CallRecordingService.stopIfAutoStarted(this@CallMonitorService)
                    }
                    CallOverlayService.hide(this@CallMonitorService)
                    CallNotificationListenerService.clearActiveCallInfo()
                }
            }
        }
    }

    private fun triggerRecordingStart(
        direction: CallDirection,
        phoneNumber: String,
        contactName: String,
        settings: com.example.data.AppSettings,
        canOverlay: Boolean,
    ) {
        if (settings.floatingOverlayEnabled && canOverlay) {
            CallOverlayService.show(
                context = this@CallMonitorService,
                direction = direction,
                phoneNumber = phoneNumber,
                contactName = contactName,
                autoStart = true,
                waitingForAnswer = false,
                previewMode = false,
            )
        } else {
            try {
                CallRecordingService.start(
                    context = this@CallMonitorService,
                    title = "",
                    phone = phoneNumber,
                    contact = contactName,
                    direction = direction,
                    inputSource = settings.inputSource,
                    format = settings.audioFormat,
                    autoStarted = true,
                )
            } catch (_: Exception) {
                // Android 15/16 requires visible overlay window or activity tap
            }
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_NAV_TARGET, MainActivity.NAV_RECORD)
        }
        val contentPi = PendingIntent.getActivity(
            this,
            301,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, CallMonitorService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            302,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, SmartCallRecorderApp.CHANNEL_CALL_MONITOR)
            .setSmallIcon(android.R.drawable.ic_menu_call)
            .setContentTitle("Call Monitor Active")
            .setContentText("Ready to show timer button & record incoming/outgoing calls.")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(contentPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    override fun onDestroy() {
        unregisterListener()
        _isRunning.value = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 4301
        const val ACTION_START = "com.example.recording.MONITOR_START"
        const val ACTION_STOP = "com.example.recording.MONITOR_STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context): Boolean {
            return try {
                val intent = Intent(context, CallMonitorService::class.java).apply {
                    action = ACTION_START
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (_: Exception) {
                false
            }
        }

        fun stop(context: Context) {
            try {
                context.startService(
                    Intent(context, CallMonitorService::class.java).apply {
                        action = ACTION_STOP
                    },
                )
            } catch (_: Exception) {
                // ignore
            }
        }
    }
}

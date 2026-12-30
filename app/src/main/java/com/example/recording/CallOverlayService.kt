package com.example.recording

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.SmartCallRecorderApp
import com.example.data.CallDirection
import com.example.ui.FormatUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Displays a draggable floating call-control pill button over the phone call screen
 * (requires explicit user-granted SYSTEM_ALERT_WINDOW permission).
 *
 * Shows a live recording status dot + elapsed timer (`MM:SS` / `HH:MM:SS`) so the user can
 * see how many minutes have been recorded, start/stop/pause with one tap, or open the app.
 *
 * When auto-start is requested on Android 15/16, it waits until this overlay window is
 * visibly attached (satisfying Android 15+ background FGS exemption where supported) and
 * wraps the start attempt safely without crashing.
 */
class CallOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var overlayView: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var statusDot: View? = null
    private var timerText: TextView? = null
    private var actionLabel: TextView? = null
    private var pauseButton: TextView? = null

    private var observerJob: Job? = null
    private var callDirection: CallDirection = CallDirection.MANUAL
    private var callNumber: String = ""
    private var callContact: String = ""
    private var waitingForAnswer: Boolean = false
    private var waitingLabel: String = "WAITING ANSWER..."
    private var isPreviewMode: Boolean = false
    private var autoStartAttemptedForCall: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                removeOverlay()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SHOW -> {
                if (!Settings.canDrawOverlays(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                callDirection = CallDirection.fromNameSafe(intent.getStringExtra(EXTRA_DIRECTION))
                val incomingPhone = intent.getStringExtra(EXTRA_PHONE).orEmpty()
                val incomingContact = intent.getStringExtra(EXTRA_CONTACT).orEmpty()
                if (incomingPhone.isNotBlank()) callNumber = incomingPhone
                if (incomingContact.isNotBlank()) callContact = incomingContact
                waitingForAnswer = intent.getBooleanExtra(EXTRA_WAITING_FOR_ANSWER, false)
                waitingLabel = intent.getStringExtra(EXTRA_WAITING_LABEL)?.takeIf { it.isNotBlank() }
                    ?: "WAITING ANSWER..."
                isPreviewMode = intent.getBooleanExtra(EXTRA_PREVIEW_MODE, false)
                val shouldAutoStart = intent.getBooleanExtra(EXTRA_AUTO_START, false)

                ensureOverlayAttached()
                observeRecordingState()

                if (shouldAutoStart && !autoStartAttemptedForCall && !CallRecordingService.state.value.isRecording) {
                    autoStartAttemptedForCall = true
                    overlayView?.postDelayed({
                        tryAutoStartRecording()
                    }, 220L)
                }
            }
        }
        return START_NOT_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureOverlayAttached() {
        if (overlayView != null) {
            renderState(CallRecordingService.state.value)
            return
        }

        val dp = { value: Int ->
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value.toFloat(),
                resources.displayMetrics,
            ).toInt()
        }

        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(8), dp(8))
            elevation = dp(8).toFloat()
            background = buildPillBackground(COLOR_IDLE_BG)
        }

        val dot = View(this).apply {
            val size = dp(10)
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginEnd = dp(8)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
        }
        statusDot = dot

        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginEnd = dp(10)
            }
        }

        val timerTv = TextView(this).apply {
            text = "00:00"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            includeFontPadding = false
        }
        timerText = timerTv

        val labelTv = TextView(this).apply {
            text = if (isPreviewMode) "REC PREVIEW" else "TAP TO REC"
            setTextColor(Color.parseColor("#E3ECEB"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            includeFontPadding = false
        }
        actionLabel = labelTv

        textColumn.addView(timerTv)
        textColumn.addView(labelTv)

        val pauseBtn = TextView(this).apply {
            text = "II"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            visibility = View.GONE
            minWidth = dp(36)
            minHeight = dp(36)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#33FFFFFF"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                marginEnd = dp(4)
            }
            setOnClickListener {
                val st = CallRecordingService.state.value
                if (st.isRecording) {
                    if (st.isPaused) CallRecordingService.resume(this@CallOverlayService)
                    else CallRecordingService.pause(this@CallOverlayService)
                }
            }
        }
        pauseButton = pauseBtn

        val closeBtn = TextView(this).apply {
            text = "×"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            minWidth = dp(36)
            minHeight = dp(36)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#26FFFFFF"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            setOnClickListener {
                removeOverlay()
                stopSelf()
            }
        }

        pill.addView(dot)
        pill.addView(textColumn)
        pill.addView(pauseBtn)
        pill.addView(closeBtn)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // Sits directly above Google Phone's Keypad | Mute | Speaker | More control panel
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dp(188)
        }

        // Draggable pill with clean tap detection
        var initialX = 0
        var initialY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        var moved = false
        val dragThreshold = dp(8)

        pill.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchStartX).toInt()
                    val dy = (touchStartY - event.rawY).toInt()
                    if (abs(dx) > dragThreshold || abs(dy) > dragThreshold) {
                        moved = true
                        params.x = initialX + dx
                        params.y = (initialY + dy).coerceAtLeast(dp(48))
                        try {
                            windowManager?.updateViewLayout(pill, params)
                        } catch (_: Exception) {
                            // ignore
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        onPillPrimaryTap()
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager?.addView(pill, params)
            overlayView = pill
            layoutParams = params
            _isVisible.value = true
            renderState(CallRecordingService.state.value)
        } catch (_: Exception) {
            _isVisible.value = false
            stopSelf()
        }
    }

    private fun onPillPrimaryTap() {
        val state = CallRecordingService.state.value
        if (state.isRecording) {
            CallRecordingService.stop(this)
            return
        }

        val micOk = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!micOk) {
            openRecorderScreen()
            return
        }

        scope.launch {
            val settings = (application as SmartCallRecorderApp).container.settingsRepository.getSnapshot()
            val notifInfo = CallNotificationListenerService.activeCallInfo.value
            try {
                CallRecordingService.start(
                    context = this@CallOverlayService,
                    title = "",
                    phone = callNumber.ifBlank { notifInfo.phoneNumber },
                    contact = callContact.ifBlank { notifInfo.callerName },
                    direction = callDirection,
                    inputSource = settings.inputSource,
                    format = settings.audioFormat,
                    autoStarted = !isPreviewMode,
                )
            } catch (_: Exception) {
                openRecorderScreen()
            }
        }
    }

    private fun tryAutoStartRecording() {
        val micOk = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!micOk) return

        scope.launch {
            val settings = (application as SmartCallRecorderApp).container.settingsRepository.getSnapshot()
            if (!settings.autoRecordAttemptEnabled) return@launch
            val notifInfo = CallNotificationListenerService.activeCallInfo.value
            try {
                CallRecordingService.start(
                    context = this@CallOverlayService,
                    title = "",
                    phone = callNumber.ifBlank { notifInfo.phoneNumber },
                    contact = callContact.ifBlank { notifInfo.callerName },
                    direction = callDirection,
                    inputSource = settings.inputSource,
                    format = settings.audioFormat,
                    autoStarted = true,
                )
            } catch (_: Exception) {
                actionLabel?.text = "TAP TO START"
            }
        }
    }

    private fun openRecorderScreen() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_NAV_TARGET, MainActivity.NAV_RECORD)
        }
        startActivity(intent)
    }

    private fun observeRecordingState() {
        observerJob?.cancel()
        observerJob = scope.launch {
            CallRecordingService.state.collect { state ->
                renderState(state)
            }
        }
    }

    private fun renderState(state: ActiveRecordingState) {
        val pill = overlayView ?: return
        timerText?.text = FormatUtils.formatDuration(state.elapsedMs)
        when {
            state.isRecording && !state.isPaused -> {
                pill.background = buildPillBackground(COLOR_RECORDING_BG)
                actionLabel?.text = when {
                    state.isClientSilenced -> "OS MUTED MIC • SPEAKER ON"
                    !state.hasAudioSignal && state.elapsedMs >= 2500L -> "NO AUDIO • USE SPEAKER"
                    else -> "${callDirection.label.uppercase()} • TAP STOP"
                }
                pauseButton?.text = "II"
                pauseButton?.visibility = View.VISIBLE
                (statusDot?.background as? GradientDrawable)?.setColor(Color.WHITE)
            }
            state.isRecording && state.isPaused -> {
                pill.background = buildPillBackground(COLOR_PAUSED_BG)
                actionLabel?.text = "PAUSED • TAP STOP"
                pauseButton?.text = "▶"
                pauseButton?.visibility = View.VISIBLE
                (statusDot?.background as? GradientDrawable)?.setColor(Color.parseColor("#FFF4D4"))
            }
            else -> {
                pill.background = buildPillBackground(COLOR_IDLE_BG)
                actionLabel?.text = when {
                    isPreviewMode -> "TAP TO TEST REC"
                    waitingForAnswer -> waitingLabel
                    else -> "TAP TO REC"
                }
                pauseButton?.visibility = View.GONE
                (statusDot?.background as? GradientDrawable)?.setColor(Color.parseColor("#F26468"))
            }
        }
    }

    private fun buildPillBackground(color: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                999f,
                resources.displayMetrics,
            )
            setColor(color)
            setStroke(
                TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1.5f, resources.displayMetrics).toInt(),
                Color.parseColor("#55FFFFFF"),
            )
        }

    private fun buildCallTitle(): String {
        val prefix = when (callDirection) {
            CallDirection.INCOMING -> "Incoming Call"
            CallDirection.OUTGOING -> "Outgoing Call"
            else -> if (isPreviewMode) "Overlay Test" else "Call Recording"
        }
        return if (callNumber.isNotBlank()) "$prefix $callNumber" else prefix
    }

    private fun removeOverlay() {
        observerJob?.cancel()
        observerJob = null
        overlayView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
                // ignore
            }
        }
        overlayView = null
        layoutParams = null
        autoStartAttemptedForCall = false
        _isVisible.value = false
    }

    override fun onDestroy() {
        removeOverlay()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private val COLOR_IDLE_BG = Color.parseColor("#E60F4C5C")
        private val COLOR_RECORDING_BG = Color.parseColor("#F0D64045")
        private val COLOR_PAUSED_BG = Color.parseColor("#F0D9822B")

        const val ACTION_SHOW = "com.example.recording.OVERLAY_SHOW"
        const val ACTION_HIDE = "com.example.recording.OVERLAY_HIDE"
        const val EXTRA_DIRECTION = "extra_direction"
        const val EXTRA_PHONE = "extra_phone"
        const val EXTRA_CONTACT = "extra_contact"
        const val EXTRA_AUTO_START = "extra_auto_start"
        const val EXTRA_WAITING_FOR_ANSWER = "extra_waiting_for_answer"
        const val EXTRA_WAITING_LABEL = "extra_waiting_label"
        const val EXTRA_PREVIEW_MODE = "extra_preview_mode"

        private val _isVisible = MutableStateFlow(false)
        val isVisible: StateFlow<Boolean> = _isVisible.asStateFlow()

        fun show(
            context: Context,
            direction: CallDirection,
            phoneNumber: String = "",
            contactName: String = "",
            autoStart: Boolean = false,
            waitingForAnswer: Boolean = false,
            waitingLabel: String = "WAITING ANSWER...",
            previewMode: Boolean = false,
        ) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, CallOverlayService::class.java).apply {
                action = ACTION_SHOW
                putExtra(EXTRA_DIRECTION, direction.name)
                putExtra(EXTRA_PHONE, phoneNumber)
                putExtra(EXTRA_CONTACT, contactName)
                putExtra(EXTRA_AUTO_START, autoStart)
                putExtra(EXTRA_WAITING_FOR_ANSWER, waitingForAnswer)
                putExtra(EXTRA_WAITING_LABEL, waitingLabel)
                putExtra(EXTRA_PREVIEW_MODE, previewMode)
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
                // Background start blocked by HyperOS/Android restriction; keep CallMonitorService active
            }
        }

        fun hide(context: Context) {
            try {
                val intent = Intent(context, CallOverlayService::class.java).apply {
                    action = ACTION_HIDE
                }
                context.startService(intent)
            } catch (_: Exception) {
                // ignore
            }
        }
    }
}

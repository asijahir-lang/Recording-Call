package com.example.compatibility

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.core.content.ContextCompat
import java.io.File

enum class CapabilityLevel {
    SUPPORTED,
    LIMITED,
    BLOCKED,
}

data class CapabilityItem(
    val id: String,
    val title: String,
    val status: CapabilityLevel,
    val detail: String,
)

data class DeviceCompatibilityReport(
    val checkedAtMs: Long,
    val manufacturer: String,
    val model: String,
    val deviceCode: String,
    val androidRelease: String,
    val sdkInt: Int,
    val hyperOsVersion: String?,
    val miuiVersion: String?,
    val regionCode: String?,
    val isXiaomiDevice: Boolean,
    val isRedmiNote15Candidate: Boolean,
    val hasCaptureAudioOutput: Boolean,
    val isDefaultDialer: Boolean,
    val hasXiaomiDialer: Boolean,
    val hasXiaomiRecorder: Boolean,
    val hasGoogleDialer: Boolean,
    val recordAudioGranted: Boolean,
    val phoneStateGranted: Boolean,
    val contactsGranted: Boolean,
    val callLogGranted: Boolean,
    val notificationsGranted: Boolean,
    val overlayGranted: Boolean,
    val directVoiceCallProbeResult: String,
    val directVoiceCallAvailable: Boolean,
    val micCaptureAvailable: Boolean,
    val recommendedModeTitle: String,
    val recommendedModeDetail: String,
    val items: List<CapabilityItem>,
)

class DeviceCompatibilityProbe(private val context: Context) {

    fun inspect(runActiveAudioProbe: Boolean = false): DeviceCompatibilityReport {
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        val device = Build.DEVICE.orEmpty()
        val androidRelease = Build.VERSION.RELEASE.orEmpty()
        val sdkInt = Build.VERSION.SDK_INT

        val hyperOsVersion = readSystemProperty("ro.mi.os.version.name")
            ?: readSystemProperty("ro.mi.os.version.incremental")
        val miuiVersion = readSystemProperty("ro.miui.ui.version.name")
        val regionCode = readSystemProperty("ro.miui.region")
            ?: readSystemProperty("ro.product.locale.region")

        val isXiaomi = manufacturer.contains("xiaomi", ignoreCase = true) ||
            manufacturer.contains("redmi", ignoreCase = true) ||
            manufacturer.contains("poco", ignoreCase = true) ||
            !hyperOsVersion.isNullOrBlank() ||
            !miuiVersion.isNullOrBlank()

        val isRedmiNote15 = model.contains("note 15", ignoreCase = true) ||
            model.contains("250", ignoreCase = true) && isXiaomi

        val hasCaptureAudioOutput = ContextCompat.checkSelfPermission(
            context,
            "android.permission.CAPTURE_AUDIO_OUTPUT",
        ) == PackageManager.PERMISSION_GRANTED

        val isDefaultDialer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) == true
        } else {
            false
        }

        val hasXiaomiDialer = isPackageInstalled("com.android.incallui") ||
            isPackageInstalled("com.xiaomi.phone")
        val hasXiaomiRecorder = isPackageInstalled("com.miui.soundrecorder")
        val hasGoogleDialer = isPackageInstalled("com.google.android.dialer")

        val recordAudioGranted = hasPermission(Manifest.permission.RECORD_AUDIO)
        val phoneStateGranted = hasPermission(Manifest.permission.READ_PHONE_STATE)
        val contactsGranted = hasPermission(Manifest.permission.READ_CONTACTS)
        val callLogGranted = hasPermission(Manifest.permission.READ_CALL_LOG)
        val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        val overlayGranted = android.provider.Settings.canDrawOverlays(context)

        val directProbeResult: String
        val directVoiceCallAvailable: Boolean
        val micCaptureAvailable: Boolean

        if (runActiveAudioProbe && recordAudioGranted) {
            val voiceCallTest = probeMediaRecorderSource(MediaRecorder.AudioSource.VOICE_CALL)
            directVoiceCallAvailable = voiceCallTest.first && hasCaptureAudioOutput
            directProbeResult = if (hasCaptureAudioOutput && voiceCallTest.first) {
                "Verified: VOICE_CALL audio source started successfully."
            } else if (!hasCaptureAudioOutput) {
                "Blocked by OS: CAPTURE_AUDIO_OUTPUT is restricted to system/privileged apps on Android $androidRelease."
            } else {
                "Unavailable: ${voiceCallTest.second}"
            }

            val micTest = probeMediaRecorderSource(MediaRecorder.AudioSource.MIC)
            micCaptureAvailable = micTest.first
        } else if (!recordAudioGranted) {
            directVoiceCallAvailable = false
            directProbeResult = "Grant Microphone permission to run the live hardware audio probe. Note: CAPTURE_AUDIO_OUTPUT is not granted (${if (hasCaptureAudioOutput) "granted" else "denied"})."
            micCaptureAvailable = false
        } else {
            directVoiceCallAvailable = false
            directProbeResult = if (hasCaptureAudioOutput) {
                "Privileged permission detected — tap Run Live Probe to verify VOICE_CALL capture."
            } else {
                "Restricted: Third-party apps on Android $androidRelease cannot hold CAPTURE_AUDIO_OUTPUT."
            }
            micCaptureAvailable = recordAudioGranted
        }

        val items = buildList {
            add(
                CapabilityItem(
                    id = "direct_cellular",
                    title = "Direct 2-Way Cellular Call Capture",
                    status = if (directVoiceCallAvailable) CapabilityLevel.SUPPORTED else CapabilityLevel.BLOCKED,
                    detail = if (directVoiceCallAvailable) {
                        "System privileged permission granted and VOICE_CALL probe succeeded."
                    } else {
                        "Android $androidRelease (API $sdkInt) restricts AudioSource.VOICE_CALL / VOICE_DOWNLINK / VOICE_UPLINK to OEM-signed system apps holding CAPTURE_AUDIO_OUTPUT."
                    },
                ),
            )
            add(
                CapabilityItem(
                    id = "hyperos_dialer",
                    title = "HyperOS / System Dialer Folder Sync",
                    status = when {
                        hasXiaomiDialer && hasXiaomiRecorder -> CapabilityLevel.SUPPORTED
                        hasGoogleDialer -> CapabilityLevel.LIMITED
                        else -> CapabilityLevel.LIMITED
                    },
                    detail = when {
                        hasXiaomiDialer -> "Xiaomi system dialer packages detected. Enable built-in Call Recording for all numbers, then link the MIUI/sound_recorder/call_rec folder in Backup & Sync."
                        hasGoogleDialer -> "Google Phone detected. Native recording is region-dependent and plays an audible announcement where enabled; EEA builds disable it completely."
                        else -> "Link any call recording output folder via Storage Access Framework to auto-index all incoming & outgoing call audio."
                    },
                ),
            )
            add(
                CapabilityItem(
                    id = "manual_mic",
                    title = "Manual Foreground Mic / Speakerphone",
                    status = if (recordAudioGranted) CapabilityLevel.SUPPORTED else CapabilityLevel.LIMITED,
                    detail = if (recordAudioGranted) {
                        "Ready. Captures clear local audio using a compliant microphone foreground service. Use speakerphone during calls for two-way acoustic pickup."
                    } else {
                        "Requires Microphone runtime permission. Saves locally as AAC (.m4a)."
                    },
                ),
            )
            add(
                CapabilityItem(
                    id = "auto_call_prompt",
                    title = "Auto-Start & Call-State Detection",
                    status = if (phoneStateGranted) CapabilityLevel.SUPPORTED else CapabilityLevel.LIMITED,
                    detail = if (phoneStateGranted) {
                        "Tracks incoming (RINGING→OFFHOOK) & outgoing (IDLE→OFFHOOK) calls, triggers auto-start when enabled, and auto-stops when the call ends."
                    } else {
                        "Grant Phone State permission to auto-detect incoming and outgoing calls."
                    },
                ),
            )
            add(
                CapabilityItem(
                    id = "floating_overlay",
                    title = "Floating Call-Screen Timer Button",
                    status = if (overlayGranted) CapabilityLevel.SUPPORTED else CapabilityLevel.LIMITED,
                    detail = if (overlayGranted) {
                        "Display-over-apps granted. A draggable recording button with live MM:SS timer appears during calls."
                    } else {
                        "Enable Display Over Other Apps to show a draggable recording button with live timer on top of the call screen."
                    },
                ),
            )
            add(
                CapabilityItem(
                    id = "caller_metadata",
                    title = "Caller Number & Contact Enrichment",
                    status = when {
                        callLogGranted && contactsGranted -> CapabilityLevel.SUPPORTED
                        callLogGranted || contactsGranted -> CapabilityLevel.LIMITED
                        else -> CapabilityLevel.LIMITED
                    },
                    detail = "Contacts: ${if (contactsGranted) "Granted" else "Not granted"} • Call Log: ${if (callLogGranted) "Granted" else "Optional (sideloaded APKs)"}. Used locally only to label recordings.",
                ),
            )
            add(
                CapabilityItem(
                    id = "consent_policy",
                    title = "Security & Consent Compliance",
                    status = CapabilityLevel.SUPPORTED,
                    detail = "No AccessibilityService workarounds, no hidden recording, and no bypassing Android 16 security or OEM recording announcements.",
                ),
            )
        }

        val (recTitle, recDetail) = when {
            directVoiceCallAvailable -> "Privileged Direct Capture Available" to
                "Device reports system-level capture permission."
            hasXiaomiDialer -> "Best Mode: HyperOS Native Recorder + Folder Sync" to
                "Use Xiaomi Dialer's built-in All-Numbers recording for clean 2-way audio, then sync the folder into Smart All Call Recorder for search, favorites, notes, playback, and ZIP backup."
            else -> "Best Mode: Manual Speakerphone + Folder Import" to
                "Android 16 blocks third-party cellular stream capture. Record manually on speakerphone or import audio from your phone's built-in dialer recorder."
        }

        return DeviceCompatibilityReport(
            checkedAtMs = System.currentTimeMillis(),
            manufacturer = manufacturer.ifBlank { "Unknown" },
            model = model.ifBlank { "Unknown" },
            deviceCode = device.ifBlank { "unknown" },
            androidRelease = androidRelease.ifBlank { "Unknown" },
            sdkInt = sdkInt,
            hyperOsVersion = hyperOsVersion,
            miuiVersion = miuiVersion,
            regionCode = regionCode,
            isXiaomiDevice = isXiaomi,
            isRedmiNote15Candidate = isRedmiNote15,
            hasCaptureAudioOutput = hasCaptureAudioOutput,
            isDefaultDialer = isDefaultDialer,
            hasXiaomiDialer = hasXiaomiDialer,
            hasXiaomiRecorder = hasXiaomiRecorder,
            hasGoogleDialer = hasGoogleDialer,
            recordAudioGranted = recordAudioGranted,
            phoneStateGranted = phoneStateGranted,
            contactsGranted = contactsGranted,
            callLogGranted = callLogGranted,
            notificationsGranted = notificationsGranted,
            overlayGranted = overlayGranted,
            directVoiceCallProbeResult = directProbeResult,
            directVoiceCallAvailable = directVoiceCallAvailable,
            micCaptureAvailable = micCaptureAvailable,
            recommendedModeTitle = recTitle,
            recommendedModeDetail = recDetail,
            items = items,
        )
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun isPackageInstalled(pkg: String): Boolean = try {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: Exception) {
        false
    }

    @SuppressLint("PrivateApi")
    private fun readSystemProperty(key: String): String? = try {
        val clazz = Class.forName("android.os.SystemProperties")
        val method = clazz.getMethod("get", String::class.java, String::class.java)
        val value = method.invoke(null, key, "") as? String
        value?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    private fun probeMediaRecorderSource(audioSource: Int): Pair<Boolean, String> {
        val tempFile = File(context.cacheDir, "probe_${audioSource}.m4a")
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        return try {
            recorder.setAudioSource(audioSource)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioSamplingRate(16000)
            recorder.setAudioEncodingBitRate(32000)
            recorder.setOutputFile(tempFile.absolutePath)
            recorder.prepare()
            recorder.start()
            recorder.stop()
            true to "OK"
        } catch (e: SecurityException) {
            false to "SecurityException: ${e.message ?: "permission denied"}"
        } catch (e: RuntimeException) {
            false to "${e.javaClass.simpleName}: ${e.message ?: "blocked by audio policy"}"
        } catch (e: Exception) {
            false to "${e.javaClass.simpleName}: ${e.message ?: "unavailable"}"
        } finally {
            try {
                recorder.release()
            } catch (_: Exception) {
                // ignore
            }
            if (tempFile.exists()) tempFile.delete()
        }
    }
}

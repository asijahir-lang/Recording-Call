package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "recorder_settings",
)

data class AppSettings(
    val audioFormat: AudioFormatOption = AudioFormatOption.M4A_STANDARD,
    val inputSource: RecorderInputSource = RecorderInputSource.MIC,
    val autoRecordAttemptEnabled: Boolean = true,
    val waitForCallAnswer: Boolean = true,
    val autoSpeakerphoneEnabled: Boolean = false,
    val floatingOverlayEnabled: Boolean = true,
    val autoStopOnCallEnd: Boolean = true,
    val callPromptNotificationEnabled: Boolean = true,
    val consentReminderEnabled: Boolean = true,
    val syncFolderUri: String? = null,
    val syncFolderLabel: String? = null,
    val lastSyncAt: Long? = null,
    val lastBackupAt: Long? = null,
    val lastBackupCount: Int = 0,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val AUDIO_FORMAT = stringPreferencesKey("audio_format")
        val INPUT_SOURCE = stringPreferencesKey("input_source")
        val AUTO_RECORD_ATTEMPT = booleanPreferencesKey("auto_record_attempt")
        val WAIT_FOR_CALL_ANSWER = booleanPreferencesKey("wait_for_call_answer")
        val AUTO_SPEAKERPHONE = booleanPreferencesKey("auto_speakerphone")
        val FLOATING_OVERLAY = booleanPreferencesKey("floating_overlay_enabled")
        val AUTO_STOP_ON_CALL_END = booleanPreferencesKey("auto_stop_on_call_end")
        val CALL_PROMPT_NOTIFICATION = booleanPreferencesKey("call_prompt_notification")
        val CONSENT_REMINDER = booleanPreferencesKey("consent_reminder")
        val SYNC_FOLDER_URI = stringPreferencesKey("sync_folder_uri")
        val SYNC_FOLDER_LABEL = stringPreferencesKey("sync_folder_label")
        val LAST_SYNC_AT = longPreferencesKey("last_sync_at")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val LAST_BACKUP_COUNT = stringPreferencesKey("last_backup_count")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            audioFormat = AudioFormatOption.fromNameSafe(prefs[Keys.AUDIO_FORMAT]),
            inputSource = RecorderInputSource.fromNameSafe(prefs[Keys.INPUT_SOURCE]),
            autoRecordAttemptEnabled = prefs[Keys.AUTO_RECORD_ATTEMPT] ?: true,
            waitForCallAnswer = prefs[Keys.WAIT_FOR_CALL_ANSWER] ?: true,
            autoSpeakerphoneEnabled = prefs[Keys.AUTO_SPEAKERPHONE] ?: false,
            floatingOverlayEnabled = prefs[Keys.FLOATING_OVERLAY] ?: true,
            autoStopOnCallEnd = prefs[Keys.AUTO_STOP_ON_CALL_END] ?: true,
            callPromptNotificationEnabled = prefs[Keys.CALL_PROMPT_NOTIFICATION] ?: true,
            consentReminderEnabled = prefs[Keys.CONSENT_REMINDER] ?: true,
            syncFolderUri = prefs[Keys.SYNC_FOLDER_URI],
            syncFolderLabel = prefs[Keys.SYNC_FOLDER_LABEL],
            lastSyncAt = prefs[Keys.LAST_SYNC_AT],
            lastBackupAt = prefs[Keys.LAST_BACKUP_AT],
            lastBackupCount = prefs[Keys.LAST_BACKUP_COUNT]?.toIntOrNull() ?: 0,
            themeMode = ThemeMode.fromNameSafe(prefs[Keys.THEME_MODE]),
        )
    }

    suspend fun getSnapshot(): AppSettings = settingsFlow.first()

    suspend fun setAudioFormat(format: AudioFormatOption) {
        context.settingsDataStore.edit { it[Keys.AUDIO_FORMAT] = format.name }
    }

    suspend fun setInputSource(source: RecorderInputSource) {
        context.settingsDataStore.edit { it[Keys.INPUT_SOURCE] = source.name }
    }

    suspend fun setAutoRecordAttemptEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_RECORD_ATTEMPT] = enabled }
    }

    suspend fun setWaitForCallAnswer(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.WAIT_FOR_CALL_ANSWER] = enabled }
    }

    suspend fun setAutoSpeakerphoneEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_SPEAKERPHONE] = enabled }
    }

    suspend fun setFloatingOverlayEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.FLOATING_OVERLAY] = enabled }
    }

    suspend fun setAutoStopOnCallEnd(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_STOP_ON_CALL_END] = enabled }
    }

    suspend fun setCallPromptNotificationEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.CALL_PROMPT_NOTIFICATION] = enabled }
    }

    suspend fun setConsentReminderEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.CONSENT_REMINDER] = enabled }
    }

    suspend fun setSyncFolder(uri: String?, label: String?) {
        context.settingsDataStore.edit { prefs ->
            if (uri == null) {
                prefs.remove(Keys.SYNC_FOLDER_URI)
                prefs.remove(Keys.SYNC_FOLDER_LABEL)
            } else {
                prefs[Keys.SYNC_FOLDER_URI] = uri
                prefs[Keys.SYNC_FOLDER_LABEL] = label ?: uri
            }
        }
    }

    suspend fun markSynced(timestamp: Long) {
        context.settingsDataStore.edit { it[Keys.LAST_SYNC_AT] = timestamp }
    }

    suspend fun markBackedUp(timestamp: Long, count: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.LAST_BACKUP_AT] = timestamp
            prefs[Keys.LAST_BACKUP_COUNT] = count.toString()
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }
}

package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.compatibility.CapabilityLevel
import com.example.compatibility.DeviceCompatibilityProbe
import com.example.data.AppDatabase
import com.example.data.BackupManager
import com.example.data.CallDirection
import com.example.data.RecordingEntity
import com.example.data.RecordingRepository
import com.example.data.RecordingSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: RecordingRepository
    private lateinit var backupManager: BackupManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = RecordingRepository(context, db.recordingDao())
        backupManager = BackupManager(context, repo)
    }

    @After
    fun tearDown() {
        db.close()
        repo.recordingsDir.deleteRecursively()
    }

    @Test
    fun appNameMatchesExpectedTitle() {
        assertEquals("Smart All Call Recorder", context.getString(R.string.app_name))
    }

    @Test
    fun roomCrud_insertFavoriteRenameDeleteWorksAndRemovesFile() = runTest {
        val audioFile = repo.newRecordingFile("m4a").apply { writeBytes(ByteArray(2048) { 1 }) }
        val id = repo.insertRecording(
            RecordingEntity(
                title = "Initial Call",
                phoneNumber = "+15550101",
                contactName = "Jordan",
                direction = CallDirection.INCOMING.name,
                sourceType = RecordingSource.MICROPHONE.name,
                filePath = audioFile.absolutePath,
                durationMs = 12_000L,
                fileSizeBytes = audioFile.length(),
                createdAt = 1_700_000_000_000L,
            ),
        )
        assertTrue(id > 0L)

        repo.setFavorite(id, true)
        repo.renameAndUpdateNotes(id, "Renamed Call", "Follow-up Monday")

        val items = repo.recordingsFlow.first()
        assertEquals(1, items.size)
        assertEquals("Renamed Call", items[0].title)
        assertEquals("Follow-up Monday", items[0].notes)
        assertTrue(items[0].isFavorite)

        repo.deleteRecording(items[0])
        assertTrue(repo.recordingsFlow.first().isEmpty())
        assertFalse(audioFile.exists())
    }

    @Test
    fun backupAndRestore_roundTripsRealZipArchive() = runTest {
        val audioFile = repo.newRecordingFile("m4a").apply {
            writeBytes("REAL_AUDIO_BYTES_TEST".toByteArray())
        }
        val original = RecordingEntity(
            title = "Client Briefing",
            phoneNumber = "+919876543210",
            contactName = "Meera",
            direction = CallDirection.OUTGOING.name,
            sourceType = RecordingSource.SYSTEM_IMPORT.name,
            filePath = audioFile.absolutePath,
            durationMs = 45_000L,
            fileSizeBytes = audioFile.length(),
            createdAt = 1_735_000_000_000L,
            isFavorite = true,
            notes = "Important pricing discussion",
        )
        val insertedId = repo.insertRecording(original)
        val backupFile = File(context.cacheDir, "test_backup.zip")

        val exportRes = backupManager.createZipBackup(Uri.fromFile(backupFile))
        assertTrue("Expected export success: ${exportRes.exceptionOrNull()}", exportRes.isSuccess)
        assertEquals(1, exportRes.getOrThrow().count)
        assertTrue(backupFile.exists() && backupFile.length() > 0L)

        // Wipe local record and file, then restore from backup archive
        repo.deleteRecording(original.copy(id = insertedId))
        assertTrue(repo.recordingsFlow.first().isEmpty())

        val restoreRes = backupManager.restoreZipBackup(Uri.fromFile(backupFile))
        assertTrue("Expected restore success: ${restoreRes.exceptionOrNull()}", restoreRes.isSuccess)
        assertEquals(1, restoreRes.getOrThrow().count)

        val restored = repo.recordingsFlow.first().single()
        assertEquals("Client Briefing", restored.title)
        assertEquals("+919876543210", restored.phoneNumber)
        assertEquals("Meera", restored.contactName)
        assertTrue(restored.isFavorite)
        assertEquals("Important pricing discussion", restored.notes)
        assertTrue(File(restored.filePath).exists())

        backupFile.delete()
    }

    @Test
    fun compatibilityProbe_reportsVoiceCallBlockedWithoutSystemPermission() {
        val probe = DeviceCompatibilityProbe(context)
        val report = probe.inspect(runActiveAudioProbe = false)
        assertFalse(report.hasCaptureAudioOutput)
        assertFalse(report.directVoiceCallAvailable)
        val directItem = report.items.first { it.id == "direct_cellular" }
        assertEquals(CapabilityLevel.BLOCKED, directItem.status)
        assertTrue(report.items.any { it.id == "floating_overlay" })
    }

    @Test
    fun callStateReceiver_resolvesIncomingAndOutgoingDirectionsAccurately() {
        assertEquals(
            CallDirection.INCOMING,
            com.example.recording.CallStateReceiver.resolveCallDirection(
                android.telephony.TelephonyManager.EXTRA_STATE_RINGING,
            ),
        )
        assertEquals(
            CallDirection.OUTGOING,
            com.example.recording.CallStateReceiver.resolveCallDirection(
                android.telephony.TelephonyManager.EXTRA_STATE_IDLE,
            ),
        )
    }

    @Test
    fun mainActivity_launchesWithoutCrashing() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java)
        controller.create().start().resume()
        assertTrue(controller.get() != null)
        controller.pause().stop().destroy()
    }
}

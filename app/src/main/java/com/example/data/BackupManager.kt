package com.example.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupResult(
    val count: Int,
    val totalBytes: Long,
    val message: String,
)

class BackupManager(
    private val context: Context,
    private val repository: RecordingRepository,
) {
    private val manifestEntryName = "manifest.json"
    private val audioFolderPrefix = "audio/"

    suspend fun createZipBackup(destinationUri: Uri): Result<BackupResult> =
        withContext(Dispatchers.IO) {
            try {
                val recordings = repository.getAllSnapshot()
                if (recordings.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("No recordings to back up yet."))
                }

                val exportedIds = mutableListOf<Long>()
                var totalBytes = 0L
                val manifestArray = JSONArray()

                context.contentResolver.openOutputStream(destinationUri)?.use { rawOut ->
                    ZipOutputStream(BufferedOutputStream(rawOut)).use { zipOut ->
                        val usedNames = mutableSetOf<String>()

                        for (rec in recordings) {
                            val file = File(rec.filePath)
                            if (!file.exists()) continue

                            var safeName = file.name.replace(Regex("""[^a-zA-Z0-9._\-]"""), "_")
                            if (!usedNames.add(safeName)) {
                                safeName = "${rec.id}_$safeName"
                                usedNames.add(safeName)
                            }
                            val entryPath = "$audioFolderPrefix$safeName"

                            zipOut.putNextEntry(ZipEntry(entryPath))
                            FileInputStream(file).use { input ->
                                input.copyTo(zipOut)
                            }
                            zipOut.closeEntry()

                            totalBytes += file.length()
                            exportedIds.add(rec.id)

                            manifestArray.put(
                                JSONObject().apply {
                                    put("title", rec.title)
                                    put("phoneNumber", rec.phoneNumber)
                                    put("contactName", rec.contactName)
                                    put("direction", rec.direction)
                                    put("sourceType", rec.sourceType)
                                    put("entryPath", entryPath)
                                    put("mimeType", rec.mimeType)
                                    put("durationMs", rec.durationMs)
                                    put("fileSizeBytes", file.length())
                                    put("createdAt", rec.createdAt)
                                    put("isFavorite", rec.isFavorite)
                                    put("notes", rec.notes)
                                    put("isVerifiedAudio", rec.isVerifiedAudio)
                                },
                            )
                        }

                        val root = JSONObject().apply {
                            put("version", 1)
                            put("app", "Smart All Call Recorder")
                            put("exportedAt", System.currentTimeMillis())
                            put("count", manifestArray.length())
                            put("recordings", manifestArray)
                        }

                        zipOut.putNextEntry(ZipEntry(manifestEntryName))
                        zipOut.write(root.toString(2).toByteArray(Charsets.UTF_8))
                        zipOut.closeEntry()
                    }
                } ?: return@withContext Result.failure(IllegalStateException("Could not open backup destination."))

                val now = System.currentTimeMillis()
                repository.markBackedUp(exportedIds, now)
                Result.success(
                    BackupResult(
                        count = exportedIds.size,
                        totalBytes = totalBytes,
                        message = "Backed up ${exportedIds.size} recording(s) successfully.",
                    ),
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun restoreZipBackup(sourceUri: Uri): Result<BackupResult> =
        withContext(Dispatchers.IO) {
            val tempDir = File(context.cacheDir, "restore_${UUID.randomUUID()}")
            try {
                tempDir.mkdirs()
                val canonicalTemp = tempDir.canonicalPath
                var manifestJson: String? = null
                val extractedFiles = mutableMapOf<String, File>()

                context.contentResolver.openInputStream(sourceUri)?.use { rawIn ->
                    ZipInputStream(BufferedInputStream(rawIn)).use { zipIn ->
                        var entry: ZipEntry? = zipIn.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val entryName = entry.name
                                if (entryName == manifestEntryName) {
                                    manifestJson = zipIn.readBytes().toString(Charsets.UTF_8)
                                } else if (entryName.startsWith(audioFolderPrefix)) {
                                    val baseName = entryName.substringAfterLast('/')
                                        .replace(Regex("""[^a-zA-Z0-9._\-]"""), "_")
                                    if (baseName.isNotBlank()) {
                                        val outFile = File(tempDir, baseName)
                                        // Guard against Zip Slip path traversal
                                        if (outFile.canonicalPath.startsWith(canonicalTemp + File.separator)) {
                                            FileOutputStream(outFile).use { out ->
                                                zipIn.copyTo(out)
                                            }
                                            extractedFiles[entryName] = outFile
                                        }
                                    }
                                }
                            }
                            zipIn.closeEntry()
                            entry = zipIn.nextEntry
                        }
                    }
                } ?: return@withContext Result.failure(IllegalStateException("Could not open backup archive."))

                if (manifestJson.isNullOrBlank()) {
                    return@withContext Result.failure(IllegalStateException("Archive is missing manifest.json."))
                }

                val root = JSONObject(manifestJson)
                val items = root.optJSONArray("recordings") ?: JSONArray()
                var restored = 0
                var totalBytes = 0L

                for (i in 0 until items.length()) {
                    val obj = items.optJSONObject(i) ?: continue
                    val entryPath = obj.optString("entryPath")
                    val tempAudio = extractedFiles[entryPath] ?: continue
                    val signature = "backup:${obj.optLong("createdAt")}|${obj.optLong("fileSizeBytes")}|${obj.optString("title")}"
                    if (repository.existsBySignature(signature)) continue

                    val ext = entryPath.substringAfterLast('.', "m4a")
                    val destFile = repository.newRecordingFile(ext)
                    tempAudio.copyTo(destFile, overwrite = true)

                    val durationMs = obj.optLong("durationMs").takeIf { it > 0L }
                        ?: repository.extractDurationMs(destFile.absolutePath)

                    val entity = RecordingEntity(
                        title = obj.optString("title", "Restored Recording"),
                        phoneNumber = obj.optString("phoneNumber"),
                        contactName = obj.optString("contactName"),
                        direction = obj.optString("direction", CallDirection.UNKNOWN.name),
                        sourceType = obj.optString("sourceType", RecordingSource.SYSTEM_IMPORT.name),
                        filePath = destFile.absolutePath,
                        mimeType = obj.optString("mimeType", "audio/mp4"),
                        durationMs = durationMs,
                        fileSizeBytes = destFile.length(),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        isFavorite = obj.optBoolean("isFavorite", false),
                        notes = obj.optString("notes"),
                        isVerifiedAudio = obj.optBoolean("isVerifiedAudio", true),
                        sourceSignature = signature,
                        lastBackedUpAt = System.currentTimeMillis(),
                    )
                    repository.insertRecording(entity)
                    restored++
                    totalBytes += destFile.length()
                }

                Result.success(
                    BackupResult(
                        count = restored,
                        totalBytes = totalBytes,
                        message = if (restored > 0) {
                            "Restored $restored recording(s)."
                        } else {
                            "All recordings in this backup are already present."
                        },
                    ),
                )
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                tempDir.deleteRecursively()
            }
        }
}

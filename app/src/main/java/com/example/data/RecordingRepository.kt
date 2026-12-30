package com.example.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.ContactsContract
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ParsedRecordingMetadata(
    val title: String,
    val phoneNumber: String,
    val contactName: String,
    val direction: CallDirection,
    val timestampMs: Long?,
)

data class SyncResult(
    val importedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val message: String,
)

class RecordingRepository(
    private val context: Context,
    private val dao: RecordingDao,
) {
    val recordingsFlow: Flow<List<RecordingEntity>> = dao.observeAll()
    val totalBytesFlow: Flow<Long> = dao.observeTotalBytes()
    val totalCountFlow: Flow<Int> = dao.observeTotalCount()
    val favoriteCountFlow: Flow<Int> = dao.observeFavoriteCount()

    val recordingsDir: File by lazy {
        File(context.filesDir, "recordings").apply { if (!exists()) mkdirs() }
    }

    suspend fun getAllSnapshot(): List<RecordingEntity> = withContext(Dispatchers.IO) {
        dao.getAllSnapshot()
    }

    suspend fun insertRecording(recording: RecordingEntity): Long = withContext(Dispatchers.IO) {
        dao.insert(recording)
    }

    suspend fun setFavorite(id: Long, favorite: Boolean) = withContext(Dispatchers.IO) {
        dao.setFavorite(id, favorite)
    }

    suspend fun renameAndUpdateNotes(id: Long, newTitle: String, newNotes: String) =
        withContext(Dispatchers.IO) {
            val cleanTitle = newTitle.trim().ifEmpty { "Untitled Recording" }
            dao.updateTitleAndNotes(id, cleanTitle, newNotes.trim())
        }

    suspend fun updateCallerInfo(
        id: Long,
        phoneNumber: String,
        contactName: String,
        direction: CallDirection,
    ) = withContext(Dispatchers.IO) {
        dao.updateCallerInfo(id, phoneNumber.trim(), contactName.trim(), direction.name)
    }

    suspend fun deleteRecording(recording: RecordingEntity) = withContext(Dispatchers.IO) {
        dao.delete(recording)
        val file = File(recording.filePath)
        if (file.exists() && file.canonicalPath.startsWith(recordingsDir.canonicalPath)) {
            file.delete()
        }
    }

    suspend fun markBackedUp(ids: List<Long>, timestamp: Long) = withContext(Dispatchers.IO) {
        if (ids.isNotEmpty()) {
            dao.markBackedUp(ids, timestamp)
        }
    }

    suspend fun existsBySignature(signature: String): Boolean = withContext(Dispatchers.IO) {
        signature.isNotBlank() && dao.existsBySignature(signature)
    }

    fun newRecordingFile(extension: String = "m4a"): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val suffix = UUID.randomUUID().toString().take(6)
        return File(recordingsDir, "call_${stamp}_$suffix.$extension")
    }

    fun newCallRecordingFile(
        phoneNumber: String,
        contactName: String,
        direction: CallDirection,
        timestampMs: Long,
        extension: String = "m4a",
    ): File {
        val base = com.example.recording.CallNaming.buildCallFileBaseName(
            phoneNumber = phoneNumber,
            contactName = contactName,
            direction = direction,
            timestampMs = timestampMs,
        )
        var candidate = File(recordingsDir, "$base.$extension")
        if (candidate.exists()) {
            val suffix = UUID.randomUUID().toString().take(4)
            candidate = File(recordingsDir, "${base}_$suffix.$extension")
        }
        return candidate
    }

    fun extractDurationMs(filePath: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
                // ignore
            }
        }
    }

    suspend fun importSingleUri(uri: Uri): Result<RecordingEntity> = withContext(Dispatchers.IO) {
        try {
            val info = queryDisplayInfo(uri)
            val mimeType = info.mimeType ?: context.contentResolver.getType(uri) ?: "audio/mp4"
            val ext = guessExtension(info.displayName, mimeType)
            val signature = "uri:${uri}|${info.size}|${info.displayName}"
            if (dao.existsBySignature(signature)) {
                return@withContext Result.failure(IllegalStateException("This recording is already in your library."))
            }
            val destFile = newRecordingFile(ext)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output -> input.copyTo(output) }
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected audio file."))

            if (!destFile.exists() || destFile.length() == 0L) {
                destFile.delete()
                return@withContext Result.failure(IllegalStateException("Selected audio file appears to be empty."))
            }

            val parsed = parseFilenameMetadata(info.displayName)
            val resolvedName = parsed.contactName.ifBlank { lookupContactName(parsed.phoneNumber) }
            val durationMs = extractDurationMs(destFile.absolutePath)
            val entity = RecordingEntity(
                title = parsed.title,
                phoneNumber = parsed.phoneNumber,
                contactName = resolvedName,
                direction = parsed.direction.name,
                sourceType = RecordingSource.SYSTEM_IMPORT.name,
                filePath = destFile.absolutePath,
                mimeType = mimeType,
                durationMs = durationMs,
                fileSizeBytes = destFile.length(),
                createdAt = parsed.timestampMs ?: System.currentTimeMillis(),
                isVerifiedAudio = durationMs > 0L || destFile.length() > 1024L,
                sourceSignature = signature,
            )
            val id = dao.insert(entity)
            Result.success(entity.copy(id = id))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncSystemFolder(treeUri: Uri): SyncResult = withContext(Dispatchers.IO) {
        var imported = 0
        var skipped = 0
        var failed = 0
        try {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )

            val queue = ArrayDeque<Uri>()
            queue.add(childrenUri)
            var visitedDirs = 0

            while (queue.isNotEmpty() && visitedDirs < 20) {
                val currentUri = queue.removeFirst()
                visitedDirs++
                context.contentResolver.query(currentUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                        val lastMod = if (modIdx >= 0) cursor.getLong(modIdx) else 0L

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            val subUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                            queue.add(subUri)
                            continue
                        }

                        if (!isSupportedAudio(name, mime)) continue

                        val signature = "saf:$name|$size|$lastMod"
                        if (dao.existsBySignature(signature)) {
                            skipped++
                            continue
                        }

                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        try {
                            val ext = guessExtension(name, mime)
                            val destFile = newRecordingFile(ext)
                            context.contentResolver.openInputStream(docUri)?.use { input ->
                                FileOutputStream(destFile).use { output -> input.copyTo(output) }
                            } ?: run {
                                failed++
                                continue
                            }

                            if (!destFile.exists() || destFile.length() == 0L) {
                                destFile.delete()
                                failed++
                                continue
                            }

                            val parsed = parseFilenameMetadata(name)
                            val resolvedContact = parsed.contactName.ifBlank {
                                lookupContactName(parsed.phoneNumber)
                            }
                            val durationMs = extractDurationMs(destFile.absolutePath)
                            val createdAt = parsed.timestampMs ?: lastMod.takeIf { it > 0L }
                                ?: System.currentTimeMillis()
                            val entity = RecordingEntity(
                                title = parsed.title,
                                phoneNumber = parsed.phoneNumber,
                                contactName = resolvedContact,
                                direction = parsed.direction.name,
                                sourceType = RecordingSource.SYSTEM_IMPORT.name,
                                filePath = destFile.absolutePath,
                                mimeType = mime.ifBlank { "audio/mp4" },
                                durationMs = durationMs,
                                fileSizeBytes = destFile.length(),
                                createdAt = createdAt,
                                isVerifiedAudio = durationMs > 0L || destFile.length() > 1024L,
                                sourceSignature = signature,
                            )
                            dao.insert(entity)
                            imported++
                        } catch (_: Exception) {
                            failed++
                        }
                    }
                }
            }

            val summary = buildString {
                append("Imported $imported")
                if (skipped > 0) append(", skipped $skipped existing")
                if (failed > 0) append(", $failed failed")
            }
            SyncResult(imported, skipped, failed, summary)
        } catch (e: Exception) {
            SyncResult(imported, skipped, failed + 1, "Sync failed: ${e.localizedMessage ?: "Permission denied"}")
        }
    }

    fun lookupContactName(phoneNumber: String): String {
        if (phoneNumber.isBlank()) return ""
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return ""

        return try {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber),
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
            }.orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    fun lookupPhoneByContactName(displayName: String): String {
        val clean = displayName.trim()
        if (clean.isBlank()) return ""
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return ""

        return try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} = ?",
                arrayOf(clean),
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0).orEmpty().replace(Regex("""[\s\-]"""), "")
                else ""
            }.orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private data class DisplayInfo(
        val displayName: String,
        val mimeType: String?,
        val size: Long,
    )

    private fun queryDisplayInfo(uri: Uri): DisplayInfo {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Imported Audio"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) cursor.getString(nameIndex)?.let { name = it }
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
        return DisplayInfo(name, context.contentResolver.getType(uri), size)
    }

    companion object {
        private val SUPPORTED_EXTENSIONS = setOf("m4a", "mp3", "amr", "aac", "wav", "ogg", "3gp", "opus")
        private val PHONE_REGEX = Regex("""(\+?\d[\d\s\-]{5,18}\d)""")
        private val TIMESTAMP_14_REGEX = Regex("""(20\d{2})(\d{2})(\d{2})[_-]?(\d{2})(\d{2})(\d{2})""")

        fun isSupportedAudio(fileName: String, mimeType: String): Boolean {
            if (mimeType.startsWith("audio/", ignoreCase = true)) return true
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
            return ext in SUPPORTED_EXTENSIONS
        }

        fun guessExtension(fileName: String, mimeType: String?): String {
            val fromName = fileName.substringAfterLast('.', "").lowercase(Locale.US)
            if (fromName in SUPPORTED_EXTENSIONS) return fromName
            return when (mimeType?.lowercase(Locale.US)) {
                "audio/mpeg" -> "mp3"
                "audio/amr", "audio/3gpp" -> "amr"
                "audio/aac" -> "aac"
                "audio/wav", "audio/x-wav" -> "wav"
                "audio/ogg" -> "ogg"
                else -> "m4a"
            }
        }

        /**
         * Parses common Xiaomi / HyperOS / Google Phone call recording filenames:
         * - e.g. "Call recording Alice Smith_+919876543210_20261229143015.m4a"
         * - e.g. "Alice Smith(00919876543210)_20261229143015.mp3"
         * - e.g. "Call@+15550199_20261229_143015.m4a"
         */
        fun parseFilenameMetadata(rawFileName: String): ParsedRecordingMetadata {
            val base = rawFileName.substringBeforeLast('.').trim()
            val cleaned = base
                .replace(Regex("""^(Call\s*recording|CallRec|Record|Call)[_\-\s@]*""", RegexOption.IGNORE_CASE), "")
                .trim()

            val tsMatch = TIMESTAMP_14_REGEX.find(base)
            val parsedTimestamp = tsMatch?.let { m ->
                try {
                    val sdf = SimpleDateFormat("yyyyMMddHHmmss", Locale.US)
                    sdf.parse(
                        "${m.groupValues[1]}${m.groupValues[2]}${m.groupValues[3]}" +
                            "${m.groupValues[4]}${m.groupValues[5]}${m.groupValues[6]}",
                    )?.time
                } catch (_: Exception) {
                    null
                }
            }

            val withoutTs = if (tsMatch != null) {
                cleaned.replace(tsMatch.value, "").trim('_', '-', ' ')
            } else {
                cleaned
            }

            val phoneMatch = PHONE_REGEX.find(withoutTs)
            val phone = phoneMatch?.value?.replace(Regex("""[\s\-]"""), "") ?: ""
            val nameCandidate = if (phoneMatch != null) {
                withoutTs
                    .replace(phoneMatch.value, "")
                    .replace("()", "")
                    .replace(Regex("""[_\-\(\)]+"""), " ")
                    .trim()
            } else {
                withoutTs.replace(Regex("""[_\-]+"""), " ").trim()
            }

            val direction = when {
                base.contains("incoming", ignoreCase = true) || base.contains("_in_", ignoreCase = true) ->
                    CallDirection.INCOMING
                base.contains("outgoing", ignoreCase = true) || base.contains("_out_", ignoreCase = true) ->
                    CallDirection.OUTGOING
                else -> CallDirection.UNKNOWN
            }

            val title = when {
                nameCandidate.isNotBlank() -> nameCandidate
                phone.isNotBlank() -> phone
                base.isNotBlank() -> base
                else -> "Imported Recording"
            }

            return ParsedRecordingMetadata(
                title = title,
                phoneNumber = phone,
                contactName = nameCandidate,
                direction = direction,
                timestampMs = parsedTimestamp,
            )
        }
    }
}

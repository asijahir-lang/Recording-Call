package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RecordingDao {

    @Query("SELECT * FROM recordings ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<RecordingEntity>>

    @Query("SELECT * FROM recordings ORDER BY createdAt DESC")
    suspend fun getAllSnapshot(): List<RecordingEntity>

    @Query("SELECT * FROM recordings WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): RecordingEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM recordings WHERE sourceSignature = :signature AND sourceSignature != '')")
    suspend fun existsBySignature(signature: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(recording: RecordingEntity): Long

    @Update
    suspend fun update(recording: RecordingEntity)

    @Delete
    suspend fun delete(recording: RecordingEntity)

    @Query("DELETE FROM recordings WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE recordings SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE recordings SET title = :title, notes = :notes WHERE id = :id")
    suspend fun updateTitleAndNotes(id: Long, title: String, notes: String)

    @Query("UPDATE recordings SET phoneNumber = :phoneNumber, contactName = :contactName, direction = :direction WHERE id = :id")
    suspend fun updateCallerInfo(id: Long, phoneNumber: String, contactName: String, direction: String)

    @Query("UPDATE recordings SET lastBackedUpAt = :timestamp WHERE id IN (:ids)")
    suspend fun markBackedUp(ids: List<Long>, timestamp: Long)

    @Query("SELECT COALESCE(SUM(fileSizeBytes), 0) FROM recordings")
    fun observeTotalBytes(): Flow<Long>

    @Query("SELECT COUNT(*) FROM recordings")
    fun observeTotalCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM recordings WHERE isFavorite = 1")
    fun observeFavoriteCount(): Flow<Int>
}

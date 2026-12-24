package com.pattoor.bitacora.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RecordDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(record: RecordEntity)

    @Query("SELECT * FROM records WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): RecordEntity?

    @Query("SELECT * FROM records WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<List<RecordEntity>>

    @Query("SELECT * FROM records WHERE state != 'DELETED' ORDER BY createdAt DESC, id DESC")
    fun observeActive(): Flow<List<RecordEntity>>

    @Query("SELECT * FROM records WHERE state = 'RECORDING' ORDER BY createdAt ASC, id ASC")
    suspend fun getRecording(): List<RecordEntity>

    /**
     * Finaliza una captura sólo si el registro sigue en `RECORDING`; una
     * recuperación o finalización previa hace que la escritura tardía no
     * afecte. Devuelve filas actualizadas.
     */
    @Query(
        "UPDATE records SET state = :state, errorCode = :errorCode, " +
            "updatedAt = :updatedAt, transcriptStatus = :transcriptStatus " +
            "WHERE id = :id AND state = 'RECORDING'"
    )
    suspend fun finalizeRecording(
        id: String,
        state: String,
        errorCode: String?,
        updatedAt: Long,
        transcriptStatus: String
    ): Int

    @Query(
        "UPDATE records SET state = :state, errorCode = :errorCode, updatedAt = :updatedAt " +
            "WHERE id = :id AND state = 'RECORDING'"
    )
    suspend fun recoverRecording(
        id: String,
        state: String,
        errorCode: String?,
        updatedAt: Long
    ): Int

    @Query(
        "UPDATE records SET title = :title, description = :description, " +
            "favorite = :favorite, categoryId = :categoryId, updatedAt = :updatedAt " +
            "WHERE id = :id AND state != 'DELETED'"
    )
    suspend fun updateDetails(
        id: String,
        title: String?,
        description: String?,
        favorite: Boolean,
        categoryId: String?,
        updatedAt: Long
    ): Int

    @Query(
        "UPDATE records SET state = 'DELETED', updatedAt = :updatedAt " +
            "WHERE id = :id AND state != 'DELETED'"
    )
    suspend fun markDeleted(id: String, updatedAt: Long): Int

    @Query(
        "UPDATE records SET categoryId = NULL, " +
            "updatedAt = CASE WHEN updatedAt > :updatedAt THEN updatedAt ELSE :updatedAt END " +
            "WHERE categoryId = :categoryId"
    )
    suspend fun clearCategory(categoryId: String, updatedAt: Long): Int

    @Query(
        "SELECT * FROM records " +
            "WHERE transcriptStatus = 'PENDING' AND state != 'DELETED' " +
            "AND EXISTS (" +
            "SELECT 1 FROM assets WHERE assets.recordId = records.id " +
            "AND assets.type IN ('AUDIO', 'VOICE_NOTE') " +
            "AND assets.state IN ('PRESENT', 'PARTIAL')" +
            ") " +
            "ORDER BY createdAt ASC, id ASC LIMIT 1"
    )
    suspend fun findNextTranscription(): RecordEntity?

    @Query(
        "UPDATE records SET transcriptStatus = 'PROCESSING', updatedAt = :updatedAt " +
            "WHERE id = :id AND transcriptStatus = 'PENDING'"
    )
    suspend fun markTranscriptionProcessing(id: String, updatedAt: Long): Int

    @Query(
        "UPDATE records SET transcript = :transcript, transcriptProvider = :provider, " +
            "transcriptStatus = 'COMPLETED', updatedAt = :updatedAt " +
            "WHERE id = :id AND transcriptStatus = 'PROCESSING' AND state != 'DELETED'"
    )
    suspend fun completeTranscription(
        id: String,
        provider: String,
        transcript: String,
        updatedAt: Long
    ): Int

    @Query(
        "UPDATE records SET transcriptProvider = :provider, transcriptStatus = 'FAILED', " +
            "updatedAt = :updatedAt " +
            "WHERE id = :id AND transcriptStatus = 'PROCESSING' AND state != 'DELETED'"
    )
    suspend fun failTranscription(
        id: String,
        provider: String?,
        updatedAt: Long
    ): Int

    @Query(
        "UPDATE records SET transcriptStatus = 'PENDING', " +
            "updatedAt = CASE WHEN updatedAt > :updatedAt THEN updatedAt ELSE :updatedAt END " +
            "WHERE transcriptStatus = 'PROCESSING'"
    )
    suspend fun resetProcessingTranscriptions(updatedAt: Long): Int

    @Query(
        "UPDATE records SET transcriptStatus = 'PENDING', updatedAt = :updatedAt " +
            "WHERE id = :id AND state != 'DELETED' " +
            "AND transcriptStatus IN ('FAILED', 'SKIPPED')"
    )
    suspend fun requeueTranscription(id: String, updatedAt: Long): Int
}

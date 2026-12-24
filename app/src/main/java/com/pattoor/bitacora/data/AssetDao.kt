package com.pattoor.bitacora.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AssetDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(asset: AssetEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(assets: List<AssetEntity>)

    @Query("SELECT * FROM assets WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AssetEntity?

    @Query("SELECT * FROM assets WHERE recordId = :recordId ORDER BY type ASC, id ASC")
    suspend fun getByRecord(recordId: String): List<AssetEntity>

    @Query("SELECT * FROM assets WHERE recordId = :recordId ORDER BY type ASC, id ASC")
    fun observeByRecord(recordId: String): Flow<List<AssetEntity>>

    @Query(
        "SELECT * FROM assets WHERE recordId = :recordId " +
            "AND type IN ('AUDIO', 'VOICE_NOTE') " +
            "AND state IN ('PRESENT', 'PARTIAL') " +
            "ORDER BY id ASC LIMIT 1"
    )
    suspend fun getTranscribableAudio(recordId: String): AssetEntity?

    @Query(
        "UPDATE assets SET state = :state, sizeBytes = :sizeBytes, sha256 = :sha256 " +
            "WHERE id = :id"
    )
    suspend fun updateIntegrity(
        id: String,
        state: String,
        sizeBytes: Long,
        sha256: String?
    ): Int

    @Query("DELETE FROM assets WHERE id = :id")
    suspend fun deleteById(id: String): Int
}

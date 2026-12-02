package com.lntano.customland.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ExtractionLogDao {
    @Query("SELECT * FROM extraction_logs WHERE recordId = :recordId ORDER BY createdAt DESC LIMIT 1")
    fun observeLatestForRecord(recordId: Long): Flow<ExtractionLogEntity?>

    @Query("SELECT * FROM extraction_logs WHERE recordId = :recordId ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLatestForRecord(recordId: Long): ExtractionLogEntity?

    @Query("SELECT * FROM extraction_logs ORDER BY createdAt DESC LIMIT 100")
    fun observeRecent(): Flow<List<ExtractionLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: ExtractionLogEntity): Long

    @Query(
        "DELETE FROM extraction_logs WHERE id NOT IN (" +
            "SELECT id FROM extraction_logs ORDER BY createdAt DESC LIMIT :keepCount" +
            ")"
    )
    suspend fun pruneToLatest(keepCount: Int = 100)

    @Query("DELETE FROM extraction_logs")
    suspend fun deleteAll()
}

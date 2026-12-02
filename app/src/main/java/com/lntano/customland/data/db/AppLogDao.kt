package com.lntano.customland.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AppLogDao {
    @Query("SELECT * FROM app_logs ORDER BY timestamp DESC, id DESC LIMIT 500")
    fun observeAll(): Flow<List<AppLogEntity>>

    @Query("SELECT COUNT(*) FROM app_logs")
    fun observeTotalCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM app_logs WHERE level = 'ERROR'")
    fun observeErrorCount(): Flow<Int>

    @Query("SELECT * FROM app_logs ORDER BY timestamp DESC, id DESC LIMIT 500")
    suspend fun getAllSnapshot(): List<AppLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: AppLogEntity): Long

    @Query(
        "DELETE FROM app_logs WHERE id NOT IN (" +
            "SELECT id FROM app_logs ORDER BY timestamp DESC, id DESC LIMIT :keepCount" +
            ")"
    )
    suspend fun pruneToLatest(keepCount: Int = 500)

    @Query("DELETE FROM app_logs")
    suspend fun deleteAll()
}

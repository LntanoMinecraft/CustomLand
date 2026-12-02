package com.lntano.customland.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PickupRecordDao {
    @Query("SELECT * FROM pickup_records ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<PickupRecordEntity>>

    @Query("SELECT * FROM pickup_records WHERE status = :status ORDER BY createdAt DESC")
    fun observeByStatus(status: String): Flow<List<PickupRecordEntity>>

    @Query("SELECT * FROM pickup_records WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<PickupRecordEntity?>

    @Query("SELECT * FROM pickup_records WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PickupRecordEntity?

    @Query("SELECT * FROM pickup_records WHERE notificationId = :notificationId LIMIT 1")
    suspend fun getByNotificationId(notificationId: Int): PickupRecordEntity?

    @Query(
        "SELECT COUNT(*) FROM pickup_records " +
            "WHERE code = :code AND status = 'ACTIVE' AND createdAt >= :sinceEpochMs"
    )
    suspend fun countActiveCodeSince(code: String, sinceEpochMs: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: PickupRecordEntity): Long

    @Update
    suspend fun update(record: PickupRecordEntity)

    @Query("UPDATE pickup_records SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE pickup_records SET notificationId = :notificationId, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateNotificationId(
        id: Long,
        notificationId: Int,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM pickup_records WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT screenshotPath FROM pickup_records WHERE status = 'PICKED_UP' AND screenshotPath IS NOT NULL")
    suspend fun getPickedUpScreenshotPaths(): List<String>

    @Query("DELETE FROM pickup_records WHERE status = 'PICKED_UP'")
    suspend fun deletePickedUp()

    @Query("UPDATE pickup_records SET screenshotPath = NULL")
    suspend fun clearAllScreenshotPaths()
}

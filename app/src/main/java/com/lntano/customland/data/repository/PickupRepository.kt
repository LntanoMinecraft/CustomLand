package com.lntano.customland.data.repository

import android.content.Context
import com.lntano.customland.data.db.ExtractionLogDao
import com.lntano.customland.data.db.ExtractionLogEntity
import com.lntano.customland.data.db.PickupRecordDao
import com.lntano.customland.data.db.PickupRecordEntity
import com.lntano.customland.data.db.RecordStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class PickupRepository(
    private val context: Context,
    private val recordDao: PickupRecordDao,
    private val logDao: ExtractionLogDao
) {
    val allRecords: Flow<List<PickupRecordEntity>> = recordDao.observeAll()
    val activeRecords: Flow<List<PickupRecordEntity>> =
        recordDao.observeByStatus(RecordStatus.ACTIVE.name)
    val pickedUpRecords: Flow<List<PickupRecordEntity>> =
        recordDao.observeByStatus(RecordStatus.PICKED_UP.name)

    fun observeRecord(id: Long): Flow<PickupRecordEntity?> = recordDao.observeById(id)

    fun observeLatestLogForRecord(recordId: Long): Flow<ExtractionLogEntity?> =
        logDao.observeLatestForRecord(recordId)

    suspend fun getRecord(id: Long): PickupRecordEntity? = recordDao.getById(id)

    suspend fun getRecordByNotificationId(notificationId: Int): PickupRecordEntity? =
        recordDao.getByNotificationId(notificationId)

    suspend fun isDuplicateActiveCode(code: String, windowMs: Long = 30 * 60 * 1000L): Boolean {
        val since = System.currentTimeMillis() - windowMs
        return recordDao.countActiveCodeSince(code, since) > 0
    }

    suspend fun insertRecord(record: PickupRecordEntity): Long = recordDao.insert(record)

    suspend fun updateRecord(record: PickupRecordEntity) =
        recordDao.update(record.copy(updatedAt = System.currentTimeMillis()))

    suspend fun markPickedUp(recordId: Long) =
        recordDao.updateStatus(recordId, RecordStatus.PICKED_UP.name)

    suspend fun markActive(recordId: Long) =
        recordDao.updateStatus(recordId, RecordStatus.ACTIVE.name)

    suspend fun updateNotificationId(recordId: Long, notificationId: Int) =
        recordDao.updateNotificationId(recordId, notificationId)

    suspend fun deleteRecord(recordId: Long) {
        val existing = recordDao.getById(recordId)
        recordDao.deleteById(recordId)
        existing?.screenshotPath?.let { deleteScreenshotFile(it) }
    }

    suspend fun clearPickedUpRecords() {
        val paths = recordDao.getPickedUpScreenshotPaths()
        recordDao.deletePickedUp()
        withContext(Dispatchers.IO) {
            paths.forEach { deleteScreenshotFile(it) }
        }
    }

    suspend fun insertLog(log: ExtractionLogEntity): Long {
        val id = logDao.insert(log)
        logDao.pruneToLatest(100)
        return id
    }

    suspend fun getLatestLogForRecord(recordId: Long): ExtractionLogEntity? =
        logDao.getLatestForRecord(recordId)

    suspend fun clearScreenshotsAndLogs() = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, SCREENSHOT_DIR)
        if (dir.exists()) {
            dir.listFiles()?.forEach { runCatching { it.delete() } }
        }
        recordDao.clearAllScreenshotPaths()
        logDao.deleteAll()
    }

    suspend fun calculateCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, SCREENSHOT_DIR)
        if (!dir.exists()) return@withContext 0L
        dir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    fun resolveScreenshotFile(relativePath: String?): File? {
        if (relativePath.isNullOrBlank()) return null
        val baseDir = File(context.filesDir, SCREENSHOT_DIR).canonicalFile
        val target = File(context.filesDir, relativePath).canonicalFile
        if (!target.path.startsWith(baseDir.path + File.separator)) return null
        return target.takeIf { it.exists() }
    }

    private fun deleteScreenshotFile(relativePath: String) {
        resolveScreenshotFile(relativePath)?.let { file ->
            runCatching { file.delete() }
        }
    }

    companion object {
        const val SCREENSHOT_DIR = "screenshots"
    }
}

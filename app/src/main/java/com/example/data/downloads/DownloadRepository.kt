package com.example.data.downloads

import com.example.data.db.DownloadDao
import com.example.data.db.DownloadEntity
import kotlinx.coroutines.flow.Flow

object DownloadStatus {
    const val QUEUED = "QUEUED"
    const val RUNNING = "RUNNING"
    const val PAUSED = "PAUSED"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"

    fun isActive(status: String): Boolean =
        status == QUEUED || status == RUNNING || status == PAUSED
}

class DownloadRepository(
    private val downloadDao: DownloadDao,
) {
    val allDownloads: Flow<List<DownloadEntity>> = downloadDao.observeAll()

    suspend fun getAll(): List<DownloadEntity> = downloadDao.getAll()

    suspend fun getActive(): List<DownloadEntity> = downloadDao.getActive()

    suspend fun findById(id: Long): DownloadEntity? = downloadDao.findById(id)

    suspend fun findBySystemId(systemId: Long): DownloadEntity? =
        downloadDao.findBySystemId(systemId)

    suspend fun insert(entity: DownloadEntity): Long = downloadDao.insert(entity)

    suspend fun update(entity: DownloadEntity) {
        downloadDao.update(entity)
    }

    suspend fun deleteById(id: Long) {
        downloadDao.deleteById(id)
    }

    suspend fun deleteAll() {
        downloadDao.deleteAll()
    }
}

package com.example.data.tabs

import com.example.core.model.HOME_URL
import com.example.data.db.BrowserTabDao
import com.example.data.db.BrowserTabEntity
import java.util.UUID
import kotlinx.coroutines.flow.Flow

class TabRepository(
    private val tabDao: BrowserTabDao,
) {
    val allTabs: Flow<List<BrowserTabEntity>> = tabDao.observeAll()

    suspend fun getAllTabs(): List<BrowserTabEntity> = tabDao.getAll()

    suspend fun upsertTab(tab: BrowserTabEntity) {
        tabDao.upsert(tab)
    }

    suspend fun replaceAll(tabs: List<BrowserTabEntity>) {
        tabDao.replaceAll(tabs)
    }

    suspend fun setActiveTab(tabId: String) {
        tabDao.setActiveTab(tabId)
    }

    suspend fun updateFavicon(tabId: String, favicon: ByteArray) {
        tabDao.updateFavicon(tabId, favicon)
    }

    suspend fun updateScrollY(tabId: String, scrollY: Int) {
        tabDao.updateScrollY(tabId, scrollY)
    }

    suspend fun deleteTab(tabId: String) {
        tabDao.deleteById(tabId)
    }

    suspend fun deleteAllTabs() {
        tabDao.deleteAll()
    }

    fun createNewTabEntity(
        url: String = HOME_URL,
        title: String = "",
        position: Int = 0,
        isActive: Boolean = true,
        favicon: ByteArray? = null,
    ): BrowserTabEntity = BrowserTabEntity(
        id = UUID.randomUUID().toString(),
        url = url,
        title = title,
        favicon = favicon,
        position = position,
        isActive = isActive,
        scrollY = 0,
        lastAccessedAt = System.currentTimeMillis(),
    )
}

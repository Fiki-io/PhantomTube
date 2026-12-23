package com.phantom.tube

import com.phantom.tube.core.database.DownloadDao
import com.phantom.tube.core.database.DownloadEntity
import com.phantom.tube.core.database.FavoriteDao
import com.phantom.tube.core.database.FavoriteEntity
import com.phantom.tube.core.database.SearchHistoryDao
import com.phantom.tube.core.database.SearchHistoryEntity
import com.phantom.tube.core.database.SubscriptionDao
import com.phantom.tube.core.database.SubscriptionEntity
import com.phantom.tube.core.database.WatchHistoryDao
import com.phantom.tube.core.database.WatchHistoryEntity
import com.phantom.tube.data.model.VideoItem
import com.phantom.tube.data.repository.PhantomRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhantomRepositoryTest {

    private class FakeWatchHistoryDao : WatchHistoryDao {
        private val items = MutableStateFlow<Map<String, WatchHistoryEntity>>(emptyMap())

        override suspend fun insertOrUpdate(entry: WatchHistoryEntity) {
            items.value = items.value + (entry.videoId to entry)
        }

        override fun getAllHistory(): Flow<List<WatchHistoryEntity>> =
            items.map { it.values.sortedByDescending { e -> e.watchedAt } }

        override suspend fun getRecentWatched(limit: Int): List<WatchHistoryEntity> =
            items.value.values.sortedByDescending { it.watchedAt }.take(limit)

        override suspend fun getEntry(videoId: String): WatchHistoryEntity? = items.value[videoId]

        override suspend fun getLastPosition(videoId: String): Long? = items.value[videoId]?.lastPositionMs

        override suspend fun delete(videoId: String) {
            items.value = items.value - videoId
        }

        override suspend fun clearAll() {
            items.value = emptyMap()
        }
    }

    private class FakeFavoriteDao : FavoriteDao {
        private val items = MutableStateFlow<Map<String, FavoriteEntity>>(emptyMap())

        override suspend fun insert(favorite: FavoriteEntity) {
            items.value = items.value + (favorite.videoId to favorite)
        }

        override fun getAllFavorites(): Flow<List<FavoriteEntity>> =
            items.map { it.values.sortedByDescending { e -> e.savedAt } }

        override fun isFavorite(videoId: String): Flow<Boolean> =
            items.map { videoId in it }

        override suspend fun delete(videoId: String) {
            items.value = items.value - videoId
        }
    }

    private class FakeSearchHistoryDao : SearchHistoryDao {
        private val items = MutableStateFlow<Map<String, SearchHistoryEntity>>(emptyMap())

        override suspend fun insertOrUpdate(entry: SearchHistoryEntity) {
            items.value = items.value + (entry.query to entry)
        }

        override fun getRecentHistory(limit: Int): Flow<List<SearchHistoryEntity>> =
            items.map { it.values.sortedByDescending { e -> e.searchedAt }.take(limit) }

        override suspend fun delete(query: String) {
            items.value = items.value - query
        }

        override suspend fun clearAll() {
            items.value = emptyMap()
        }
    }

    private class FakeSubscriptionDao : SubscriptionDao {
        private val items = MutableStateFlow<Map<String, SubscriptionEntity>>(emptyMap())

        override suspend fun insert(subscription: SubscriptionEntity) {
            items.value = items.value + (subscription.channelId to subscription)
        }

        override fun getAllSubscriptions(): Flow<List<SubscriptionEntity>> =
            items.map { it.values.sortedByDescending { e -> e.subscribedAt } }

        override suspend fun getRecentSubscriptions(limit: Int): List<SubscriptionEntity> =
            items.value.values.sortedByDescending { it.subscribedAt }.take(limit)

        override fun isSubscribed(channelId: String): Flow<Boolean> =
            items.map { channelId in it }

        override suspend fun delete(channelId: String) {
            items.value = items.value - channelId
        }

        override fun getSubscriptionCount(): Flow<Int> = items.map { it.size }
    }

    private class FakeDownloadDao : DownloadDao {
        private val items = MutableStateFlow<Map<String, DownloadEntity>>(emptyMap())

        override suspend fun insert(download: DownloadEntity) {
            items.value = items.value + (download.id to download)
        }

        override fun getAllDownloads(): Flow<List<DownloadEntity>> =
            items.map { it.values.sortedByDescending { e -> e.downloadedAt } }

        override fun isDownloaded(videoId: String): Flow<Boolean> =
            items.map { map -> map.values.any { it.videoId == videoId } }

        override suspend fun delete(id: String) {
            items.value = items.value - id
        }

        override suspend fun deleteByVideoId(videoId: String) {
            items.value = items.value.filterValues { it.videoId != videoId }
        }

        override suspend fun clearAll() {
            items.value = emptyMap()
        }
    }

    private fun createRepo() = PhantomRepository(
        watchHistoryDao = FakeWatchHistoryDao(),
        favoriteDao = FakeFavoriteDao(),
        searchHistoryDao = FakeSearchHistoryDao(),
        subscriptionDao = FakeSubscriptionDao(),
        downloadDao = FakeDownloadDao()
    )

    @Test
    fun testGetLastPositionThresholds() = runBlocking {
        val repo = createRepo()
        val video = VideoItem(id = "v1", title = "Title", channelTitle = "Chan", thumbnailUrl = "u")

        repo.recordWatch(video, positionMs = 3000L, durationMs = 100_000L)
        assertEquals(0L, repo.getLastPosition("v1"))

        repo.recordWatch(video, positionMs = 45_000L, durationMs = 100_000L)
        assertEquals(45_000L, repo.getLastPosition("v1"))

        repo.recordWatch(video, positionMs = 92_000L, durationMs = 100_000L)
        assertEquals(0L, repo.getLastPosition("v1"))

        repo.recordWatch(video, positionMs = 95_000L, durationMs = 100_000L)
        assertEquals(0L, repo.getLastPosition("v1"))
    }

    @Test
    fun testToggleFavorite() = runBlocking {
        val repo = createRepo()
        val video = VideoItem(id = "fav1", title = "Fav Video", channelTitle = "Chan", thumbnailUrl = "u")

        assertFalse(repo.isFavorite("fav1").first())
        repo.toggleFavorite(video, isFav = false)
        assertTrue(repo.isFavorite("fav1").first())
        repo.toggleFavorite(video, isFav = true)
        assertFalse(repo.isFavorite("fav1").first())
    }

    @Test
    fun testSaveSearchQueryTrimsAndIgnoresBlank() = runBlocking {
        val repo = createRepo()
        repo.saveSearchQuery("   ")
        assertTrue(repo.getSearchHistory().first().isEmpty())

        repo.saveSearchQuery("  kotlin compose  ")
        val history = repo.getSearchHistory().first()
        assertEquals(1, history.size)
        assertEquals("kotlin compose", history[0].query)
    }
}

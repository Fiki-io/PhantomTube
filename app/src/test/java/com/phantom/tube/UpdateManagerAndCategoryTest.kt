package com.phantom.tube

import com.phantom.tube.core.network.PhantomHttpClient
import com.phantom.tube.core.update.UpdateManager
import com.phantom.tube.data.download.PhantomDownloadEngine
import com.phantom.tube.data.download.PhantomDownloader
import com.phantom.tube.ui.components.HomeCategory
import com.phantom.tube.ui.screens.home.buildHomeCategoryQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManagerAndCategoryTest {

    @Test
    fun testSafeReleaseUrlValidation() {
        assertTrue(UpdateManager.isSafeReleaseUrl("https://github.com/Fiki-io/PhantomTube/releases/latest"))
        assertTrue(UpdateManager.isSafeReleaseUrl("https://github.com/Fiki-io/PhantomTube/releases/download/v2.11.27/PhantomTube.apk"))
        assertFalse(UpdateManager.isSafeReleaseUrl("http://github.com/Fiki-io/PhantomTube/releases/latest"))
        assertFalse(UpdateManager.isSafeReleaseUrl(""))
        assertFalse(UpdateManager.isSafeReleaseUrl("   "))
        assertFalse(UpdateManager.isSafeReleaseUrl("javascript:alert(1)"))
        assertFalse(UpdateManager.isSafeReleaseUrl("file:///sdcard/app.apk"))
        assertFalse(UpdateManager.isSafeReleaseUrl("https:///missing-host"))
        assertFalse(UpdateManager.isSafeReleaseUrl("https://user:pass@github.com/Fiki-io/PhantomTube"))
    }

    @Test
    fun testHomeCategoryQueryLocalization() {
        assertEquals("trending", buildHomeCategoryQuery(HomeCategory.ALL, "GLOBAL", "en"))
        assertEquals("trending indonesia", buildHomeCategoryQuery(HomeCategory.ALL, "ID", "id"))
        assertEquals("lagu hits indonesia", buildHomeCategoryQuery(HomeCategory.MUSIC, "ID", "id"))
        assertEquals("音楽 japan", buildHomeCategoryQuery(HomeCategory.MUSIC, "JP", "ja"))
        assertEquals("noticias spain", buildHomeCategoryQuery(HomeCategory.NEWS, "ES", "es"))
        assertEquals("аниме", buildHomeCategoryQuery(HomeCategory.ANIMATION, "RU", "ru"))
    }

    @Test
    fun testDownloaderNotificationIdsAreUniqueAndIncreasing() {
        val ids = (1..20).map { PhantomDownloader.nextNotificationId() }
        assertEquals(ids.size, ids.toSet().size)
        for (i in 1 until ids.size) {
            assertTrue(ids[i] > ids[i - 1])
        }
    }

    @Test
    fun testHttpsDowngradeAndDownloadUrlValidation() {
        assertTrue(PhantomHttpClient.isHttpsDowngrade("https", "http"))
        assertTrue(PhantomHttpClient.isHttpsDowngrade("HTTPS", "HTTP"))
        assertFalse(PhantomHttpClient.isHttpsDowngrade("https", "https"))
        assertFalse(PhantomHttpClient.isHttpsDowngrade("http", "https"))
        assertFalse(PhantomHttpClient.isHttpsDowngrade("http", "http"))

        assertTrue(PhantomDownloadEngine.isSafeHttpsUrl("https://cdn.example.com/file.mp3"))
        assertFalse(PhantomDownloadEngine.isSafeHttpsUrl("http://cdn.example.com/file.mp3"))
        assertFalse(PhantomDownloadEngine.isSafeHttpsUrl("file:///sdcard/file.mp3"))
        assertFalse(PhantomDownloadEngine.isSafeHttpsUrl("https://user:pass@cdn.example.com/file.mp3"))
        assertFalse(PhantomDownloadEngine.isSafeHttpsUrl(""))
    }
}

package com.phantom.tube

import com.phantom.tube.core.config.PhantomConfig
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhantomConfigTest {

    @After
    fun resetLock() {
        val field = PhantomConfig::class.java.getDeclaredField("engineLocked")
        field.isAccessible = true
        field.setBoolean(PhantomConfig, false)
    }

    @Test
    fun testBuildCleanWebViewUserAgentStripsWvAndVersion() {
        val raw = "Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/125.0.0.0 Mobile Safari/537.36"
        val cleaned = PhantomConfig.buildCleanWebViewUserAgent(raw)
        assertFalse(cleaned.contains("; wv"))
        assertFalse(cleaned.contains("Version/4.0"))
        assertTrue(cleaned.contains("Chrome/125.0.0.0"))
    }

    @Test
    fun testBuildCleanWebViewUserAgentFallbackWhenBlank() {
        assertEquals(PhantomConfig.getUserAgent(), PhantomConfig.buildCleanWebViewUserAgent("   "))
        assertEquals(PhantomConfig.getUserAgent(), PhantomConfig.buildCleanWebViewUserAgent(null))
    }

    @Test
    fun testClassifyRequestUrl() {
        assertEquals(1, PhantomConfig.classifyRequestUrl("https://appassets.androidplatform.net/engine/render?v=abc"))
        assertEquals(2, PhantomConfig.classifyRequestUrl("https://www.youtube.com/embed/abc123"))
        assertEquals(3, PhantomConfig.classifyRequestUrl("https://www.youtube.com/s/player/abc/www-player.css"))
        assertEquals(4, PhantomConfig.classifyRequestUrl("https://doubleclick.net/pagead/view"))
        assertEquals(4, PhantomConfig.classifyRequestUrl("https://i.ytimg.com/vi/abc/hqdefault.jpg", isBackgroundMode = true))
        assertEquals(0, PhantomConfig.classifyRequestUrl("https://rr1.googlevideo.com/videoplayback", isBackgroundMode = true))
    }

    @Test
    fun testApplyVersionPolicyLocksEndpoints() {
        assertTrue(PhantomConfig.applyVersionPolicy(currentCode = 10, minCode = 8, forceUpdate = false))
        assertFalse(PhantomConfig.isLocked())
        assertTrue(PhantomConfig.getSearchEndpoint().isNotBlank())

        assertFalse(PhantomConfig.applyVersionPolicy(currentCode = 5, minCode = 8, forceUpdate = false))
        assertTrue(PhantomConfig.isLocked())
        assertEquals("", PhantomConfig.getSearchEndpoint())
        assertEquals("", PhantomConfig.getNextEndpoint())
        assertEquals("", PhantomConfig.getBrowseEndpoint())
        assertTrue(PhantomConfig.getSuggestEndpoints("test").isEmpty())
        assertEquals("", PhantomConfig.getDownloadKeyEndpoint("abc"))
        assertEquals("", PhantomConfig.getDownloadConverterEndpoint())
    }
}

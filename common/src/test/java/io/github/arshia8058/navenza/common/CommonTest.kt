package io.github.arshia8058.navenza.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommonTest {
    @Test fun ipv4StaysHttp() {
        assertEquals("http://192.168.1.1:8080/", UrlNormalizer.normalize("192.168.1.1:8080/"))
    }
    @Test fun aboutBlankPreserved() {
        assertEquals("about:blank", UrlNormalizer.normalize("about:blank"))
    }
    @Test fun searchEngineChoiceRespected() {
        assertTrue(UrlNormalizer.normalize("hello world", SearchEngine.GOOGLE)
            .contains("google.com/search"))
    }
    @Test fun hostExtraction() {
        assertEquals("example.com", UrlNormalizer.hostOf("https://Example.com/path"))
        assertTrue(UrlNormalizer.isSecure("https://example.com"))
        assertFalse(UrlNormalizer.isSecure("http://example.com"))
    }
    @Test fun dangerousPermissionsFlagged() {
        val flagged = DangerousPermissions.flag(
            listOf("storage", "cookies", "nativeMessaging"),
            listOf("<all_urls>")
        )
        assertEquals(listOf("cookies", "nativeMessaging", "<all_urls>"), flagged)
    }
}

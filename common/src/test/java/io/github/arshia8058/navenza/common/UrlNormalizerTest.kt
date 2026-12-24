package io.github.arshia8058.navenza.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlNormalizerTest {
    @Test fun bareHostBecomesHttps() {
        assertEquals("https://example.com/path", UrlNormalizer.normalize("example.com/path"))
    }
    @Test fun wordsBecomeSearch() {
        assertTrue(UrlNormalizer.normalize("hello world").contains("duckduckgo.com"))
    }
    @Test fun localhostStaysHttp() {
        assertEquals("http://localhost:8080/", UrlNormalizer.normalize("localhost:8080/"))
    }
    @Test fun schemePreserved() {
        assertEquals("https://example.com", UrlNormalizer.normalize("https://example.com"))
    }
}

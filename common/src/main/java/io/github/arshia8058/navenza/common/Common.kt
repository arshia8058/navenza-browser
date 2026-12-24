package io.github.arshia8058.navenza.common

import java.net.IDN
import java.net.URLEncoder

enum class SearchEngine(val label: String, val template: String) {
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s"),
    BRAVE("Brave", "https://search.brave.com/search?q=%s");

    fun searchUrl(query: String): String =
        template.format(URLEncoder.encode(query, Charsets.UTF_8.name()))
}

object UrlNormalizer {
    private val scheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*", RegexOption.DOT_MATCHES_ALL)
    private val hostLike = Regex(
        "^([a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,}(:\\d{1,5})?([/?#].*)?$"
    )
    private val localhost = Regex("^localhost(:\\d{1,5})?([/?#].*)?$", RegexOption.IGNORE_CASE)
    private val ipv4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d{1,5})?([/?#].*)?$")

    /** Returns a loadable URL, or a search URL when [input] is not host-like. */
    fun normalize(input: String, engine: SearchEngine = SearchEngine.DUCKDUCKGO): String {
        val text = input.trim()
        if (text.isEmpty()) return "about:blank"
        if (text.startsWith("about:") || text.startsWith("data:")) return text
        if (scheme.matches(text)) return text
        if (text.contains(' ') || text.contains('\n')) return engine.searchUrl(text)
        if (localhost.matches(text) || ipv4.matches(text)) return "http://$text"
        if (hostLike.matches(text)) {
            val host = text.substringBefore('/').substringBefore('?').substringBefore('#')
                .substringBefore(':')
            val ascii = runCatching { IDN.toASCII(host) }.getOrDefault(host)
            return "https://" + text.replaceFirst(host, ascii)
        }
        return engine.searchUrl(text)
    }

    fun hostOf(url: String): String? = runCatching {
        java.net.URI(url).host?.lowercase()
    }.getOrNull()

    fun isSecure(url: String): Boolean = url.startsWith("https://", ignoreCase = true)
}

enum class Compatibility { COMPATIBLE, PARTIALLY_COMPATIBLE, UNSUPPORTED }

object DangerousPermissions {
    private val dangerous = setOf(
        "nativeMessaging", "proxy", "cookies", "history", "downloads",
        "webRequestBlocking", "browsingData", "privacy", "management",
        "tabs", "<all_urls>", "*://*/*"
    )

    fun flag(permissions: Collection<String>, origins: Collection<String>): List<String> =
        (permissions + origins).filter { it in dangerous }.distinct()
}

/** Manifest keys/APIs Firefox for Android does not provide to extensions. */
object AndroidExtensionLimits {
    val unsupportedManifestKeys = setOf(
        "chrome_url_overrides", "chrome_settings_overrides", "commands",
        "omnibox", "sidebar_action", "devtools_page"
    )
}

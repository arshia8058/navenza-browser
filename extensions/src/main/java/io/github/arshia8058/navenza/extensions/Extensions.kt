package io.github.arshia8058.navenza.extensions

import io.github.arshia8058.navenza.common.AndroidExtensionLimits
import io.github.arshia8058.navenza.common.Compatibility
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.ZipInputStream

data class PackageReport(
    val format: String,
    val name: String?,
    val version: String?,
    val geckoId: String?,
    val permissions: List<String>,
    val hostPermissions: List<String>,
    val unsupportedKeys: List<String>,
    val compatibility: Compatibility,
    val problems: List<String>
)

/**
 * Inspects an extension archive in memory without extracting it.
 * Only signed XPI packages are installable permanently; Gecko performs the
 * signature verification. CRX and unsigned ZIP are reported, never installed.
 */
object PackageInspector {
    private const val MAX_ENTRIES = 4_000
    private const val MAX_UNCOMPRESSED = 100L * 1024 * 1024
    private const val MAX_MANIFEST = 1024 * 1024

    fun inspect(fileName: String, bytes: ByteArray): PackageReport {
        val problems = mutableListOf<String>()
        val lower = fileName.lowercase()
        val format = when {
            lower.endsWith(".xpi") -> "XPI"
            lower.endsWith(".crx") -> "CRX"
            lower.endsWith(".zip") -> "ZIP"
            else -> "UNKNOWN"
        }
        if (format == "CRX") problems += "CRX is a Chrome package; a Firefox/AMO XPI edition is required."
        if (format == "ZIP") problems += "Unsigned ZIP cannot be installed permanently; a signed XPI is required."
        if (format == "UNKNOWN") problems += "Unknown package format."

        var manifestText: String? = null
        var entries = 0
        var total = 0L
        // CRX has a header before the ZIP payload; we only inspect the manifest
        // for reporting, so locate the ZIP signature when needed.
        val zipStart = if (format == "CRX") indexOfZip(bytes) else 0
        if (zipStart < 0) {
            problems += "No ZIP payload found."
        } else {
            ZipInputStream(ByteArrayInputStream(bytes, zipStart, bytes.size - zipStart)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entries++
                    if (entries > MAX_ENTRIES) { problems += "Too many entries."; break }
                    val name = entry.name.replace('\\', '/')
                    if (name.startsWith("/") || name.split('/').contains("..")) {
                        problems += "Unsafe entry path: $name"
                    }
                    val data = zip.readBytes()
                    total += data.size
                    if (total > MAX_UNCOMPRESSED) { problems += "Archive too large when uncompressed."; break }
                    if (name == "manifest.json") {
                        if (data.size > MAX_MANIFEST) problems += "manifest.json too large."
                        else manifestText = data.toString(Charsets.UTF_8)
                    }
                    zip.closeEntry()
                }
            }
        }

        if (manifestText == null) {
            problems += "manifest.json not found at archive root."
            return PackageReport(format, null, null, null, emptyList(), emptyList(),
                emptyList(), Compatibility.UNSUPPORTED, problems)
        }
        val manifest = runCatching { JSONObject(manifestText) }.getOrElse {
            problems += "manifest.json is not valid JSON."
            return PackageReport(format, null, null, null, emptyList(), emptyList(),
                emptyList(), Compatibility.UNSUPPORTED, problems)
        }
        val permissions = manifest.optJSONArray("permissions").toStringList()
        val hostPermissions = manifest.optJSONArray("host_permissions").toStringList() +
            permissions.filter { it.contains("://") || it == "<all_urls>" }
        val unsupported = AndroidExtensionLimits.unsupportedManifestKeys
            .filter { manifest.has(it) }
        val geckoId = manifest.optJSONObject("browser_specific_settings")
            ?.optJSONObject("gecko")?.optString("id")?.takeIf { it.isNotBlank() }
        if (geckoId == null) problems += "No browser_specific_settings.gecko.id; permanent install may be rejected."

        val compatibility = when {
            format != "XPI" || problems.any { it.startsWith("Unsafe") || it.startsWith("Too") } ->
                Compatibility.UNSUPPORTED
            unsupported.isNotEmpty() -> Compatibility.PARTIALLY_COMPATIBLE
            else -> Compatibility.PARTIALLY_COMPATIBLE // until a recorded device test passes
        }
        return PackageReport(
            format = format,
            name = manifest.optString("name").takeIf { it.isNotBlank() },
            version = manifest.optString("version").takeIf { it.isNotBlank() },
            geckoId = geckoId,
            permissions = permissions,
            hostPermissions = hostPermissions.distinct(),
            unsupportedKeys = unsupported,
            compatibility = compatibility,
            problems = problems
        )
    }

    private fun indexOfZip(bytes: ByteArray): Int {
        for (i in 0 until bytes.size - 3) {
            if (bytes[i] == 'P'.code.toByte() && bytes[i + 1] == 'K'.code.toByte() &&
                bytes[i + 2] == 3.toByte() && bytes[i + 3] == 4.toByte()
            ) return i
        }
        return -1
    }

    private fun org.json.JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotBlank() } }
    }
}

data class StoreExtension(
    val slug: String,
    val name: String,
    val summary: String,
    val author: String,
    val version: String,
    val downloadUrl: String?,
    val iconUrl: String?,
    val weeklyDownloads: Long,
    val rating: Double?,
    val permissions: List<String>
)

/** Mozilla Add-ons (AMO) public API v5 client, filtered to Android. */
object AmoClient {
    private const val BASE = "https://addons.mozilla.org/api/v5/addons/search/"

    fun search(query: String, geckoMajor: Int, pageSize: Int = 25): List<StoreExtension> {
        val params = linkedMapOf(
            "app" to "android",
            "appversion" to geckoMajor.toString(),
            "type" to "extension",
            "page_size" to pageSize.toString(),
            "sort" to if (query.isBlank()) "weekly_downloads" else "relevance"
        )
        if (query.isNotBlank()) params["q"] = query
        val url = BASE + "?" + params.entries.joinToString("&") {
            "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}"
        }
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 20_000
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "NavenzaBrowser/0.1.0 (Android)")
        try {
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("AMO returned HTTP ${conn.responseCode}")
            }
            val body = conn.inputStream.bufferedReader().readText()
            val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
            return (0 until results.length()).mapNotNull { i ->
                val item = results.optJSONObject(i) ?: return@mapNotNull null
                val current = item.optJSONObject("current_version")
                val file = current?.optJSONObject("file")
                    ?: current?.optJSONArray("files")?.optJSONObject(0)
                val name = localized(item.optJSONObject("name"))
                if (name.isBlank()) return@mapNotNull null
                StoreExtension(
                    slug = item.optString("slug"),
                    name = name,
                    summary = localized(item.optJSONObject("summary")),
                    author = item.optJSONArray("authors")?.optJSONObject(0)
                        ?.optString("name").orEmpty(),
                    version = current?.optString("version").orEmpty(),
                    downloadUrl = file?.optString("url")?.takeIf { it.isNotBlank() },
                    iconUrl = item.optString("icon_url").takeIf { it.isNotBlank() },
                    weeklyDownloads = item.optLong("weekly_downloads"),
                    rating = item.optJSONObject("ratings")?.optDouble("average")
                        ?.takeIf { !it.isNaN() },
                    permissions = (file?.optJSONArray("permissions") ?: current?.optJSONArray("permissions"))
                        ?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }
                        ?: emptyList()
                )
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun localized(obj: JSONObject?): String {
        if (obj == null) return ""
        return obj.optString("en-US").ifBlank {
            obj.keys().asSequence().firstOrNull()?.let { obj.optString(it) }.orEmpty()
        }
    }
}

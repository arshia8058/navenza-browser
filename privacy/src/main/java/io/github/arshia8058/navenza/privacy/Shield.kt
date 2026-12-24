package io.github.arshia8058.navenza.privacy

enum class ProtectionLevel { OFF, STANDARD, STRICT }

data class FilterList(
    val id: String,
    val name: String,
    val url: String,
    val license: String,
    val enabledByDefault: Boolean
)

/**
 * Navenza Shield filter sources. Lists are downloaded from their publishers at
 * runtime (never bundled), so their licenses stay with the publishers and
 * updates do not need an app release.
 */
object ShieldCatalog {
    val lists = listOf(
        FilterList(
            "easylist", "EasyList",
            "https://easylist.to/easylist/easylist.txt",
            "GPL-3.0 / CC BY-SA 3.0", true
        ),
        FilterList(
            "easyprivacy", "EasyPrivacy",
            "https://easylist.to/easylist/easyprivacy.txt",
            "GPL-3.0 / CC BY-SA 3.0", true
        ),
        FilterList(
            "ublock-filters", "uBlock filters",
            "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/filters.txt",
            "GPL-3.0", false
        ),
        FilterList(
            "adguard-base", "AdGuard Base",
            "https://filters.adtidy.org/extension/chromium/filters/2.txt",
            "GPL-3.0", false
        )
    )
}

data class ShieldStats(
    val blockedTotal: Long = 0,
    val ruleCount: Int = 0,
    val lastUpdatedEpochMs: Long = 0,
    val lastError: String? = null
)

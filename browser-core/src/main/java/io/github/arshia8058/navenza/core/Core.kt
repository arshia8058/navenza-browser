package io.github.arshia8058.navenza.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import io.github.arshia8058.navenza.common.SearchEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

@Entity(tableName = "history")
data class HistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val visitedAt: Long
)

@Entity(tableName = "bookmarks")
data class Bookmark(
    @PrimaryKey val url: String,
    val title: String,
    val createdAt: Long
)

@Entity(tableName = "downloads")
data class DownloadRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val fileName: String,
    val systemDownloadId: Long,
    val createdAt: Long
)

@Entity(tableName = "saved_tabs")
data class SavedTab(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val position: Int
)

@Dao
interface BrowserDao {
    @Insert suspend fun addHistory(entry: HistoryEntry)
    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT 500")
    fun history(): Flow<List<HistoryEntry>>
    @Query("DELETE FROM history") suspend fun clearHistory()
    @Query("DELETE FROM history WHERE id = :id") suspend fun deleteHistory(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addBookmark(bookmark: Bookmark)
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun bookmarks(): Flow<List<Bookmark>>
    @Query("DELETE FROM bookmarks WHERE url = :url") suspend fun deleteBookmark(url: String)
    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE url = :url)")
    fun isBookmarked(url: String): Flow<Boolean>

    @Insert suspend fun addDownload(record: DownloadRecord)
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC LIMIT 200")
    fun downloads(): Flow<List<DownloadRecord>>
    @Query("DELETE FROM downloads WHERE id = :id") suspend fun deleteDownload(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveTabs(tabs: List<SavedTab>)
    @Query("SELECT * FROM saved_tabs ORDER BY position ASC")
    suspend fun savedTabs(): List<SavedTab>
    @Query("DELETE FROM saved_tabs") suspend fun clearSavedTabs()
}

@Database(
    entities = [HistoryEntry::class, Bookmark::class, DownloadRecord::class, SavedTab::class],
    version = 1,
    exportSchema = false
)
abstract class NavenzaDatabase : RoomDatabase() {
    abstract fun dao(): BrowserDao

    companion object {
        @Volatile private var instance: NavenzaDatabase? = null
        fun get(context: Context): NavenzaDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext, NavenzaDatabase::class.java, "navenza.db"
            ).build().also { instance = it }
        }
    }
}

private val Context.dataStore by preferencesDataStore(name = "navenza_settings")

data class BrowserSettings(
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val homeUrl: String = "about:blank",
    val desktopMode: Boolean = false,
    val lowRamMode: Boolean = false,
    val shieldLevel: String = "STANDARD",
    val shieldWhitelist: Set<String> = emptySet(),
    val restoreTabs: Boolean = true
)

class SettingsStore(private val context: Context) {
    private val engineKey = stringPreferencesKey("search_engine")
    private val homeKey = stringPreferencesKey("home_url")
    private val desktopKey = booleanPreferencesKey("desktop_mode")
    private val lowRamKey = booleanPreferencesKey("low_ram_mode")
    private val shieldKey = stringPreferencesKey("shield_level")
    private val whitelistKey = stringSetPreferencesKey("shield_whitelist")
    private val restoreKey = booleanPreferencesKey("restore_tabs")

    val settings: Flow<BrowserSettings> = context.dataStore.data.map { prefs ->
        BrowserSettings(
            searchEngine = runCatching {
                SearchEngine.valueOf(prefs[engineKey] ?: SearchEngine.DUCKDUCKGO.name)
            }.getOrDefault(SearchEngine.DUCKDUCKGO),
            homeUrl = prefs[homeKey] ?: "about:blank",
            desktopMode = prefs[desktopKey] ?: false,
            lowRamMode = prefs[lowRamKey] ?: false,
            shieldLevel = prefs[shieldKey] ?: "STANDARD",
            shieldWhitelist = prefs[whitelistKey] ?: emptySet(),
            restoreTabs = prefs[restoreKey] ?: true
        )
    }

    suspend fun setSearchEngine(engine: SearchEngine) =
        context.dataStore.edit { it[engineKey] = engine.name }
    suspend fun setHomeUrl(url: String) = context.dataStore.edit { it[homeKey] = url }
    suspend fun setDesktopMode(value: Boolean) = context.dataStore.edit { it[desktopKey] = value }
    suspend fun setLowRamMode(value: Boolean) = context.dataStore.edit { it[lowRamKey] = value }
    suspend fun setShieldLevel(value: String) = context.dataStore.edit { it[shieldKey] = value }
    suspend fun setWhitelist(value: Set<String>) = context.dataStore.edit { it[whitelistKey] = value }
    suspend fun setRestoreTabs(value: Boolean) = context.dataStore.edit { it[restoreKey] = value }
}

/**
 * Exactly one GeckoRuntime per process. Gecko owns rendering, networking,
 * TLS, site storage and extension execution/signature verification.
 */
object RuntimeHolder {
    @Volatile private var runtime: GeckoRuntime? = null

    fun get(context: Context): GeckoRuntime = runtime ?: synchronized(this) {
        runtime ?: GeckoRuntime.create(
            context.applicationContext,
            GeckoRuntimeSettings.Builder()
                .contentBlocking(
                    ContentBlocking.Settings.Builder()
                        .antiTracking(ContentBlocking.AntiTracking.DEFAULT)
                        .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS)
                        .build()
                )
                .build()
        ).also { runtime = it }
    }
}

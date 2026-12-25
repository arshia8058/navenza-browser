package io.github.arshia8058.navenza

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.webkit.URLUtil
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.arshia8058.navenza.common.Compatibility
import io.github.arshia8058.navenza.common.DangerousPermissions
import io.github.arshia8058.navenza.common.SearchEngine
import io.github.arshia8058.navenza.common.UrlNormalizer
import io.github.arshia8058.navenza.core.*
import io.github.arshia8058.navenza.extensions.AmoClient
import io.github.arshia8058.navenza.extensions.PackageInspector
import io.github.arshia8058.navenza.extensions.PackageReport
import io.github.arshia8058.navenza.extensions.StoreExtension
import io.github.arshia8058.navenza.privacy.ProtectionLevel
import io.github.arshia8058.navenza.privacy.ShieldCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.util.UUID

class NavenzaApp : Application()

private val Ink = Color(0xFF1F1F1F)
private val Panel = Color(0xFF2B2B2B)
private val Teal = Color(0xFF8AB4F8)
private val Violet = Color(0xFF8AB4F8)
private val Amber = Color(0xFFF9AB78)
private val Cloud = Color(0xFFE3E3E3)
private val Muted = Color(0xFF9AA0A6)

enum class Screen { BROWSER, TABS, EXTENSIONS, STORE, SHIELD, PRIVACY, DOWNLOADS, BOOKMARKS, HISTORY, SETTINGS, ABOUT }

class TabState(
    val id: String = UUID.randomUUID().toString(),
    initialUrl: String = "about:blank",
    val isPrivate: Boolean = false
) {
    var url by mutableStateOf(initialUrl)
    var title by mutableStateOf(if (isPrivate) "Private tab" else "New tab")
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var progress by mutableStateOf(0)
    var loading by mutableStateOf(false)
    var secure by mutableStateOf(false)
    var session: GeckoSession? = null
    var lastHistoryUrl: String? = null
    var suspended by mutableStateOf(false)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val startUrl = intent?.dataString
        setContent { NavenzaRoot(startUrl) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }
}

@Composable
private fun NavenzaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Teal, secondary = Violet, tertiary = Amber,
            background = Ink, surface = Panel, onBackground = Cloud, onSurface = Cloud
        ),
        content = content
    )
}

@Composable
private fun NavenzaRoot(startUrl: String?) {
    NavenzaTheme {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val runtime = remember { RuntimeHolder.get(context) }
        val dao = remember { NavenzaDatabase.get(context).dao() }
        val settingsStore = remember { SettingsStore(context) }
        val settings by settingsStore.settings.collectAsState(initial = BrowserSettings())
        val tabs = remember { mutableStateListOf<TabState>() }
        var selectedId by remember { mutableStateOf<String?>(null) }
        var screen by remember { mutableStateOf(Screen.BROWSER) }
        var addressText by remember { mutableStateOf("") }
        var menuOpen by remember { mutableStateOf(false) }
        var blockedCount by remember { mutableLongStateOf(0L) }
        var pendingInstall by remember {
            mutableStateOf<Pair<WebExtension, (Boolean) -> Unit>?>(null)
        }
        var statusMessage by remember { mutableStateOf<String?>(null) }

        val selected = tabs.firstOrNull { it.id == selectedId } ?: tabs.firstOrNull()

        fun toast(message: String) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                statusMessage = message
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }

        fun createSession(tab: TabState): GeckoSession {
            val sessionSettings = GeckoSessionSettings.Builder()
                .usePrivateMode(tab.isPrivate)
                .useTrackingProtection(settings.shieldLevel != ProtectionLevel.OFF.name)
                .userAgentMode(
                    if (settings.desktopMode) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                    else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                )
                .viewportMode(
                    if (settings.desktopMode) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                    else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
                )
                .suspendMediaWhenInactive(true)
                .build()
            val session = GeckoSession(sessionSettings)
            session.navigationDelegate = object : GeckoSession.NavigationDelegate {
                override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                    tab.canGoBack = canGoBack
                }
                override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                    tab.canGoForward = canGoForward
                }
                override fun onLocationChange(
                    session: GeckoSession,
                    url: String?,
                    permissions: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                    hasUserGesture: Boolean
                ) {
                    if (url != null) {
                        tab.url = url
                        tab.secure = UrlNormalizer.isSecure(url)
                        if (tab.id == selectedId) addressText = if (url == "about:blank") "" else url
                        if (!tab.isPrivate && url.startsWith("http") && tab.lastHistoryUrl != url) {
                            tab.lastHistoryUrl = url
                            scope.launch {
                                dao.addHistory(
                                    HistoryEntry(url = url, title = tab.title,
                                        visitedAt = System.currentTimeMillis())
                                )
                                persistTabs(dao, tabs)
                            }
                        }
                    }
                }
                override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                    val newTab = TabState(initialUrl = uri, isPrivate = tab.isPrivate)
                    tabs.add(newTab)
                    selectedId = newTab.id
                    val newSession = createSession(newTab)
                    newTab.session = newSession
                    newSession.open(runtime)
                    screen = Screen.BROWSER
                    return GeckoResult.fromValue(newSession)
                }
            }
            session.progressDelegate = object : GeckoSession.ProgressDelegate {
                override fun onPageStart(session: GeckoSession, url: String) {
                    tab.loading = true; tab.progress = 0
                }
                override fun onPageStop(session: GeckoSession, success: Boolean) {
                    tab.loading = false; tab.progress = 100
                }
                override fun onProgressChange(session: GeckoSession, progress: Int) {
                    tab.progress = progress
                }
                override fun onSecurityChange(
                    session: GeckoSession,
                    securityInfo: GeckoSession.ProgressDelegate.SecurityInformation
                ) {
                    tab.secure = securityInfo.isSecure
                }
            }
            session.contentDelegate = object : GeckoSession.ContentDelegate {
                override fun onTitleChange(session: GeckoSession, title: String?) {
                    if (!title.isNullOrBlank()) tab.title = title
                }
                override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                    val fileName = URLUtil.guessFileName(response.uri, null, null)
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                            val file = File(dir, fileName)
                            response.body?.use { input ->
                                file.outputStream().use { input.copyTo(it) }
                            }
                            dao.addDownload(
                                DownloadRecord(url = response.uri, fileName = fileName,
                                    systemDownloadId = -1, createdAt = System.currentTimeMillis())
                            )
                        }.onSuccess { withContext(Dispatchers.Main) { toast("Downloaded $fileName") } }
                            .onFailure {
                                withContext(Dispatchers.Main) {
                                    toast("Download failed: ${it.message}")
                                }
                            }
                    }
                }
                override fun onCrash(session: GeckoSession) {
                    tab.suspended = true
                    toast("Tab crashed; it will reload when selected")
                }
            }
            session.contentBlockingDelegate = object : ContentBlocking.Delegate {
                override fun onContentBlocked(
                    session: GeckoSession, event: ContentBlocking.BlockEvent
                ) {
                    blockedCount++
                }
            }
            return session
        }

        fun openTab(url: String, isPrivate: Boolean = false): TabState {
            val tab = TabState(initialUrl = url, isPrivate = isPrivate)
            val session = createSession(tab)
            tab.session = session
            session.open(runtime)
            if (url != "about:blank") session.loadUri(url)
            tabs.add(tab)
            selectedId = tab.id
            addressText = if (url == "about:blank") "" else url
            screen = Screen.BROWSER
            scope.launch { persistTabs(dao, tabs) }
            return tab
        }

        fun selectTab(tab: TabState) {
            // Low RAM: suspend inactive sessions beyond the live budget.
            val liveBudget = if (settings.lowRamMode) 2 else 6
            val live = tabs.filter { it.session?.isOpen == true && it.id != tab.id }
            if (live.size >= liveBudget) {
                live.firstOrNull { it.id != selectedId }?.let { victim ->
                    victim.session?.setActive(false)
                    victim.session?.close()
                    victim.session = null
                    victim.suspended = true
                }
            }
            tabs.forEach { it.session?.setActive(it.id == tab.id) }
            if (tab.session == null) {
                val session = createSession(tab)
                tab.session = session
                session.open(runtime)
                if (tab.url != "about:blank") session.loadUri(tab.url)
                tab.suspended = false
            }
            selectedId = tab.id
            addressText = if (tab.url == "about:blank") "" else tab.url
            screen = Screen.BROWSER
        }

        fun closeTab(tab: TabState) {
            tab.session?.close()
            tabs.remove(tab)
            if (tabs.isEmpty()) {
                openTab(settings.homeUrl)
            } else if (selectedId == tab.id) {
                selectTab(tabs.last())
            }
            scope.launch { persistTabs(dao, tabs) }
        }

        LaunchedEffect(Unit) {
            runtime.webExtensionController.setPromptDelegate(
                object : WebExtensionController.PromptDelegate {
                    override fun onInstallPromptRequest(
                        extension: WebExtension,
                        permissions: Array<String>,
                        origins: Array<String>,
                        dataCollectionPermissions: Array<String>
                    ): GeckoResult<WebExtension.PermissionPromptResponse> {
                        val result = GeckoResult<WebExtension.PermissionPromptResponse>()
                        pendingInstall = extension to { allowed ->
                            result.complete(
                                WebExtension.PermissionPromptResponse(allowed, false, false)
                            )
                        }
                        return result
                    }
                    override fun onUpdatePrompt(
                        extension: WebExtension,
                        newPermissions: Array<String>,
                        newOrigins: Array<String>,
                        newDataCollectionPermissions: Array<String>
                    ): GeckoResult<AllowOrDeny> {
                        val result = GeckoResult<AllowOrDeny>()
                        pendingInstall = extension to { allowed ->
                            result.complete(if (allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                        }
                        return result
                    }
                    override fun onOptionalPrompt(
                        extension: WebExtension,
                        permissions: Array<String>,
                        origins: Array<String>,
                        dataCollectionPermissions: Array<String>
                    ): GeckoResult<AllowOrDeny> {
                        val result = GeckoResult<AllowOrDeny>()
                        pendingInstall = extension to { allowed ->
                            result.complete(if (allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                        }
                        return result
                    }
                }
            )
            // Built-in Shield extension; Gecko verifies/owns its lifecycle.
            runtime.webExtensionController
                .ensureBuiltIn("resource://android/assets/shield/", "shield@navenza")
                .accept(
                    { ext ->
                        if (ext != null && settings.shieldLevel == ProtectionLevel.OFF.name) {
                            runtime.webExtensionController.disable(
                                ext, WebExtensionController.EnableSource.USER
                            )
                        }
                    },
                    { error -> toast("Shield init failed: ${error?.message}") }
                )
            if (tabs.isEmpty()) {
                val restored = if (settings.restoreTabs) {
                    withContext(Dispatchers.IO) { dao.savedTabs() }
                } else emptyList()
                when {
                    startUrl != null -> openTab(startUrl)
                    restored.isNotEmpty() -> {
                        restored.forEach { saved ->
                            val tab = TabState(id = saved.id, initialUrl = saved.url)
                            tab.title = saved.title
                            tab.suspended = true
                            tabs.add(tab)
                        }
                        selectTab(tabs.first())
                    }
                    else -> openTab(settings.homeUrl)
                }
            }
        }

        // Apply Shield/desktop settings live to existing sessions.
        LaunchedEffect(settings.shieldLevel, settings.desktopMode) {
            applyShieldLevel(
                runtime,
                runCatching { ProtectionLevel.valueOf(settings.shieldLevel) }
                    .getOrDefault(ProtectionLevel.STANDARD)
            )
            tabs.forEach { tab ->
                tab.session?.settings?.apply {
                    setUseTrackingProtection(settings.shieldLevel != ProtectionLevel.OFF.name)
                    setUserAgentMode(
                        if (settings.desktopMode) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                        else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                    )
                    setViewportMode(
                        if (settings.desktopMode) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                        else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
                    )
                }
            }
        }

        // Low-memory: suspend every inactive session before touching the active tab.
        DisposableEffect(Unit) {
            val callbacks = object : ComponentCallbacks2 {
                override fun onTrimMemory(level: Int) {
                    if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
                        tabs.filter { it.id != selectedId }
                            .forEach { it.session?.setActive(false) }
                    }
                }
                override fun onConfigurationChanged(newConfig: Configuration) = Unit
                @Deprecated("Deprecated in Java")
                override fun onLowMemory() = onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
            }
            context.registerComponentCallbacks(callbacks)
            onDispose { context.unregisterComponentCallbacks(callbacks) }
        }


        pendingInstall?.let { (extension, result) ->
            val meta = extension.metaData
            val dangerous = DangerousPermissions.flag(
                (meta.requiredPermissions?.toList() ?: emptyList()), (meta.requiredOrigins?.toList() ?: emptyList())
            )
            AlertDialog(
                onDismissRequest = {
                    result(false); pendingInstall = null
                },
                title = { Text("Install ${meta.name ?: extension.id}?") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("Version ${meta.version}")
                        meta.description?.let { Text(it) }
                        Spacer(Modifier.height(8.dp))
                        Text("Permissions", fontWeight = FontWeight.Bold)
                        Text((meta.requiredPermissions?.joinToString("\n") ?: "").ifBlank { "None" })
                        Text("Site access", fontWeight = FontWeight.Bold)
                        Text((meta.requiredOrigins?.joinToString("\n") ?: "").ifBlank { "None" })
                        if (dangerous.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Dangerous: ${dangerous.joinToString()}",
                                color = Amber, fontWeight = FontWeight.Bold
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        result(true); pendingInstall = null
                    }) { Text("Install") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        result(false); pendingInstall = null
                    }) { Text("Cancel") }
                }
            )
        }

        Scaffold(
            containerColor = Ink,
            topBar = {
                if (screen == Screen.BROWSER && selected != null) {
                    Column(Modifier.background(Panel)) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (selected.secure) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                contentDescription = if (selected.secure) "Secure" else "Not secure",
                                tint = if (selected.secure) Teal else Amber,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            OutlinedTextField(
                                value = addressText,
                                onValueChange = { addressText = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                placeholder = { Text("Search or enter address") },
                                shape = RoundedCornerShape(24.dp),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                    imeAction = androidx.compose.ui.text.input.ImeAction.Go
                                ),
                                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                    onGo = {
                                        val url = UrlNormalizer.normalize(
                                            addressText, settings.searchEngine
                                        )
                                        selected.session?.loadUri(url)
                                    }
                                )
                            )
                            IconButton(onClick = {
                                if (selected.loading) selected.session?.stop()
                                else selected.session?.reload()
                            }) {
                                Icon(
                                    if (selected.loading) Icons.Filled.Close else Icons.Filled.Refresh,
                                    contentDescription = "Reload or stop"
                                )
                            }
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    MenuItem("New tab") { menuOpen = false; openTab("about:blank") }
                                    MenuItem("New private tab") {
                                        menuOpen = false; openTab("about:blank", isPrivate = true)
                                    }
                                    MenuItem("Extensions") { menuOpen = false; screen = Screen.EXTENSIONS }
                                    MenuItem("Extension Store") { menuOpen = false; screen = Screen.STORE }
                                    MenuItem("Navenza Shield") { menuOpen = false; screen = Screen.SHIELD }
                                    MenuItem("Bookmarks") { menuOpen = false; screen = Screen.BOOKMARKS }
                                    MenuItem("History") { menuOpen = false; screen = Screen.HISTORY }
                                    MenuItem("Downloads") { menuOpen = false; screen = Screen.DOWNLOADS }
                                    MenuItem("Privacy") { menuOpen = false; screen = Screen.PRIVACY }
                                    MenuItem("Settings") { menuOpen = false; screen = Screen.SETTINGS }
                                    MenuItem("About") { menuOpen = false; screen = Screen.ABOUT }
                                }
                            }
                        }
                        if (selected.loading) {
                            LinearProgressIndicator(
                                progress = { selected.progress / 100f },
                                modifier = Modifier.fillMaxWidth(),
                                color = Teal
                            )
                        }
                    }
                } else if (screen != Screen.BROWSER) {
                    Row(
                        Modifier.fillMaxWidth().background(Panel).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { screen = Screen.BROWSER }) {
                            Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Text(screenTitle(screen), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            bottomBar = {
                if (screen == Screen.BROWSER && selected != null) {
                    Row(
                        Modifier.fillMaxWidth().background(Panel).padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { selected.session?.goBack() },
                            enabled = selected.canGoBack
                        ) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
                        IconButton(
                            onClick = { selected.session?.goForward() },
                            enabled = selected.canGoForward
                        ) { Icon(Icons.Filled.ArrowForward, contentDescription = "Forward") }
                        BadgedBox(badge = { Badge { Text(tabs.size.toString()) } }) {
                            IconButton(onClick = { screen = Screen.TABS }) {
                                Icon(Icons.Filled.Tab, contentDescription = "Tabs")
                            }
                        }
                        IconButton(onClick = {
                            scope.launch {
                                dao.addBookmark(
                                    Bookmark(selected.url, selected.title, System.currentTimeMillis())
                                )
                                toast("Bookmarked")
                            }
                        }) { Icon(Icons.Filled.BookmarkBorder, contentDescription = "Bookmark") }
                        IconButton(onClick = {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, selected.url)
                            }
                            context.startActivity(Intent.createChooser(share, "Share page"))
                        }) { Icon(Icons.Filled.Share, contentDescription = "Share") }
                    }
                }
            }
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize().background(Ink)) {
                when (screen) {
                    Screen.BROWSER -> {
                        if (selected != null) {
                            if (selected.url == "about:blank") {
                                HomeScreen(
                                    isPrivate = selected.isPrivate,
                                    onOpen = { url -> selected.session?.loadUri(url) },
                                    onSearch = { query ->
                                        selected.session?.loadUri(
                                            UrlNormalizer.normalize(query, settings.searchEngine)
                                        )
                                    }
                                )
                            } else {
                                AndroidView(
                                    factory = { ctx -> GeckoView(ctx) },
                                    update = { view ->
                                        val session = selected.session
                                        if (session != null && session.isOpen && view.session !== session) {
                                            view.releaseSession()
                                            view.setSession(session)
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                    Screen.TABS -> TabsScreen(
                        tabs = tabs,
                        selectedId = selectedId,
                        onSelect = { selectTab(it) },
                        onClose = { closeTab(it) },
                        onNew = { openTab("about:blank") },
                        onNewPrivate = { openTab("about:blank", isPrivate = true) }
                    )
                    Screen.EXTENSIONS -> ExtensionsScreen(runtime, ::toast)
                    Screen.STORE -> StoreScreen(runtime, ::toast)
                    Screen.SHIELD -> ShieldScreen(
                        runtime = runtime,
                        settings = settings,
                        blockedCount = blockedCount,
                        onLevel = { level ->
                            scope.launch { settingsStore.setShieldLevel(level.name) }
                            applyShieldLevel(runtime, level)
                        },
                        onWhitelist = { scope.launch { settingsStore.setWhitelist(it) } }
                    )
                    Screen.PRIVACY -> PrivacyScreen(runtime, dao, blockedCount, ::toast)
                    Screen.DOWNLOADS -> DownloadsScreen(dao, ::toast)
                    Screen.BOOKMARKS -> BookmarksScreen(dao, onOpen = { openTab(it) })
                    Screen.HISTORY -> HistoryScreen(dao, onOpen = { openTab(it) })
                    Screen.SETTINGS -> SettingsScreen(settings, settingsStore, ::toast)
                    Screen.ABOUT -> AboutScreen()
                }
                statusMessage?.let { message ->
                    Snackbar(
                        modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                        action = {
                            TextButton(onClick = { statusMessage = null }) { Text("OK") }
                        }
                    ) { Text(message) }
                }
            }
        }
    }
}

private suspend fun persistTabs(dao: BrowserDao, tabs: List<TabState>) {
    val normal = tabs.filter { !it.isPrivate }
    dao.clearSavedTabs()
    dao.saveTabs(normal.mapIndexed { index, tab ->
        SavedTab(tab.id, tab.url, tab.title, index)
    })
}

private fun applyShieldLevel(runtime: GeckoRuntime, level: ProtectionLevel) {
    val antiTracking = when (level) {
        ProtectionLevel.OFF -> ContentBlocking.AntiTracking.NONE
        ProtectionLevel.STANDARD -> ContentBlocking.AntiTracking.DEFAULT
        ProtectionLevel.STRICT -> ContentBlocking.AntiTracking.STRICT
    }
    runtime.settings.contentBlocking
        .setAntiTracking(antiTracking)
        .setCookieBehavior(
            if (level == ProtectionLevel.STRICT)
                ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
            else ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS
        )
    runtime.webExtensionController.list().accept({ extensions ->
        extensions?.firstOrNull { it.id == "shield@navenza" }?.let { shield ->
            if (level == ProtectionLevel.OFF) {
                runtime.webExtensionController.disable(
                    shield, WebExtensionController.EnableSource.USER
                )
            } else {
                runtime.webExtensionController.enable(
                    shield, WebExtensionController.EnableSource.USER
                )
            }
        }
    }, { })
}

@Composable
private fun MenuItem(label: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, onClick = onClick)
}

private fun screenTitle(screen: Screen): String = when (screen) {
    Screen.TABS -> "Tabs"
    Screen.EXTENSIONS -> "Extensions"
    Screen.STORE -> "Navenza Extensions"
    Screen.SHIELD -> "Navenza Shield"
    Screen.PRIVACY -> "Privacy Dashboard"
    Screen.DOWNLOADS -> "Downloads"
    Screen.BOOKMARKS -> "Bookmarks"
    Screen.HISTORY -> "History"
    Screen.SETTINGS -> "Settings"
    Screen.ABOUT -> "About Navenza"
    Screen.BROWSER -> "Navenza"
}

@Composable
private fun HomeScreen(isPrivate: Boolean, onOpen: (String) -> Unit, onSearch: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(48.dp))
        Text("N", fontSize = 72.sp, fontWeight = FontWeight.Bold, color = Teal)
        Text("Navenza", fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(
            if (isPrivate) "Private tab — history is not saved"
            else "Desktop power. Mobile calm.",
            color = Muted
        )
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Search or enter address") },
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                imeAction = androidx.compose.ui.text.input.ImeAction.Search
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                onSearch = { onSearch(query) }
            )
        )
        Spacer(Modifier.height(24.dp))
        val shortcuts = listOf(
            "Wikipedia" to "https://en.wikipedia.org",
            "GitHub" to "https://github.com",
            "Mozilla Add-ons" to "https://addons.mozilla.org/android/",
            "Example" to "https://example.com"
        )
        shortcuts.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (label, url) ->
                    Card(
                        modifier = Modifier.weight(1f).clickable { onOpen(url) },
                        colors = CardDefaults.cardColors(containerColor = Panel)
                    ) {
                        Text(label, Modifier.padding(18.dp), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun TabsScreen(
    tabs: List<TabState>, selectedId: String?,
    onSelect: (TabState) -> Unit, onClose: (TabState) -> Unit,
    onNew: () -> Unit, onNewPrivate: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onNew) { Icon(Icons.Filled.Add, null); Text(" New tab") }
            OutlinedButton(onClick = onNewPrivate) { Text("Private tab") }
        }
        Spacer(Modifier.height(16.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(tabs, key = { it.id }) { tab ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { onSelect(tab) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (tab.id == selectedId) Color(0xFF3C4043) else Panel
                    )
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (tab.isPrivate) Icons.Filled.VisibilityOff else Icons.Filled.Language,
                            contentDescription = null, tint = if (tab.isPrivate) Violet else Teal
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tab.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(
                                tab.url + if (tab.suspended) "  · suspended" else "",
                                color = Muted, maxLines = 1, fontSize = 13.sp
                            )
                        }
                        IconButton(onClick = { onClose(tab) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close tab")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtensionsScreen(runtime: GeckoRuntime, toast: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var extensions by remember { mutableStateOf<List<WebExtension>>(emptyList()) }
    var installUrl by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<PackageReport?>(null) }
    var reportFile by remember { mutableStateOf<File?>(null) }

    fun refresh() {
        runtime.webExtensionController.list().accept(
            { list -> extensions = list ?: emptyList() },
            { error -> toast("Could not list extensions: ${error?.message}") }
        )
    }
    LaunchedEffect(Unit) { refresh() }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    val name = uri.lastPathSegment?.substringAfterLast('/') ?: "extension.xpi"
                    val bytes = context.contentResolver.openInputStream(uri)?.readBytes()
                        ?: error("Could not read file")
                    val inspected = PackageInspector.inspect(name, bytes)
                    val cached = File(context.cacheDir, name).apply { writeBytes(bytes) }
                    withContext(Dispatchers.Main) {
                        report = inspected
                        reportFile = cached
                    }
                }.onFailure {
                    withContext(Dispatchers.Main) { toast("Inspection failed: ${it.message}") }
                }
            }
        }
    }

    report?.let { inspected ->
        AlertDialog(
            onDismissRequest = { report = null },
            title = { Text("Package inspection") },
            text = {
                Column {
                    Text("Format: ${inspected.format}")
                    Text("Name: ${inspected.name ?: "unknown"}")
                    Text("Version: ${inspected.version ?: "unknown"}")
                    Text("Compatibility: ${inspected.compatibility}")
                    if (inspected.permissions.isNotEmpty()) {
                        Text("Permissions: ${inspected.permissions.joinToString()}")
                    }
                    if (inspected.unsupportedKeys.isNotEmpty()) {
                        Text("Unsupported on Android: ${inspected.unsupportedKeys.joinToString()}",
                            color = Amber)
                    }
                    inspected.problems.forEach { Text("• $it", color = Amber) }
                }
            },
            confirmButton = {
                if (inspected.compatibility != Compatibility.UNSUPPORTED && reportFile != null) {
                    TextButton(onClick = {
                        val file = reportFile!!
                        report = null
                        runtime.webExtensionController.install(Uri.fromFile(file).toString())
                            .accept(
                                { toast("Extension installed"); refresh() },
                                { error -> toast("Install failed: ${error?.message}") }
                            )
                    }) { Text("Install XPI") }
                }
            },
            dismissButton = {
                TextButton(onClick = { report = null }) { Text("Close") }
            }
        )
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "Real WebExtensions run in Gecko. Gecko verifies XPI signatures; " +
                    "CRX and unsigned ZIP are inspected and rejected, never repacked.",
                color = Muted
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = installUrl, onValueChange = { installUrl = it },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Install signed XPI from URL") }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = {
                    if (installUrl.isBlank()) return@Button
                    runtime.webExtensionController.install(installUrl.trim()).accept(
                        { toast("Extension installed"); installUrl = ""; refresh() },
                        { error -> toast("Install failed: ${error?.message}") }
                    )
                }) { Text("Install") }
                OutlinedButton(onClick = {
                    filePicker.launch(arrayOf("*/*"))
                }) { Text("Inspect file") }
                OutlinedButton(onClick = { refresh() }) { Text("Refresh") }
            }
        }
        items(extensions, key = { it.id }) { extension ->
            val meta = extension.metaData
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Panel)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(meta.name ?: extension.id, fontWeight = FontWeight.Bold)
                            Text(
                                "v${meta.version} · ${extension.id}" +
                                    if (extension.isBuiltIn) " · built-in" else "",
                                color = Muted, fontSize = 13.sp
                            )
                        }
                        Switch(
                            checked = meta.enabled,
                            onCheckedChange = { enabled ->
                                val controller = runtime.webExtensionController
                                val result = if (enabled) controller.enable(
                                    extension, WebExtensionController.EnableSource.USER
                                ) else controller.disable(
                                    extension, WebExtensionController.EnableSource.USER
                                )
                                result.accept({ refresh() },
                                    { toast("Failed: ${it?.message}") })
                            }
                        )
                    }
                    meta.description?.let { Text(it, color = Muted) }
                    if (!meta.requiredPermissions.isNullOrEmpty()) {
                        Text("Permissions: ${meta.requiredPermissions?.joinToString()}",
                            fontSize = 13.sp, color = Muted)
                    }
                    if (!meta.requiredOrigins.isNullOrEmpty()) {
                        Text("Site access: ${meta.requiredOrigins?.joinToString()}",
                            fontSize = 13.sp, color = Muted)
                    }
                    val dangerous = DangerousPermissions.flag(
                        (meta.requiredPermissions?.toList() ?: emptyList()), (meta.requiredOrigins?.toList() ?: emptyList())
                    )
                    if (dangerous.isNotEmpty()) {
                        Text("Dangerous: ${dangerous.joinToString()}",
                            color = Amber, fontSize = 13.sp)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Private tabs", fontSize = 14.sp)
                        Switch(
                            checked = meta.allowedInPrivateBrowsing,
                            onCheckedChange = { allowed ->
                                runtime.webExtensionController
                                    .setAllowedInPrivateBrowsing(extension, allowed)
                                    .accept({ refresh() }, { toast("Failed: ${it?.message}") })
                            }
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            runtime.webExtensionController.update(extension).accept(
                                { toast("Update check finished"); refresh() },
                                { toast("Update failed: ${it?.message}") }
                            )
                        }) { Text("Update") }
                        if (!extension.isBuiltIn) {
                            TextButton(onClick = {
                                runtime.webExtensionController.uninstall(extension).accept(
                                    { toast("Extension removed"); refresh() },
                                    { toast("Remove failed: ${it?.message}") }
                                )
                            }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
        if (extensions.isEmpty()) {
            item { Text("No extensions installed yet.", color = Muted) }
        }
    }
}

@Composable
private fun StoreScreen(runtime: GeckoRuntime, toast: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<StoreExtension>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun load(search: String) {
        loading = true; error = null
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) { AmoClient.search(search, geckoMajor = 162) }
            }.onSuccess { results = it }
                .onFailure { error = it.message }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load("") }

    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "Live Mozilla Add-ons catalog, filtered to Android. " +
                    "Status stays Partially Compatible until a recorded Navenza device test passes.",
                color = Muted
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    modifier = Modifier.weight(1f), singleLine = true,
                    label = { Text("Search extensions") }
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = { load(query) }) { Text("Search") }
            }
            if (loading) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = Teal)
            }
            error?.let { Text("Store error: $it", color = Amber) }
        }
        items(results, key = { it.slug }) { item ->
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Panel)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(item.name, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(
                        listOf(item.author, "v${item.version}",
                            "${item.weeklyDownloads} weekly downloads",
                            item.rating?.let { "★ %.1f".format(it) } ?: "")
                            .filter { it.isNotBlank() }.joinToString(" · "),
                        color = Muted, fontSize = 13.sp
                    )
                    if (item.summary.isNotBlank()) Text(item.summary)
                    Text(
                        "Compatibility: Partially Compatible (device test pending)",
                        color = Amber, fontSize = 13.sp
                    )
                    if (item.permissions.isNotEmpty()) {
                        Text("Permissions: ${item.permissions.joinToString()}",
                            color = Muted, fontSize = 13.sp)
                    }
                    Button(
                        onClick = {
                            val url = item.downloadUrl
                            if (url == null) toast("No installable file from AMO")
                            else runtime.webExtensionController.install(url).accept(
                                { toast("${item.name} installed") },
                                { toast("Install failed: ${it?.message}") }
                            )
                        },
                        enabled = item.downloadUrl != null
                    ) { Text("Install") }
                }
            }
        }
    }
}

@Composable
private fun ShieldScreen(
    runtime: GeckoRuntime,
    settings: BrowserSettings,
    blockedCount: Long,
    onLevel: (ProtectionLevel) -> Unit,
    onWhitelist: (Set<String>) -> Unit
) {
    var whitelistText by remember(settings.shieldWhitelist) {
        mutableStateOf(settings.shieldWhitelist.joinToString("\n"))
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Navenza Shield", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(
                "Gecko tracking protection plus a built-in WebExtension that blocks " +
                    "real network requests using domain rules compiled from publisher " +
                    "filter lists. Cosmetic filtering is not claimed.",
                color = Muted
            )
            Spacer(Modifier.height(8.dp))
            Text("Trackers blocked this session: $blockedCount", color = Teal,
                fontWeight = FontWeight.Bold)
        }
        items(ProtectionLevel.entries) { level ->
            Card(
                Modifier.fillMaxWidth().clickable { onLevel(level) },
                colors = CardDefaults.cardColors(
                    containerColor = if (settings.shieldLevel == level.name)
                        Color(0xFF3C4043) else Panel
                )
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = settings.shieldLevel == level.name,
                        onClick = { onLevel(level) }
                    )
                    Column {
                        Text(level.name.lowercase().replaceFirstChar { it.uppercase() },
                            fontWeight = FontWeight.Bold)
                        Text(
                            when (level) {
                                ProtectionLevel.OFF -> "Shield extension and tracking protection off"
                                ProtectionLevel.STANDARD -> "Recommended balance for most sites"
                                ProtectionLevel.STRICT -> "Strict tracking and cookie isolation; some sites may break"
                            },
                            color = Muted, fontSize = 13.sp
                        )
                    }
                }
            }
        }
        item {
            Text("Filter lists (downloaded from publishers)", fontWeight = FontWeight.Bold)
            ShieldCatalog.lists.forEach { list ->
                Text("• ${list.name} — ${list.license}", color = Muted)
            }
            Spacer(Modifier.height(16.dp))
            Text("Whitelist domains (one per line)", fontWeight = FontWeight.Bold)
            Text(
                "Saved here and editable in the Shield extension options page, " +
                    "which is where the blocking engine reads it.",
                color = Muted, fontSize = 13.sp
            )
            OutlinedTextField(
                value = whitelistText, onValueChange = { whitelistText = it },
                modifier = Modifier.fillMaxWidth().height(120.dp)
            )
            Button(onClick = {
                onWhitelist(
                    whitelistText.lines().map { it.trim().lowercase() }
                        .filter { it.isNotBlank() }.toSet()
                )
            }) { Text("Save whitelist") }
        }
    }
}

@Composable
private fun PrivacyScreen(
    runtime: GeckoRuntime, dao: BrowserDao, blockedCount: Long, toast: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Privacy Dashboard", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("Trackers blocked this session: $blockedCount", color = Teal)
            Text(
                "No Navenza account, no analytics SDK, no advertising SDK, and " +
                    "browsing history is never sent to a Navenza server.",
                color = Muted
            )
        }
        item {
            PrivacyAction("Clear history", "Deletes local browsing history") {
                scope.launch { dao.clearHistory(); toast("History cleared") }
            }
            PrivacyAction("Clear cookies", "Signs you out of websites") {
                runtime.storageController.clearData(
                    org.mozilla.geckoview.StorageController.ClearFlags.COOKIES
                ).accept({ toast("Cookies cleared") }, { toast("Failed: ${it?.message}") })
            }
            PrivacyAction("Clear site data", "Cookies, DOM storage and caches") {
                runtime.storageController.clearData(
                    org.mozilla.geckoview.StorageController.ClearFlags.SITE_DATA
                ).accept({ toast("Site data cleared") }, { toast("Failed: ${it?.message}") })
            }
            PrivacyAction("Clear everything", "All Gecko site data and permissions") {
                runtime.storageController.clearData(
                    org.mozilla.geckoview.StorageController.ClearFlags.ALL
                ).accept({ toast("All site data cleared") }, { toast("Failed: ${it?.message}") })
                scope.launch { dao.clearHistory() }
            }
        }
    }
}

@Composable
private fun PrivacyAction(title: String, subtitle: String, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun DownloadsScreen(dao: BrowserDao, toast: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val downloads by dao.downloads().collectAsState(initial = emptyList())
    var url by remember { mutableStateOf("") }
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                "Direct downloads use Android DownloadManager (pause/resume handled " +
                    "by the system). Streamed page downloads are saved directly and " +
                    "cannot resume after interruption.",
                color = Muted
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = url, onValueChange = { url = it },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Download URL") }
            )
            Button(onClick = {
                val target = UrlNormalizer.normalize(url)
                runCatching {
                    val fileName = URLUtil.guessFileName(target, null, null)
                    val request = DownloadManager.Request(Uri.parse(target))
                        .setTitle(fileName)
                        .setNotificationVisibility(
                            DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                        )
                        .setDestinationInExternalPublicDir(
                            Environment.DIRECTORY_DOWNLOADS, fileName
                        )
                    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE)
                        as DownloadManager
                    val id = manager.enqueue(request)
                    scope.launch {
                        dao.addDownload(
                            DownloadRecord(url = target, fileName = fileName,
                                systemDownloadId = id, createdAt = System.currentTimeMillis())
                        )
                    }
                    toast("Download started")
                    url = ""
                }.onFailure { toast("Download failed: ${it.message}") }
            }) { Text("Download") }
        }
        items(downloads, key = { it.id }) { download ->
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Panel)
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Download, contentDescription = null, tint = Teal)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(download.fileName, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(download.url, color = Muted, fontSize = 13.sp, maxLines = 1)
                    }
                    IconButton(onClick = {
                        scope.launch { dao.deleteDownload(download.id) }
                    }) { Icon(Icons.Filled.Delete, contentDescription = "Remove record") }
                }
            }
        }
        if (downloads.isEmpty()) item { Text("No downloads yet.", color = Muted) }
    }
}

@Composable
private fun BookmarksScreen(dao: BrowserDao, onOpen: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val bookmarks by dao.bookmarks().collectAsState(initial = emptyList())
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(bookmarks, key = { it.url }) { bookmark ->
            Card(
                Modifier.fillMaxWidth().clickable { onOpen(bookmark.url) },
                colors = CardDefaults.cardColors(containerColor = Panel)
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Bookmark, contentDescription = null, tint = Amber)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(bookmark.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(bookmark.url, color = Muted, fontSize = 13.sp, maxLines = 1)
                    }
                    IconButton(onClick = {
                        scope.launch { dao.deleteBookmark(bookmark.url) }
                    }) { Icon(Icons.Filled.Delete, contentDescription = "Delete bookmark") }
                }
            }
        }
        if (bookmarks.isEmpty()) item { Text("No bookmarks yet.", color = Muted) }
    }
}

@Composable
private fun HistoryScreen(dao: BrowserDao, onOpen: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val history by dao.history().collectAsState(initial = emptyList())
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedButton(onClick = { scope.launch { dao.clearHistory() } }) {
                Text("Clear all history")
            }
        }
        items(history, key = { it.id }) { entry ->
            Card(
                Modifier.fillMaxWidth().clickable { onOpen(entry.url) },
                colors = CardDefaults.cardColors(containerColor = Panel)
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.History, contentDescription = null, tint = Teal)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.title.ifBlank { entry.url },
                            fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(entry.url, color = Muted, fontSize = 13.sp, maxLines = 1)
                    }
                    IconButton(onClick = {
                        scope.launch { dao.deleteHistory(entry.id) }
                    }) { Icon(Icons.Filled.Delete, contentDescription = "Delete entry") }
                }
            }
        }
        if (history.isEmpty()) item { Text("No history yet.", color = Muted) }
    }
}


private const val CURRENT_VERSION = "0.1.1"

private data class UpdateInfo(val version: String, val apkUrl: String, val notes: String)

/** Checks GitHub Releases for a newer Navenza build. */
private fun fetchLatestUpdate(): UpdateInfo? {
    val conn = java.net.URL(
        "https://api.github.com/repos/arshia8058/navenza-browser/releases?per_page=5"
    ).openConnection() as java.net.HttpURLConnection
    conn.connectTimeout = 15_000; conn.readTimeout = 20_000
    conn.setRequestProperty("Accept", "application/vnd.github+json")
    conn.setRequestProperty("User-Agent", "NavenzaBrowser/$CURRENT_VERSION (Android)")
    try {
        if (conn.responseCode !in 200..299) {
            throw IllegalStateException("GitHub returned HTTP ${conn.responseCode}")
        }
        val releases = org.json.JSONArray(conn.inputStream.bufferedReader().readText())
        for (i in 0 until releases.length()) {
            val release = releases.optJSONObject(i) ?: continue
            val tag = release.optString("tag_name").removePrefix("v")
            val version = tag.substringBefore("-")
            val assets = release.optJSONArray("assets") ?: continue
            for (j in 0 until assets.length()) {
                val asset = assets.optJSONObject(j) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk") && name.contains("arm64")) {
                    return UpdateInfo(
                        version = version,
                        apkUrl = asset.optString("browser_download_url"),
                        notes = release.optString("body")
                    )
                }
            }
        }
        return null
    } finally { conn.disconnect() }
}

private fun isNewerVersion(candidate: String, current: String): Boolean {
    val a = candidate.split(".").map { it.toIntOrNull() ?: 0 }
    val b = current.split(".").map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}

@Composable
private fun UpdateSection(toast: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("App update", fontWeight = FontWeight.Bold)
        Text("Current version: $CURRENT_VERSION", color = Muted, fontSize = 13.sp)
        Button(
            enabled = !checking,
            onClick = {
                checking = true
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { fetchLatestUpdate() } }
                        .onSuccess { info ->
                            when {
                                info == null -> toast("No release found")
                                isNewerVersion(info.version, CURRENT_VERSION) -> update = info
                                else -> toast("Navenza is up to date")
                            }
                        }
                        .onFailure { toast("Update check failed: ${it.message}") }
                    checking = false
                }
            }
        ) { Text(if (checking) "Checking…" else "Check for updates") }
    }
    update?.let { info ->
        AlertDialog(
            onDismissRequest = { update = null },
            title = { Text("Update available: ${info.version}") },
            text = {
                Text(
                    info.notes.ifBlank { "A newer Navenza build is available." }
                        .take(600)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val request = DownloadManager.Request(Uri.parse(info.apkUrl))
                        .setTitle("Navenza ${info.version}")
                        .setDescription("Downloading update")
                        .setNotificationVisibility(
                            DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                        )
                        .setDestinationInExternalPublicDir(
                            Environment.DIRECTORY_DOWNLOADS,
                            "navenza-${info.version}-arm64-v8a.apk"
                        )
                    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE)
                        as DownloadManager
                    manager.enqueue(request)
                    toast("Downloading update; tap the notification to install")
                    update = null
                }) { Text("Download & install") }
            },
            dismissButton = {
                TextButton(onClick = { update = null }) { Text("Later") }
            }
        )
    }
}

@Composable
private fun SettingsScreen(
    settings: BrowserSettings, store: SettingsStore, toast: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var homeUrl by remember(settings.homeUrl) { mutableStateOf(settings.homeUrl) }
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Search engine", fontWeight = FontWeight.Bold)
            SearchEngine.entries.forEach { engine ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        scope.launch { store.setSearchEngine(engine) }
                    },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = settings.searchEngine == engine,
                        onClick = { scope.launch { store.setSearchEngine(engine) } }
                    )
                    Text(engine.label)
                }
            }
        }
        item {
            Text("Home page", fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = homeUrl, onValueChange = { homeUrl = it },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("about:blank or a URL") }
            )
            Button(onClick = {
                scope.launch { store.setHomeUrl(homeUrl.trim()); toast("Home page saved") }
            }) { Text("Save") }
        }
        item {
            SettingSwitch(
                "Desktop mode", "Desktop user agent and viewport for new tabs",
                settings.desktopMode
            ) { scope.launch { store.setDesktopMode(it) } }
            SettingSwitch(
                "Low RAM mode",
                "Keeps at most 2 live tab sessions; inactive tabs suspend and reload on return",
                settings.lowRamMode
            ) { scope.launch { store.setLowRamMode(it) } }
            SettingSwitch(
                "Restore tabs", "Reopen normal tabs after the app process dies",
                settings.restoreTabs
            ) { scope.launch { store.setRestoreTabs(it) } }
        }
        item { UpdateSection(toast) }
    }
}

@Composable
private fun SettingSwitch(
    title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Muted, fontSize = 13.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun AboutScreen() {
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text("Navenza Browser", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Desktop power. Mobile calm.", color = Teal)
        Spacer(Modifier.height(16.dp))
        Text("Version 0.1.0")
        Text("Engine: Mozilla GeckoView 162")
        Text("Package: io.github.arshia8058.navenza")
        Spacer(Modifier.height(16.dp))
        Text(
            "Navenza is an independent browser shell around GeckoView. It is not " +
                "affiliated with Mozilla, Firefox, Google, or Chrome. Extensions are " +
                "installed from Mozilla Add-ons and verified by Gecko.",
            color = Muted
        )
    }
}

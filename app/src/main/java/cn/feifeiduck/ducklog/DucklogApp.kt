package cn.feifeiduck.ducklog

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import cn.feifeiduck.ducklog.auth.DeviceCodeResponse
import cn.feifeiduck.ducklog.auth.DucklogOAuth
import cn.feifeiduck.ducklog.auth.OAuthResult
import cn.feifeiduck.ducklog.auth.PkceChallenge
import cn.feifeiduck.ducklog.data.DemoData
import cn.feifeiduck.ducklog.data.DucklogRepository
import cn.feifeiduck.ducklog.data.DucklogUiState
import cn.feifeiduck.ducklog.data.HistoryEntry
import cn.feifeiduck.ducklog.data.MediaItem
import cn.feifeiduck.ducklog.theme.DucklogTheme
import cn.feifeiduck.ducklog.theme.rememberAccentState
import cn.feifeiduck.ducklog.ui.AdaptiveDetailPane
import cn.feifeiduck.ducklog.ui.AdaptiveListPane
import cn.feifeiduck.ducklog.ui.AdaptiveShell
import cn.feifeiduck.ducklog.ui.CalendarScreen
import cn.feifeiduck.ducklog.ui.DetailScreen
import cn.feifeiduck.ducklog.ui.HomeScreen
import cn.feifeiduck.ducklog.ui.SearchScreen
import cn.feifeiduck.ducklog.ui.SettingsScreen
import cn.feifeiduck.ducklog.ui.SignInScreen
import cn.feifeiduck.ducklog.ui.TimelineScreen
import cn.feifeiduck.ducklog.ui.WatchlistScreen
import cn.feifeiduck.ducklog.ui.rememberWindowLayout
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
private sealed interface Route : NavKey {
    @Serializable data object SignIn : Route
    @Serializable data object Home : Route
}

private val tabs = listOf(
    "首页" to Icons.Outlined.Home,
    "发现" to Icons.Outlined.Search,
    "日历" to Icons.Outlined.CalendarMonth,
    "片单" to Icons.Outlined.Bookmark,
    "我的" to Icons.Outlined.Person,
)

@Composable
fun DucklogApp(oauthCallback: Intent?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember(context) { DucklogRepository(context.applicationContext) }
    val (accentId, setAccent) = rememberAccentState()
    val layout = rememberWindowLayout()
    val backStack = rememberNavBackStack(Route.SignIn)

    var uiState by remember { mutableStateOf(DucklogUiState()) }
    var selectedTab by remember { mutableStateOf(0) }
    var selectedMedia by remember { mutableStateOf<MediaItem?>(null) }
    var showTimeline by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    var pkce by remember { mutableStateOf<PkceChallenge?>(null) }
    var oauthState by remember { mutableStateOf("") }
    var isAuthorizing by remember { mutableStateOf(false) }
    var activeDeviceCode by remember { mutableStateOf<DeviceCodeResponse?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    fun emptySignedInState() = DucklogUiState(
        isDemoMode = false,
        isLoading = true,
        isSseConnected = false,
        user = cn.feifeiduck.ducklog.data.UserProfile(username = "加载中…", name = "正在同步"),
        nowWatching = null,
        stats = cn.feifeiduck.ducklog.data.Stats(),
        continueWatching = emptyList(),
        recentHistory = emptyList(),
        progress = emptyList(),
        watchlist = emptyList(),
        watchlistIds = emptySet(),
        searchResults = emptyList(),
        isSearching = false,
        lastSyncLabel = "同步中…",
    )

    fun loadIcal(url: String) {
        scope.launch {
            uiState = uiState.copy(icalUrl = url, isIcalLoading = true)
            runCatching { cn.feifeiduck.ducklog.data.IcalCalendarStore.fetchEvents(url) }
                .onSuccess { events ->
                    uiState = uiState.copy(icalEvents = events, isIcalLoading = false)
                }
                .onFailure { err ->
                    uiState = uiState.copy(isIcalLoading = false)
                    toastMessage = err.message ?: "日历订阅拉取失败"
                }
        }
    }

    fun refreshData() {
        loadIcal(uiState.icalUrl)
        if (uiState.isDemoMode) {
            toastMessage = "已刷新 iCal 日历订阅（当前为演示模式）"
            return
        }
        scope.launch {
            uiState = uiState.copy(isLoading = true, lastSyncLabel = "同步中…")
            runCatching { repository.loadAll() }
                .onSuccess { loaded ->
                    uiState = loaded.copy(
                        icalUrl = uiState.icalUrl,
                        icalEvents = uiState.icalEvents,
                        isIcalLoading = uiState.isIcalLoading,
                    )
                }
                .onFailure { err ->
                    uiState = uiState.copy(isLoading = false, lastSyncLabel = "同步失败")
                    toastMessage = err.message ?: "刷新失败"
                }
        }
    }

    fun enterHomeSignedIn() {
        backStack.clear()
        backStack.add(Route.Home)
        val savedIcalUrl = uiState.icalUrl
        val savedIcalEvents = uiState.icalEvents
        uiState = emptySignedInState().copy(icalUrl = savedIcalUrl, icalEvents = savedIcalEvents)
        scope.launch {
            runCatching { repository.loadAll() }
                .onSuccess { loaded ->
                    uiState = loaded.copy(
                        icalUrl = uiState.icalUrl,
                        icalEvents = uiState.icalEvents,
                        isIcalLoading = uiState.isIcalLoading,
                    )
                }
                .onFailure { err ->
                    uiState = uiState.copy(isLoading = false, lastSyncLabel = "同步失败")
                    toastMessage = err.message ?: "数据拉取失败"
                }
        }
    }

    LaunchedEffect(toastMessage) {
        toastMessage?.let { msg ->
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
            toastMessage = null
        }
    }

    // 启动时自动加载 iCal 订阅 + 检查本地登录态
    LaunchedEffect(Unit) {
        val savedUrl = cn.feifeiduck.ducklog.data.IcalCalendarStore.getUrl(context)
        loadIcal(savedUrl)
        val existingToken = DucklogOAuth.currentAccessToken(context)
        if (!existingToken.isNullOrBlank()) {
            enterHomeSignedIn()
        }
    }

    // 搜索防抖（支持本地已同步库检索 + TMDB / IMDb ID 远端直查）
    LaunchedEffect(searchQuery, uiState.isDemoMode, uiState.continueWatching, uiState.watchlist) {
        delay(240)
        uiState = uiState.copy(isSearching = true)
        val found = runCatching { repository.search(searchQuery, uiState) }
            .getOrElse { emptyList() }
        uiState = uiState.copy(searchResults = found, isSearching = false)
    }

    // 设备码轮询
    LaunchedEffect(activeDeviceCode) {
        val dc = activeDeviceCode ?: return@LaunchedEffect
        val intervalMs = (dc.interval.coerceAtLeast(3)) * 1000L
        while (activeDeviceCode == dc) {
            delay(intervalMs)
            val result = runCatching {
                DucklogOAuth.pollDeviceToken(
                    BuildConfig.DUCKLOG_AUTH_DOMAIN,
                    BuildConfig.DUCKLOG_CLIENT_ID,
                    dc.deviceCode,
                )
            }
            result.onSuccess { tokens ->
                if (tokens != null) {
                    DucklogOAuth.saveTokens(context, tokens)
                    activeDeviceCode = null
                    toastMessage = "设备码登录成功"
                    enterHomeSignedIn()
                }
            }.onFailure { err ->
                activeDeviceCode = null
                toastMessage = err.message ?: "设备码授权失败"
            }
        }
    }

    // 处理 Custom Tab 授权回调：校验 state → 换取令牌 → 进入首页
    LaunchedEffect(oauthCallback, oauthState) {
        val result = DucklogOAuth.parseCallback(oauthCallback, oauthState)
        val pending = pkce
        when {
            result is OAuthResult.Code && pending != null -> {
                isAuthorizing = true
                runCatching {
                    val tokens = DucklogOAuth.exchangeCode(
                        BuildConfig.DUCKLOG_AUTH_DOMAIN,
                        BuildConfig.DUCKLOG_CLIENT_ID,
                        BuildConfig.DUCKLOG_REDIRECT_URI,
                        result.code,
                        pending,
                    )
                    DucklogOAuth.saveTokens(context, tokens)
                }.onSuccess {
                    isAuthorizing = false
                    pkce = null
                    oauthState = ""
                    toastMessage = "授权成功，欢迎回来"
                    enterHomeSignedIn()
                }.onFailure { err ->
                    isAuthorizing = false
                    toastMessage = err.message ?: "换取令牌失败，请重试"
                }
            }
            result is OAuthResult.Denied -> toastMessage = "已取消网页授权"
            result is OAuthResult.InvalidState -> toastMessage = "授权状态校验失败，请重试"
        }
    }

    fun handleMarkWatched(item: MediaItem) {
        val entry = HistoryEntry(
            id = item.id,
            title = item.title,
            poster = item.poster,
            watchedAt = "今天",
            rating = item.score ?: 5.0,
            type = item.type,
        )
        uiState = uiState.copy(
            recentHistory = listOf(entry) + uiState.recentHistory.filterNot { it.id == item.id },
            stats = uiState.stats.copy(movies = uiState.stats.movies + 1),
        )
        if (uiState.isDemoMode) {
            toastMessage = "已标记「${item.title}」为已看（演示模式）"
        } else {
            scope.launch {
                runCatching { repository.markWatched(item) }
                    .onSuccess { toastMessage = "已标记「${item.title}」为已看 · 已同步" }
                    .onFailure { toastMessage = "本地已记录，云端同步稍后重试" }
            }
        }
    }

    fun handleToggleWatchlist(item: MediaItem) {
        val exists = item.id in uiState.watchlistIds
        uiState = if (exists) {
            uiState.copy(
                watchlist = uiState.watchlist.filterNot { it.id == item.id },
                watchlistIds = uiState.watchlistIds - item.id,
            )
        } else {
            uiState.copy(
                watchlist = listOf(item) + uiState.watchlist,
                watchlistIds = uiState.watchlistIds + item.id,
            )
        }
        if (uiState.isDemoMode) {
            toastMessage = if (exists) "已从片单移除（演示模式）" else "已加入「我的片单」（演示模式）"
        } else {
            scope.launch {
                runCatching { repository.setWatchlist(item, !exists) }
                    .onSuccess { toastMessage = if (exists) "已从片单移除 · 已同步" else "已加入片单 · 已同步" }
                    .onFailure { toastMessage = "片单同步失败：${it.message.orEmpty()}" }
            }
        }
    }

    fun handleSignOut() {
        scope.launch {
            if (!uiState.isDemoMode) {
                runCatching {
                    val token = DucklogOAuth.currentAccessToken(context)
                    if (!token.isNullOrBlank()) {
                        DucklogOAuth.revoke(
                            BuildConfig.DUCKLOG_AUTH_DOMAIN,
                            BuildConfig.DUCKLOG_CLIENT_ID,
                            token,
                        )
                    }
                }
                DucklogOAuth.clearTokens(context)
            }
            uiState = DucklogUiState()
            selectedMedia = null
            showTimeline = false
            selectedTab = 0
            backStack.clear()
            backStack.add(Route.SignIn)
            toastMessage = "已退出登录"
        }
    }

    DucklogTheme(accentId) {
        NavDisplay(
            backStack = backStack,
            onBack = {
                when {
                    selectedMedia != null -> selectedMedia = null
                    showTimeline -> showTimeline = false
                    else -> backStack.removeLastOrNull()
                }
            },
            entryProvider = entryProvider {
                entry<Route.SignIn> {
                    SignInScreen(
                        accentId = accentId,
                        onAccentChange = setAccent,
                        isAuthorizing = isAuthorizing,
                        deviceCode = activeDeviceCode,
                        onOpenDeviceVerify = { url -> DucklogOAuth.openWebUrl(context, url) },
                        onCancelDeviceCode = { activeDeviceCode = null },
                        onWebAuthorize = {
                            val challenge = PkceChallenge()
                            val state = DucklogOAuth.generateState()
                            pkce = challenge
                            oauthState = state
                            val uri = DucklogOAuth.buildAuthorizeUri(
                                BuildConfig.DUCKLOG_AUTH_DOMAIN,
                                BuildConfig.DUCKLOG_CLIENT_ID,
                                BuildConfig.DUCKLOG_REDIRECT_URI,
                                challenge,
                                state,
                            )
                            DucklogOAuth.openWebAuthorization(context, uri)
                        },
                        onDeviceCode = {
                            scope.launch {
                                isAuthorizing = true
                                runCatching {
                                    DucklogOAuth.requestDeviceCode(
                                        BuildConfig.DUCKLOG_AUTH_DOMAIN,
                                        BuildConfig.DUCKLOG_CLIENT_ID,
                                    )
                                }.onSuccess { dc ->
                                    isAuthorizing = false
                                    activeDeviceCode = dc
                                }.onFailure { err ->
                                    isAuthorizing = false
                                    toastMessage = err.message ?: "请先在 Ducklog 开发者应用中开启设备码流程"
                                }
                            }
                        },
                        onDemo = {
                            uiState = DucklogUiState(
                                isDemoMode = true,
                                lastSyncLabel = "演示模式",
                                icalUrl = uiState.icalUrl,
                                icalEvents = uiState.icalEvents,
                                isIcalLoading = uiState.isIcalLoading,
                            )
                            backStack.add(Route.Home)
                        },
                    )
                }
                entry<Route.Home> {
                    AdaptiveShell(
                        layout = layout,
                        tabs = tabs,
                        selectedTab = selectedTab,
                        onTabSelect = {
                            selectedTab = it
                            selectedMedia = null
                            showTimeline = false
                        },
                        listPane = {
                            AdaptiveListPane(
                                uiState = uiState,
                                onOpenDetail = { selectedMedia = it },
                            )
                        },
                        detailPane = {
                            val detail = selectedMedia ?: uiState.continueWatching.firstOrNull() ?: DemoData.continueWatching[0]
                            AdaptiveDetailPane(
                                item = detail,
                                inWatchlist = detail.id in uiState.watchlistIds,
                                onMarkWatched = { handleMarkWatched(detail) },
                                onToggleWatchlist = { handleToggleWatchlist(detail) },
                            )
                        },
                        compactContent = {
                            val detail = selectedMedia
                            when {
                                detail != null -> {
                                    DetailScreen(
                                        item = detail,
                                        inWatchlist = detail.id in uiState.watchlistIds,
                                        onBack = { selectedMedia = null },
                                        onMarkWatched = { handleMarkWatched(detail) },
                                        onToggleWatchlist = { handleToggleWatchlist(detail) },
                                    )
                                }
                                showTimeline -> {
                                    TimelineScreen(
                                        uiState = uiState,
                                        onBack = { showTimeline = false },
                                    )
                                }
                                else -> {
                                    CompactContent(
                                        uiState = uiState,
                                        selectedTab = selectedTab,
                                        searchQuery = searchQuery,
                                        onSearchQueryChange = { searchQuery = it },
                                        onSelectMedia = { selectedMedia = it },
                                        onOpenTimeline = { showTimeline = true },
                                        onRefresh = { refreshData() },
                                        onSaveIcalUrl = { newUrl ->
                                            scope.launch {
                                                cn.feifeiduck.ducklog.data.IcalCalendarStore.saveUrl(context, newUrl)
                                            }
                                            loadIcal(newUrl)
                                            toastMessage = "已保存并刷新日历订阅"
                                        },
                                        onRefreshIcal = { loadIcal(uiState.icalUrl) },
                                        onCopyIcalUrl = { url ->
                                            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                            cm.setPrimaryClip(android.content.ClipData.newPlainText("Ducklog iCal", url))
                                            toastMessage = "已复制 iCal 订阅链接"
                                        },
                                        onSubscribeSystemCalendar = { url ->
                                            val webcal = url.trim().replaceFirst("^https?://".toRegex(RegexOption.IGNORE_CASE), "webcal://")
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(webcal)))
                                            }.onFailure {
                                                DucklogOAuth.openWebUrl(context, url)
                                            }
                                        },
                                        onMarkEpisodeWatched = { ep ->
                                            val already = ep.key in uiState.watchedEpisodeKeys
                                            uiState = uiState.copy(
                                                watchedEpisodeKeys = if (already) uiState.watchedEpisodeKeys - ep.key else uiState.watchedEpisodeKeys + ep.key,
                                            )
                                            if (!already && !uiState.isDemoMode && ep.showTmdbId > 0L) {
                                                scope.launch {
                                                    runCatching { repository.markEpisodeWatched(ep) }
                                                        .onSuccess { toastMessage = "已标记「${ep.showTitle} ${ep.episodeCode}」为已看" }
                                                        .onFailure { toastMessage = "已本地标记，云端同步稍后重试" }
                                                }
                                            } else {
                                                toastMessage = if (already) "已取消标记" else "已标记「${ep.showTitle} ${ep.episodeCode}」为已看"
                                            }
                                        },
                                        accentId = accentId,
                                        onAccentChange = setAccent,
                                        onOpenWebSettings = { url -> DucklogOAuth.openWebUrl(context, url) },
                                        onSignOut = { handleSignOut() },
                                    )
                                }
                            }
                        },
                    )
                }
            },
        )
    }
}

@Composable
private fun CompactContent(
    uiState: DucklogUiState,
    selectedTab: Int,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSelectMedia: (MediaItem) -> Unit,
    onOpenTimeline: () -> Unit,
    onRefresh: () -> Unit,
    onSaveIcalUrl: (String) -> Unit,
    onRefreshIcal: () -> Unit,
    onCopyIcalUrl: (String) -> Unit,
    onSubscribeSystemCalendar: (String) -> Unit,
    onMarkEpisodeWatched: (cn.feifeiduck.ducklog.data.CalendarEpisode) -> Unit,
    accentId: cn.feifeiduck.ducklog.theme.AccentId,
    onAccentChange: (cn.feifeiduck.ducklog.theme.AccentId) -> Unit,
    onOpenWebSettings: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        when (selectedTab) {
            0 -> HomeScreen(
                uiState = uiState,
                onOpenDetail = onSelectMedia,
                onOpenTimeline = onOpenTimeline,
                onRefresh = onRefresh,
            )
            1 -> SearchScreen(
                query = searchQuery,
                results = uiState.searchResults,
                isSearching = uiState.isSearching,
                onQueryChange = onSearchQueryChange,
                onOpenDetail = onSelectMedia,
            )
            2 -> CalendarScreen(
                uiState = uiState,
                onSaveIcalUrl = onSaveIcalUrl,
                onRefreshIcal = onRefreshIcal,
                onCopyIcalUrl = onCopyIcalUrl,
                onSubscribeSystemCalendar = onSubscribeSystemCalendar,
                onMarkEpisodeWatched = onMarkEpisodeWatched,
            )
            3 -> WatchlistScreen(uiState = uiState, onOpenDetail = onSelectMedia)
            4 -> SettingsScreen(
                uiState = uiState,
                accentId = accentId,
                onAccentChange = onAccentChange,
                onOpenWebSettings = onOpenWebSettings,
                onSignOut = onSignOut,
            )
        }
    }
}

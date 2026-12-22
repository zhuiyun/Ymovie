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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import cn.feifeiduck.ducklog.auth.DucklogOAuth
import cn.feifeiduck.ducklog.auth.OAuthResult
import cn.feifeiduck.ducklog.auth.PkceChallenge
import cn.feifeiduck.ducklog.data.DemoData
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
    val (accentId, setAccent) = rememberAccentState()
    val layout = rememberWindowLayout()
    val backStack = rememberNavBackStack(Route.SignIn)

    var selectedTab by remember { mutableStateOf(0) }
    var selectedMedia by remember { mutableStateOf<MediaItem?>(null) }
    var pkce by remember { mutableStateOf<PkceChallenge?>(null) }
    var oauthState by remember { mutableStateOf("") }
    var oauthMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(oauthMessage) {
        oauthMessage?.let { msg ->
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // 处理 Custom Tab 授权回调：校验 state → 换取令牌 → 进入首页
    LaunchedEffect(oauthCallback, oauthState) {
        val result = DucklogOAuth.parseCallback(oauthCallback, oauthState)
        val pending = pkce
        when {
            result is OAuthResult.Code && pending != null -> {
                val tokens = DucklogOAuth.exchangeCode(
                    BuildConfig.DUCKLOG_AUTH_DOMAIN,
                    BuildConfig.DUCKLOG_CLIENT_ID,
                    BuildConfig.DUCKLOG_REDIRECT_URI,
                    result.code,
                    pending,
                )
                DucklogOAuth.saveTokens(context, tokens)
                backStack.clear()
                backStack.add(Route.Home)
                pkce = null
                oauthState = ""
            }
            result is OAuthResult.Denied -> oauthMessage = "已取消网页授权"
            result is OAuthResult.InvalidState -> oauthMessage = "授权状态校验失败，请重试"
        }
    }

    DucklogTheme(accentId) {
        NavDisplay(
            backStack = backStack,
            onBack = { backStack.removeLastOrNull() },
            entryProvider = entryProvider {
                entry<Route.SignIn> {
                    SignInScreen(
                        accentId = accentId,
                        onAccentChange = setAccent,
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
                        onDeviceCode = { oauthMessage = "设备码流程：请在开发者应用设置中开启后接入 /oauth/device/code" },
                        onDemo = { backStack.add(Route.Home) },
                    )
                }
                entry<Route.Home> {
                    AdaptiveShell(
                        layout = layout,
                        tabs = tabs,
                        selectedTab = selectedTab,
                        onTabSelect = { selectedTab = it },
                        listPane = { AdaptiveListPane(onOpenDetail = { selectedMedia = it }) },
                        detailPane = {
                            AdaptiveDetailPane(selectedMedia ?: DemoData.continueWatching[0]) {
                                oauthMessage = "已标记已看 · 同步至全部设备"
                            }
                        },
                        compactContent = {
                            val detail = selectedMedia
                            if (detail != null) {
                                DetailScreen(
                                    item = detail,
                                    onBack = { selectedMedia = null },
                                    onMarkWatched = { oauthMessage = "已标记已看 · 同步至全部设备" },
                                )
                            } else {
                                CompactContent(
                                    selectedTab = selectedTab,
                                    onSelectMedia = { selectedMedia = it },
                                    accentId = accentId,
                                    onAccentChange = setAccent,
                                    onSignOut = {
                                        backStack.clear()
                                        backStack.add(Route.SignIn)
                                    },
                                )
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
    selectedTab: Int,
    onSelectMedia: (MediaItem) -> Unit,
    accentId: cn.feifeiduck.ducklog.theme.AccentId,
    onAccentChange: (cn.feifeiduck.ducklog.theme.AccentId) -> Unit,
    onSignOut: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        when (selectedTab) {
            0 -> HomeScreen(onOpenDetail = onSelectMedia)
            1 -> SearchScreen(onOpenDetail = onSelectMedia)
            2 -> CalendarScreen()
            3 -> WatchlistScreen()
            4 -> SettingsScreen(accentId, onAccentChange, onSignOut)
        }
    }
}

package cn.feifeiduck.ducklog

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import cn.feifeiduck.ducklog.auth.openWebUrl
import cn.feifeiduck.ducklog.data.MediaItem
import cn.feifeiduck.ducklog.data.attempt
import cn.feifeiduck.ducklog.theme.*
import cn.feifeiduck.ducklog.ui.*

private val tabs = listOf(
    "首页" to Icons.Outlined.Home,
    "发现" to Icons.Outlined.Search,
    "日历" to Icons.Outlined.CalendarMonth,
    "片单" to Icons.Outlined.Bookmark,
    "我的" to Icons.Outlined.Person,
)

internal data class Navigation(
    val tab: Int = 0,
    val media: MediaItem? = null,
    val timeline: Boolean = false,
    val query: String = "",
) {
    fun select(index: Int) = copy(tab = index, media = null, timeline = false)
    fun back() = if (media != null) copy(media = null) else copy(timeline = false)
    val canGoBack get() = media != null || timeline
    val splitHome get() = tab == 0 && !timeline
}

@Composable
fun DucklogApp(model: YmovieViewModel) {
    val context = LocalContext.current
    val (accentId, changeAccent) = rememberAccentState()
    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    fun open(url: String) {
        attempt { openWebUrl(context, url.toUri()) }.onFailure { toast("无法打开网页，请检查浏览器") }
    }
    LaunchedEffect(model) { model.messages.collect { toast(it) } }
    LaunchedEffect(model) { model.authorizeUrls.collect { open(it.toString()) } }

    DucklogTheme(accentId) {
        if (!model.ready) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (model.epoch == null) {
            BackHandler(enabled = model.deviceCode != null, onBack = model::cancelDevice)
            SignInScreen(accentId, changeAccent, model::webLogin, model::deviceLogin, model::demo,
                isAuthorizing = model.authorizing, deviceCode = model.deviceCode,
                onOpenDeviceVerify = ::open, onCancelDeviceCode = model::cancelDevice)
        } else key(model.epoch) {
            val state = model.ui
            val nav = model.navigation
            val screens = rememberSaveableStateHolder()
            val back = { model.navigation = model.navigation.back() }
            val select: (MediaItem) -> Unit = { model.navigation = model.navigation.copy(media = it) }
            BackHandler(enabled = nav.canGoBack || state.isDemoMode) {
                if (nav.canGoBack) back() else model.logout()
            }
            val home: @Composable () -> Unit = {
                screens.SaveableStateProvider("home") {
                    HomeScreen(state, select, { model.navigation = nav.copy(timeline = true) }, model::refresh)
                }
            }
            val detail: @Composable () -> Unit = {
                val selected = nav.media
                if (selected == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("选择影片查看详情", color = DucklogTokens.Muted)
                    }
                } else key(selected.playbackKey) {
                    val item = localized(selected)
                    DetailScreen(item, state, onMarkWatched = { model.mark(item, it) },
                        onToggleWatchlist = { model.toggleWatchlist(item) },
                        lookup = model::search, onResolved = select, onBack = back)
                }
            }
            CompositionLocalProvider(LocalEnricher provides model.enricher) {
                AdaptiveShell(rememberWindowLayout(), tabs, nav.tab, { model.navigation = nav.select(it) },
                    nav.splitHome, home, detail) {
                    if (nav.media != null) detail()
                    else if (nav.timeline) screens.SaveableStateProvider("timeline") {
                        TimelineScreen(state, onBack = back, onOpenDetail = select)
                    } else if (nav.tab == 0) home()
                    else screens.SaveableStateProvider(nav.tab) {
                        when (nav.tab) {
                            1 -> SearchScreen(state, nav.query, { model.navigation = nav.copy(query = it) },
                                model::search, select)
                            2 -> CalendarScreen(state, model::loadSubscription, { model.loadSubscription() },
                                onCopyIcalUrl = { url ->
                                    context.getSystemService(ClipboardManager::class.java)
                                        ?.setPrimaryClip(ClipData.newPlainText("Ducklog iCal", url))
                                    toast("已复制 iCal 订阅链接")
                                },
                                onSubscribeSystemCalendar = { url ->
                                    val webcal = url.trim().replaceFirst(Regex("^https?://", RegexOption.IGNORE_CASE), "webcal://")
                                    attempt { context.startActivity(Intent(Intent.ACTION_VIEW, webcal.toUri())) }
                                        .onFailure { open(url) }
                                },
                                onMarkEpisodeWatched = model::toggleEpisode, onWeek = model::week)
                            3 -> WatchlistScreen(state, select)
                            4 -> SettingsScreen(state, accentId, changeAccent, ::open, model::logout)
                        }
                    }
                }
            }
        }
    }
}

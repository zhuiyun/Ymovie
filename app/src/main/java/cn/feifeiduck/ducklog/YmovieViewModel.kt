package cn.feifeiduck.ducklog

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.feifeiduck.ducklog.auth.*
import cn.feifeiduck.ducklog.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class YmovieViewModel(application: Application) : AndroidViewModel(application) {
    private val sessions = SessionStore(application.tokenDataStore)
    private val oauth = OAuthClient()
    private val notices = Channel<String>(Channel.BUFFERED)
    private val browser = Channel<Uri>(Channel.BUFFERED)
    val messages = notices.receiveAsFlow()
    val authorizeUrls = browser.receiveAsFlow()
    var ready by mutableStateOf(false)
        private set
    var epoch by mutableStateOf<String?>(null)
        private set
    var authorizing by mutableStateOf(false)
        private set
    var deviceCode by mutableStateOf<DeviceCodeResponse?>(null)
        private set
    var ui by mutableStateOf(DucklogUiState())
        private set
    var enricher: MediaEnricher? = null
        private set
    internal var navigation by mutableStateOf(Navigation())
    private var repository: DucklogRepository? = null
    private var calendarPrefs: CalendarPreferences? = null
    private var accountScope: CoroutineScope? = null
    private var authJob: Job? = null
    private var icalJob: Job? = null
    private var calendarJob: Job? = null

    private val restore = viewModelScope.launch {
        attempt { sessions.restore() }
            .onSuccess { it?.let(::enter) }
            .onFailure { notifyUser("无法读取登录信息，请重试") }
        ready = true
    }

    private fun notifyUser(message: String) { notices.trySend(message) }

    private fun authorize(action: suspend () -> Unit) {
        if (authorizing || epoch != null || !ready) return
        authorizing = true
        authJob = viewModelScope.launch {
            try {
                attempt { action() }.onFailure { notifyUser(it.userMessage("登录失败，请重试")) }
            } finally {
                deviceCode = null
                authorizing = false
            }
        }
    }

    fun webLogin() = authorize {
        val pkce = PkceChallenge()
        val state = PkceChallenge().verifier.take(32)
        sessions.beginAuthorization(state, pkce.verifier)
        browser.send(oauth.authorizeUri(pkce, state))
    }

    fun callback(callback: OAuthCallback) {
        viewModelScope.launch {
            restore.join()
            authorize {
                val verifier = sessions.consumeAuthorization(callback.state) ?: return@authorize
                check(!callback.denied && !callback.code.isNullOrBlank()) { "授权已取消或未返回授权码" }
                enter(sessions.login(oauth.exchangeCode(callback.code, verifier)))
            }
        }
    }

    fun deviceLogin() = authorize {
        sessions.cancelAuthorization()
        val code = oauth.requestDeviceCode()
        deviceCode = code
        val token = oauth.awaitDeviceCode(code)
        deviceCode = null
        enter(sessions.login(token))
    }

    fun cancelDevice() {
        if (deviceCode != null) authJob?.cancel()
    }

    fun demo() = authorize {
        sessions.cancelAuthorization()
        enter("demo")
    }

    private fun enter(id: String) {
        val scope = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))
        accountScope = scope
        epoch = id
        if (id == "demo") {
            ui = DemoData.state()
            calendarPrefs = CalendarPreferences(getApplication<Application>().calendarDataStore, "demo")
            loadSubscription()
        } else {
            ui = DucklogUiState()
            repository = DucklogRepository(DucklogApi(sessions, id))
            enricher = MediaEnricher(getApplication(), scope)
            refresh()
        }
    }

    fun logout() {
        val id = epoch ?: return
        if (!ready) return
        ready = false
        accountScope?.cancel()
        accountScope = null
        calendarPrefs = null
        repository = null
        navigation = Navigation()
        enricher = null
        epoch = null
        ui = DucklogUiState()
        viewModelScope.launch {
            val cleared = attempt { sessions.logout(id) }
            if (cleared.isFailure) {
                notifyUser("本地登录信息未清除，请重新退出")
                enter(id)
            }
            ready = true
            cleared.getOrNull()?.let { access ->
                attempt { oauth.revoke(access) }.onFailure { notifyUser("已退出本机，远端撤销失败，请在设备管理中核对") }
            }
        }
    }

    fun refresh() {
        if (ui.isLoading || ui.isSaving) return
        val repo = repository ?: return
        ui = ui.copy(isLoading = true, today = LocalDate.now())
        loadCalendar()
        accountScope?.launch {
            repo.sections().collect { section ->
                ui = section.apply(ui)
                if (section.name == "账号" && section.value.isSuccess && calendarPrefs == null) {
                    calendarPrefs = CalendarPreferences(getApplication<Application>().calendarDataStore, "user:" + ui.user.username)
                    loadSubscription()
                }
            }
            val label = if (ui.failures.isEmpty()) LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) + " 更新"
                else "同步异常 · 重试"
            ui = ui.copy(isLoading = false, lastSyncLabel = label)
        }
    }

    fun week(offset: Int) {
        ui = ui.copy(weekOffset = offset, today = LocalDate.now())
        loadCalendar()
    }

    private fun loadCalendar() {
        val repo = repository ?: return
        calendarJob?.cancel()
        val start = ui.weekStart.minusDays(7)
        ui = ui.copy(isCalendarLoading = true, calendarError = false)
        calendarJob = accountScope?.launch {
            val result = attempt { repo.calendar(start) }
            ensureActive()
            ui = ui.copy(isCalendarLoading = false, calendarError = result.isFailure,
                apiCalendarEpisodes = result.getOrDefault(ui.apiCalendarEpisodes))
        }
    }

    fun loadSubscription(input: String? = null) {
        val prefs = calendarPrefs ?: return notifyUser("请先刷新账号信息")
        if (ui.isSaving) return
        val url = input?.trim()?.ifEmpty { DEFAULT_ICAL_URL }
        if (url != null && url.replaceFirst(Regex("^webcal://", RegexOption.IGNORE_CASE), "https://")
                .toHttpUrlOrNull() == null) return notifyUser("订阅地址格式不正确")
        icalJob?.cancel()
        ui = ui.copy(isIcalLoading = true, icalError = false)
        icalJob = accountScope?.launch {
            val result = attempt {
                if (url != null) prefs.saveUrl(url)
                val current = prefs.getUrl()
                val flags = prefs.checked()
                ensureActive()
                ui = ui.copy(icalUrl = current, localEpisodeKeys = flags,
                    icalEvents = if (current == ui.icalUrl) ui.icalEvents else emptyList())
                IcalCalendarStore.fetchEvents(current)
            }
            ensureActive()
            ui = ui.copy(isIcalLoading = false, icalError = result.isFailure,
                icalEvents = result.getOrDefault(ui.icalEvents))
            if (url != null && result.isSuccess) notifyUser("订阅已保存并刷新")
        }
    }

    suspend fun search(query: String): List<MediaItem> {
        val id = query.trim()
        if (id.matches(Regex("(tt)?[0-9]+"))) {
            return repository?.lookup(id).orEmpty()
        }
        return TmdbLocalizer.searchOnlineZh(id)
    }

    private fun write(success: String, perform: suspend DucklogRepository.() -> Unit) {
        val repo = repository ?: return
        if (ui.isSaving || ui.isLoading) return
        ui = ui.copy(isSaving = true)
        accountScope?.launch {
            val result = attempt { repo.perform() }
            ensureActive()
            ui = ui.copy(isSaving = false)
            result.onSuccess {
                notifyUser(success)
                refresh()
            }.onFailure { notifyUser(it.userMessage("未确认写入，请刷新后核对")) }
        }
    }

    fun mark(item: MediaItem, confirmed: Boolean) {
        write("已标记「${item.displayTitle}」") { markWatched(item, confirmed) }
    }

    fun toggleWatchlist(item: MediaItem) {
        val add = !ui.contains(item)
        write(if (add) "已加入片单" else "已从片单移除") {
            setWatchlist(item, add)
            val title = item.copy(season = null, episode = null)
            ui = ui.copy(watchlist = if (add) listOf(title) + ui.watchlist else ui.watchlist.filterNot { it.key == item.key })
        }
    }

    fun toggleEpisode(ep: CalendarEpisode) {
        if (ui.isSaving || ui.isLoading) return
        if (!ep.canSync) {
            val prefs = calendarPrefs ?: return notifyUser("请先刷新账号信息")
            if (ui.isIcalLoading) return
            ui = ui.copy(isSaving = true)
            accountScope?.launch {
                attempt {
                    prefs.setChecked(ep.key, !ep.watched)
                    ui = ui.copy(localEpisodeKeys = prefs.checked())
                }.onFailure { notifyUser("保存本地标记失败") }
                ui = ui.copy(isSaving = false)
            }
        } else if (ep.watched) {
            if ("历史" in ui.failures) return notifyUser("请先刷新历史，确认对应的观看记录")
            write("已撤销该集最近一次观看记录") { removeEpisode(ep, ui.recentHistory) }
        } else {
            mark(MediaItem(ep.showTmdbId, ep.showTitle, type = "show", source = MediaSource.TMDB,
                season = ep.season, episode = ep.episode), false)
        }
    }
}

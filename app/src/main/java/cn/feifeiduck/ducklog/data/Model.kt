package cn.feifeiduck.ducklog.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class MediaSource { TMDB, IMDB, BANGUMI, DEMO, UNKNOWN }

fun episodeCode(season: Int, episode: Int) =
    "S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"

fun episodeKey(showId: Long, season: Int, episode: Int) = "$showId:$season:$episode"

@Serializable
data class MediaItem(
    val id: Long = 0,
    val title: String,
    @SerialName("original_title") val originalTitle: String? = null,
    val year: Int? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val score: Double? = null,
    val type: String = "movie",
    val overview: String? = null,
    val source: MediaSource = MediaSource.UNKNOWN,
    val imdb: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
) {
    val key get() = "$type:$source:" + when (source) {
        MediaSource.IMDB -> imdb
        MediaSource.UNKNOWN -> "$title:$year"
        else -> id
    }
    val verified get() = source == MediaSource.TMDB && id > 0 && type in setOf("movie", "show")
    val isEpisode get() = type == "show" && season != null && episode != null
    val displayTitle get() = if (isEpisode) "$title · ${episodeCode(season!!, episode!!)}" else title
    val playbackKey get() = "$key:$season:$episode"
}

@Serializable
data class DashboardResponse(
    @SerialName("now_watching") val nowWatching: NowWatching? = null,
    val stats: Stats? = null,
    @SerialName("continue_watching") val continueWatching: List<MediaItem> = emptyList(),
    @SerialName("recent_history") val recentHistory: List<HistoryEntry> = emptyList(),
)

@Serializable
data class NowWatching(
    val title: String,
    val poster: String? = null,
    val progress: Double = 0.0,
    @SerialName("device_name") val deviceName: String? = null,
)

@Serializable
data class Stats(
    val movies: Int = 0,
    val hours: Double = 0.0,
    val streak: Int = 0,
)

@Serializable
data class HistoryEntry(
    val id: Long = 0,
    val title: String,
    val poster: String? = null,
    @SerialName("watched_at") val watchedAt: String? = null,
    val rating: Double? = null,
    val type: String = "movie",
    val recordId: Long? = null,
    val media: MediaItem? = null,
) {
    val displayTitle get() = media?.displayTitle ?: title
}

@Serializable
data class ProgressItem(
    val title: String,
    val poster: String? = null,
    val season: Int = 0,
    val episode: Int = 0,
    @SerialName("episode_count") val episodeCount: Int = 0,
    val percent: Int = 0,
    val tmdbId: Long = 0L,
    val imdb: String? = null,
)

data class CalendarEpisode(
    val key: String,
    val date: String,
    val showTitle: String,
    val episodeCode: String,
    val episodeTitle: String = "",
    val poster: String? = null,
    val showTmdbId: Long = 0L,
    val season: Int = 0,
    val episode: Int = 0,
    val watched: Boolean = false,
    val imdb: String? = null,
    val originalTitle: String? = null,
) {
    val canSync get() = showTmdbId > 0L && season >= 0 && episode > 0
}

@Serializable
data class UserProfile(
    val username: String = "",
    val name: String? = null,
    val plan: String? = null,
    val avatar: String? = null,
    @SerialName("device_count") val deviceCount: Int? = null,
)

data class DucklogUiState(
    val isDemoMode: Boolean = false,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val failures: Map<String, String> = emptyMap(),
    val syncedAt: Map<String, Long> = emptyMap(),
    val user: UserProfile = UserProfile(name = "正在同步"),
    val nowWatching: NowWatching? = null,
    val stats: Stats = Stats(),
    val continueWatching: List<MediaItem> = emptyList(),
    val recentHistory: List<HistoryEntry> = emptyList(),
    val progress: List<ProgressItem> = emptyList(),
    val watchlist: List<MediaItem> = emptyList(),
    val lastSyncLabel: String = "待同步",
    val icalUrl: String = DEFAULT_ICAL_URL,
    val icalEvents: List<CalendarEvent> = emptyList(),
    val apiCalendarEpisodes: List<CalendarEpisode> = emptyList(),
    val watchedEpisodeKeys: Set<String> = emptySet(),
    val localEpisodeKeys: Set<String> = emptySet(),
    val isIcalLoading: Boolean = false,
    val isCalendarLoading: Boolean = false,
    val calendarError: Boolean = false,
    val icalError: Boolean = false,
    val weekOffset: Int = 0,
    val today: java.time.LocalDate = java.time.LocalDate.now(),
) {
    val weekStart get() = today.plusWeeks(weekOffset.toLong())
    fun contains(item: MediaItem) = watchlist.any { it.key == item.key }
}

object DemoData {
    const val TMDB_W342 = "https://image.tmdb.org/t/p/w342"
    val posters = listOf(
        "$TMDB_W342/8Gxv8gSFCU0XGDykEGv7zR1n2ua.jpg", // 奥本海默
        "$TMDB_W342/gEU2QniE6E77NI6lCU6MxlNBvIx.jpg", // 星际穿越
        "$TMDB_W342/qJ2tW6WMUDux911r6m7haRef0WH.jpg", // 黑暗骑士
        "$TMDB_W342/7IiTTgloJzvGI1TAYymCfbfl3vT.jpg", // 寄生虫
        "$TMDB_W342/9gk7adHYeDvHkCSEqAvQNLV5Uge.jpg", // 盗梦空间
        "$TMDB_W342/39wmItIWsg5sZMyRUHLkWBcuVCM.jpg", // 千与千寻
    )
    val nowWatching = NowWatching("奥本海默", posters[0], 0.68, "Android · Pixel")
    val stats = Stats(movies = 12, hours = 18.5, streak = 9)
    val continueWatching = listOf(
        MediaItem(1, "星际穿越", "Interstellar", 2014, posters[1], score = 8.6, overview = "一队探险家利用新发现的虫洞穿越星际，寻找人类新的家园。"),
        MediaItem(2, "黑暗骑士", "The Dark Knight", 2008, posters[2], score = 9.0),
        MediaItem(3, "寄生虫", "Parasite", 2019, posters[3], score = 8.5),
    ).map { it.copy(source = MediaSource.DEMO) }
    val recentHistory = listOf(
        HistoryEntry(1, "奥本海默", posters[0], "2026-12-22T21:40:00.000Z", 5.0),
        HistoryEntry(2, "寄生虫", posters[3], "2026-12-21T22:15:00.000Z", 4.5),
    )
    val progress = listOf(
        ProgressItem("熊家餐馆", posters[5], 3, 3, 10, 30),
        ProgressItem("人生切割术", posters[4], 2, 3, 10, 30),
    )
    fun state() = DucklogUiState(
        isDemoMode = true, user = UserProfile("feifeiduck", "Duck", "Pro", deviceCount = 3),
        nowWatching = nowWatching.copy(title = continueWatching.first().title, poster = continueWatching.first().poster),
        stats = stats, continueWatching = continueWatching, recentHistory = recentHistory, progress = progress,
        watchlist = continueWatching, lastSyncLabel = "演示模式",
    )
}

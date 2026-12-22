package cn.feifeiduck.ducklog.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MediaItem(
    val id: Long = 0,
    val title: String,
    @SerialName("original_title") val originalTitle: String? = null,
    val year: Int? = null,
    val poster: String? = null,
    val score: Double? = null,
    val type: String = "movie",
    val overview: String? = null,
)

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
)

@Serializable
data class ProgressItem(
    val title: String,
    val poster: String? = null,
    val season: Int = 0,
    val episode: Int = 0,
    @SerialName("episode_count") val episodeCount: Int = 0,
    val percent: Int = 0,
)

/** UI 展示用的静态演示数据（未登录或接口不可用时占位）。 */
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
        MediaItem(1, "星际穿越", "Interstellar", 2014, posters[1], 8.6, overview = "一队探险家利用新发现的虫洞穿越星际，寻找人类新的家园。"),
        MediaItem(2, "黑暗骑士", "The Dark Knight", 2008, posters[2], 9.0),
        MediaItem(3, "寄生虫", "Parasite", 2019, posters[3], 8.5),
    )
    val recentHistory = listOf(
        HistoryEntry(1, "奥本海默", posters[0], "2026-12-22T21:40:00.000Z", 5.0),
        HistoryEntry(2, "寄生虫", posters[3], "2026-12-21T22:15:00.000Z", 4.5),
    )
    val progress = listOf(
        ProgressItem("熊家餐馆", posters[5], 3, 3, 10, 30),
        ProgressItem("人生切割术", posters[4], 2, 3, 10, 30),
    )
}

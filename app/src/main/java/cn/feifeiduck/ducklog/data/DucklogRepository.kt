package cn.feifeiduck.ducklog.data

import android.content.Context
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * 封装 Ducklog 真实 OAuth API（https://ducklog-api.feifeiduck.cn）
 * + 零登录多源中文译名与海报补全（Wikidata 批量中文 + Metahub 公开海报 CDN + IMDb CDN + Bangumi）。
 */
class DucklogRepository(private val appContext: Context) {
    private val api = DucklogApi(appContext)
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private data class RawMedia(
        val item: MediaItem,
        val imdbId: String?,
        val progress: Double = 0.0,
        val epTag: String? = null,
    )

    private data class RawHistory(
        val entry: HistoryEntry,
        val imdbId: String?,
        val baseTitle: String,
    )

    private data class RawShowProgress(
        val progress: ProgressItem,
        val tmdbId: Long,
        val imdbId: String?,
    )

    private data class RawCalendarEp(
        val ep: CalendarEpisode,
        val imdbId: String?,
    )

    suspend fun loadAll(): DucklogUiState = coroutineScope {
        val meDef = async { runCatching { api.me() } }
        val statsDef = async { runCatching { api.stats() } }
        val playbackDef = async { runCatching { api.playback() } }
        val historyDef = async { runCatching { api.history(page = 1, limit = 30) } }
        val watchlistDef = async { runCatching { api.watchlist() } }
        val watchedShowsDef = async { runCatching { api.watchedShows() } }
        val calendarDef = async {
            runCatching {
                val start = LocalDate.now().minusDays(7).format(DateTimeFormatter.ISO_LOCAL_DATE)
                api.calendarFrom(start, 35)
            }
        }

        val user = parseUser(meDef.await().getOrThrow())
        val stats = statsDef.await().getOrNull()?.let(::parseStats) ?: Stats()
        val rawPlayback = playbackDef.await().getOrNull()?.let(::parsePlayback) ?: emptyList()
        val rawHistory = historyDef.await().getOrNull()?.let(::parseHistory) ?: emptyList()
        val rawWatchlist = watchlistDef.await().getOrNull()?.let(::parseWatchlist) ?: emptyList()
        val rawWatchedShows = watchedShowsDef.await().getOrNull()?.let(::parseWatchedShows) ?: emptyList()
        val rawCalendar = calendarDef.await().getOrNull()?.let(::parseCalendarEpisodes) ?: emptyList()

        // 收集所有 (type, tmdbId, imdbId, fallbackTitle)，通过 Wikidata + Metahub + Bangumi 一次性补全中文名与海报
        val lookupKeys = buildList {
            rawPlayback.forEach { add(MediaLookupKey(it.item.type, it.item.id, it.imdbId, it.item.title)) }
            rawHistory.forEach { add(MediaLookupKey(it.entry.type, it.entry.id, it.imdbId, it.baseTitle)) }
            rawWatchlist.forEach { add(MediaLookupKey(it.item.type, it.item.id, it.imdbId, it.item.title)) }
            rawCalendar.forEach { if (it.ep.showTmdbId > 0L) add(MediaLookupKey("show", it.ep.showTmdbId, it.imdbId, it.ep.showTitle)) }
            rawWatchedShows.forEach { if (it.tmdbId > 0L) add(MediaLookupKey("show", it.tmdbId, it.imdbId, it.progress.title)) }
        }
        val metaMap = TmdbLocalizer.fetchBatchKeys(appContext, lookupKeys)

        fun localizeMedia(raw: RawMedia): MediaItem {
            val item = raw.item
            val meta = metaMap[TmdbLocalizer.cacheKey(item.type, item.id)]
            val zhTitle = meta?.title?.takeIf { it.isNotBlank() }
            return item.copy(
                title = zhTitle ?: item.title,
                originalTitle = if (zhTitle != null && zhTitle != item.title) item.title else item.originalTitle,
                poster = meta?.poster ?: item.poster ?: TmdbLocalizer.metahubPoster(raw.imdbId),
                backdrop = meta?.backdrop ?: item.backdrop ?: TmdbLocalizer.metahubBackdrop(raw.imdbId),
                overview = meta?.overview ?: item.overview,
            )
        }

        val playbackItems = rawPlayback.map { raw ->
            val loc = localizeMedia(raw)
            val display = if (raw.epTag != null) loc.copy(title = "${loc.title} · ${raw.epTag}") else loc
            Triple(display, raw.progress, loc)
        }

        val history = rawHistory.map { raw ->
            val h = raw.entry
            val meta = metaMap[TmdbLocalizer.cacheKey(h.type, h.id)]
            val epSuffix = h.title.substringAfter(" · ", missingDelimiterValue = "")
            val baseZh = meta?.title?.takeIf { it.isNotBlank() }
            val fullTitle = when {
                baseZh != null && epSuffix.isNotEmpty() -> "$baseZh · $epSuffix"
                baseZh != null -> baseZh
                else -> h.title
            }
            h.copy(
                title = fullTitle,
                poster = meta?.poster ?: h.poster ?: TmdbLocalizer.metahubPoster(raw.imdbId),
            )
        }

        val watchlist = rawWatchlist.map(::localizeMedia)

        val watchedShows = rawWatchedShows.map { raw ->
            val meta = metaMap[TmdbLocalizer.cacheKey("show", raw.tmdbId)]
            raw.progress.copy(
                title = meta?.title ?: raw.progress.title,
                poster = meta?.poster ?: raw.progress.poster ?: TmdbLocalizer.metahubPoster(raw.imdbId),
            )
        }

        val calendarEpisodes = rawCalendar.map { raw ->
            val meta = metaMap[TmdbLocalizer.cacheKey("show", raw.ep.showTmdbId)]
            raw.ep.copy(
                showTitle = meta?.title ?: raw.ep.showTitle,
                poster = meta?.poster ?: raw.ep.poster ?: TmdbLocalizer.metahubPoster(raw.imdbId),
            )
        }

        val nowWatching = playbackItems.firstOrNull()?.let { (display, prog, base) ->
            NowWatching(
                title = display.title,
                poster = base.backdrop ?: base.poster,
                progress = (prog / 100.0).coerceIn(0.0, 1.0),
                deviceName = "续播同步",
            )
        }

        val continueList = playbackItems.map { it.third }.distinctBy { it.id }.ifEmpty {
            history.distinctBy { it.id }.take(12).map { h ->
                val meta = metaMap[TmdbLocalizer.cacheKey(h.type, h.id)]
                MediaItem(
                    id = h.id,
                    title = h.title.substringBefore(" · "),
                    year = h.watchedAt?.take(4)?.toIntOrNull(),
                    poster = meta?.poster ?: h.poster,
                    backdrop = meta?.backdrop,
                    score = h.rating,
                    type = h.type,
                    overview = meta?.overview,
                )
            }
        }

        val libraryPool = (continueList + watchlist).distinctBy { it.id }

        DucklogUiState(
            isDemoMode = false,
            isLoading = false,
            isSseConnected = true,
            user = user,
            nowWatching = nowWatching,
            stats = stats,
            continueWatching = continueList,
            recentHistory = history,
            progress = watchedShows,
            watchlist = watchlist,
            watchlistIds = watchlist.map { it.id }.toSet(),
            searchResults = libraryPool,
            isSearching = false,
            lastSyncLabel = "已同步",
            apiCalendarEpisodes = calendarEpisodes,
        )
    }

    suspend fun search(query: String, current: DucklogUiState): List<MediaItem> {
        val trimmed = query.trim()
        val library = (current.continueWatching + current.watchlist + current.recentHistory.map {
            MediaItem(
                id = it.id,
                title = it.title.substringBefore(" · "),
                poster = it.poster,
                score = it.rating,
                type = it.type,
            )
        }).distinctBy { it.id }

        if (trimmed.isEmpty()) return library

        val localHits = library.filter {
            it.title.contains(trimmed, ignoreCase = true) ||
                (it.originalTitle?.contains(trimmed, ignoreCase = true) == true)
        }

        val remoteHits = when {
            !current.isDemoMode && trimmed.matches(Regex("^tt\\d+$")) ->
                runCatching { api.lookupById("imdb", trimmed) }.getOrNull()?.let(::parseSearchLookup).orEmpty()
            !current.isDemoMode && trimmed.matches(Regex("^\\d+$")) ->
                runCatching { api.lookupById("tmdb", trimmed) }.getOrNull()?.let(::parseSearchLookup).orEmpty()
            trimmed.length >= 2 ->
                TmdbLocalizer.searchOnlineZh(trimmed)
            else -> emptyList()
        }

        return (localHits + remoteHits).distinctBy { it.id }
    }

    suspend fun markWatched(item: MediaItem) {
        val idJson = """{"ids":{"tmdb":${item.id},"trakt":${item.id}}}"""
        val body = if (item.type == "show" || item.type == "episode") {
            """{"shows":[$idJson]}"""
        } else {
            """{"movies":[$idJson]}"""
        }
        api.addHistory(body)
    }

    suspend fun markEpisodeWatched(ep: CalendarEpisode) {
        if (ep.showTmdbId <= 0L || ep.season <= 0 || ep.episode <= 0) return
        val body = """{"shows":[{"ids":{"tmdb":${ep.showTmdbId},"trakt":${ep.showTmdbId}},"seasons":[{"number":${ep.season},"episodes":[{"number":${ep.episode}}]}]}]}"""
        api.addHistory(body)
    }

    suspend fun setWatchlist(item: MediaItem, add: Boolean) {
        val idJson = """{"ids":{"tmdb":${item.id},"trakt":${item.id}}}"""
        val body = if (item.type == "show" || item.type == "episode") {
            """{"shows":[$idJson]}"""
        } else {
            """{"movies":[$idJson]}"""
        }
        if (add) api.addWatchlist(body) else api.removeWatchlist(body)
    }

    private fun parseUser(raw: String): UserProfile {
        val obj = json.parseToJsonElement(raw).jsonObject
        val avatar = (obj["images"] as? JsonObject)
            ?.get("avatar")?.let { it as? JsonObject }
            ?.str("full")
        val isVip = obj["vip"]?.jsonPrimitive?.booleanOrNull == true
        return UserProfile(
            username = obj.str("username") ?: "ducklog",
            name = obj.str("name")?.takeIf { it.isNotBlank() } ?: obj.str("username"),
            plan = if (isVip) "Pro" else "Free",
            avatar = avatar,
            deviceCount = null,
        )
    }

    private fun parseStats(raw: String): Stats {
        val obj = json.parseToJsonElement(raw).jsonObject
        val moviesObj = obj["movies"] as? JsonObject
        val showsObj = obj["shows"] as? JsonObject
        val episodesObj = obj["episodes"] as? JsonObject
        val moviesWatched = moviesObj?.int("watched") ?: moviesObj?.int("plays") ?: 0
        val totalMinutes = (moviesObj?.int("minutes") ?: 0) + (episodesObj?.int("minutes") ?: 0)
        val hours = ((totalMinutes / 60.0) * 10.0).roundToInt() / 10.0
        val showsWatched = showsObj?.int("watched") ?: 0
        return Stats(movies = moviesWatched, hours = hours, streak = showsWatched)
    }

    private fun parsePlayback(raw: String): List<RawMedia> {
        val arr = json.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val type = obj.str("type") ?: "movie"
            val progress = obj.dbl("progress") ?: 0.0
            val media = when (type) {
                "episode" -> (obj["show"] as? JsonObject) ?: (obj["episode"] as? JsonObject)
                else -> (obj["movie"] as? JsonObject) ?: (obj["show"] as? JsonObject)
            } ?: return@mapNotNull null
            val ep = obj["episode"] as? JsonObject
            val imdb = extractImdbId(media)
            val baseItem = parseMediaObject(media, if (type == "episode") "show" else type, imdb) ?: return@mapNotNull null
            val epTag = ep?.let {
                val s = it.int("season") ?: 0
                val n = it.int("number") ?: 0
                "S${s.toString().padStart(2, '0')}E${n.toString().padStart(2, '0')}"
            }
            RawMedia(baseItem, imdb, progress, epTag)
        }
    }

    private fun parseHistory(raw: String): List<RawHistory> {
        val arr = json.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val type = obj.str("type") ?: "movie"
            val media = when (type) {
                "episode" -> (obj["show"] as? JsonObject) ?: (obj["episode"] as? JsonObject)
                else -> (obj["movie"] as? JsonObject) ?: (obj["show"] as? JsonObject)
            } ?: return@mapNotNull null
            val ep = obj["episode"] as? JsonObject
            val baseTitle = media.str("title") ?: return@mapNotNull null
            val imdb = extractImdbId(media)
            val title = if (ep != null) {
                val s = ep.int("season") ?: 0
                val n = ep.int("number") ?: 0
                "$baseTitle · S${s.toString().padStart(2, '0')}E${n.toString().padStart(2, '0')}"
            } else baseTitle
            val entry = HistoryEntry(
                id = extractMediaId(media) ?: obj.lng("id") ?: title.hashCode().toLong(),
                title = title,
                poster = TmdbLocalizer.metahubPoster(imdb),
                watchedAt = obj.str("watched_at"),
                rating = media.dbl("rating")?.let { (it * 10.0).roundToInt() / 10.0 },
                type = if (type == "episode") "show" else type,
            )
            RawHistory(entry, imdb, baseTitle)
        }
    }

    private fun parseWatchlist(raw: String): List<RawMedia> {
        val arr = json.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val type = obj.str("type") ?: "movie"
            val media = (obj["movie"] as? JsonObject) ?: (obj["show"] as? JsonObject) ?: return@mapNotNull null
            val imdb = extractImdbId(media)
            val item = parseMediaObject(media, type, imdb) ?: return@mapNotNull null
            RawMedia(item, imdb)
        }
    }

    private fun parseCalendarEpisodes(raw: String): List<RawCalendarEp> {
        val arr = json.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val show = obj["show"] as? JsonObject ?: return@mapNotNull null
            val ep = obj["episode"] as? JsonObject ?: return@mapNotNull null
            val title = show.str("title") ?: return@mapNotNull null
            val date = obj.str("first_aired")?.take(10) ?: return@mapNotNull null
            val s = ep.int("season") ?: 1
            val n = ep.int("number") ?: 1
            val code = "S${s.toString().padStart(2, '0')}E${n.toString().padStart(2, '0')}"
            val tmdbId = extractMediaId(show) ?: 0L
            val imdb = extractImdbId(show)
            val calEp = CalendarEpisode(
                key = "$tmdbId:$code:$date",
                date = date,
                showTitle = title,
                episodeCode = code,
                episodeTitle = ep.str("title").orEmpty(),
                poster = TmdbLocalizer.metahubPoster(imdb),
                showTmdbId = tmdbId,
                season = s,
                episode = n,
            )
            RawCalendarEp(calEp, imdb)
        }
    }

    private fun parseWatchedShows(raw: String): List<RawShowProgress> {
        val arr = json.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val show = obj["show"] as? JsonObject ?: return@mapNotNull null
            val title = show.str("title") ?: return@mapNotNull null
            val tmdbId = extractMediaId(show) ?: 0L
            val imdb = extractImdbId(show)
            val seasons = obj["seasons"] as? JsonArray ?: JsonArray(emptyList())
            val lastSeason = seasons.lastOrNull() as? JsonObject
            val seasonNum = lastSeason?.int("number") ?: 1
            val eps = (lastSeason?.get("episodes") as? JsonArray)?.size ?: 0
            val totalAired = show.int("aired_episodes") ?: eps.coerceAtLeast(1)
            val totalPlays = obj.int("plays") ?: eps
            val pct = if (totalAired > 0) ((totalPlays * 100) / totalAired).coerceIn(0, 100) else 100
            RawShowProgress(
                progress = ProgressItem(
                    title = title,
                    poster = TmdbLocalizer.metahubPoster(imdb),
                    season = seasonNum,
                    episode = eps,
                    episodeCount = totalAired,
                    percent = pct,
                ),
                tmdbId = tmdbId,
                imdbId = imdb,
            )
        }
    }

    private fun parseSearchLookup(raw: String): List<MediaItem> {
        val arr = json.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val type = obj.str("type") ?: "movie"
            val media = (obj["movie"] as? JsonObject) ?: (obj["show"] as? JsonObject) ?: return@mapNotNull null
            parseMediaObject(media, type, extractImdbId(media))
        }
    }

    private fun parseMediaObject(media: JsonObject, type: String, imdbId: String?): MediaItem? {
        val title = media.str("title") ?: return null
        return MediaItem(
            id = extractMediaId(media) ?: title.hashCode().toLong(),
            title = title,
            originalTitle = media.str("original_title"),
            year = media.int("year"),
            poster = TmdbLocalizer.metahubPoster(imdbId),
            backdrop = TmdbLocalizer.metahubBackdrop(imdbId),
            score = media.dbl("rating")?.let { (it * 10.0).roundToInt() / 10.0 },
            type = type,
            overview = media.str("overview"),
        )
    }

    private fun extractMediaId(media: JsonObject): Long? {
        val ids = media["ids"] as? JsonObject
        return ids?.lng("tmdb") ?: ids?.lng("trakt") ?: media.lng("id")
    }

    private fun extractImdbId(media: JsonObject): String? {
        val ids = media["ids"] as? JsonObject
        return ids?.str("imdb")?.takeIf { it.startsWith("tt") }
    }

    private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull
    private fun JsonObject.lng(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull
    private fun JsonObject.dbl(key: String): Double? = this[key]?.jsonPrimitive?.doubleOrNull
}

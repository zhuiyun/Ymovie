package cn.feifeiduck.ducklog.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt

internal fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.int(key: String) = (this[key] as? JsonPrimitive)?.intOrNull
internal fun JsonObject.long(key: String) = (this[key] as? JsonPrimitive)?.longOrNull
internal fun JsonObject.obj(key: String) = this[key] as? JsonObject
internal fun JsonObject.list(key: String) = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
internal fun JsonObject.double(key: String) = (this[key] as? JsonPrimitive)?.doubleOrNull

internal typealias Update = (DucklogUiState) -> DucklogUiState
internal data class Section(val name: String, val value: Result<Update>) {
    fun apply(state: DucklogUiState): DucklogUiState = value.fold(
        onSuccess = { update ->
            update(state).copy(failures = state.failures - name,
                syncedAt = state.syncedAt + (name to System.currentTimeMillis()))
        },
        onFailure = { error -> state.copy(failures = state.failures + (name to error.userMessage("同步失败"))) },
    )
}

class DucklogRepository(private val api: DucklogApi) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Deliver each list independently. Failed sections never erase the last valid result. */
    internal fun sections(): Flow<Section> = channelFlow {
        fun <T> section(name: String, load: suspend () -> T, merge: (DucklogUiState, T) -> DucklogUiState) {
            launch {
                val result = withTimeoutOrNull(90_000) { attempt { load() } }
                    ?: Result.failure(IllegalStateException("同步超时"))
                send(Section(name, result.map { data -> { ui -> merge(ui, data) } }))
            }
        }
        section("账号", { profile(api.me()) }) { ui, data -> ui.copy(user = data) }
        section("统计", { stats(api.stats()) }) { ui, data -> ui.copy(stats = data) }
        section("续播", { playback(json.parseToJsonElement(api.playback()).jsonArray) }) { ui, data ->
            ui.copy(continueWatching = data.map { it.first }, nowWatching = data.firstOrNull()?.let { (item, fraction) ->
                NowWatching(item.displayTitle, item.backdrop ?: item.poster, fraction)
            })
        }
        section("历史", { history(api.history()) }) { ui, data -> ui.copy(recentHistory = data) }
        section("片单", { mediaList(api.watchlist()) }) { ui, data -> ui.copy(watchlist = data) }
        section("已看", { watched(json.parseToJsonElement(api.watchedShows()).jsonArray) }) { ui, data ->
            ui.copy(progress = data.first, watchedEpisodeKeys = data.second)
        }
    }.flowOn(Dispatchers.IO)

    private fun profile(raw: String): UserProfile {
        val o = json.parseToJsonElement(raw).jsonObject
        val user = o.str("username")?.takeIf { it.isNotBlank() } ?: error("无效账号信息")
        return UserProfile(username = user, name = o.str("name")?.takeIf { it.isNotBlank() } ?: user,
            plan = if (o.str("vip") == "true") "Pro" else "Free",
            avatar = o.obj("images")?.obj("avatar")?.str("full"))
    }

    private fun stats(raw: String): Stats {
        val o = json.parseToJsonElement(raw).jsonObject
        val m = o.obj("movies")
        val minutes = (m?.int("minutes") ?: 0) + (o.obj("episodes")?.int("minutes") ?: 0)
        return Stats(m?.int("watched") ?: m?.int("plays") ?: 0, (minutes / 6.0).roundToInt() / 10.0,
            o.obj("shows")?.int("watched") ?: 0)
    }

    private fun media(row: JsonObject): MediaItem? {
        val kind = when (row.str("type")) {
            "episode", "show" -> "show"
            "movie" -> "movie"
            null -> if (row.obj("movie") != null) "movie" else "show"
            else -> return null
        }
        val item = row.obj(kind) ?: return null
        val title = item.str("title") ?: return null
        val ids = item.obj("ids")
        // Ducklog's trakt field is an alias for TMDB. Never use row IDs or hashes as media IDs.
        val id = ids?.long("tmdb")?.takeIf { it > 0 } ?: ids?.long("trakt")?.takeIf { it > 0 } ?: 0L
        val imdb = ids?.str("imdb")?.takeIf { it.matches(Regex("tt[0-9]+")) }
        val source = when {
            id > 0 -> MediaSource.TMDB
            imdb != null -> MediaSource.IMDB
            else -> MediaSource.UNKNOWN
        }
        val ep = row.obj("episode")
        val season = ep?.int("season")
        val number = ep?.int("number")
        if ((ep != null || row.str("type") == "episode") &&
            (season == null || season < 0 || number == null || number <= 0)) return null
        return MediaItem(
            id, title, item.str("original_title"), item.int("year"), TmdbLocalizer.metahubPoster(imdb),
            TmdbLocalizer.metahubBackdrop(imdb), item.double("rating")?.let { (it * 10).roundToInt() / 10.0 },
            kind, item.str("overview"), source, imdb, season, number,
        )
    }

    private fun mediaList(rows: JsonArray) =
        rows.mapNotNull { media(it.jsonObject) }.distinctBy { it.key }

    private fun playback(rows: JsonArray): List<Pair<MediaItem, Double>> = rows.mapNotNull {
        val row = it.jsonObject
        val item = media(row) ?: return@mapNotNull null
        item to ((row.double("progress") ?: 0.0) / 100.0).coerceIn(0.0, 1.0)
    }.distinctBy { it.first.playbackKey }

    private fun history(rows: JsonArray) = rows.mapNotNull {
        val row = it.jsonObject
        val item = media(row) ?: return@mapNotNull null
        val date = row.str("watched_at")?.let { stamp ->
            attempt { Instant.parse(stamp).atZone(ZoneId.systemDefault()).toLocalDate().toString() }.getOrNull()
        }
        HistoryEntry(item.id, item.displayTitle, item.poster, date, item.score, item.type,
            row.long("id")?.takeIf { n -> n > 0 }, item)
    }

    internal fun watched(rows: JsonArray): Pair<List<ProgressItem>, Set<String>> {
        val keys = mutableSetOf<String>()
        val progress = rows.mapNotNull {
            val row = it.jsonObject
            val item = media(row)?.takeIf { m -> m.verified && m.type == "show" } ?: return@mapNotNull null
            val episodes = row.list("seasons").flatMap { season ->
                val s = season.int("number")?.takeIf { n -> n >= 0 } ?: return@flatMap emptyList()
                season.list("episodes").mapNotNull episode@{ ep ->
                    val number = ep.int("number")?.takeIf { n -> n > 0 } ?: return@episode null
                    if (ep.int("plays") == 0) return@episode null
                    keys += episodeKey(item.id, s, number)
                    s to number
                }
            }.distinct()
            val last = episodes.maxWithOrNull(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second })
                ?: return@mapNotNull null
            val total = row.obj("show")?.int("aired_episodes") ?: 0
            val count = episodes.count { it.first != 0 }
            ProgressItem(item.title, item.poster, last.first, last.second, total,
                if (total > 0) (count * 100 / total).coerceIn(0, 100) else 0, item.id, item.imdb)
        }
        return progress to keys
    }

    suspend fun calendar(start: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<CalendarEpisode> =
        withContext(Dispatchers.IO) {
            val end = start.plusDays(35)
            val utcStart = start.atStartOfDay(zone).withZoneSameInstant(ZoneOffset.UTC).toLocalDate()
            val response = api.calendarFrom(utcStart, 37)
            json.parseToJsonElement(response).jsonArray.mapNotNull {
                val row = it.jsonObject
                val item = media(row) ?: return@mapNotNull null
                val s = item.season ?: return@mapNotNull null
                val n = item.episode ?: return@mapNotNull null
                val aired = row.str("first_aired") ?: return@mapNotNull null
                val date = if (aired.length == 10) LocalDate.parse(aired)
                    else Instant.parse(aired).atZone(zone).toLocalDate()
                if (date < start || date >= end) return@mapNotNull null
                val key = if (item.verified) episodeKey(item.id, s, n) else "local:${item.key}:$s:$n"
                CalendarEpisode(key, date.toString(), item.title, episodeCode(s, n),
                    row.obj("episode")?.str("title").orEmpty(), item.poster, item.id, s, n,
                    imdb = item.imdb, originalTitle = item.title)
            }.distinctBy { it.key }
        }

    suspend fun lookup(id: String): List<MediaItem> = withContext(Dispatchers.IO) {
        mediaList(api.lookupById(id)).filter {
            it.verified && if (id.startsWith("tt")) it.imdb == null || it.imdb == id else it.id == id.toLongOrNull()
        }
    }

    private fun validate(raw: String, key: String, kind: String, allowExisting: Boolean = false) {
        val result = json.parseToJsonElement(raw).jsonObject
        val missed = result.obj("not_found")?.values?.any {
            it !is JsonArray || it.isNotEmpty()
        } == true
        val accepted = (result.obj(key)?.int(kind) ?: 0) > 0 ||
            (allowExisting && (result.obj("existing")?.int(kind) ?: 0) > 0)
        check(!missed && accepted) { "服务器未确认操作，请刷新后核对" }
    }

    suspend fun markWatched(item: MediaItem, confirmWholeShow: Boolean = false) {
        val movie = item.type == "movie"
        require(movie || item.isEpisode || confirmWholeShow) { "请确认标记全部已播单集" }
        val body = writeBody(item, includeEpisode = true)
        validate(api.postHistory(body), "added", if (movie) "movies" else "episodes")
    }

    suspend fun removeEpisode(ep: CalendarEpisode, history: List<HistoryEntry>) {
        require(ep.canSync)
        val match = history.firstOrNull {
            val media = it.media
            media != null && media.verified && media.type == "show" && media.id == ep.showTmdbId &&
                media.season == ep.season && media.episode == ep.episode
        }
        val id = match?.recordId ?: error("未找到对应的观看记录，请刷新历史后重试")
        val body = buildJsonObject { putJsonArray("ids") { add(id) } }.toString()
        validate(api.postHistory(body, remove = true), "deleted", "episodes")
    }

    suspend fun setWatchlist(item: MediaItem, add: Boolean) {
        val body = writeBody(item, includeEpisode = false)
        validate(api.postWatchlist(body, add), if (add) "added" else "deleted",
            if (item.type == "movie") "movies" else "shows", allowExisting = add)
    }

    private fun writeBody(item: MediaItem, includeEpisode: Boolean): String {
        require(item.verified) { "请先核实 TMDB 编号" }
        require((item.season == null && item.episode == null) ||
            (item.isEpisode && item.season!! >= 0 && item.episode!! > 0)) { "缺少有效季集号" }
        return buildJsonObject {
            putJsonArray(if (item.type == "movie") "movies" else "shows") {
                addJsonObject {
                    putJsonObject("ids") { put("tmdb", item.id) }
                    if (includeEpisode && item.isEpisode) {
                        putJsonArray("seasons") {
                            addJsonObject {
                                put("number", item.season!!)
                                putJsonArray("episodes") { addJsonObject { put("number", item.episode!!) } }
                            }
                        }
                    }
                }
            }
        }.toString()
    }
}

internal fun localSearch(
    query: String,
    ui: DucklogUiState,
    translated: Map<String, LocalizedMeta> = emptyMap(),
): List<MediaItem> {
    val pool = ui.continueWatching.asSequence() + ui.watchlist.asSequence() +
        ui.recentHistory.asSequence().mapNotNull { it.media }
    return pool.filter {
        query.isEmpty() || it.displayTitle.contains(query, ignoreCase = true) ||
            it.originalTitle?.contains(query, true) == true ||
            (it.verified && translated[TmdbLocalizer.cacheKey(it.type, it.id)]?.title?.contains(query, true) == true)
    }.distinctBy { it.key }.toList()
}

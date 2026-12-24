package cn.feifeiduck.ducklog.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Serializable
data class LocalizedMeta(
    val title: String? = null,
    val overview: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
)

data class MediaLookupKey(
    val type: String,
    val tmdbId: Long,
    val imdbId: String? = null,
    val fallbackTitle: String? = null,
)

/**
 * 零登录、零 API Key 的多源中文片名与高清海报补全器：
 * 1. 中文片名：Wikidata 公开 SPARQL API 一次性批量按 IMDb/TMDB ID 拉取 zh-cn / zh-hans / zh 译名（无 WAF 403）
 * 2. 高清海报：Metahub 公开海报 CDN（直连 IMDb ID 秒出 WebP）+ IMDb 公开联想 CDN + Bangumi 公开 API（国内剧/动漫兜底）
 * 3. 在线中文搜索：Bangumi 公开 API + IMDb 公开联想 CDN
 */
object TmdbLocalizer {
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val cache = ConcurrentHashMap<String, LocalizedMeta>()
    private val semaphore = Semaphore(6)
    private val cacheLock = Mutex()
    private var diskLoaded = false

    private const val UA = "YmovieAndroid/1.0 (https://github.com/zhuiyun/Ymovie)"

    private fun cacheFile(context: Context): File = File(context.cacheDir, "ymovie_meta_cache_v2.json")

    private fun ensureDiskLoaded(context: Context) {
        if (diskLoaded) return
        diskLoaded = true
        attempt {
            val file = cacheFile(context)
            if (file.exists()) {
                val map = json.decodeFromString<Map<String, LocalizedMeta>>(file.readText())
                cache.putAll(map)
            }
        }
    }

    private fun persistCache(context: Context) {
        attempt {
            cacheFile(context).writeText(json.encodeToString(cache.toMap()))
        }
    }

    fun cacheKey(type: String, tmdbId: Long): String {
        val kind = if (type == "show" || type == "tv" || type == "episode") "tv" else "movie"
        return "$kind:$tmdbId"
    }

    /** 直接生成 Metahub 公开高清海报 URL（无需额外请求）。 */
    fun metahubPoster(imdbId: String?): String? =
        imdbId?.takeIf { it.startsWith("tt") }?.let { "https://images.metahub.space/poster/medium/$it/img" }

    fun metahubBackdrop(imdbId: String?): String? =
        imdbId?.takeIf { it.startsWith("tt") }?.let { "https://images.metahub.space/background/medium/$it/img" }

    /**
     * 批量并发补全中文片名与海报：
     * - 第一步：用 1 次 Wikidata SPARQL 批量查询翻译所有条目的简体中文片名
     * - 第二步：有 imdbId 的直接拼 Metahub 公开海报 CDN；无 imdbId 的走 Bangumi 公开 API 补全中文名与海报
     */
    suspend fun fetchBatchKeys(context: Context, items: List<MediaLookupKey>): Map<String, LocalizedMeta> =
        withContext(Dispatchers.IO) {
            cacheLock.withLock { ensureDiskLoaded(context) }
            val unique = items.filter { it.tmdbId > 0L }.distinctBy { cacheKey(it.type, it.tmdbId) }
            if (unique.isEmpty()) return@withContext emptyMap()

            val missing = unique.filter { item ->
                val cached = cache[cacheKey(item.type, item.tmdbId)]
                cached == null || cached.title.isNullOrBlank() || cached.poster.isNullOrBlank()
            }

            // 1. 一次批量请求 Wikidata 获取全部简体中文片名
            val wikidataTitles = if (missing.isNotEmpty()) {
                missing.chunked(50).fold(mutableMapOf<String, String>()) { map, page ->
                    map.apply { putAll(attempt { fetchWikidataZhBatch(page) }.getOrDefault(emptyMap())) }
                }
            } else emptyMap()

            // 2. 为缺少海报或缺少中文名的条目补全（Metahub 直链 / IMDb CDN / Bangumi 兜底）
            val updated = missing.map { item ->
                async {
                    val key = cacheKey(item.type, item.tmdbId)
                    val existing = cache[key]
                    val zhFromWiki = wikidataTitles[key]
                    var title = existing?.title?.takeIf { it.isNotBlank() } ?: zhFromWiki
                    var poster = existing?.poster?.takeIf { it.isNotBlank() } ?: metahubPoster(item.imdbId)
                    var backdrop = existing?.backdrop?.takeIf { it.isNotBlank() } ?: metahubBackdrop(item.imdbId)
                    var overview = existing?.overview

                    // 如果既没有 imdbId 海报，或者仍缺中文名，尝试 Bangumi 公开 API（国内直连）
                    if ((poster.isNullOrBlank() || title.isNullOrBlank()) && !item.fallbackTitle.isNullOrBlank()) {
                        val bgm = semaphore.withPermit {
                            searchBangumiSingle(title ?: item.fallbackTitle)
                        }
                        if (bgm != null) {
                            if (title.isNullOrBlank() && !bgm.title.isNullOrBlank()) title = bgm.title
                            if (poster.isNullOrBlank() && !bgm.poster.isNullOrBlank()) poster = bgm.poster
                            if (overview.isNullOrBlank() && !bgm.overview.isNullOrBlank()) overview = bgm.overview
                        }
                    }

                    // 如果还是没海报但有 imdbId，尝试 IMDb 公开联想 CDN
                    if (poster.isNullOrBlank() && !item.imdbId.isNullOrBlank()) {
                        poster = semaphore.withPermit { fetchImdbPoster(item.imdbId) }
                    }

                    if (title != null || poster != null || backdrop != null || overview != null) {
                        val meta = LocalizedMeta(title = title, overview = overview, poster = poster, backdrop = backdrop)
                        cache[key] = meta
                        key to meta
                    } else null
                }
            }.awaitAll().filterNotNull().toMap()

            if (updated.isNotEmpty()) {
                cacheLock.withLock { persistCache(context) }
            }

            unique.mapNotNull { item ->
                val key = cacheKey(item.type, item.tmdbId)
                cache[key]?.let { key to it }
            }.toMap()
        }

    /** 一次 Wikidata SPARQL 查询批量获取所有 IMDb / TMDB 条目的简体中文名（优先 zh-cn > zh-hans > zh）。 */
    private suspend fun fetchWikidataZhBatch(items: List<MediaLookupKey>): Map<String, String> =
        withContext(Dispatchers.IO) {
            val imdbToKeys = HashMap<String, MutableList<String>>()
            val movieTmdbToKey = HashMap<String, String>()
            val tvTmdbToKey = HashMap<String, String>()

            items.forEach { item ->
                val key = cacheKey(item.type, item.tmdbId)
                item.imdbId?.takeIf { it.startsWith("tt") }?.let { imdb ->
                    imdbToKeys.getOrPut(imdb) { mutableListOf() }.add(key)
                }
                if (item.type == "show" || item.type == "tv" || item.type == "episode") {
                    tvTmdbToKey[item.tmdbId.toString()] = key
                } else {
                    movieTmdbToKey[item.tmdbId.toString()] = key
                }
            }

            val clauses = mutableListOf<String>()
            if (imdbToKeys.isNotEmpty()) {
                val vals = imdbToKeys.keys.joinToString(" ") { "\"$it\"" }
                clauses += "{ VALUES ?imdb { $vals } ?item wdt:P345 ?imdb . }"
            }
            if (movieTmdbToKey.isNotEmpty()) {
                val vals = movieTmdbToKey.keys.joinToString(" ") { "\"$it\"" }
                clauses += "{ VALUES ?mtmdb { $vals } ?item wdt:P4947 ?mtmdb . }"
            }
            if (tvTmdbToKey.isNotEmpty()) {
                val vals = tvTmdbToKey.keys.joinToString(" ") { "\"$it\"" }
                clauses += "{ VALUES ?ttmdb { $vals } ?item wdt:P4983 ?ttmdb . }"
            }
            if (clauses.isEmpty()) return@withContext emptyMap()

            val sparql = """
                SELECT ?imdb ?mtmdb ?ttmdb ?zh ?lang WHERE {
                  ${clauses.joinToString(" UNION ")}
                  ?item rdfs:label ?zh .
                  BIND(LANG(?zh) AS ?lang)
                  FILTER(?lang IN ("zh-cn","zh-hans","zh","zh-tw","zh-hk"))
                }
            """.trimIndent()

            val encoded = URLEncoder.encode(sparql, "UTF-8")
            val req = Request.Builder()
                .url("https://query.wikidata.org/sparql?query=$encoded")
                .header("Accept", "application/sparql-results+json")
                .header("User-Agent", UA)
                .get()
                .build()

            val best = HashMap<String, Pair<Int, String>>() // key -> (priority, label)
            fun langRank(lang: String): Int = when (lang.lowercase()) {
                "zh-cn" -> 5
                "zh-hans" -> 4
                "zh" -> 3
                "zh-hk" -> 2
                "zh-tw" -> 1
                else -> 0
            }

            http.newCall(req).read { resp ->
                if (!resp.isSuccessful) return@read
                val root = json.parseToJsonElement(resp.body.string()).jsonObject
                val bindings = (root["results"] as? JsonObject)?.get("bindings") as? JsonArray ?: return@read
                for (el in bindings) {
                    val row = el as? JsonObject ?: continue
                    val label = (row["zh"] as? JsonObject)?.str("value")?.takeIf { it.isNotBlank() } ?: continue
                    val lang = (row["lang"] as? JsonObject)?.str("value") ?: ""
                    val rank = langRank(lang)

                    val matchedKeys = mutableListOf<String>()
                    (row["imdb"] as? JsonObject)?.str("value")?.let { imdb ->
                        imdbToKeys[imdb]?.let(matchedKeys::addAll)
                    }
                    (row["mtmdb"] as? JsonObject)?.str("value")?.let { mt ->
                        movieTmdbToKey[mt]?.let(matchedKeys::add)
                    }
                    (row["ttmdb"] as? JsonObject)?.str("value")?.let { tt ->
                        tvTmdbToKey[tt]?.let(matchedKeys::add)
                    }

                    for (k in matchedKeys) {
                        val prev = best[k]
                        if (prev == null || rank > prev.first) {
                            best[k] = rank to label
                        }
                    }
                }
            }
            best.mapValues { it.value.second }
        }

    private suspend fun fetchImdbPoster(imdbId: String): String? = withContext(Dispatchers.IO) {
        attempt {
            val first = imdbId.firstOrNull()?.lowercaseChar() ?: 't'
            val req = Request.Builder()
                .url("https://v3.sg.media-imdb.com/suggestion/$first/$imdbId.json")
                .header("User-Agent", UA)
                .get()
                .build()
            http.newCall(req).read { resp ->
                if (!resp.isSuccessful) return@read null
                val root = json.parseToJsonElement(resp.body.string()).jsonObject
                val arr = root["d"] as? JsonArray ?: return@read null
                val firstObj = arr.firstOrNull() as? JsonObject ?: return@read null
                (firstObj["i"] as? JsonObject)?.str("imageUrl")
            }
        }.getOrNull()
    }

    private suspend fun searchBangumiSingle(keyword: String): LocalizedMeta? = withContext(Dispatchers.IO) {
        attempt {
            val body = """{"keyword":${json.encodeToString(keyword)},"filter":{"type":[2,6]}}"""
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url("https://api.bgm.tv/v0/search/subjects?limit=1")
                .header("User-Agent", UA)
                .header("Content-Type", "application/json")
                .post(body)
                .build()
            http.newCall(req).read { resp ->
                if (!resp.isSuccessful) return@read null
                val root = json.parseToJsonElement(resp.body.string()).jsonObject
                val first = (root["data"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@read null
                val nameCn = first.str("name_cn")?.takeIf { it.isNotBlank() } ?: first.str("name")
                if (!keyword.equals(nameCn, true) && !keyword.equals(first.str("name"), true)) return@read null
                val images = first["images"] as? JsonObject
                val poster = images?.str("common") ?: images?.str("large") ?: first.str("image")
                val summary = first.str("summary")?.takeIf { it.isNotBlank() }
                LocalizedMeta(title = nameCn, overview = summary, poster = poster)
            }
        }.getOrNull()
    }

    /** 零登录中文在线搜索：使用 Bangumi 公开 API（国内直连）+ IMDb 公开联想 CDN。 */
    suspend fun searchOnlineZh(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val results = mutableListOf<MediaItem>()
        var received = false

        // 1. Bangumi 公开中文搜索（电影/三次元剧集/动画）
        attempt {
            val body = """{"keyword":${json.encodeToString(trimmed)},"filter":{"type":[2,6]}}"""
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url("https://api.bgm.tv/v0/search/subjects?limit=12")
                .header("User-Agent", UA)
                .header("Content-Type", "application/json")
                .post(body)
                .build()
            http.newCall(req).read { resp ->
                if (!resp.isSuccessful) return@read
                val root = json.parseToJsonElement(resp.body.string()).jsonObject
                val arr = root["data"] as? JsonArray ?: return@read
                received = true
                for (el in arr) {
                    val obj = el as? JsonObject ?: continue
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: continue
                    val nameCn = obj.str("name_cn")?.takeIf { it.isNotBlank() } ?: obj.str("name") ?: continue
                    val orig = obj.str("name")?.takeIf { it != nameCn }
                    val year = obj.str("date")?.take(4)?.toIntOrNull()
                    val images = obj["images"] as? JsonObject
                    val poster = images?.str("common") ?: images?.str("large") ?: obj.str("image")
                    val score = (obj["rating"] as? JsonObject)?.get("score")?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                    val summary = obj.str("summary")
                    results += MediaItem(
                        id = id,
                        title = nameCn,
                        originalTitle = orig,
                        year = year,
                        poster = poster,
                        score = score,
                        type = "subject",
                        source = MediaSource.BANGUMI,
                        overview = summary,
                    )
                }
            }
        }

        // 2. 如果 Bangumi 结果较少，补充 IMDb 公开联想 CDN（无 403）
        if (results.size < 4) {
            attempt {
                val q = URLEncoder.encode(trimmed, "UTF-8").replace("+", "%20")
                val first = trimmed.firstOrNull()?.lowercaseChar()?.takeIf { it in 'a'..'z' || it in '0'..'9' } ?: 'a'
                val req = Request.Builder()
                    .url("https://v3.sg.media-imdb.com/suggestion/$first/$q.json")
                    .header("User-Agent", UA)
                    .get()
                    .build()
                http.newCall(req).read { resp ->
                    if (!resp.isSuccessful) return@read
                    val root = json.parseToJsonElement(resp.body.string()).jsonObject
                    val arr = root["d"] as? JsonArray ?: return@read
                    received = true
                    for (el in arr) {
                        val obj = el as? JsonObject ?: continue
                        val imdb = obj.str("id")?.takeIf { it.startsWith("tt") } ?: continue
                        val title = obj.str("l") ?: continue
                        val year = obj["y"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        val poster = (obj["i"] as? JsonObject)?.str("imageUrl") ?: metahubPoster(imdb)
                        val qid = obj.str("qid").orEmpty()
                        results += MediaItem(
                            imdb = imdb,
                            source = MediaSource.IMDB,
                            title = title,
                            year = year,
                            poster = poster,
                            type = if (qid.contains("tv", ignoreCase = true)) "show" else "movie",
                        )
                    }
                }
            }
        }
        check(received || results.isNotEmpty()) { "在线查询失败，请稍后重试" }
        results.distinctBy { it.key }
    }

    private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
}

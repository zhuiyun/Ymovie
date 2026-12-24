package cn.feifeiduck.ducklog.data

import cn.feifeiduck.ducklog.BuildConfig
import cn.feifeiduck.ducklog.auth.OAuthClient
import cn.feifeiduck.ducklog.auth.SessionEnded
import cn.feifeiduck.ducklog.auth.SessionStore
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.LocalDate

class DucklogApi(
    private val session: SessionStore,
    private val epoch: String,
    private val http: OkHttpClient = networkClient,
    private val oauth: OAuthClient = OAuthClient(http),
) {
    private data class Page(val code: Int, val body: String, val pages: Int?, val page: Int?, val wait: Long?)

    private suspend fun request(path: String, body: String? = null): Page {
        val initial = session.credentials(epoch)
        var refreshed = false
        var throttled = 0
        var waited = 0L

        if (initial.expiresAt <= System.currentTimeMillis() && initial.refresh != null) {
            session.renew(epoch, initial.access, oauth::refresh)
            refreshed = true
        }
        while (true) {
            val current = session.credentials(epoch)
            val access = current.access
            val request = Request.Builder()
                .url("https://${BuildConfig.DUCKLOG_API_DOMAIN}$path")
                .header("trakt-api-key", BuildConfig.DUCKLOG_CLIENT_ID)
                .header("trakt-api-version", "2")
                .header("Authorization", "Bearer $access")
                .apply { if (body != null) post(body.toRequestBody("application/json".toMediaType())) }
                .build()
            val result = http.newCall(request).read { response ->
                Page(response.code, response.body.string(),
                    response.header("X-Pagination-Page-Count")?.toIntOrNull(),
                    response.header("X-Pagination-Page")?.toIntOrNull(),
                    response.header("Retry-After")?.toLongOrNull())
            }
            session.credentials(epoch)
            when (result.code) {
                200, 201, 204 -> return result
                401 -> {
                    if (refreshed) throw SessionEnded()
                    session.renew(epoch, access, oauth::refresh)
                    refreshed = true
                }
                429 -> {
                    val seconds = (result.wait ?: 2L).coerceAtLeast(1)
                    if (++throttled > 3 || seconds > 30 - waited) error("请求过于频繁，请稍后手动重试")
                    waited += seconds
                    delay(seconds * 1000L)
                }
                else -> error("Ducklog 请求失败 (${result.code})")
            }
        }
    }

    private suspend fun pages(path: String): JsonArray {
        val items = mutableListOf<JsonElement>()
        var index = 1
        var pageCount: Int? = null
        while (true) {
            val result = request("$path?extended=full&page=$index&limit=100")
            require(result.page == null || result.page == index) { "分页响应顺序异常" }
            val page = Json.parseToJsonElement(result.body) as? JsonArray ?: error("列表响应格式错误")
            check(result.pages == null || pageCount == null || pageCount == result.pages) {
                "同步期间总页数发生变化，请重试"
            }
            pageCount = pageCount ?: result.pages
            check(page.isNotEmpty() || (index == 1 && (pageCount ?: 1) <= 1)) {
                "分页数据不完整，请重试"
            }
            items.addAll(page)
            if (index >= (pageCount ?: 1)) break
            index++
        }
        return JsonArray(items)
    }

    suspend fun me() = request("/users/me?extended=full").body
    suspend fun stats() = request("/users/me/stats").body
    suspend fun playback() = request("/sync/playback?extended=full").body
    suspend fun history() = pages("/sync/history")
    suspend fun watchlist() = pages("/sync/watchlist")
    suspend fun watchedShows() = request("/sync/watched/shows?extended=full").body
    suspend fun calendarFrom(startDate: LocalDate, days: Int): String {
        require(days in 1..41)
        return request("/calendars/my/shows/$startDate/$days?extended=full").body
    }

    suspend fun lookupById(id: String): JsonArray {
        require(id.matches(Regex("(tt)?[0-9]+")))
        val type = if (id.startsWith("tt")) "imdb" else "tmdb"
        return pages("/search/$type/$id")
    }

    suspend fun postHistory(body: String, remove: Boolean = false) =
        request(if (remove) "/sync/history/remove" else "/sync/history", body).body
    suspend fun postWatchlist(body: String, add: Boolean) =
        request(if (add) "/sync/watchlist" else "/sync/watchlist/remove", body).body
}

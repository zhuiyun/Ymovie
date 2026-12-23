package cn.feifeiduck.ducklog.data

import android.content.Context
import cn.feifeiduck.ducklog.BuildConfig
import cn.feifeiduck.ducklog.auth.DucklogOAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Ducklog API 客户端（OAuth Bearer + Trakt API v2 兼容协议）。
 * - 域名：https://ducklog-api.feifeiduck.cn
 * - 必填请求头：trakt-api-key / trakt-api-version: 2 / Authorization: Bearer
 * - 401 自动使用 refresh_token 刷新并重试一次；429 按 Retry-After 退避
 */
class DucklogApi(private val context: Context) {
    private val http = OkHttpClient()

    private suspend fun executeRequest(
        path: String,
        method: String = "GET",
        jsonBody: String? = null,
    ): String = withContext(Dispatchers.IO) {
        var accessToken = DucklogOAuth.currentAccessToken(context)
            ?: error("未登录，请先完成网页授权")
        var retriedRefresh = false

        while (true) {
            val builder = Request.Builder()
                .url("https://${BuildConfig.DUCKLOG_API_DOMAIN}$path")
                .header("trakt-api-key", BuildConfig.DUCKLOG_CLIENT_ID)
                .header("trakt-api-version", "2")
                .header("Authorization", "Bearer $accessToken")
            when (method) {
                "POST" -> builder.header("Content-Type", "application/json")
                    .post((jsonBody ?: "{}").toRequestBody("application/json".toMediaType()))
                "DELETE" -> builder.delete()
                else -> builder.get()
            }

            http.newCall(builder.build()).execute().use { response ->
                when (response.code) {
                    200, 201 -> return@withContext response.body.string()
                    204 -> return@withContext ""
                    401 -> {
                        if (retriedRefresh) error("令牌刷新后仍返回 401，请重新登录")
                        val refresh = DucklogOAuth.currentRefreshToken(context)
                            ?: error("缺少 refresh_token，请重新授权")
                        val fresh = DucklogOAuth.refresh(
                            BuildConfig.DUCKLOG_AUTH_DOMAIN,
                            BuildConfig.DUCKLOG_CLIENT_ID,
                            refresh,
                        )
                        DucklogOAuth.saveTokens(context, fresh)
                        accessToken = fresh.accessToken
                        retriedRefresh = true
                    }
                    429 -> {
                        val seconds = response.header("Retry-After")?.toLongOrNull() ?: 2L
                        delay(seconds * 1000)
                    }
                    409 -> return@withContext "{}"
                    else -> error("Ducklog API ${response.code}: ${response.body.string().take(160)}")
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        ""
    }

    suspend fun me(): String = executeRequest("/users/me?extended=full")
    suspend fun stats(): String = executeRequest("/users/me/stats")
    suspend fun playback(): String = executeRequest("/sync/playback?extended=full")
    suspend fun history(page: Int = 1, limit: Int = 30): String =
        executeRequest("/sync/history?page=$page&limit=$limit&extended=full")
    suspend fun watchlist(): String = executeRequest("/sync/watchlist?extended=full")
    suspend fun watchedShows(): String = executeRequest("/sync/watched/shows?extended=full")
    suspend fun calendar(days: Int = 30): String {
        val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        return calendarFrom(today, days)
    }

    suspend fun calendarFrom(startDate: String, days: Int = 35): String =
        executeRequest("/calendars/my/shows/$startDate/${days.coerceIn(1, 41)}?extended=full")

    suspend fun lookupById(idType: String, id: String): String =
        executeRequest("/search/$idType/$id?extended=full")

    suspend fun addHistory(body: String): String =
        executeRequest("/sync/history", method = "POST", jsonBody = body)

    suspend fun addWatchlist(body: String): String =
        executeRequest("/sync/watchlist", method = "POST", jsonBody = body)

    suspend fun removeWatchlist(body: String): String =
        executeRequest("/sync/watchlist/remove", method = "POST", jsonBody = body)
}

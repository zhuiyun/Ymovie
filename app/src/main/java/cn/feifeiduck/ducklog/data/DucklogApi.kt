package cn.feifeiduck.ducklog.data

import android.content.Context
import cn.feifeiduck.ducklog.BuildConfig
import cn.feifeiduck.ducklog.auth.DucklogOAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlin.coroutines.cancellation.CancellationException

/**
 * Ducklog API 客户端（兼容 Trakt API v2 核心子集）。
 * - 必填请求头：trakt-api-key / trakt-api-version: 2 / Authorization: Bearer
 * - 401 刷新令牌并重试一次；429 按 Retry-After 退避
 * - SSE：GET /api/now-watching/stream 实时「正在观看」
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
            if (jsonBody != null) {
                builder.header("Content-Type", "application/json")
                    .post(jsonBody.toRequestBody("application/json".toMediaType()))
            } else {
                builder.get()
            }

            http.newCall(builder.build()).execute().use { response ->
                when (response.code) {
                    200, 201 -> return@withContext response.body?.string().orEmpty()
                    401 -> {
                        if (retriedRefresh) error("令牌刷新后仍返回 401")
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
                    409 -> return@withContext "{}" // 重复 scrobble，幂等忽略
                    else -> error("Ducklog API ${response.code}: ${response.message}")
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        ""
    }

    suspend fun dashboard(): String = executeRequest("/api/dashboard")
    suspend fun history(page: Int = 1, limit: Int = 20): String =
        executeRequest("/api/history?page=$page&limit=$limit")
    suspend fun progress(): String = executeRequest("/api/progress")
    suspend fun calendar(): String = executeRequest("/api/calendar")
    suspend fun watchlist(): String = executeRequest("/api/watchlist")
    suspend fun me(): String = executeRequest("/api/me")
    suspend fun search(query: String): String =
        executeRequest("/api/search?query=${java.net.URLEncoder.encode(query, "UTF-8")}")

    suspend fun markWatched(body: String): String =
        executeRequest("/api/history", method = "POST", jsonBody = body)

    /** 实时订阅「正在观看」；断线时指数退避重连。 */
    fun nowWatchingStream(): Flow<String> = callbackFlow {
        var delayMs = 1_000L
        while (true) {
            try {
                val token = DucklogOAuth.currentAccessToken(context) ?: break
                val request = Request.Builder()
                    .url("https://${BuildConfig.DUCKLOG_API_DOMAIN}/api/now-watching/stream")
                    .header("trakt-api-key", BuildConfig.DUCKLOG_CLIENT_ID)
                    .header("trakt-api-version", "2")
                    .header("Authorization", "Bearer $token")
                    .header("Accept", "text/event-stream")
                    .get()
                    .build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("SSE ${response.code}")
                    delayMs = 1_000L
                    val reader = response.body?.byteStream()?.bufferedReader() ?: error("空 SSE 流")
                    reader.forEachLine { line ->
                        if (line.startsWith("data:")) {
                            trySend(line.removePrefix("data:").trim())
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                delay(delayMs)
                delayMs = (delayMs * 2).coerceAtMost(30_000L)
            }
        }
        close()
    }
}


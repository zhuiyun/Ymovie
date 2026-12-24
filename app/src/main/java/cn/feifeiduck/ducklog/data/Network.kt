package cn.feifeiduck.ducklog.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal val networkClient = OkHttpClient.Builder()
    .callTimeout(25, TimeUnit.SECONDS)
    .retryOnConnectionFailure(false)
    .followRedirects(false)
    .build()

internal suspend fun <T> Call.read(parse: (Response) -> T): T =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use(parse)
                } catch (e: Exception) {
                    continuation.resumeWithException(e)
                    return
                }
                continuation.resume(result)
            }
        })
    }

internal inline fun <T> attempt(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

internal fun Throwable.userMessage(fallback: String): String = when (this) {
    is java.net.SocketTimeoutException -> "请求超时，请重试"
    is IOException -> "网络请求未完成，请刷新后核对"
    is IllegalStateException -> message?.takeIf { it.length <= 60 && !it.contains("://") } ?: fallback
    else -> fallback
}

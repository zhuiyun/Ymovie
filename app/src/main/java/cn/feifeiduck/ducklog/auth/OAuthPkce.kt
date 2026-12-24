package cn.feifeiduck.ducklog.auth

import android.content.Context
import androidx.core.net.toUri
import cn.feifeiduck.ducklog.BuildConfig
import cn.feifeiduck.ducklog.data.networkClient
import cn.feifeiduck.ducklog.data.read
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String,
    @SerialName("expires_in") val expiresIn: Long,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("scope") val scope: String? = null,
    @SerialName("created_at") val createdAt: Long? = null,
)

@Serializable
data class DeviceCodeResponse(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_url") val verificationUrl: String,
    @SerialName("expires_in") val expiresIn: Int = 600,
    val interval: Int = 5,
)

/** PKCE S256：verifier 43–128 字符，challenge = BASE64URL_NO_PAD(SHA256(verifier))。 */
class PkceChallenge(
    val verifier: String = randomBase64Url(64),
) {
    val challenge: String = base64UrlNoPad(
        MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
    )

    companion object {
        private fun randomBase64Url(byteLength: Int): String =
            base64UrlNoPad(ByteArray(byteLength).also(SecureRandom()::nextBytes))

        private fun base64UrlNoPad(bytes: ByteArray): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}


data class OAuthCallback(val state: String?, val code: String?, val denied: Boolean)

class OAuthClient(private val http: OkHttpClient = networkClient) {
    private val json = Json { ignoreUnknownKeys = true }
    private val clientId = BuildConfig.DUCKLOG_CLIENT_ID
    private val domain = BuildConfig.DUCKLOG_AUTH_DOMAIN

    fun authorizeUri(challenge: PkceChallenge, state: String): Uri =
        "https://$domain/oauth/authorize".toUri().buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", BuildConfig.DUCKLOG_REDIRECT_URI)
            .appendQueryParameter("code_challenge", challenge.challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("scope", "public offline_access")
            .appendQueryParameter("state", state)
            .build()

    private data class Reply(val code: Int, val body: String, val retryAfter: Long?) {
        fun checked(): String {
            if (code !in 200..299) error("授权请求失败 ($code)，请重新登录")
            return body
        }
    }

    private suspend fun post(path: String, vararg fields: Pair<String, String>): Reply {
        val body = json.encodeToString(mapOf("client_id" to clientId, *fields))
        val req = Request.Builder().url("https://$domain/oauth/$path")
            .post(body.toRequestBody("application/json".toMediaType())).build()
        return http.newCall(req).read {
            Reply(it.code, it.body.string(), it.header("Retry-After")?.toLongOrNull())
        }
    }

    suspend fun requestDeviceCode(): DeviceCodeResponse =
        json.decodeFromString(post("device/code").checked())

    suspend fun awaitDeviceCode(dc: DeviceCodeResponse): TokenResponse {
        val interval = dc.interval.coerceAtLeast(1).toLong()
        val expired = "设备码已过期，请重新获取"
        return withTimeoutOrNull(dc.expiresIn.toLong() * 1000L) {
            var wait = interval
            var token: TokenResponse? = null
            while (token == null) {
                delay(wait * 1000L)
                val r = post("device/token", "code" to dc.deviceCode)
                wait = interval
                when (r.code) {
                    200 -> token = json.decodeFromString<TokenResponse>(r.body)
                    400 -> {
                        val errorCode = json.parseToJsonElement(r.body).jsonObject["error"]?.jsonPrimitive?.content
                        if (errorCode != "authorization_pending") error("设备授权不可用，请检查设备码设置")
                    }
                    429 -> wait = maxOf(interval, r.retryAfter ?: (interval + 5)).coerceAtMost(dc.expiresIn.toLong())
                    410 -> error(expired)
                    418 -> error("设备授权已拒绝")
                    else -> error("设备码授权失败 (${r.code})，请重新获取")
                }
            }
            token
        } ?: error(expired)
    }

    suspend fun exchangeCode(code: String, verifier: String): TokenResponse =
        json.decodeFromString(post("token",
            "code" to code, "code_verifier" to verifier, "redirect_uri" to BuildConfig.DUCKLOG_REDIRECT_URI,
            "grant_type" to "authorization_code"
        ).checked())

    suspend fun refresh(refreshToken: String): TokenResponse =
        json.decodeFromString(post("token", "refresh_token" to refreshToken, "grant_type" to "refresh_token").checked())

    suspend fun revoke(token: String) {
        post("revoke", "token" to token).checked()
    }
}

fun openWebUrl(context: Context, uri: Uri) {
    require(uri.scheme == "https" || uri.scheme == "http") { "链接格式不正确" }
    CustomTabsIntent.Builder().setShowTitle(true)
        .setShareState(CustomTabsIntent.SHARE_STATE_OFF).build().launchUrl(context, uri)
}

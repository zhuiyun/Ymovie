package cn.feifeiduck.ducklog.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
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
import kotlin.random.Random

val Context.tokenDataStore: DataStore<Preferences> by preferencesDataStore("ducklog_tokens")

private val KEY_ACCESS = stringPreferencesKey("access_token")
private val KEY_REFRESH = stringPreferencesKey("refresh_token")
private val KEY_EXPIRES_AT = longPreferencesKey("expires_at")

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

sealed interface OAuthResult {
    data class Code(val code: String, val state: String?) : OAuthResult
    data object Denied : OAuthResult
    data object InvalidState : OAuthResult
    data object None : OAuthResult
}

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

object DucklogOAuth {
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient()

    fun generateState(): String = PkceChallenge().verifier.take(32)

    fun buildAuthorizeUri(
        authDomain: String,
        clientId: String,
        redirectUri: String,
        pkce: PkceChallenge,
        state: String,
    ): Uri = Uri.parse("https://$authDomain/oauth/authorize").buildUpon()
        .appendQueryParameter("response_type", "code")
        .appendQueryParameter("client_id", clientId)
        .appendQueryParameter("redirect_uri", redirectUri)
        .appendQueryParameter("code_challenge", pkce.challenge)
        .appendQueryParameter("code_challenge_method", "S256")
        .appendQueryParameter("scope", "public offline_access")
        .appendQueryParameter("state", state)
        .build()

    /** 通过 Custom Tab 跳转到 Ducklog 托管的网页授权页或网页设置。 */
    fun openWebAuthorization(context: Context, uri: Uri) {
        CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
            .build()
            .launchUrl(context, uri)
    }

    fun openWebUrl(context: Context, url: String) {
        openWebAuthorization(context, Uri.parse(url))
    }

    suspend fun requestDeviceCode(authDomain: String, clientId: String): DeviceCodeResponse =
        withContext(Dispatchers.IO) {
            val body = """{"client_id":"$clientId"}"""
                .toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url("https://$authDomain/oauth/device/code")
                .header("Content-Type", "application/json")
                .post(body)
                .build()
            http.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("设备码请求失败 (${response.code}): $raw")
                }
                json.decodeFromString<DeviceCodeResponse>(raw)
            }
        }

    /** 轮询设备码换取令牌；未授权时返回 null，超时或拒绝时抛出异常。 */
    suspend fun pollDeviceToken(
        authDomain: String,
        clientId: String,
        deviceCode: String,
    ): TokenResponse? = withContext(Dispatchers.IO) {
        val body = """{"code":"$deviceCode","client_id":"$clientId"}"""
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("https://$authDomain/oauth/device/token")
            .header("Content-Type", "application/json")
            .post(body)
            .build()
        http.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            when (response.code) {
                200 -> json.decodeFromString<TokenResponse>(raw)
                400 -> null // authorization_pending
                else -> error("设备码授权失败 (${response.code}): $raw")
            }
        }
    }

    fun parseCallback(intent: Intent?, expectedState: String): OAuthResult {
        val uri = intent?.data ?: return OAuthResult.None
        if (uri.scheme != "ducklog" || uri.host != "oauth" || uri.path != "/callback") {
            return OAuthResult.None
        }
        val error = uri.getQueryParameter("error")
        if (error != null) return OAuthResult.Denied
        val state = uri.getQueryParameter("state")
        if (state != expectedState) return OAuthResult.InvalidState
        val code = uri.getQueryParameter("code") ?: return OAuthResult.Denied
        return OAuthResult.Code(code, state)
    }

    private suspend fun postToken(authDomain: String, body: String): TokenResponse =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("https://$authDomain/oauth/token")
                .header("Content-Type", "application/json")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("OAuth ${response.code}: $raw")
                }
                json.decodeFromString<TokenResponse>(raw)
            }
        }

    suspend fun exchangeCode(
        authDomain: String,
        clientId: String,
        redirectUri: String,
        code: String,
        pkce: PkceChallenge,
    ): TokenResponse = postToken(
        authDomain,
        """{"code":"$code","client_id":"$clientId","code_verifier":"${pkce.verifier}","redirect_uri":"$redirectUri","grant_type":"authorization_code"}""",
    )

    /** 令牌轮换：每次刷新必须持久化新的 refresh_token；60 秒内重放旧令牌返回同一对新令牌。 */
    suspend fun refresh(
        authDomain: String,
        clientId: String,
        refreshToken: String,
    ): TokenResponse = postToken(
        authDomain,
        """{"refresh_token":"$refreshToken","client_id":"$clientId","grant_type":"refresh_token"}""",
    )

    suspend fun revoke(authDomain: String, clientId: String, token: String) =
        withContext(Dispatchers.IO) {
            val body = """{"token":"$token","client_id":"$clientId"}"""
                .toRequestBody("application/json".toMediaType())
            http.newCall(
                Request.Builder().url("https://$authDomain/oauth/revoke").post(body).build()
            ).execute().close()
        }

    suspend fun saveTokens(context: Context, tokens: TokenResponse) {
        context.tokenDataStore.edit { prefs ->
            prefs[KEY_ACCESS] = tokens.accessToken
            tokens.refreshToken?.let { prefs[KEY_REFRESH] = it }
            prefs[KEY_EXPIRES_AT] = System.currentTimeMillis() + tokens.expiresIn * 1000 - 60_000
        }
    }

    suspend fun currentAccessToken(context: Context): String? =
        context.tokenDataStore.data.firstOrNull()?.get(KEY_ACCESS)

    suspend fun currentRefreshToken(context: Context): String? =
        context.tokenDataStore.data.firstOrNull()?.get(KEY_REFRESH)

    suspend fun isAccessTokenFresh(context: Context): Boolean {
        val prefs = context.tokenDataStore.data.firstOrNull() ?: return false
        val expiresAt = prefs[KEY_EXPIRES_AT] ?: return false
        return System.currentTimeMillis() < expiresAt
    }

    suspend fun clearTokens(context: Context) {
        context.tokenDataStore.edit { it.clear() }
    }
}

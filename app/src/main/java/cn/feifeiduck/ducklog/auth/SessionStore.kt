package cn.feifeiduck.ducklog.auth

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

val Context.tokenDataStore by preferencesDataStore("ducklog_tokens")

class SessionEnded : IllegalStateException("登录已失效，请重新登录")
data class Credentials(val access: String, val refresh: String?, val expiresAt: Long)

private val ACCESS = stringPreferencesKey("access_token")
private val REFRESH = stringPreferencesKey("refresh_token")
private val EXPIRES = longPreferencesKey("expires_at")
private val EPOCH = stringPreferencesKey("session_epoch")
private val STATE = stringPreferencesKey("pending_state")
private val VERIFIER = stringPreferencesKey("pending_verifier")
private val DEADLINE = longPreferencesKey("pending_deadline")

private fun MutablePreferences.clearPending() {
    remove(STATE)
    remove(VERIFIER)
    remove(DEADLINE)
}

private fun MutablePreferences.putTokens(tokens: TokenResponse) {
    require(tokens.accessToken.isNotBlank() && tokens.expiresIn > 0)
    this[ACCESS] = tokens.accessToken
    this[EXPIRES] = System.currentTimeMillis() + tokens.expiresIn * 1000 - 60_000
    if (tokens.refreshToken.isNullOrBlank()) remove(REFRESH) else this[REFRESH] = tokens.refreshToken
}

/** Bound to one login, including when the same account signs in again. */
class SessionStore(private val store: DataStore<Preferences>) {
    private val refreshMutex = Mutex()

    suspend fun restore(): String? {
        val p = store.edit {
            if (!it[ACCESS].isNullOrBlank() && it[EPOCH] == null) it[EPOCH] = UUID.randomUUID().toString()
            if ((it[DEADLINE] ?: 0) <= System.currentTimeMillis()) it.clearPending()
        }
        return p[EPOCH]?.takeIf { !p[ACCESS].isNullOrBlank() }
    }

    suspend fun login(tokens: TokenResponse): String {
        val epoch = UUID.randomUUID().toString()
        store.edit { p ->
            p.clear()
            p[EPOCH] = epoch
            p.putTokens(tokens)
        }
        return epoch
    }

    suspend fun credentials(epoch: String): Credentials {
        val p = store.data.first()
        if (p[EPOCH] != epoch) throw SessionEnded()
        return Credentials(p[ACCESS] ?: throw SessionEnded(), p[REFRESH], p[EXPIRES] ?: 0L)
    }

    suspend fun renew(
        epoch: String,
        rejected: String,
        refresh: suspend (String) -> TokenResponse,
    ): String = refreshMutex.withLock {
        val snapshot = credentials(epoch)
        if (snapshot.access != rejected) return@withLock snapshot.access
        val next = refresh(snapshot.refresh ?: throw SessionEnded())
        val committed = store.edit { p ->
            if (p[EPOCH] != epoch) throw SessionEnded()
            if (p[ACCESS] == rejected) p.putTokens(next.copy(refreshToken = next.refreshToken ?: snapshot.refresh))
        }
        committed[ACCESS] ?: throw SessionEnded()
    }

    suspend fun logout(epoch: String): String? {
        var token: String? = null
        store.edit {
            if (it[EPOCH] == epoch) {
                token = it[ACCESS]
                it.clear()
            }
        }
        return token
    }

    suspend fun beginAuthorization(state: String, verifier: String, now: Long = System.currentTimeMillis()) {
        store.edit {
            check(it[EPOCH] == null)
            it[STATE] = state
            it[VERIFIER] = verifier
            it[DEADLINE] = now + 600_000L
        }
    }

    suspend fun cancelAuthorization() { store.edit { it.clearPending() } }

    /** Consume a matching callback exactly once, without letting stale intents erase a newer login. */
    suspend fun consumeAuthorization(state: String?, now: Long = System.currentTimeMillis()): String? {
        var verifier: String? = null
        store.edit {
            if (it[STATE] == null) return@edit
            if ((it[DEADLINE] ?: 0L) <= now) {
                it.clearPending()
                return@edit
            }
            check(!state.isNullOrBlank() && state == it[STATE]) { "授权状态校验失败，请重试" }
            verifier = it[VERIFIER]
            it.clearPending()
        }
        return verifier
    }
}

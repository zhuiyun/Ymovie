package cn.feifeiduck.ducklog

import cn.feifeiduck.ducklog.auth.*
import cn.feifeiduck.ducklog.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SessionTest : Fixtures() {
    @Test fun late401CannotReplayWriteUnderAnotherAccount() = runBlocking {
        val a = store.login(token("A"))
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val calls = ConcurrentLinkedQueue<String>()
        val api = DucklogApi(store, a, fake { req ->
            calls.add(req.header("Authorization") ?: "refresh")
            started.complete(Unit)
            release.await(5, TimeUnit.SECONDS)
            req.reply("{}", 401)
        })
        val response = async { attempt { api.postWatchlist("{}", true) } }
        withTimeout(5000) { started.await() }
        store.logout(a)
        val b = store.login(token("B"))
        release.countDown()
        assertTrue(response.await().exceptionOrNull() is SessionEnded)
        assertEquals(listOf("Bearer A"), calls.toList())
        assertEquals("B", store.credentials(b).access)
    }

    @Test fun logoutDuringRefreshCannotRestoreCredentials() = runBlocking {
        val a = store.login(token("A"))
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val refresh = async { attempt {
            store.renew(a, "A") {
                started.complete(Unit)
                finish.await()
                token("late")
            }
        } }
        withTimeout(5000) { started.await() }
        store.logout(a)
        finish.complete(Unit)
        assertTrue(refresh.await().exceptionOrNull() is SessionEnded)
        assertNull(store.restore())
    }

    @Test fun sevenRequestsShareOneRefresh() = runBlocking {
        val epoch = store.login(token("A"))
        val count = AtomicInteger()
        val api = DucklogApi(store, epoch, fake { req ->
            when {
                req.url.encodedPath == "/oauth/token" -> {
                    count.incrementAndGet()
                    req.reply("""{"access_token":"next","token_type":"bearer","expires_in":3600,"refresh_token":"rotated"}""")
                }
                req.header("Authorization") == "Bearer next" -> req.reply("ok")
                else -> req.reply("{}", 401)
            }
        })
        val results = List(7) { async { api.me() } }.awaitAll()
        assertEquals(List(7) { "ok" }, results)
        assertEquals(1, count.get())
        assertEquals("rotated", store.credentials(epoch).refresh)
    }

    @Test fun callbackSurvivesRecreationAndCanOnlyBeConsumedOnce() = runBlocking {
        store.beginAuthorization("state", "verifier", now = 1L)
        val recreated = SessionStore(preferences)
        assertTrue(attempt { recreated.consumeAuthorization("wrong", 2L) }.isFailure)
        assertEquals("verifier", recreated.consumeAuthorization("state", 3L))
        assertNull(store.consumeAuthorization("state", 4L))
        store.beginAuthorization("expired", "v", now = 0L)
        assertNull(recreated.consumeAuthorization("expired", 600_001L))
    }

    @Test fun unauthorizedClientIsTerminal() = runBlocking {
        val calls = AtomicInteger()
        val oauth = OAuthClient(fake {
            calls.incrementAndGet()
            it.reply("""{"error":"unauthorized_client"}""", 400)
        })
        val result = attempt { oauth.awaitDeviceCode(DeviceCodeResponse("d", "u", "", 6, 1)) }
        assertTrue(result.isFailure)
        assertEquals(1, calls.get())
    }

    @Test fun deviceCodeWaitsForPendingAndRateLimit() = runBlocking {
        val calls = AtomicInteger()
        val oauth = OAuthClient(fake {
            when (calls.incrementAndGet()) {
                1 -> it.reply("""{"error":"authorization_pending"}""", 400)
                2 -> it.reply("{}", 429, "Retry-After" to "1")
                else -> it.reply("""{"access_token":"ok","token_type":"bearer","expires_in":3600}""")
            }
        })
        assertEquals("ok", oauth.awaitDeviceCode(DeviceCodeResponse("d", "u", "", 10, 1)).accessToken)
        assertEquals(3, calls.get())
    }

    @Test fun rateLimitHasAttemptAndDelayCaps() = runTest {
        val count = AtomicInteger()
        val epoch = store.login(token("a"))
        val api = DucklogApi(store, epoch, fake {
            count.incrementAndGet()
            it.reply("{}", 429, "Retry-After" to "1")
        })
        assertTrue(attempt { api.me() }.isFailure)
        assertEquals(4, count.get())
        val another = DucklogApi(store, epoch, fake {
            count.incrementAndGet()
            it.reply("{}", 429, "Retry-After" to "100")
        })
        assertTrue(attempt { another.me() }.isFailure)
        assertEquals(5, count.get())
    }

    @Test fun serverRevocationFailureIsReported() = runBlocking {
        val oauth = OAuthClient(fake { it.reply("{}", 502) })
        assertTrue(attempt { oauth.revoke("A") }.isFailure)
    }

    @Test fun replacingARejectedTokenRetainsTheOriginalSession() = runBlocking {
        val epoch = store.login(token("a"))
        store.renew(epoch, "a") { token("b").copy(refreshToken = null) }
        assertEquals("b", store.credentials(epoch).access)
        assertEquals("a-refresh", store.credentials(epoch).refresh)
        assertEquals(epoch, store.restore())
    }
}

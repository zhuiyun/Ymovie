package cn.feifeiduck.ducklog

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import cn.feifeiduck.ducklog.auth.SessionStore
import cn.feifeiduck.ducklog.auth.TokenResponse
import cn.feifeiduck.ducklog.data.DucklogApi
import cn.feifeiduck.ducklog.data.DucklogRepository
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Rule
import org.junit.rules.TemporaryFolder

abstract class Fixtures {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    protected val preferences = PreferenceDataStoreFactory.create(scope = scope) {
        folder.root.resolve("test.preferences_pb")
    }
    protected val store = SessionStore(preferences)

    @After fun shutdown() = runBlocking {
        scope.coroutineContext[Job]!!.cancelAndJoin()
    }

    protected fun token(name: String) = TokenResponse(name, "bearer", 3600, "$name-refresh")

    // An application interceptor always supplies the response. These tests cannot contact a service.
    protected fun fake(respond: (Request) -> Response) =
        OkHttpClient.Builder().addInterceptor { chain -> respond(chain.request()) }.build()

    protected fun Request.reply(
        value: String,
        code: Int = 200,
        vararg headers: Pair<String, String>,
    ): Response = Response.Builder().request(this).protocol(Protocol.HTTP_1_1)
        .message("fixture").code(code).body(value.toResponseBody())
        .apply { headers.forEach { (key, value) -> header(key, value) } }.build()

    protected fun Request.payload() = Buffer().also { body!!.writeTo(it) }.readUtf8()
    protected suspend fun repo(handler: (Request) -> Response): DucklogRepository {
        val epoch = store.login(token("A"))
        return DucklogRepository(DucklogApi(store, epoch, fake(handler)))
    }
}

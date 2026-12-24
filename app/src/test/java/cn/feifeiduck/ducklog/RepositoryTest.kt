package cn.feifeiduck.ducklog

import cn.feifeiduck.ducklog.data.*
import kotlinx.coroutines.flow.fold
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentLinkedQueue

class RepositoryTest : Fixtures() {
    private val show = MediaItem(45, "Series", type = "show", source = MediaSource.TMDB)
    private val movie = MediaItem(45, "Movie", source = MediaSource.TMDB)
    private val episode = show.copy(season = 0, episode = 2)
    private val series = """{"title":"Series","ids":{"tmdb":45},"aired_episodes":10}"""
    private val row = """{"type":"episode","show":$series,"episode":{"season":0,"number":2}}"""
    private val ep = CalendarEpisode("45:0:2", "2026-12-25", "Series", "S00E02",
        showTmdbId = 45, season = 0, episode = 2)
    private val today = LocalDate.of(2026, 12, 24)

    @Test fun sameNumberDifferentMediaAndForeignIdsStaySeparate() = runBlocking {
        val foreign = listOf(show.copy(source = MediaSource.BANGUMI), movie.copy(source = MediaSource.IMDB, imdb = "tt0012345"),
            movie.copy(source = MediaSource.UNKNOWN), movie.copy(source = MediaSource.DEMO))
        val all = listOf(movie, show) + foreign
        val ui = DucklogUiState(watchlist = all)
        assertEquals(all.size, localSearch("", ui).size)
        assertFalse(DucklogUiState(watchlist = listOf(movie)).contains(show))
        val calls = ConcurrentLinkedQueue<String>()
        val repo = repo { calls.add(it.payload()); it.reply("{}") }
        foreign.forEach { item ->
            assertTrue(attempt { repo.setWatchlist(item, true) }.isFailure)
            assertTrue(attempt { repo.markWatched(item, true) }.isFailure)
        }
        assertTrue(calls.isEmpty())
    }

    @Test fun imdbLookupPreservesLeadingZerosAndChecksIdentity() = runBlocking {
        var path = ""
        val repo = repo {
            path = it.url.encodedPath
            it.reply("""[{"type":"movie","movie":{"title":"Film","ids":{"tmdb":27,"imdb":"tt0012345"}}},
                {"type":"movie","movie":{"title":"Wrong","ids":{"tmdb":28,"imdb":"tt0012346"}}}]""")
        }
        val hit = repo.lookup("tt0012345").single()
        assertEquals("/search/imdb/tt0012345", path)
        assertEquals(27L, hit.id)
        assertEquals("tt0012345", hit.imdb)
    }

    @Test fun episodeScopeAndWholeSeriesRequireDifferentActions() = runBlocking {
        val calls = ConcurrentLinkedQueue<String>()
        val repo = repo { calls.add(it.payload()); it.reply("""{"added":{"episodes":1}}""", 201) }
        assertTrue(attempt { repo.markWatched(show) }.isFailure)
        assertTrue(attempt { repo.markWatched(episode.copy(episode = null), true) }.isFailure)
        assertTrue(calls.isEmpty())
        repo.markWatched(episode)
        val body = Json.parseToJsonElement(calls.remove()).jsonObject.list("shows").single()
        assertEquals(45L, body.obj("ids")?.long("tmdb"))
        val season = body.list("seasons").single()
        assertEquals(0, season.int("number"))
        assertEquals(2, season.list("episodes").single().int("number"))
        repo.markWatched(show, confirmWholeShow = true)
        assertFalse(calls.remove().contains("seasons"))
    }

    @Test fun successStatusWithNoMatchingWriteIsRejected() = runBlocking {
        val repo = repo {
            val response = when (it.url.encodedPath) {
                "/sync/history" -> """{"added":{"movies":0},"not_found":{"movies":[{"ids":{"tmdb":45}}]}}"""
                "/sync/watchlist" -> """{"added":{"movies":0},"existing":{"movies":1}}"""
                else -> """{"deleted":{"movies":0}}"""
            }
            it.reply(response, 201)
        }
        assertTrue(attempt { repo.markWatched(movie) }.isFailure)
        repo.setWatchlist(movie, true)
        assertTrue(attempt { repo.setWatchlist(movie, false) }.isFailure)
    }

    @Test fun undoOnlyDeletesMostRecentMatchingRecord() = runBlocking {
        val requests = ConcurrentLinkedQueue<Pair<String, String>>()
        val repo = repo {
            requests.add(it.url.encodedPath to it.payload())
            it.reply("""{"deleted":{"episodes":1}}""")
        }
        val history = listOf(
            HistoryEntry(title = "Other", media = episode.copy(season = 1), recordId = 90),
            HistoryEntry(title = "Other", media = movie, recordId = 89),
            HistoryEntry(title = "Series", media = episode, recordId = 88),
            HistoryEntry(title = "Series", media = episode, recordId = 76),
        )
        assertTrue(attempt { repo.removeEpisode(ep, history.take(2)) }.isFailure)
        repo.removeEpisode(ep, history)
        assertEquals("/sync/history/remove" to """{"ids":[88]}""", requests.single())
    }

    @Test fun pagingKeepsHistoryAndReleaseYearsWithoutFakePlayback() = runBlocking {
        val repo = repo { req ->
            val path = req.url.encodedPath
            val page = req.url.queryParameter("page")?.toInt() ?: 1
            if (path == "/sync/history" || path == "/sync/watchlist") {
                val limit = if (path == "/sync/history") 30 else 10
                val total = if (limit == 30) 37 else 13
                val rows = ((page - 1) * limit + 1..minOf(page * limit, total)).joinToString(",", "[", "]") { i ->
                    """{"id":$i,"watched_at":"2026-12-24T12:00:00Z","type":"movie","movie":{"title":"Film $i","year":1997,"ids":{"tmdb":$i}}}"""
                }
                req.reply(rows, 200, "X-Pagination-Page-Count" to "2", "X-Pagination-Page" to page.toString())
            } else req.reply(when (path) {
                "/users/me" -> """{"username":"test"}"""
                "/users/me/stats" -> """{"movies":{"watched":3}}"""
                else -> "[]"
            })
        }
        val ui = repo.sections().fold(DucklogUiState()) { state, section -> section.apply(state) }
        assertTrue(ui.failures.isEmpty())
        assertEquals(13, ui.watchlist.size)
        assertEquals(37, ui.recentHistory.size)
        assertEquals(37L, ui.recentHistory.last().recordId)
        assertEquals(1997, ui.recentHistory.last().media?.year)
        assertTrue(ui.continueWatching.isEmpty())
        assertNull(ui.nowWatching)
    }

    @Test fun failedSecondPageKeepsPreviousDataAndReportsProblem() = runBlocking {
        val repo = repo { req ->
            when (req.url.encodedPath) {
                "/users/me" -> req.reply("""{"username":"test"}""")
                "/users/me/stats" -> req.reply("""{"movies":{"watched":3}}""")
                "/sync/watchlist" -> if (req.url.queryParameter("page") == "2") req.reply("{}", 503)
                    else req.reply("""[{"show":$series}]""", 200, "X-Pagination-Page-Count" to "2")
                "/sync/playback" -> req.reply("[$row]")
                else -> req.reply("[]")
            }
        }
        val previous = DucklogUiState(watchlist = listOf(movie), syncedAt = mapOf("片单" to 9L))
        val ui = repo.sections().fold(previous) { state, section -> section.apply(state) }
        assertEquals(setOf("片单"), ui.failures.keys)
        assertTrue(ui.failures.getValue("片单").contains("503"))
        assertEquals(9L, ui.syncedAt["片单"])
        assertEquals(previous.watchlist, ui.watchlist)
        assertEquals(3, ui.stats.movies)
        assertEquals(episode.playbackKey, ui.continueWatching.single().playbackKey)
    }

    @Test fun replaysCountOnceAndSpecialsAreRestored() = runBlocking {
        val repo = repo { it.reply("[]") }
        val data = """[{"show":$series,"seasons":[{"number":1,"episodes":[{"number":5,"plays":12},{"number":5}]},
            {"number":0,"episodes":[{"number":2,"plays":1}]}]}]"""
        val (progress, watched) = repo.watched(Json.parseToJsonElement(data).jsonArray)
        assertEquals(setOf("45:1:5", "45:0:2"), watched)
        assertEquals(5, progress.single().episode)
        assertEquals(10, progress.single().percent)
        val ui = DucklogUiState(today = today, watchedEpisodeKeys = watched, apiCalendarEpisodes = listOf(ep))
        assertTrue(calendarDays(ui).values.single().single().watched)
    }

    @Test fun apiConvertsUtcToLocalDateAndMovesTheWindow() = runBlocking {
        val paths = ConcurrentLinkedQueue<String>()
        val repo = repo { req ->
            paths.add(req.url.encodedPath)
            req.reply("""[{"first_aired":"2026-12-24T17:00:00Z","show":$series,"episode":{"season":0,"number":2}}]""")
        }
        val zone = ZoneId.of("Asia/Shanghai")
        val air = repo.calendar(today, zone).single()
        assertEquals("2026-12-25", air.date)
        assertEquals("45:0:2", air.key)
        assertTrue(repo.calendar(today.plusWeeks(6), zone).isEmpty())
        assertEquals(2, paths.distinct().size)
    }

    @Test fun unexpectedlyEmptyLastPageDoesNotSilentlyTruncateHistory() = runBlocking {
        val repo = repo { req ->
            if (req.url.queryParameter("page") == "1")
                req.reply("[$row]", 200, "X-Pagination-Page-Count" to "2")
            else req.reply("[]", 200, "X-Pagination-Page-Count" to "2")
        }
        val old = listOf(HistoryEntry(title = "Existing", media = movie))
        val ui = repo.sections().fold(DucklogUiState(recentHistory = old)) { state, section -> section.apply(state) }
        assertTrue("历史" in ui.failures)
        assertEquals(old, ui.recentHistory)
    }

    @Test fun localizedNamesKeepTheirMediaType() {
        val library = DucklogUiState(watchlist = listOf(movie, show))
        val translations = mapOf(TmdbLocalizer.cacheKey("movie", movie.id) to LocalizedMeta(title = "电影译名"))
        assertEquals(listOf(movie), localSearch("译名", library, translations))
    }
}

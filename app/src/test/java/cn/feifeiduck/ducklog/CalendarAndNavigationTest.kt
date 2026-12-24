package cn.feifeiduck.ducklog

import cn.feifeiduck.ducklog.data.*
import cn.feifeiduck.ducklog.ui.sampleSize
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CalendarAndNavigationTest : Fixtures() {
    @Test fun utcTzidFloatingAndAllDayEvents() {
        fun event(id: Int, time: String) = "BEGIN:VEVENT\r\nUID:$id\r\nSUMMARY:Test\r\nDTSTART$time\r\nEND:VEVENT"
        val raw = listOf(event(1, ":20261224T170000Z"), event(2, ";TZID=America/New_York:20261224T120000"),
            event(3, ";VALUE=DATE:20261224"), event(4, ":20261224T170000")).joinToString("\r\n")
        val dates = IcalCalendarStore.parseIcs(raw, ZoneId.of("Asia/Shanghai")).associate { it.uid to it.date }
        assertEquals(mapOf("1" to "2026-12-25", "2" to "2026-12-25", "3" to "2026-12-24", "4" to "2026-12-24"), dates)
    }

    @Test fun subscriptionAndLocalFlagsAreScopedAndSurviveReload() = runBlocking {
        val a = CalendarPreferences(preferences, "A")
        val b = CalendarPreferences(preferences, "B")
        a.saveUrl("https://example.org/a")
        a.setChecked("ical:45", true)
        assertEquals(DEFAULT_ICAL_URL, b.getUrl())
        assertTrue(b.checked().isEmpty())
        val restored = CalendarPreferences(preferences, "A")
        assertEquals("https://example.org/a", restored.getUrl())
        assertEquals(setOf("ical:45"), restored.checked())
        restored.saveUrl("https://example.org/b")
        assertTrue(restored.checked().isEmpty())
    }

    @Test fun calendarKeepsDifferentShowIdsAndFiltersOutOfRangeEvents() {
        val ep = CalendarEpisode("1:1:2", "2026-12-25", "A", "S01E02", showTmdbId = 1, season = 1, episode = 2)
        val ui = DucklogUiState(today = LocalDate.parse("2026-12-24"),
            apiCalendarEpisodes = listOf(ep, ep.copy(key = "2:1:2", showTmdbId = 2)),
            icalEvents = listOf(CalendarEvent("uid", "2026-12-25", "B S1E3"),
                CalendarEvent("future", "2027-02-14", "Later")))
        val day = calendarDays(ui).values.single()
        assertEquals(3, day.size)
        val local = day.single { !it.canSync }
        assertEquals("S01E03", local.episodeCode)
        assertTrue(calendarDays(ui.copy(localEpisodeKeys = setOf(local.key))).values.single()
            .single { !it.canSync }.watched)
        assertEquals("Later", calendarDays(ui.copy(weekOffset = 6)).values.single().single().showTitle)
    }

    @Test fun allTabsLeaveSplitHomeAndBothBackActionsPopInOrder() {
        val item = MediaItem(1, "A")
        val nav = Navigation(media = item, timeline = true, query = "test")
        assertTrue(nav.canGoBack)
        assertTrue(nav.back().timeline)
        assertFalse(nav.back().back().canGoBack)
        for (tab in 0..4) {
            val next = nav.select(tab)
            assertEquals(tab, next.tab)
            assertNull(next.media)
            assertFalse(next.timeline)
            assertEquals(tab == 0, next.splitHome)
        }
        assertNull(Navigation().media)
        assertTrue(DucklogUiState().continueWatching.isEmpty())
        assertFalse(DucklogUiState().isDemoMode)
    }

    @Test fun postersAreSampledForRequestedBounds() {
        assertEquals(1, sampleSize(80, 120, 160))
        assertEquals(8, sampleSize(4096, 2160, 640))
        assertEquals(32, sampleSize(2160, 4096, 160))
    }
}

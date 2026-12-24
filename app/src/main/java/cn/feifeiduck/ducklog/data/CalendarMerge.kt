package cn.feifeiduck.ducklog.data

private val episodeSuffix = Regex("""\s+S(\d{1,3})E(\d{1,4})$""", RegexOption.IGNORE_CASE)

internal fun calendarDays(ui: DucklogUiState): Map<String, List<CalendarEpisode>> {
    val start = ui.weekStart.minusDays(7).toString()
    val end = ui.weekStart.plusDays(28).toString()
    fun inWindow(date: String) = date >= start && date < end
    val episodes = linkedMapOf<String, CalendarEpisode>()
    val byTitle = mutableMapOf<Triple<String, String, String>, MutableList<String>>()
    val posters = mutableMapOf<String, String>()
    for (show in ui.watchlist + ui.continueWatching) {
        if (show.type == "show" && show.poster != null) posters[show.title.lowercase()] = show.poster
    }
    for (ep in ui.apiCalendarEpisodes) {
        if (!inWindow(ep.date)) continue
        val flags = if (ep.canSync) ui.watchedEpisodeKeys else ui.localEpisodeKeys
        episodes[ep.key] = ep.copy(watched = ep.key in flags)
        val key = Triple(ep.date, ep.episodeCode, ep.showTitle.lowercase())
        byTitle.getOrPut(key) { mutableListOf() }.add(ep.key)
    }
    for (event in ui.icalEvents) {
        if (!inWindow(event.date)) continue
        val summary = event.summary.trim()
        val match = episodeSuffix.find(summary)
        val show = match?.let { summary.take(it.range.first).trim() } ?: summary
        val code = match?.let { episodeCode(it.groupValues[1].toInt(), it.groupValues[2].toInt()) } ?: "更新"
        val title = event.description?.substringBefore("\n")?.trim().orEmpty()
        val existing = byTitle[Triple(event.date, code, show.lowercase())]?.singleOrNull()
        if (existing != null) {
            if (title.isNotBlank()) episodes[existing] = episodes.getValue(existing).copy(episodeTitle = title)
        } else {
            val key = "ical:${event.uid}:${event.date}:$code"
            episodes[key] = CalendarEpisode(key, event.date, show, code, title, posters[show.lowercase()],
                watched = key in ui.localEpisodeKeys)
        }
    }
    return episodes.values.sortedWith(compareBy<CalendarEpisode> { it.date }.thenBy { it.episodeCode })
        .groupBy { it.date }
}

package cn.feifeiduck.ducklog.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

val Context.calendarDataStore: DataStore<Preferences> by preferencesDataStore("ducklog_calendar")

private val KEY_ICAL_URL = stringPreferencesKey("ical_url")

const val DEFAULT_ICAL_URL =
    "https://ducklog-api.feifeiduck.cn/calendars/ical/1zzJjMnEAFcpmD2fRRYgMX6Qs66aFcilc06uIfiYbFY.ics?lang=zh-CN"

data class CalendarEvent(
    val uid: String,
    val date: String,
    val summary: String,
    val description: String? = null,
)

object IcalCalendarStore {
    private val http = OkHttpClient()

    suspend fun getUrl(context: Context): String =
        context.calendarDataStore.data.firstOrNull()?.get(KEY_ICAL_URL)
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_ICAL_URL

    suspend fun saveUrl(context: Context, url: String) {
        context.calendarDataStore.edit { prefs ->
            prefs[KEY_ICAL_URL] = url.trim()
        }
    }

    suspend fun fetchEvents(url: String): List<CalendarEvent> = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim().replaceFirst("^webcal://".toRegex(RegexOption.IGNORE_CASE), "https://")
        if (cleanUrl.isBlank()) return@withContext emptyList()
        val request = Request.Builder().url(cleanUrl).get().build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("日历订阅拉取失败 (${response.code})")
            parseIcs(response.body.string())
        }
    }

    /** RFC 5545 轻量解析：支持折行展开、DTSTART 日期格式化与转义字符还原。 */
    fun parseIcs(raw: String): List<CalendarEvent> {
        val unfolded = raw
            .replace("\r\n ", "")
            .replace("\r\n\t", "")
            .replace("\n ", "")
            .replace("\n\t", "")
        val lines = unfolded.lines()

        val events = mutableListOf<CalendarEvent>()
        var inEvent = false
        var uid = ""
        var date = ""
        var summary = ""
        var description: String? = null

        for (line in lines) {
            when {
                line == "BEGIN:VEVENT" -> {
                    inEvent = true
                    uid = ""
                    date = ""
                    summary = ""
                    description = null
                }
                line == "END:VEVENT" -> {
                    if (inEvent && summary.isNotBlank()) {
                        events += CalendarEvent(
                            uid = uid.ifBlank { "$date:$summary" },
                            date = date.ifBlank { "未知日期" },
                            summary = unescapeIcs(summary),
                            description = description?.let(::unescapeIcs)?.takeIf { it.isNotBlank() },
                        )
                    }
                    inEvent = false
                }
                inEvent -> {
                    val colon = line.indexOf(':')
                    if (colon <= 0) continue
                    val key = line.substring(0, colon).substringBefore(';').uppercase()
                    val value = line.substring(colon + 1)
                    when (key) {
                        "UID" -> uid = value.trim()
                        "DTSTART" -> date = formatIcsDate(value.trim())
                        "SUMMARY" -> summary = value
                        "DESCRIPTION" -> description = value
                    }
                }
            }
        }
        return events.sortedWith(compareBy<CalendarEvent> { it.date }.thenBy { it.summary })
    }

    private fun formatIcsDate(raw: String): String {
        val digits = raw.take(8)
        return if (digits.length == 8 && digits.all(Char::isDigit)) {
            "${digits.substring(0, 4)}-${digits.substring(4, 6)}-${digits.substring(6, 8)}"
        } else {
            raw.take(10)
        }
    }

    private fun unescapeIcs(s: String): String = s
        .replace("\\n", "\n")
        .replace("\\N", "\n")
        .replace("\\,", ",")
        .replace("\\;", ";")
        .replace("\\\\", "\\")
        .trim()
}

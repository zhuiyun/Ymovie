package cn.feifeiduck.ducklog.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import androidx.datastore.preferences.core.stringSetPreferencesKey
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.withContext
import okhttp3.Request

val Context.calendarDataStore: DataStore<Preferences> by preferencesDataStore("ducklog_calendar")

class CalendarPreferences(private val store: DataStore<Preferences>, account: String) {
    private val urlKey = stringPreferencesKey("ical_url:$account")
    private val flagsKey = stringSetPreferencesKey("ical_checked:$account")
    suspend fun getUrl() = store.data.first()[urlKey]?.takeIf { it.isNotBlank() } ?: DEFAULT_ICAL_URL
    suspend fun checked(): Set<String> = store.data.first()[flagsKey].orEmpty()
    suspend fun saveUrl(url: String) {
        store.edit {
            if (it[urlKey] != url) it.remove(flagsKey)
            it[urlKey] = url
        }
    }
    suspend fun setChecked(key: String, checked: Boolean) {
        store.edit {
            val current = it[flagsKey].orEmpty()
            it[flagsKey] = if (checked) current + key else current - key
        }
    }
}

const val DEFAULT_ICAL_URL =
    "https://ducklog-api.feifeiduck.cn/calendars/ical/1zzJjMnEAFcpmD2fRRYgMX6Qs66aFcilc06uIfiYbFY.ics?lang=zh-CN"

data class CalendarEvent(
    val uid: String,
    val date: String,
    val summary: String,
    val description: String? = null,
)

object IcalCalendarStore {
    private val http = networkClient.newBuilder().followRedirects(true).build()

    suspend fun fetchEvents(url: String): List<CalendarEvent> = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim().replaceFirst("^webcal://".toRegex(RegexOption.IGNORE_CASE), "https://")
        if (cleanUrl.isBlank()) return@withContext emptyList()
        val request = Request.Builder().url(cleanUrl).get().build()
        http.newCall(request).read { response ->
            if (!response.isSuccessful) error("日历订阅拉取失败 (${response.code})")
            parseIcs(response.body.string())
        }
    }

    /** RFC 5545 轻量解析：支持折行展开、DTSTART 日期格式化与转义字符还原。 */
    fun parseIcs(raw: String, zone: ZoneId = ZoneId.systemDefault()): List<CalendarEvent> {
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
                    val field = line.substring(0, colon)
                    val key = field.substringBefore(';').uppercase()
                    val value = line.substring(colon + 1)
                    when (key) {
                        "UID" -> uid = value.trim()
                        "DTSTART" -> date = formatIcsDate(value.trim(), field, zone)
                        "SUMMARY" -> summary = value
                        "DESCRIPTION" -> description = value
                    }
                }
            }
        }
        return events.sortedWith(compareBy<CalendarEvent> { it.date }.thenBy { it.summary })
    }

    private fun formatIcsDate(raw: String, field: String, zone: ZoneId): String {
        if (raw.length == 8) return attempt {
            LocalDate.parse(raw, DateTimeFormatter.BASIC_ISO_DATE).toString()
        }.getOrDefault("未知日期")
        return attempt {
            val tz = field.split(';').firstOrNull { it.startsWith("TZID=", true) }
                ?.substringAfter('=')?.trim('"')
            val source = when {
                raw.endsWith("Z") -> ZoneOffset.UTC
                tz != null -> ZoneId.of(tz)
                else -> zone
            }
            val stamp = LocalDateTime.parse(raw.removeSuffix("Z"), DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmm[ss]"))
            stamp.atZone(source).withZoneSameInstant(zone).toLocalDate().toString()
        }.getOrDefault("未知日期")
    }

    private fun unescapeIcs(s: String): String = s
        .replace("\\n", "\n")
        .replace("\\N", "\n")
        .replace("\\,", ",")
        .replace("\\;", ";")
        .replace("\\\\", "\\")
        .trim()
}

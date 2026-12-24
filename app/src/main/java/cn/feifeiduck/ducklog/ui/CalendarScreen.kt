package cn.feifeiduck.ducklog.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.feifeiduck.ducklog.data.*
import cn.feifeiduck.ducklog.theme.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun weekdayZh(dow: DayOfWeek): String = when (dow) {
    DayOfWeek.MONDAY -> "周一"
    DayOfWeek.TUESDAY -> "周二"
    DayOfWeek.WEDNESDAY -> "周三"
    DayOfWeek.THURSDAY -> "周四"
    DayOfWeek.FRIDAY -> "周五"
    DayOfWeek.SATURDAY -> "周六"
    DayOfWeek.SUNDAY -> "周日"
}

@Composable
fun CalendarScreen(
    uiState: DucklogUiState,
    onSaveIcalUrl: (String) -> Unit,
    onRefreshIcal: () -> Unit,
    onCopyIcalUrl: (String) -> Unit,
    onSubscribeSystemCalendar: (String) -> Unit,
    onMarkEpisodeWatched: (CalendarEpisode) -> Unit,
    onWeek: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var subscription by remember { mutableStateOf(false) }
    var undo by remember { mutableStateOf<CalendarEpisode?>(null) }
    val start = uiState.weekStart
    val days = remember(start) { List(7) { start.plusDays(it.toLong()) } }
    val current = days[selected]
    val busy = uiState.isCalendarLoading || uiState.isIcalLoading
    val byDate by produceState<Map<String, List<CalendarEpisode>>?>(null, start,
        uiState.apiCalendarEpisodes, uiState.icalEvents, uiState.watchedEpisodeKeys, uiState.localEpisodeKeys,
        uiState.watchlist, uiState.continueWatching) {
        value = withContext(Dispatchers.Default) { calendarDays(uiState) }
    }
    val calendar = byDate.orEmpty()
    val dayList = if (mode == 0) listOf(current) else List(35) { start.plusDays(it - 7L) }
    val hasEvents = dayList.any { !calendar[it.toString()].isNullOrEmpty() }
    val dateFormat = remember { DateTimeFormatter.ofPattern("M月d日") }
    val loading = busy || byDate == null
    if (subscription) {
        SubscriptionSheet(uiState, { subscription = false }, onSaveIcalUrl, onRefreshIcal,
            onCopyIcalUrl, onSubscribeSystemCalendar)
    }
    undo?.let { ep ->
        AlertDialog(onDismissRequest = { undo = null },
            title = { Text("撤销最近一次观看？") },
            text = { Text("将从云端移除《${ep.showTitle}》${ep.episodeCode} 最近一次观看记录。更早的记录会保留。") },
            confirmButton = {
                TextButton(onClick = { undo = null; onMarkEpisodeWatched(ep) }) { Text("撤销观看") }
            },
            dismissButton = { TextButton(onClick = { undo = null }) { Text("取消") } })
    }

    LazyColumn(modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 116.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item("header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("追剧日历", modifier = Modifier.weight(1f), fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold, color = DucklogTokens.Ink)
                TextButton(onClick = { subscription = true }) {
                    Icon(Icons.Outlined.CalendarMonth, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("订阅管理")
                }
            }
        }
        item("modes") { Segments(listOf("周视图", "35 天列表"), mode, { mode = it }) }
        item("dates") {
            Column(Modifier.fillMaxWidth().glassSurface(22.dp).padding(horizontal = 7.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onWeek(uiState.weekOffset - 1) }) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "上一周")
                    }
                    val range = if (mode == 0) days else dayList
                    Text("${range.first().format(dateFormat)} – ${range.last().format(dateFormat)}",
                        modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        color = DucklogTokens.Ink, textAlign = TextAlign.Center)
                    TextButton(onClick = { selected = 0; onWeek(0) }) { Text("今天") }
                    IconButton(onClick = { onWeek(uiState.weekOffset + 1) }) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "下一周")
                    }
                }
                if (mode == 0) WeekStrip(days, selected, calendar, uiState.today) { selected = it }
            }
        }
        if (loading || uiState.isSaving) item("progress") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (uiState.calendarError) item("api-failed") {
            TextButton(onClick = { onWeek(uiState.weekOffset) }) { Text("排期更新失败，点击重试", color = DucklogTokens.Error) }
        }
        if (uiState.icalError) item("ical-failed") {
            TextButton(onClick = onRefreshIcal) { Text("订阅更新失败，点击重试", color = DucklogTokens.Error) }
        }
        if ("已看" in uiState.failures || "账号" in uiState.failures) item("user-failed") {
            Text("账号或已看状态同步失败，请回首页刷新", color = DucklogTokens.Error)
        }
        if (!hasEvents && !loading && !uiState.icalError && !uiState.calendarError) item("empty") {
            EmptyPanel(Icons.Outlined.CalendarMonth, if (mode == 0) "这一天暂无更新" else "这 35 天暂无排期",
                if (mode == 0) "选择带圆点的日期查看剧集" else null)
        }
        dayList.forEach { day ->
            val schedule = calendar[day.toString()].orEmpty()
            if (schedule.isNotEmpty()) {
                item("day-$day") {
                    val label = if (day == uiState.today) "今天" else weekdayZh(day.dayOfWeek)
                    SectionTitle("${day.format(dateFormat)}  $label", "已看 ${schedule.count { it.watched }} / ${schedule.size}")
                }
                items(schedule, key = { it.key }) { episode ->
                    val enabled = !uiState.isSaving && !uiState.isLoading && if (episode.canSync)
                        !uiState.isCalendarLoading && "已看" !in uiState.failures && !uiState.calendarError
                    else !uiState.isIcalLoading && !uiState.icalError
                    EpisodeRow(episode, enabled) {
                        if (episode.canSync && episode.watched) undo = episode else onMarkEpisodeWatched(episode)
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekStrip(days: List<LocalDate>, selected: Int, calendar: Map<String, List<CalendarEpisode>>,
    today: LocalDate, select: (Int) -> Unit) {
    val accent = LocalAccent.current
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        days.forEachIndexed { index, day ->
            val active = selected == index
            val episodes = calendar[day.toString()].orEmpty()
            val color by animateColorAsState(if (active) accent.deep else Color.Transparent, label = "day")
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(color)
                .selectable(active, role = Role.Tab) { select(index) }
                .semantics { contentDescription = "$day，${episodes.size} 集" }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (day == today) "今" else weekdayZh(day.dayOfWeek).takeLast(1),
                    color = if (active) Color.White else DucklogTokens.Muted, fontSize = 12.sp)
                Text(day.dayOfMonth.toString(), fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    color = if (active) Color.White else DucklogTokens.Ink)
                val dot = when {
                    episodes.isEmpty() -> Color.Transparent
                    active -> accent.a1
                    episodes.all { it.watched } -> DucklogTokens.Live
                    else -> accent.a4
                }
                Box(Modifier.size(5.dp).background(dot, CircleShape))
            }
        }
    }
}

@Composable
private fun EpisodeRow(ep: CalendarEpisode, enabled: Boolean, toggle: () -> Unit) {
    val accent = LocalAccent.current
    val media = localized(MediaItem(ep.showTmdbId, ep.showTitle, poster = ep.poster, type = "show",
        source = if (ep.canSync) MediaSource.TMDB else MediaSource.UNKNOWN, imdb = ep.imdb))
    Row(Modifier.fillMaxWidth().glassSurface(20.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PosterImage(media.poster, Modifier.size(60.dp, 88.dp), corner = 13.dp, title = media.title)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(ep.episodeCode + if (ep.canSync) "" else "  ·  仅本地", fontSize = 12.sp,
                color = accent.deep, fontWeight = FontWeight.Bold)
            Text(media.title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold,
                color = DucklogTokens.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (ep.episodeTitle.isNotBlank()) Text(ep.episodeTitle, color = DucklogTokens.Muted,
                fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val action = if (ep.watched) "取消已看" else "标记已看"
        Column(Modifier.width(56.dp).heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp))
            .background(if (ep.watched) Color(0xFFE1F4EB) else accent.soft).alpha(if (enabled) 1f else 0.6f)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = action, onClick = toggle)
            .semantics { contentDescription = "${media.title} ${ep.episodeCode}，$action" },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            val color = if (ep.watched) Color(0xFF126543) else accent.deep
            Icon(if (ep.watched) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                null, tint = color, modifier = Modifier.size(21.dp))
            Text(if (ep.watched) "已看" else "打卡", fontSize = 12.sp, color = color)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubscriptionSheet(ui: DucklogUiState, close: () -> Unit, save: (String) -> Unit,
    refresh: () -> Unit, copy: (String) -> Unit, subscribe: (String) -> Unit) {
    var url by remember(ui.icalUrl) { mutableStateOf(ui.icalUrl) }
    ModalBottomSheet(onDismissRequest = close, containerColor = DucklogTokens.ScreenTop) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionTitle("iCal 订阅", if (ui.isIcalLoading) "更新中…" else "刷新", refresh)
            OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("订阅地址") },
                singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
            Text("清空后保存可恢复默认订阅。更换地址会清除旧订阅的本地标记。", color = DucklogTokens.Muted, fontSize = 13.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { subscribe(ui.icalUrl) }) { Text("添加到系统日历") }
                TextButton(onClick = { copy(ui.icalUrl) }) { Text("复制当前地址") }
            }
            PrimaryButton("保存并同步", { save(url); close() }, Modifier.fillMaxWidth(), enabled = !ui.isSaving)
        }
    }
}

package cn.feifeiduck.ducklog.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.feifeiduck.ducklog.data.*
import cn.feifeiduck.ducklog.theme.*

@Composable
fun HomeScreen(
    uiState: DucklogUiState,
    onOpenDetail: (MediaItem) -> Unit,
    onOpenTimeline: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val first = uiState.continueWatching.firstOrNull()
    val now = uiState.nowWatching
    val others = remember(uiState.continueWatching, now) {
        if (now == null) uiState.continueWatching else uiState.continueWatching.drop(1)
    }
    val name = uiState.user.name?.takeIf { it.isNotBlank() } ?: uiState.user.username
    LazyColumn(
        modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 116.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item("header") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                YmovieLogo(size = 42.dp, corner = 14.dp)
                Column(Modifier.weight(1f)) {
                    Text("Ymovie", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = DucklogTokens.Ink)
                    Text(when {
                        "账号" in uiState.failures && uiState.user.username.isBlank() -> "账号暂时不可用"
                        uiState.user.username.isBlank() -> "正在读取账号…"
                        else -> "你好，$name"
                    }, fontSize = 12.sp, color = DucklogTokens.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (uiState.isDemoMode) GlassChip("演示模式")
                else Row(Modifier.clip(CircleShape).clickable(
                    enabled = !uiState.isLoading && !uiState.isSaving, role = Role.Button,
                    onClickLabel = "刷新观影记录", onClick = onRefresh,
                ).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.glassSurface(24.dp).padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (uiState.isLoading) CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Outlined.Refresh, null, tint = accent.deep, modifier = Modifier.size(17.dp))
                        Text(if (uiState.isLoading) "同步中" else uiState.lastSyncLabel,
                            color = accent.deep, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (uiState.failures.isNotEmpty()) item("problems") { SyncProblems(uiState) }
        if (first != null && now != null) {
            item("hero") { FeaturedMedia(localized(first), now, onOpenDetail) }
        } else if (uiState.isLoading && "续播" !in uiState.syncedAt) {
            item("loading") { EmptyPanel(Icons.Outlined.Movie, "正在读取续播记录…") }
        }
        item("stats") { StatsStrip(uiState, onOpenTimeline) }
        if (others.isNotEmpty()) {
            item("next") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionTitle(if (now == null) "继续观看" else "其他续播", "${others.size} 部")
                    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                        items(others, key = { it.playbackKey }) { raw ->
                            MediaTile(localized(raw), onOpenDetail, Modifier.width(122.dp))
                        }
                    }
                }
            }
        }
        if (first == null && !uiState.isLoading && "续播" !in uiState.failures) {
            item("empty-playback") { EmptyPanel(Icons.Outlined.Movie, "暂无续播记录", "暂停观看后，进度会显示在这里。") }
        }
        item("recent") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("最近观看", "时间线 ›", onTrailingClick = onOpenTimeline)
                if (uiState.recentHistory.isEmpty()) {
                    EmptyPanel(Icons.Outlined.History, when {
                        "历史" in uiState.failures -> "暂时无法获取观看记录"
                        uiState.isLoading -> "正在获取观看记录…"
                        else -> "暂无观看记录"
                    })
                } else {
                    Column(Modifier.fillMaxWidth().glassSurface(22.dp)) {
                        uiState.recentHistory.take(8).forEachIndexed { index, entry ->
                            if (index != 0) HorizontalDivider(Modifier.padding(start = 78.dp, end = 14.dp),
                                thickness = 0.7.dp, color = DucklogTokens.GlassOutline)
                            HistoryRow(entry, onOpenDetail)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedMedia(item: MediaItem, now: NowWatching, onOpen: (MediaItem) -> Unit) {
    val accent = LocalAccent.current
    val percent = (now.progress * 100).toInt().coerceIn(0, 100)
    Box(Modifier.fillMaxWidth().heightIn(min = 216.dp).clip(RoundedCornerShape(26.dp))
        .clickable(role = Role.Button, onClickLabel = "查看详情") { onOpen(item) }) {
        PosterImage(item.backdrop ?: item.poster ?: now.poster, Modifier.matchParentSize(), corner = 26.dp, title = item.title, landscape = true)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            listOf(Color(0x3A120E0A), Color(0x75130D0B), Color(0xE0130F0D)))))
        Column(Modifier.fillMaxWidth().align(Alignment.BottomStart).padding(18.dp)) {
            Row(Modifier.clip(CircleShape).background(Color(0x99130E0B)).padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.Movie, null, tint = accent.a2, modifier = Modifier.size(16.dp))
                Text("继续观看", fontWeight = FontWeight.SemiBold, color = Color.White, fontSize = 12.sp)
            }
            Spacer(Modifier.height(64.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.title, color = Color.White, fontSize = 24.sp, lineHeight = 29.sp,
                        fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val episode = if (item.isEpisode) episodeCode(item.season!!, item.episode!!) else null
                    Text(listOfNotNull(episode, mediaLabel(item), now.deviceName).joinToString("  ·  "),
                        color = Color(0xE6FFFFFF), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.size(42.dp).clip(CircleShape).background(Brush.linearGradient(accent.ctaGradient)),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = accent.dark, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(Color(0x50FFFFFF))
                    .progressSemantics(percent / 100f)) {
                    Box(Modifier.fillMaxWidth(percent / 100f).fillMaxHeight().clip(CircleShape)
                        .background(Brush.horizontalGradient(accent.progressGradient)))
                }
                Text("$percent%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StatsStrip(ui: DucklogUiState, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val unavailable = !ui.isDemoMode && "统计" !in ui.syncedAt
    Row(Modifier.fillMaxWidth().glassSurface(22.dp).clickable(onClickLabel = "打开时间线", onClick = onClick)
        .padding(vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(ui.stats.movies.toString() to "已看电影", ui.stats.hours.toString() to "观影小时",
            ui.stats.streak.toString() to if (ui.isDemoMode) "连续天数" else "已看剧集"
        ).forEachIndexed { index, (number, label) ->
            if (index != 0) VerticalDivider(Modifier.height(32.dp), color = DucklogTokens.GlassOutline)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (unavailable) "—" else number, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp,
                    color = accent.deep, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(label, fontSize = 12.sp, color = DucklogTokens.Muted)
            }
        }
    }
}

@Composable
internal fun HistoryRow(entry: HistoryEntry, onClick: ((MediaItem) -> Unit)? = null) {
    val movie = entry.media?.let { localized(it) }
    Row(Modifier.fillMaxWidth().then(
        if (movie != null && onClick != null) Modifier.clickable { onClick(movie) } else Modifier
    ).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PosterImage(movie?.poster ?: entry.poster, Modifier.size(48.dp, 70.dp), corner = 10.dp, title = entry.title)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(movie?.displayTitle ?: entry.displayTitle, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                color = DucklogTokens.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(entry.watchedAt?.take(10) ?: "日期未知", color = DucklogTokens.Muted, fontSize = 12.sp)
        }
        if (entry.rating != null && entry.rating > 0) GlassChip("★ ${entry.rating}")
        if (movie != null && onClick != null) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null,
            tint = DucklogTokens.Faint, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun EmptyPanel(icon: ImageVector, title: String, description: String? = null) {
    val accent = LocalAccent.current
    Column(Modifier.fillMaxWidth().glassSurface(22.dp).padding(horizontal = 16.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, tint = accent.deep, modifier = Modifier.size(30.dp))
        Text(title, color = DucklogTokens.Ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        if (description != null) Text(description, color = DucklogTokens.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

package cn.feifeiduck.ducklog.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.feifeiduck.ducklog.data.DemoData
import cn.feifeiduck.ducklog.data.HistoryEntry
import cn.feifeiduck.ducklog.data.MediaItem
import cn.feifeiduck.ducklog.theme.AccentId
import cn.feifeiduck.ducklog.theme.DucklogTokens
import cn.feifeiduck.ducklog.theme.LocalAccent
import cn.feifeiduck.ducklog.theme.glassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private val posterHttp = OkHttpClient()

/** 轻量网络海报组件（TMDB w342，带主题渐变占位，无额外图片库依赖）。 */
@Composable
fun PosterImage(
    url: String?,
    modifier: Modifier = Modifier,
    corner: Dp = 14.dp,
    title: String? = null,
) {
    val accent = LocalAccent.current
    val bitmap by produceState<ImageBitmap?>(null, url) {
        if (url.isNullOrBlank()) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url(url).build()
                posterHttp.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        resp.body?.bytes()?.let { bytes ->
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        }
                    } else null
                }
            }.getOrNull()
        }
    }
    Box(
        modifier.clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(accent.a1, accent.a2, accent.a3))),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(bitmap!!, title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (title != null) {
            Text(title.take(1), color = accent.dark, fontSize = 24.sp, fontWeight = FontWeight(760))
        }
    }
}

@Composable
fun SectionTitle(title: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight(680), color = DucklogTokens.Ink)
        if (trailing != null) Text(trailing, fontSize = 11.sp, color = DucklogTokens.Faint)
    }
}

/** 登录页：网页授权为主入口，支持主色调实时切换。 */
@Composable
fun SignInScreen(
    accentId: AccentId,
    onAccentChange: (AccentId) -> Unit,
    onWebAuthorize: () -> Unit,
    onDeviceCode: () -> Unit,
    onDemo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(28.dp))
        Box(
            Modifier.size(88.dp).clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFFFF9EE), accent.a2)))
                .glassSurface(28.dp),
            contentAlignment = Alignment.Center,
        ) { Text("D", color = accent.dark, fontSize = 36.sp, fontWeight = FontWeight(800)) }
        Spacer(Modifier.height(18.dp))
        Text("Ducklog", fontSize = 28.sp, fontWeight = FontWeight(760), color = DucklogTokens.Ink)
        Text("安静好用的独立观影日志\n跨设备自由同步，不限设备数量", fontSize = 12.sp, color = DucklogTokens.Muted)
        Spacer(Modifier.height(32.dp))
        Box(
            Modifier.size(200.dp).clip(RoundedCornerShape(100.dp))
                .background(
                    Brush.radialGradient(
                        listOf(Color.White, accent.a1.copy(alpha = 0.8f), accent.a2.copy(alpha = 0.55f), accent.glow2.copy(alpha = 0.35f))
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(78.dp).clip(RoundedCornerShape(50.dp))
                    .background(Brush.linearGradient(listOf(accent.a1, accent.a2, accent.a3))),
                contentAlignment = Alignment.Center,
            ) { Text("D", color = accent.dark, fontSize = 32.sp, fontWeight = FontWeight(800)) }
        }
        Spacer(Modifier.height(36.dp))
        Column(Modifier.fillMaxWidth().glassSurface(26.dp).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("跳转到网页授权登录", onWebAuthorize, Modifier.fillMaxWidth())
            Box(
                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(16.dp))
                    .background(Color(0x99FFFFFF)).clickable(onClick = onDeviceCode),
                contentAlignment = Alignment.Center,
            ) { Text("使用设备码 / Passkey 登录", color = accent.deep, fontSize = 13.sp, fontWeight = FontWeight(620)) }
            Box(
                Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(14.dp))
                    .background(Color(0x55FFFFFF)).clickable(onClick = onDemo),
                contentAlignment = Alignment.Center,
            ) { Text("跳过授权 · 体验演示界面", color = DucklogTokens.Muted, fontSize = 12.sp, fontWeight = FontWeight(600)) }
        }
        Spacer(Modifier.height(16.dp))
        AccentSwitcher(accentId, onAccentChange)
    }
}

/** 首页：沉浸正在观看 + 统计三连 + 继续观看 + 最近记录。 */
@Composable
fun HomeScreen(
    onOpenDetail: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val now = DemoData.nowWatching
    val stats = DemoData.stats
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("晚上好，Duck", fontSize = 11.sp, color = DucklogTokens.Muted)
                Text("今晚看点什么？", fontSize = 20.sp, fontWeight = FontWeight(700))
            }
            GlassChip("已同步", live = true)
        }

        // 沉浸「正在观看」：海报铺满 + 底部深色遮罩
        Box(
            Modifier.fillMaxWidth().height(172.dp).clip(RoundedCornerShape(30.dp)).clickable { onOpenDetail(DemoData.continueWatching[0]) }
        ) {
            PosterImage(now.poster, Modifier.fillMaxSize(), corner = 30.dp)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0x661E1610), Color(0xD41E1610)))
                )
            )
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                GlassChip("正在观看 · SSE 实时", live = true)
                Spacer(Modifier.height(8.dp))
                Text(now.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight(720))
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccentProgressBar(now.progress.toFloat(), Modifier.weight(1f), flowing = true)
                    Text("${(now.progress * 100).toInt()}%", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight(680))
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("${stats.movies}" to "本年电影", "${stats.hours}h" to "观影时长", "${stats.streak}天" to "连续记录")
                .forEach { (value, label) ->
                    Column(Modifier.weight(1f).glassSurface(16.dp).padding(12.dp)) {
                        Text(value, fontSize = 20.sp, fontWeight = FontWeight(760), color = accent.deep)
                        Text(label, fontSize = 10.sp, color = DucklogTokens.Faint)
                    }
                }
        }

        SectionTitle("继续观看", "查看全部 ›")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DemoData.continueWatching.forEach { item ->
                Column(Modifier.width(108.dp).clickable { onOpenDetail(item) }) {
                    PosterImage(item.poster, Modifier.fillMaxWidth().height(132.dp), corner = 16.dp, item.title)
                    Spacer(Modifier.height(6.dp))
                    Text(item.title, fontSize = 11.5.sp, fontWeight = FontWeight(660), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        SectionTitle("最近记录", "时间线 ›")
        DemoData.recentHistory.forEach { entry ->
            Row(
                Modifier.fillMaxWidth().glassSurface(18.dp).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PosterImage(entry.poster, Modifier.size(42.dp, 60.dp), corner = 10.dp, entry.title)
                Column(Modifier.weight(1f)) {
                    Text(entry.title, fontSize = 12.5.sp, fontWeight = FontWeight(660))
                    Text(entry.watchedAt?.take(10) ?: "今天", fontSize = 10.sp, color = DucklogTokens.Faint)
                }
                Text("★ ${entry.rating ?: 5.0}", fontSize = 11.sp, color = accent.deep)
            }
        }
    }
}

/** 作品详情：沉浸海报 + 评分环 + 观看进度 + 操作。 */
@Composable
fun DetailScreen(
    item: MediaItem,
    onMarkWatched: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val accent = LocalAccent.current
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (onBack != null) {
            Box(
                Modifier.height(34.dp).clip(RoundedCornerShape(12.dp))
                    .background(Color(0x99FFFFFF)).clickable(onClick = onBack)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) { Text("‹ 返回", color = accent.deep, fontSize = 12.sp, fontWeight = FontWeight(640)) }
        }
        Box(Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(28.dp))) {
            PosterImage(item.poster, Modifier.fillMaxSize(), corner = 28.dp)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0x991E1610), Color(0xE61E1610)))
                )
            )
            Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                GlassChip("TMDB ${item.score ?: 8.6}")
                Spacer(Modifier.height(8.dp))
                Text(item.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight(740))
                Text("${item.originalTitle ?: ""} · ${item.year ?: 2024}", color = Color(0xCCFFFFFF), fontSize = 11.sp)
            }
        }
        Row(Modifier.fillMaxWidth().glassSurface(22.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ProgressRing(68)
            Column(Modifier.weight(1f)) {
                Text("观看进度", fontSize = 13.sp, fontWeight = FontWeight(700))
                Text("68% · 与手机实时同步", fontSize = 10.5.sp, color = DucklogTokens.Faint)
                Spacer(Modifier.height(8.dp))
                AccentProgressBar(0.68f, Modifier.fillMaxWidth(), flowing = true)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("标记已看", onMarkWatched, Modifier.weight(1f))
            Box(
                Modifier.height(44.dp).weight(0.6f).glassSurface(16.dp),
                contentAlignment = Alignment.Center,
            ) { Text("加入片单", color = accent.deep, fontSize = 12.5.sp, fontWeight = FontWeight(620)) }
        }
        Column(Modifier.fillMaxWidth().glassSurface(22.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("剧情简介", fontSize = 13.sp, fontWeight = FontWeight(700))
            Text(
                item.overview ?: "一队探险家利用新发现的虫洞穿越星际，寻找人类新的家园。影片以相对论与时间膨胀为叙事核心，在宏大尺度与父女情感之间取得平衡。",
                fontSize = 11.5.sp, color = DucklogTokens.Muted, lineHeight = 19.sp,
            )
        }
    }
}

@Composable
fun SearchScreen(onOpenDetail: (MediaItem) -> Unit, modifier: Modifier = Modifier) {
    var query by remember { mutableStateOf("") }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("发现", fontSize = 22.sp, fontWeight = FontWeight(720))
        TextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text("搜索电影、剧集、影人…", fontSize = 12.sp) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color(0xD9FFFFFF),
                unfocusedContainerColor = Color(0xD9FFFFFF),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth().height(46.dp),
        )
        DemoData.continueWatching.forEach { item ->
            Row(Modifier.fillMaxWidth().glassSurface(18.dp).padding(9.dp).clickable { onOpenDetail(item) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PosterImage(item.poster, Modifier.size(44.dp, 64.dp), corner = 10.dp, item.title)
                Column(Modifier.weight(1f)) {
                    Text(item.title, fontSize = 12.5.sp, fontWeight = FontWeight(660))
                    Text("${item.originalTitle ?: ""} · ${item.year}", fontSize = 10.5.sp, color = DucklogTokens.Faint)
                }
                Text("★ ${item.score}", fontSize = 11.sp, color = LocalAccent.current.deep)
            }
        }
    }
}

@Composable
fun TimelineScreen(modifier: Modifier = Modifier) {
    val levels = remember { List(56) { (it * 7 + it / 5) % 4 } }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("时间线", fontSize = 22.sp, fontWeight = FontWeight(720))
        Column(Modifier.fillMaxWidth().glassSurface(22.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("2026 年度热力图 · 248 天有记录", fontSize = 11.sp, color = DucklogTokens.Faint)
            HeatmapGrid(levels)
        }
        DemoData.recentHistory.forEach { entry ->
            Row(Modifier.fillMaxWidth().glassSurface(18.dp).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PosterImage(entry.poster, Modifier.size(42.dp, 60.dp), corner = 10.dp, entry.title)
                Column(Modifier.weight(1f)) {
                    Text(entry.title, fontSize = 12.5.sp, fontWeight = FontWeight(660))
                    Text(entry.watchedAt?.take(10) ?: "", fontSize = 10.sp, color = DucklogTokens.Faint)
                }
            }
        }
    }
}

@Composable
fun CalendarScreen(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("追剧日历", fontSize = 22.sp, fontWeight = FontWeight(720))
        GlassChip("Dot 剧集更新提醒", live = true)
        DemoData.progress.forEach { p ->
            Column(Modifier.fillMaxWidth().glassSurface(20.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${p.title} · S0${p.season} E${p.episode} / ${p.episodeCount}", fontSize = 12.5.sp, fontWeight = FontWeight(660))
                AccentProgressBar(p.percent / 100f)
            }
        }
    }
}

@Composable
fun WatchlistScreen(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("我的片单", fontSize = 22.sp, fontWeight = FontWeight(720))
        DemoData.continueWatching.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { item ->
                    Column(Modifier.weight(1f)) {
                        PosterImage(item.poster, Modifier.fillMaxWidth().aspectRatio(2f / 3f), corner = 18.dp, item.title)
                        Spacer(Modifier.height(6.dp))
                        Text(item.title, fontSize = 12.sp, fontWeight = FontWeight(660), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("★ ${item.score}", fontSize = 10.sp, color = LocalAccent.current.deep)
                    }
                }
            }
        }
    }
}

/** 设置页：主色调切换 + SSE 同步 + 网页授权会话管理。 */
@Composable
fun SettingsScreen(
    accentId: AccentId,
    onAccentChange: (AccentId) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("我的", fontSize = 22.sp, fontWeight = FontWeight(720))
        Row(Modifier.fillMaxWidth().glassSurface(22.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(50.dp)).background(Brush.linearGradient(listOf(accent.a1, accent.a2, accent.a3))), contentAlignment = Alignment.Center) {
                Text("D", color = accent.dark, fontSize = 20.sp, fontWeight = FontWeight(800))
            }
            Column(Modifier.weight(1f)) {
                Text("@feifeiduck", fontSize = 14.sp, fontWeight = FontWeight(700))
                Text("Pro · 3 台设备已同步", fontSize = 10.5.sp, color = DucklogTokens.Faint)
            }
            GlassChip("SSE 实时", live = true)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("主色调", fontSize = 12.sp, fontWeight = FontWeight(660), color = DucklogTokens.Muted)
            AccentSwitcher(accentId, onAccentChange)
        }
        listOf("已授权设备", "Plex / Jellyfin / Emby Webhook", "云端备份与导出", "Trakt 数据导入").forEach { label ->
            Row(
                Modifier.fillMaxWidth().glassSurface(18.dp).padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) { Text(label, fontSize = 12.5.sp, fontWeight = FontWeight(600)); Text("›", color = DucklogTokens.Faint) }
        }
        Box(
            Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(16.dp))
                .background(Color(0x1AC2410C)).clickable(onClick = onSignOut),
            contentAlignment = Alignment.Center,
        ) { Text("退出登录并撤销令牌", color = DucklogTokens.Error, fontSize = 12.5.sp, fontWeight = FontWeight(640)) }
    }
}

/** 大屏 / 折叠屏左侧列表窗格。 */
@Composable
fun AdaptiveListPane(onOpenDetail: (MediaItem) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("正在观看", "SSE 实时")
        Column(Modifier.fillMaxWidth().glassSurface(20.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(DemoData.nowWatching.title, fontSize = 14.sp, fontWeight = FontWeight(720))
            AccentProgressBar(DemoData.nowWatching.progress.toFloat(), flowing = true)
        }
        SectionTitle("最近记录", "查看全部 ›")
        DemoData.continueWatching.forEach { item ->
            Row(
                Modifier.fillMaxWidth().glassSurface(16.dp).padding(9.dp)
                    .clickable { onOpenDetail(item) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PosterImage(item.poster, Modifier.size(44.dp, 64.dp), corner = 10.dp, item.title)
                Column(Modifier.weight(1f)) {
                    Text(item.title, fontSize = 12.sp, fontWeight = FontWeight(660))
                    Text("${item.year} · ${item.type}", fontSize = 10.sp, color = DucklogTokens.Faint)
                }
                Text("★ ${item.score}", fontSize = 10.5.sp, color = LocalAccent.current.deep)
            }
        }
    }
}

/** 大屏 / 折叠屏右侧详情窗格。 */
@Composable
fun AdaptiveDetailPane(
    item: MediaItem,
    onMarkWatched: () -> Unit,
) {
    DetailScreen(item, onMarkWatched)
}

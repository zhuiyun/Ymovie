package cn.feifeiduck.ducklog.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.feifeiduck.ducklog.auth.DeviceCodeResponse
import cn.feifeiduck.ducklog.data.CalendarEpisode
import cn.feifeiduck.ducklog.data.DucklogUiState
import cn.feifeiduck.ducklog.data.MediaItem
import cn.feifeiduck.ducklog.theme.AccentId
import cn.feifeiduck.ducklog.theme.DucklogTokens
import cn.feifeiduck.ducklog.theme.LocalAccent
import cn.feifeiduck.ducklog.theme.glassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private val posterHttp = OkHttpClient.Builder()
    .connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(10, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()

private val posterMemoryCache = ConcurrentHashMap<String, ImageBitmap>()

private const val POSTER_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

/**
 * 轻量网络海报组件：
 * - 带内存缓存、浏览器 User-Agent 与 media.themoviedb.org / image.tmdb.org 双源自动回退
 * - 无海报时展示通透主题渐变首字卡片
 */
@Composable
fun PosterImage(
    url: String?,
    modifier: Modifier = Modifier,
    corner: Dp = 14.dp,
    title: String? = null,
) {
    val accent = LocalAccent.current
    val bitmap by produceState<ImageBitmap?>(url?.let(posterMemoryCache::get), url) {
        if (url.isNullOrBlank()) {
            value = null
            return@produceState
        }
        posterMemoryCache[url]?.let {
            value = it
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            val candidates = buildList {
                add(url)
                if (url.contains("image.tmdb.org")) add(url.replace("image.tmdb.org", "media.themoviedb.org"))
                else if (url.contains("media.themoviedb.org")) add(url.replace("media.themoviedb.org", "image.tmdb.org"))
            }
            for (candidate in candidates) {
                val loaded = runCatching {
                    val req = Request.Builder()
                        .url(candidate)
                        .header("User-Agent", POSTER_UA)
                        .header("Referer", "https://www.themoviedb.org/")
                        .build()
                    posterHttp.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val bytes = resp.body.bytes()
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        } else null
                    }
                }.getOrNull()
                if (loaded != null) {
                    posterMemoryCache[url] = loaded
                    return@withContext loaded
                }
            }
            null
        }
    }
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(accent.a1, accent.a2, accent.a3))),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(bitmap!!, title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (!title.isNullOrBlank()) {
            Text(
                title.take(1),
                color = accent.dark.copy(alpha = 0.85f),
                fontSize = 22.sp,
                fontWeight = FontWeight(760),
            )
        }
    }
}

@Composable
fun SectionTitle(
    title: String,
    trailing: String? = null,
    onTrailingClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight(720), color = DucklogTokens.Ink)
        if (trailing != null) {
            Text(
                trailing,
                fontSize = 11.5.sp,
                color = if (onTrailingClick != null) LocalAccent.current.deep else DucklogTokens.Faint,
                fontWeight = if (onTrailingClick != null) FontWeight(640) else FontWeight(560),
                modifier = if (onTrailingClick != null) Modifier.clickable(onClick = onTrailingClick).padding(2.dp) else Modifier,
            )
        }
    }
}

/** 登录页：浅色通透极光 + Ymovie 极简扁平 Logo + 网页授权 / 设备码 / 演示模式。 */
@Composable
fun SignInScreen(
    accentId: AccentId,
    onAccentChange: (AccentId) -> Unit,
    onWebAuthorize: () -> Unit,
    onDeviceCode: () -> Unit,
    onDemo: () -> Unit,
    isAuthorizing: Boolean = false,
    deviceCode: DeviceCodeResponse? = null,
    onOpenDeviceVerify: (String) -> Unit = {},
    onCancelDeviceCode: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    Box(modifier.fillMaxSize()) {
        AuroraBackground()
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))
            Box(
                Modifier
                    .size(164.dp)
                    .clip(RoundedCornerShape(82.dp))
                    .background(
                        Brush.radialGradient(
                            listOf(
                                Color(0xCCFFFFFF),
                                accent.a1.copy(alpha = 0.72f),
                                accent.glow2.copy(alpha = 0.25f),
                                Color.Transparent,
                            )
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                YmovieLogo(size = 92.dp, corner = 26.dp)
            }
            Spacer(Modifier.height(16.dp))
            Text("Ymovie", fontSize = 30.sp, fontWeight = FontWeight(760), color = DucklogTokens.Ink)
            Spacer(Modifier.height(6.dp))
            Text(
                "安静好用的独立观影日志\n连接 Ducklog 账号 · 跨设备实时同步",
                fontSize = 12.5.sp,
                color = DucklogTokens.Muted,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp,
            )
            Spacer(Modifier.height(32.dp))

            if (deviceCode != null) {
                Column(
                    Modifier.fillMaxWidth().glassSurface(26.dp).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassChip("等待设备码确认", live = true)
                    Text(
                        deviceCode.userCode,
                        fontSize = 28.sp,
                        fontWeight = FontWeight(800),
                        letterSpacing = 4.sp,
                        color = accent.dark,
                    )
                    Text(
                        "在浏览器打开验证页并输入上方配对码，完成后将自动进入首页",
                        fontSize = 11.5.sp,
                        color = DucklogTokens.Muted,
                        textAlign = TextAlign.Center,
                    )
                    PrimaryButton(
                        text = "打开验证页面",
                        onClick = { onOpenDeviceVerify(deviceCode.verificationUrl) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x66FFFFFF))
                            .clickable(onClick = onCancelDeviceCode),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("取消", color = DucklogTokens.Muted, fontSize = 12.sp, fontWeight = FontWeight(600))
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().glassSurface(26.dp).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PrimaryButton(
                        text = if (isAuthorizing) "正在完成授权…" else "跳转到网页授权登录",
                        onClick = onWebAuthorize,
                        enabled = !isAuthorizing,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0x99FFFFFF))
                            .clickable(enabled = !isAuthorizing, onClick = onDeviceCode),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("使用设备码登录", color = accent.deep, fontSize = 13.sp, fontWeight = FontWeight(620))
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x55FFFFFF))
                            .clickable(enabled = !isAuthorizing, onClick = onDemo),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("跳过授权 · 体验演示界面", color = DucklogTokens.Muted, fontSize = 12.sp, fontWeight = FontWeight(600))
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            AccentSwitcher(accentId, onAccentChange)
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** 首页（重新设计）：品牌顶栏 + 电影画幅 Hero + 紧凑数据三连 + 海报墙横滑 + 编辑感最近记录。 */
@Composable
fun HomeScreen(
    uiState: DucklogUiState,
    onOpenDetail: (MediaItem) -> Unit,
    onOpenTimeline: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val now = uiState.nowWatching
    val stats = uiState.stats
    val displayName = uiState.user.name?.takeIf { it.isNotBlank() } ?: uiState.user.username

    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // 顶栏：Logo + 问候 + 实时同步胶囊
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                YmovieLogo(size = 36.dp, corner = 11.dp)
                Column {
                    Text("Ymovie", fontSize = 17.sp, fontWeight = FontWeight(780), color = DucklogTokens.Ink)
                    Text("你好，$displayName", fontSize = 11.sp, color = DucklogTokens.Muted)
                }
            }
            GlassChip(
                text = if (uiState.isLoading) "同步中…" else uiState.lastSyncLabel,
                live = !uiState.isDemoMode || uiState.isSseConnected,
                modifier = Modifier.clickable(onClick = onRefresh),
            )
        }

        // 电影画幅「正在观看 / 续播」Hero 卡片
        if (now != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(196.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .border(1.dp, Color(0x80FFFFFF), RoundedCornerShape(26.dp))
                    .clickable { uiState.continueWatching.firstOrNull()?.let(onOpenDetail) }
            ) {
                PosterImage(now.poster, Modifier.fillMaxSize(), corner = 26.dp, title = now.title)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            listOf(Color(0x1A16100C), Color(0x5516100C), Color(0xE016100C))
                        )
                    )
                )
                Row(
                    Modifier.align(Alignment.TopStart).padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GlassChip(
                        text = buildString {
                            append("正在观看")
                            if (!now.deviceName.isNullOrBlank()) append(" · ${now.deviceName}")
                        },
                        live = true,
                    )
                }
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    Text(
                        now.title,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight(760),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccentProgressBar(now.progress.toFloat(), Modifier.weight(1f), flowing = true)
                        Text(
                            "${(now.progress * 100).toInt()}%",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight(700),
                        )
                    }
                }
            }
        }

        // 观影统计三连（清晰大数字 + 浅透毛玻璃）
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                "${stats.movies}" to "已看电影",
                "${stats.hours}h" to "观影时长",
                (if (uiState.isDemoMode) "${stats.streak}天" else "${stats.streak}") to (if (uiState.isDemoMode) "连续记录" else "已看剧集"),
            ).forEach { (value, label) ->
                Column(
                    Modifier.weight(1f).glassSurface(20.dp).padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(value, fontSize = 22.sp, fontWeight = FontWeight(800), color = accent.deep)
                    Text(label, fontSize = 10.5.sp, color = DucklogTokens.Muted, fontWeight = FontWeight(560))
                }
            }
        }

        // 继续观看：2:3 海报横滑卡片 + 角标评分
        SectionTitle("继续观看", "${uiState.continueWatching.size} 部")
        if (uiState.continueWatching.isEmpty()) {
            Box(Modifier.fillMaxWidth().glassSurface(20.dp).padding(18.dp)) {
                Text(
                    if (uiState.isLoading) "正在同步你的观影数据与中文海报…" else "暂无续播记录，去发现页找部好片吧",
                    fontSize = 12.sp,
                    color = DucklogTokens.Muted,
                )
            }
        } else {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                uiState.continueWatching.forEach { item ->
                    Column(Modifier.width(114.dp).clickable { onOpenDetail(item) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
                            PosterImage(item.poster, Modifier.fillMaxSize(), corner = 16.dp, item.title)
                            if (item.score != null && item.score > 0) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xB8181412))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text("★ ${item.score}", color = Color(0xFFFFD584), fontSize = 9.5.sp, fontWeight = FontWeight(700))
                                }
                            }
                        }
                        Spacer(Modifier.height(7.dp))
                        Text(
                            item.title,
                            fontSize = 12.sp,
                            fontWeight = FontWeight(680),
                            color = DucklogTokens.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.year != null) {
                            Text("${item.year}", fontSize = 10.sp, color = DucklogTokens.Faint)
                        }
                    }
                }
            }
        }

        // 最近记录
        SectionTitle("最近记录", "完整时间线 ›", onTrailingClick = onOpenTimeline)
        if (uiState.recentHistory.isEmpty()) {
            Box(Modifier.fillMaxWidth().glassSurface(20.dp).padding(18.dp)) {
                Text(
                    if (uiState.isLoading) "正在同步最近观看…" else "还没有观影记录",
                    fontSize = 12.sp,
                    color = DucklogTokens.Muted,
                )
            }
        } else {
            Column(Modifier.fillMaxWidth().glassSurface(22.dp).padding(vertical = 4.dp)) {
                uiState.recentHistory.take(8).forEachIndexed { idx, entry ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PosterImage(entry.poster, Modifier.size(44.dp, 64.dp), corner = 10.dp, entry.title)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                entry.title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight(680),
                                color = DucklogTokens.Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(entry.watchedAt?.take(10) ?: "今天", fontSize = 10.5.sp, color = DucklogTokens.Faint)
                        }
                        if (entry.rating != null && entry.rating > 0) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(accent.soft)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text("★ ${entry.rating}", fontSize = 10.5.sp, fontWeight = FontWeight(700), color = accent.deep)
                            }
                        }
                    }
                    if (idx < uiState.recentHistory.take(8).lastIndex) {
                        HorizontalDivider(
                            Modifier.padding(horizontal = 14.dp),
                            thickness = 0.6.dp,
                            color = DucklogTokens.GlassOutline,
                        )
                    }
                }
            }
        }
    }
}

/** 作品详情：全幅沉浸海报 + 返回悬浮钮 + 评分 + 标记已看 / 片单 + 中文剧情简介。 */
@Composable
fun DetailScreen(
    item: MediaItem,
    inWatchlist: Boolean,
    onMarkWatched: () -> Unit,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val accent = LocalAccent.current
    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(28.dp))) {
            PosterImage(item.backdrop ?: item.poster, Modifier.fillMaxSize(), corner = 28.dp, title = item.title)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0x3316100C), Color(0x6616100C), Color(0xEB16100C)))
                )
            )
            if (onBack != null) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp)
                        .height(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xB8FFFFFF))
                        .clickable(onClick = onBack)
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("‹ 返回", color = DucklogTokens.Ink, fontSize = 12.sp, fontWeight = FontWeight(660)) }
            }
            Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                if (item.score != null && item.score > 0) {
                    GlassChip("TMDB ${item.score}")
                    Spacer(Modifier.height(8.dp))
                }
                Text(item.title, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight(780))
                val subtitle = listOfNotNull(item.originalTitle?.takeIf { it.isNotBlank() }, item.year?.toString())
                    .joinToString(" · ")
                if (subtitle.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(subtitle, color = Color(0xCCFFFFFF), fontSize = 11.5.sp)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("标记已看", onMarkWatched, Modifier.weight(1f))
            Box(
                Modifier
                    .height(44.dp)
                    .weight(0.75f)
                    .glassSurface(16.dp)
                    .clickable(onClick = onToggleWatchlist),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (inWatchlist) "✓ 已在片单" else "+ 加入片单",
                    color = accent.deep,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight(660),
                )
            }
        }

        Column(Modifier.fillMaxWidth().glassSurface(22.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("剧情简介", fontSize = 14.sp, fontWeight = FontWeight(720), color = DucklogTokens.Ink)
            Text(
                item.overview?.takeIf { it.isNotBlank() } ?: "暂无中文简介，标记观看后将自动同步至你的 Ducklog 观影档案。",
                fontSize = 12.5.sp,
                color = DucklogTokens.Muted,
                lineHeight = 20.sp,
            )
        }
    }
}

/** 发现与搜索（重新设计）：支持中文在线搜索 + 已同步片库海报网格。 */
@Composable
fun SearchScreen(
    query: String,
    results: List<MediaItem>,
    isSearching: Boolean,
    onQueryChange: (String) -> Unit,
    onOpenDetail: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("发现", fontSize = 24.sp, fontWeight = FontWeight(780), color = DucklogTokens.Ink)
        TextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("搜索中文片名、剧集或 TMDB ID…", fontSize = 12.5.sp) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    Text(
                        "✕",
                        fontSize = 13.sp,
                        color = DucklogTokens.Faint,
                        modifier = Modifier.clickable { onQueryChange("") }.padding(8.dp),
                    )
                }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color(0xEBFFFFFF),
                unfocusedContainerColor = Color(0xD9FFFFFF),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        if (isSearching) {
            Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.5.dp,
                    color = LocalAccent.current.deep,
                )
            }
        } else if (results.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().glassSurface(22.dp).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("未找到相关影视作品", fontSize = 13.5.sp, fontWeight = FontWeight(660), color = DucklogTokens.Ink)
                Text("可直接输入中文片名（如「奥本海默」「新聊斋」）在线搜索", fontSize = 11.sp, color = DucklogTokens.Faint, textAlign = TextAlign.Center)
            }
        } else if (query.isBlank()) {
            SectionTitle("我的片库推荐", "${results.size} 部")
            results.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { item ->
                        Column(Modifier.weight(1f).clickable { onOpenDetail(item) }) {
                            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
                                PosterImage(item.poster, Modifier.fillMaxSize(), corner = 18.dp, item.title)
                                if (item.score != null && item.score > 0) {
                                    Box(
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(7.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xB8181412))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text("★ ${item.score}", color = Color(0xFFFFD584), fontSize = 10.sp, fontWeight = FontWeight(700))
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(item.title, fontSize = 12.5.sp, fontWeight = FontWeight(680), color = DucklogTokens.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(if (item.type == "show") "剧集" else "电影", item.year?.toString()).joinToString(" · "),
                                fontSize = 10.5.sp,
                                color = DucklogTokens.Faint,
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            results.forEach { item ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .glassSurface(18.dp)
                        .clickable { onOpenDetail(item) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PosterImage(item.poster, Modifier.size(48.dp, 70.dp), corner = 10.dp, item.title)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(item.title, fontSize = 13.5.sp, fontWeight = FontWeight(680), color = DucklogTokens.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val meta = listOfNotNull(
                            if (item.type == "show") "剧集" else "电影",
                            item.originalTitle?.takeIf { it.isNotBlank() && it != item.title },
                            item.year?.toString(),
                        ).joinToString(" · ")
                        Text(meta, fontSize = 10.5.sp, color = DucklogTokens.Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (item.score != null && item.score > 0) {
                        Text("★ ${item.score}", fontSize = 11.sp, fontWeight = FontWeight(700), color = LocalAccent.current.deep)
                    }
                }
            }
        }
    }
}

@Composable
fun TimelineScreen(
    uiState: DucklogUiState,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val levels = remember { List(56) { (it * 7 + it / 5) % 4 } }
    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (onBack != null) {
            Box(
                Modifier
                    .height(34.dp)
                    .clip(CircleShape)
                    .background(Color(0xB8FFFFFF))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) { Text("‹ 返回", color = LocalAccent.current.deep, fontSize = 12.sp, fontWeight = FontWeight(660)) }
        }
        Text("观影时间线", fontSize = 24.sp, fontWeight = FontWeight(780), color = DucklogTokens.Ink)
        Column(Modifier.fillMaxWidth().glassSurface(22.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("年度观影热力图 · ${uiState.stats.movies} 部电影", fontSize = 11.5.sp, color = DucklogTokens.Faint)
            HeatmapGrid(levels)
        }
        uiState.recentHistory.forEach { entry ->
            Row(
                Modifier.fillMaxWidth().glassSurface(18.dp).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PosterImage(entry.poster, Modifier.size(44.dp, 64.dp), corner = 10.dp, entry.title)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(entry.title, fontSize = 13.sp, fontWeight = FontWeight(680), color = DucklogTokens.Ink)
                    Text(entry.watchedAt?.take(10) ?: "今天", fontSize = 10.5.sp, color = DucklogTokens.Faint)
                }
                if (entry.rating != null && entry.rating > 0) {
                    Text("★ ${entry.rating}", fontSize = 11.sp, fontWeight = FontWeight(700), color = LocalAccent.current.deep)
                }
            }
        }
    }
}

private fun weekdayZh(dow: DayOfWeek): String = when (dow) {
    DayOfWeek.MONDAY -> "周一"
    DayOfWeek.TUESDAY -> "周二"
    DayOfWeek.WEDNESDAY -> "周三"
    DayOfWeek.THURSDAY -> "周四"
    DayOfWeek.FRIDAY -> "周五"
    DayOfWeek.SATURDAY -> "周六"
    DayOfWeek.SUNDAY -> "周日"
}

/**
 * 追剧日历（按参考图重设计）：
 * - 顶栏：追剧日历 + 「订阅日历」按钮 + 「周视图 | 35 天列表」分段切换
 * - 周期条：日期区间 + `< 上一周期 | 今天 | 下一周期 >`
 * - 周视图：7 天竖列海报排期（顶部日期/集数，卡片左上 S01E20 徽章、右上 ✓ 打卡、底部剧名与单集副标题）
 * - 35 天列表：按日期分组的完整追剧排期
 */
@Composable
fun CalendarScreen(
    uiState: DucklogUiState,
    onSaveIcalUrl: (String) -> Unit,
    onRefreshIcal: () -> Unit,
    onCopyIcalUrl: (String) -> Unit,
    onSubscribeSystemCalendar: (String) -> Unit,
    onMarkEpisodeWatched: (CalendarEpisode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    var viewMode by remember { mutableIntStateOf(0) } // 0 = 周视图, 1 = 35天列表
    var weekOffset by remember { mutableIntStateOf(0) }
    var showSubscribePanel by remember { mutableStateOf(false) }
    var draftUrl by remember(uiState.icalUrl) { mutableStateOf(uiState.icalUrl) }

    val today = remember { LocalDate.now() }
    val fmt = remember { DateTimeFormatter.ISO_LOCAL_DATE }
    val weekStart = remember(weekOffset) { today.plusWeeks(weekOffset.toLong()) }
    val weekDays = remember(weekStart) { (0L..6L).map { weekStart.plusDays(it) } }

    // 合并 OAuth 真实日历（含 TMDB ID & 海报）与 iCal 订阅事件（按剧名自动匹配海报）
    val allEpisodes = remember(
        uiState.apiCalendarEpisodes,
        uiState.icalEvents,
        uiState.watchedEpisodeKeys,
        uiState.watchlist,
        uiState.continueWatching,
        uiState.progress,
    ) {
        val posterByShow = HashMap<String, String>()
        uiState.apiCalendarEpisodes.forEach { if (!it.poster.isNullOrBlank()) posterByShow[it.showTitle] = it.poster }
        uiState.watchlist.forEach { if (!it.poster.isNullOrBlank()) posterByShow[it.title] = it.poster }
        uiState.continueWatching.forEach { if (!it.poster.isNullOrBlank()) posterByShow[it.title] = it.poster }
        uiState.progress.forEach { if (!it.poster.isNullOrBlank()) posterByShow[it.title] = it.poster }

        val merged = LinkedHashMap<String, CalendarEpisode>()
        uiState.apiCalendarEpisodes.forEach { ep ->
            val dedupKey = "${ep.date}:${ep.episodeCode}:${ep.showTitle}"
            merged[dedupKey] = ep.copy(watched = ep.key in uiState.watchedEpisodeKeys)
        }
        val epCodeRe = Regex("""\s+(S\d{1,2}E\d{1,3})$""", RegexOption.IGNORE_CASE)
        uiState.icalEvents.forEach { ev ->
            val m = epCodeRe.find(ev.summary.trim())
            val code = m?.groupValues?.get(1)?.uppercase() ?: ""
            val showTitle = if (m != null) ev.summary.substring(0, m.range.first).trim() else ev.summary.trim()
            val epTitle = ev.description?.substringBefore("\n")?.trim().orEmpty()
            val dedupKey = "${ev.date}:$code:$showTitle"
            val matchedPoster = posterByShow.entries.firstOrNull { (k, _) ->
                k.equals(showTitle, ignoreCase = true) || k.contains(showTitle) || showTitle.contains(k)
            }?.value
            val existing = merged[dedupKey]
            if (existing != null) {
                // 用 iCal 的中文单集简介补充英文 epTitle
                if (epTitle.isNotBlank()) {
                    merged[dedupKey] = existing.copy(episodeTitle = epTitle)
                }
            } else {
                val key = "ical:${ev.uid}"
                merged[dedupKey] = CalendarEpisode(
                    key = key,
                    date = ev.date,
                    showTitle = showTitle,
                    episodeCode = code.ifBlank { "更新" },
                    episodeTitle = epTitle,
                    poster = matchedPoster,
                    watched = key in uiState.watchedEpisodeKeys,
                )
            }
        }
        merged.values.sortedWith(compareBy<CalendarEpisode> { it.date }.thenBy { it.episodeCode })
    }

    val byDate = remember(allEpisodes) { allEpisodes.groupBy { it.date } }

    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 顶栏：追剧日历 + 订阅日历 + 周视图/35天列表切换
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("追剧日历", fontSize = 22.sp, fontWeight = FontWeight(780), color = DucklogTokens.Ink)
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(if (showSubscribePanel) accent.soft else Color(0xB8FFFFFF))
                        .border(1.dp, Color.White, CircleShape)
                        .clickable { showSubscribePanel = !showSubscribePanel }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        "订阅日历",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight(660),
                        color = accent.deep,
                    )
                }
            }

            // 分段切换：周视图 | 35 天列表
            Row(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xA6FFFFFF))
                    .border(1.dp, Color.White, RoundedCornerShape(12.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                listOf("周视图", "35 天列表").forEachIndexed { idx, label ->
                    val on = viewMode == idx
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (on) Brush.linearGradient(accent.activeGradient) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                            .clickable { viewMode = idx }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            label,
                            fontSize = 10.5.sp,
                            fontWeight = if (on) FontWeight(700) else FontWeight(560),
                            color = if (on) accent.deep else DucklogTokens.Muted,
                        )
                    }
                }
            }
        }

        // 可展开的 iCal 订阅管理面板
        if (showSubscribePanel) {
            Column(
                Modifier.fillMaxWidth().glassSurface(20.dp).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("iCal 剧集订阅链接", fontSize = 12.5.sp, fontWeight = FontWeight(700), color = DucklogTokens.Ink)
                    Text(
                        if (uiState.isIcalLoading) "同步中…" else "刷新",
                        fontSize = 11.sp,
                        fontWeight = FontWeight(640),
                        color = accent.deep,
                        modifier = Modifier.clickable(onClick = onRefreshIcal).padding(4.dp),
                    )
                }
                TextField(
                    value = draftUrl,
                    onValueChange = { draftUrl = it },
                    placeholder = { Text("https://ducklog-api.feifeiduck.cn/calendars/ical/....ics", fontSize = 11.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color(0xEBFFFFFF),
                        unfocusedContainerColor = Color(0xCCFFFFFF),
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(
                        text = "保存并同步",
                        onClick = { onSaveIcalUrl(draftUrl); showSubscribePanel = false },
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .height(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x99FFFFFF))
                            .clickable { onSubscribeSystemCalendar(uiState.icalUrl) }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("系统日历", fontSize = 11.5.sp, fontWeight = FontWeight(640), color = accent.deep) }
                    Box(
                        Modifier
                            .height(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x80FFFFFF))
                            .clickable { onCopyIcalUrl(uiState.icalUrl) }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("复制", fontSize = 11.5.sp, fontWeight = FontWeight(640), color = DucklogTokens.Ink) }
                }
            }
        }

        if (viewMode == 0) {
            // 周期导航条：日期范围 + < 上一周期 | 今天 | 下一周期 >
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xB8FFFFFF))
                        .border(1.dp, Color.White, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        "${weekDays.first().format(fmt)} – ${weekDays.last().format(fmt)}",
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight(620),
                        color = DucklogTokens.Ink,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "‹ 上周",
                        fontSize = 11.sp,
                        color = DucklogTokens.Muted,
                        fontWeight = FontWeight(600),
                        modifier = Modifier.clickable { weekOffset -= 1 }.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (weekOffset == 0) accent.soft else Color(0x99FFFFFF))
                            .clickable { weekOffset = 0 }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text("今天", fontSize = 11.sp, fontWeight = FontWeight(680), color = accent.deep)
                    }
                    Text(
                        "下周 ›",
                        fontSize = 11.sp,
                        color = DucklogTokens.Muted,
                        fontWeight = FontWeight(600),
                        modifier = Modifier.clickable { weekOffset += 1 }.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }

            // 7 天竖列海报周视图（横向平滑滑动，完美复刻参考图视觉层级）
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                weekDays.forEach { day ->
                    val dateKey = day.format(fmt)
                    val isToday = day == today
                    val dayEpisodes = byDate[dateKey].orEmpty()

                    Column(
                        Modifier
                            .width(142.dp)
                            .heightIn(min = 340.dp)
                            .glassSurface(20.dp)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // 日期头部：周几 + 集数 + 日期数字（今天高亮）
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    weekdayZh(day.dayOfWeek),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight(620),
                                    color = if (isToday) accent.deep else DucklogTokens.Muted,
                                )
                                if (dayEpisodes.isNotEmpty()) {
                                    Text(
                                        "${dayEpisodes.size} 集",
                                        fontSize = 10.sp,
                                        color = DucklogTokens.Faint,
                                        fontWeight = FontWeight(600),
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (isToday) {
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Brush.linearGradient(accent.ctaGradient))
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    ) {
                                        Text("${day.dayOfMonth}", fontSize = 15.sp, fontWeight = FontWeight(800), color = accent.dark)
                                    }
                                    Text("${day.monthValue}月", fontSize = 11.sp, color = DucklogTokens.Muted, fontWeight = FontWeight(600))
                                } else {
                                    Text("${day.dayOfMonth}", fontSize = 17.sp, fontWeight = FontWeight(760), color = DucklogTokens.Ink)
                                    if (day.dayOfMonth == 1) {
                                        Text("${day.monthValue}月", fontSize = 10.5.sp, color = DucklogTokens.Faint)
                                    }
                                }
                            }
                        }

                        if (dayEpisodes.isEmpty()) {
                            Box(
                                Modifier.fillMaxWidth().height(220.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("—", fontSize = 16.sp, color = DucklogTokens.Faint)
                            }
                        } else {
                            dayEpisodes.forEach { ep ->
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(2f / 3f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .border(0.8.dp, Color(0x66FFFFFF), RoundedCornerShape(14.dp))
                                ) {
                                    PosterImage(ep.poster, Modifier.fillMaxSize(), corner = 14.dp, title = ep.showTitle)
                                    Box(
                                        Modifier.fillMaxSize().background(
                                            Brush.verticalGradient(
                                                listOf(Color(0x2816100C), Color.Transparent, Color(0xB816100C), Color(0xEB16100C))
                                            )
                                        )
                                    )
                                    // 左上角 S01E20 徽章
                                    Box(
                                        Modifier
                                            .align(Alignment.TopStart)
                                            .padding(7.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(Color(0xCC141110))
                                            .padding(horizontal = 6.dp, vertical = 2.5.dp),
                                    ) {
                                        Text(
                                            ep.episodeCode,
                                            color = Color.White,
                                            fontSize = 9.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight(720),
                                        )
                                    }
                                    // 右上角 ✓ 打卡按钮
                                    Box(
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(7.dp)
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(if (ep.watched) DucklogTokens.Live else Color(0x99141110))
                                            .border(1.dp, Color(0x88FFFFFF), CircleShape)
                                            .clickable { onMarkEpisodeWatched(ep) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("✓", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight(800))
                                    }
                                    // 底部剧名 + 单集标题
                                    Column(
                                        Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(1.dp),
                                    ) {
                                        Text(
                                            ep.showTitle,
                                            color = Color.White,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight(740),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (ep.episodeTitle.isNotBlank()) {
                                            Text(
                                                ep.episodeTitle,
                                                color = Color(0xCCFFFFFF),
                                                fontSize = 9.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // 35 天列表视图
            val grouped = byDate.entries.sortedBy { it.key }
            if (grouped.isEmpty()) {
                Box(Modifier.fillMaxWidth().glassSurface(20.dp).padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (uiState.isIcalLoading) "正在加载 35 天追剧排期…" else "近 35 天暂无剧集更新排期",
                        fontSize = 12.5.sp,
                        color = DucklogTokens.Muted,
                    )
                }
            } else {
                grouped.forEach { (date, eps) ->
                    val label = if (date == today.format(fmt)) "$date · 今天" else date
                    SectionTitle(label, "${eps.size} 集")
                    eps.forEach { ep ->
                        Row(
                            Modifier.fillMaxWidth().glassSurface(18.dp).padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            PosterImage(ep.poster, Modifier.size(44.dp, 64.dp), corner = 10.dp, title = ep.showTitle)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(ep.showTitle, fontSize = 13.sp, fontWeight = FontWeight(700), color = DucklogTokens.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Box(
                                        Modifier.clip(RoundedCornerShape(6.dp)).background(accent.soft).padding(horizontal = 6.dp, vertical = 1.dp)
                                    ) {
                                        Text(ep.episodeCode, fontSize = 9.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight(700), color = accent.deep)
                                    }
                                }
                                if (ep.episodeTitle.isNotBlank()) {
                                    Text(ep.episodeTitle, fontSize = 11.sp, color = DucklogTokens.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(if (ep.watched) DucklogTokens.Live else Color(0x223E2E20))
                                    .clickable { onMarkEpisodeWatched(ep) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("✓", color = if (ep.watched) Color.White else DucklogTokens.Muted, fontSize = 12.sp, fontWeight = FontWeight(800))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 我的片单（重新设计）：全部/电影/剧集筛选 + 2 列 2:3 海报墙。 */
@Composable
fun WatchlistScreen(
    uiState: DucklogUiState,
    onOpenDetail: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    var filter by remember { mutableIntStateOf(0) } // 0 全部, 1 电影, 2 剧集
    val filtered = remember(uiState.watchlist, filter) {
        when (filter) {
            1 -> uiState.watchlist.filter { it.type != "show" }
            2 -> uiState.watchlist.filter { it.type == "show" }
            else -> uiState.watchlist
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("我的片单", fontSize = 24.sp, fontWeight = FontWeight(780), color = DucklogTokens.Ink)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("全部", "电影", "剧集").forEachIndexed { idx, label ->
                    val on = filter == idx
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(if (on) accent.soft else Color(0xA6FFFFFF))
                            .border(1.dp, Color.White, CircleShape)
                            .clickable { filter = idx }
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                    ) {
                        Text(label, fontSize = 11.sp, fontWeight = if (on) FontWeight(700) else FontWeight(560), color = if (on) accent.deep else DucklogTokens.Muted)
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().glassSurface(22.dp).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("片单还是空的，去发现页收藏想看的作品吧", fontSize = 12.5.sp, color = DucklogTokens.Muted)
            }
        } else {
            filtered.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { item ->
                        Column(Modifier.weight(1f).clickable { onOpenDetail(item) }) {
                            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
                                PosterImage(item.poster, Modifier.fillMaxSize(), corner = 18.dp, item.title)
                                if (item.score != null && item.score > 0) {
                                    Box(
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(7.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xB8181412))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text("★ ${item.score}", color = Color(0xFFFFD584), fontSize = 10.sp, fontWeight = FontWeight(700))
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                item.title,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight(680),
                                color = DucklogTokens.Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                listOfNotNull(if (item.type == "show") "剧集" else "电影", item.year?.toString()).joinToString(" · "),
                                fontSize = 10.5.sp,
                                color = DucklogTokens.Faint,
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** 设置页（重新设计）：用户卡片 + 主题色 + 分组设置卡片 + 退出登录。 */
@Composable
fun SettingsScreen(
    uiState: DucklogUiState,
    accentId: AccentId,
    onAccentChange: (AccentId) -> Unit,
    onOpenWebSettings: (String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("我的", fontSize = 24.sp, fontWeight = FontWeight(780), color = DucklogTokens.Ink)
        Row(
            Modifier.fillMaxWidth().glassSurface(24.dp).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            YmovieLogo(size = 50.dp, corner = 16.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    uiState.user.name?.takeIf { it.isNotBlank() } ?: "@${uiState.user.username}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight(740),
                    color = DucklogTokens.Ink,
                )
                val sub = buildString {
                    append("@${uiState.user.username}")
                    append(" · ")
                    append(if (uiState.isDemoMode) "演示模式" else (uiState.user.plan ?: "Ducklog"))
                }
                Text(sub, fontSize = 11.sp, color = DucklogTokens.Faint)
            }
            GlassChip(
                text = uiState.lastSyncLabel,
                live = !uiState.isDemoMode,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("外观主题", fontSize = 12.sp, fontWeight = FontWeight(660), color = DucklogTokens.Muted)
            AccentSwitcher(accentId, onAccentChange)
        }

        Column(Modifier.fillMaxWidth().glassSurface(22.dp).padding(vertical = 4.dp)) {
            val items = listOf(
                "已授权设备管理" to "https://ducklog.feifeiduck.cn/settings",
                "Plex / Jellyfin / Emby Webhook" to "https://ducklog.feifeiduck.cn/settings",
                "云端备份与导出" to "https://ducklog.feifeiduck.cn/settings",
                "Trakt 数据导入" to "https://ducklog.feifeiduck.cn/settings",
            )
            items.forEachIndexed { idx, (label, url) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpenWebSettings(url) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label, fontSize = 13.sp, fontWeight = FontWeight(620), color = DucklogTokens.Ink)
                    Text("›", fontSize = 16.sp, color = DucklogTokens.Faint)
                }
                if (idx < items.lastIndex) {
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.6.dp, color = DucklogTokens.GlassOutline)
                }
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0x1AC2410C))
                .clickable(onClick = onSignOut),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (uiState.isDemoMode) "返回登录页" else "退出登录并撤销令牌",
                color = DucklogTokens.Error,
                fontSize = 13.sp,
                fontWeight = FontWeight(660),
            )
        }
    }
}

/** 大屏 / 折叠屏左侧列表窗格。 */
@Composable
fun AdaptiveListPane(
    uiState: DucklogUiState,
    onOpenDetail: (MediaItem) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        uiState.nowWatching?.let { now ->
            SectionTitle("正在观看", uiState.lastSyncLabel)
            Column(Modifier.fillMaxWidth().glassSurface(20.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(now.title, fontSize = 14.sp, fontWeight = FontWeight(720), color = DucklogTokens.Ink)
                AccentProgressBar(now.progress.toFloat(), flowing = true)
            }
        }
        SectionTitle("最近记录", "${uiState.continueWatching.size} 部")
        uiState.continueWatching.forEach { item ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .glassSurface(16.dp)
                    .clickable { onOpenDetail(item) }
                    .padding(9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PosterImage(item.poster, Modifier.size(44.dp, 64.dp), corner = 10.dp, item.title)
                Column(Modifier.weight(1f)) {
                    Text(item.title, fontSize = 12.5.sp, fontWeight = FontWeight(680), color = DucklogTokens.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${item.year ?: ""} · ${if (item.type == "show") "剧集" else "电影"}", fontSize = 10.sp, color = DucklogTokens.Faint)
                }
                if (item.score != null && item.score > 0) {
                    Text("★ ${item.score}", fontSize = 10.5.sp, color = LocalAccent.current.deep)
                }
            }
        }
    }
}

/** 大屏 / 折叠屏右侧详情窗格。 */
@Composable
fun AdaptiveDetailPane(
    item: MediaItem,
    inWatchlist: Boolean,
    onMarkWatched: () -> Unit,
    onToggleWatchlist: () -> Unit,
) {
    DetailScreen(
        item = item,
        inWatchlist = inWatchlist,
        onMarkWatched = onMarkWatched,
        onToggleWatchlist = onToggleWatchlist,
    )
}

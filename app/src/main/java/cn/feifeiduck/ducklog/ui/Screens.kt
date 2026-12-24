package cn.feifeiduck.ducklog.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.feifeiduck.ducklog.auth.DeviceCodeResponse
import cn.feifeiduck.ducklog.data.*
import cn.feifeiduck.ducklog.theme.*
import java.time.*
import java.time.format.DateTimeFormatter

internal val LocalEnricher = staticCompositionLocalOf<MediaEnricher?> { null }

@Composable
internal fun localized(item: MediaItem): MediaItem {
    val enricher = LocalEnricher.current ?: return item
    LaunchedEffect(enricher, item.key) { enricher.request(item) }
    return enricher.localized(item)
}

@Composable
internal fun SyncProblems(ui: DucklogUiState) {
    if (ui.failures.isEmpty()) return
    Column(Modifier.fillMaxWidth().glassSurface(18.dp).padding(12.dp)) {
        ui.failures.forEach { (section, reason) ->
            val last = ui.syncedAt[section]?.let {
                Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
            } ?: "尚未成功"
            Text("$section · $reason · 上次更新 $last", color = DucklogTokens.Error, fontSize = 12.sp)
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
                fontSize = 13.sp,
                color = if (onTrailingClick != null) LocalAccent.current.deep else DucklogTokens.Faint,
                fontWeight = if (onTrailingClick != null) FontWeight(640) else FontWeight(560),
                modifier = if (onTrailingClick != null) Modifier.clip(CircleShape).clickable(onClick = onTrailingClick).padding(horizontal = 6.dp, vertical = 10.dp) else Modifier,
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
    modifier: Modifier = Modifier,
    isAuthorizing: Boolean = false,
    deviceCode: DeviceCodeResponse? = null,
    onOpenDeviceVerify: (String) -> Unit = {},
    onCancelDeviceCode: () -> Unit = {},
) {
    val accent = LocalAccent.current
    Box(modifier.fillMaxSize()) {
        AuroraBackground()
        Column(
            Modifier
                .align(Alignment.Center)
                .widthIn(max = 488.dp).fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))
            Box(
                Modifier
                    .size(134.dp)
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
                YmovieLogo(size = 80.dp, corner = 26.dp)
            }
            Spacer(Modifier.height(16.dp))
            Text("Ymovie", fontSize = 30.sp, fontWeight = FontWeight(760), color = DucklogTokens.Ink)
            Spacer(Modifier.height(6.dp))
            Text(
                "记录喜欢的电影，跟上每一集。\n登录 Ducklog，同步片单和观看记录。",
                fontSize = 14.sp,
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
                    GlassChip("等待设备码确认")
                    Text(
                        deviceCode.userCode,
                        fontSize = 28.sp,
                        fontWeight = FontWeight(800),
                        letterSpacing = 4.sp,
                        color = accent.dark,
                    )
                    Text(
                        "在浏览器打开验证页并输入上方配对码，完成后将自动进入首页",
                        fontSize = 13.sp,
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
                            .heightIn(min = 48.dp)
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
                        text = if (isAuthorizing) "正在完成授权…" else "使用 Ducklog 登录",
                        onClick = onWebAuthorize,
                        enabled = !isAuthorizing,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0x99FFFFFF))
                            .clickable(enabled = !isAuthorizing, onClick = onDeviceCode),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("使用设备码登录", color = accent.deep, fontSize = 14.sp, fontWeight = FontWeight(620))
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x55FFFFFF))
                            .clickable(enabled = !isAuthorizing, onClick = onDemo),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("先体验演示模式", color = DucklogTokens.Muted, fontSize = 12.sp, fontWeight = FontWeight(600))
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            AccentSwitcher(accentId, onAccentChange)
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** 作品详情：全幅沉浸海报 + 返回悬浮钮 + 评分 + 标记已看 / 片单 + 中文剧情简介。 */
@Composable
fun DetailScreen(
    item: MediaItem,
    ui: DucklogUiState,
    onMarkWatched: (Boolean) -> Unit,
    onToggleWatchlist: () -> Unit,
    lookup: suspend (String) -> List<MediaItem>,
    onResolved: (MediaItem) -> Unit,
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
        Box(Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 430.dp).aspectRatio(1.5f).clip(RoundedCornerShape(28.dp))) {
            PosterImage(item.backdrop ?: item.poster, Modifier.fillMaxSize(), corner = 28.dp, title = item.title, landscape = true)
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
                        .height(42.dp)
                        .clip(CircleShape)
                        .background(Color(0xB8FFFFFF))
                        .clickable(onClick = onBack)
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("‹ 返回", color = DucklogTokens.Ink, fontSize = 12.sp, fontWeight = FontWeight(660)) }
            }
            Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                if (item.score != null && item.score > 0) {
                    GlassChip("★ ${item.score}")
                    Spacer(Modifier.height(8.dp))
                }
                Text(item.displayTitle, color = Color.White, fontSize = 23.sp, lineHeight = 28.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight(780))
                val subtitle = listOfNotNull(item.originalTitle?.takeIf { it.isNotBlank() }, item.year?.toString())
                    .joinToString(" · ")
                if (subtitle.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(subtitle, color = Color(0xE6FFFFFF), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        val busy = ui.isSaving || ui.isLoading
        val whole = item.type == "show" && !item.isEpisode
        var confirm by remember(item.playbackKey) { mutableStateOf(false) }
        when {
            ui.isDemoMode -> Text("演示模式 · 不会写入账号", color = DucklogTokens.Muted)
            !item.verified -> MatchMedia(item, lookup, onResolved)
            else -> {
                Text("${if (item.type == "show") "剧集" else "电影"} · TMDB ${item.id}",
                    fontSize = 12.sp, color = DucklogTokens.Muted)
                val label = when {
                    ui.isSaving -> "正在提交…"
                    ui.isLoading -> "正在更新记录…"
                    whole -> "标记全部已播单集"
                    item.isEpisode -> "标记 ${episodeCode(item.season!!, item.episode!!)} 已看"
                    else -> "标记电影已看"
                }
                PrimaryButton(label, { if (whole) confirm = true else onMarkWatched(false) },
                    Modifier.fillMaxWidth(), enabled = !busy)
                if (confirm) {
                    AlertDialog(onDismissRequest = { confirm = false },
                        title = { Text("标记整部剧已看？") },
                        text = { Text("将为《${item.title}》所有已播单集添加观看记录。") },
                        confirmButton = { TextButton(enabled = !busy, onClick = {
                            confirm = false
                            onMarkWatched(true)
                        }) { Text("确认标记整剧") } },
                        dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } })
                }
                val target = if (item.type == "show") "整剧" else "电影"
                val inList = ui.contains(item)
                val canChange = !busy && "片单" !in ui.failures
                TextButton(enabled = canChange, onClick = onToggleWatchlist, modifier = Modifier.fillMaxWidth()) {
                    Text(when {
                        "片单" in ui.failures -> "片单未同步，请先刷新"
                        inList -> "从片单移除$target"
                        else -> "将$target 加入片单"
                    }, color = if (canChange) accent.deep else DucklogTokens.Muted)
                }
            }
        }

        Column(Modifier.fillMaxWidth().glassSurface(22.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("剧情简介", fontSize = 14.sp, fontWeight = FontWeight(720), color = DucklogTokens.Ink)
            Text(
                item.overview?.takeIf { it.isNotBlank() } ?: "暂无中文简介。",
                fontSize = 14.sp,
                color = DucklogTokens.Muted,
                lineHeight = 20.sp,
            )
        }
    }
}

@Composable
private fun MatchMedia(item: MediaItem, lookup: suspend (String) -> List<MediaItem>, onSelect: (MediaItem) -> Unit) {
    var id by remember { mutableStateOf(item.imdb.orEmpty()) }
    var submitted by remember { mutableStateOf(item.imdb.orEmpty()) }
    var loading by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf(emptyList<MediaItem>()) }
    var failure by remember { mutableStateOf(false) }
    LaunchedEffect(submitted, retry) {
        results = emptyList()
        loading = submitted.isNotBlank()
        if (loading) {
            val response = attempt { lookup(submitted) }
            failure = response.isFailure
            results = response.getOrDefault(emptyList()).filter {
                it.verified && (item.type !in setOf("show", "movie") || it.type == item.type)
            }
            loading = false
        }
    }
    Text("请核对片名、年份与类型，选择匹配的 TMDB 条目后再打卡或收藏。", fontSize = 13.sp)
    TextField(value = id, onValueChange = { id = it.trim(); submitted = "" },
        placeholder = { Text("TMDB 数字编号或 IMDb tt 编号") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    PrimaryButton(if (loading) "正在查找…" else "核对编号", { submitted = id; retry++ },
        enabled = !loading && id.matches(Regex("(tt)?[0-9]+")))
    if (!loading && submitted.isNotBlank() && results.isEmpty()) {
        Text(if (failure) "查询失败，请重试" else "未找到匹配条目", color = DucklogTokens.Muted)
    }
    results.forEach { candidate ->
        TextButton(onClick = { onSelect(candidate.copy(season = item.season, episode = item.episode)) }) {
            Text("${candidate.title} · ${mediaLabel(candidate)} · TMDB ${candidate.id}")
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
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    uiState.user.name?.takeIf { it.isNotBlank() } ?: "@${uiState.user.username}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight(740),
                    color = DucklogTokens.Ink,
                )
                val sub = listOfNotNull(uiState.user.username.takeIf { it.isNotBlank() }?.let { "@$it" },
                    uiState.user.plan).joinToString(" · ")
                Text(sub, fontSize = 12.sp, color = DucklogTokens.Faint)
            }
            GlassChip(
                text = if (uiState.isLoading) "同步中" else uiState.lastSyncLabel,
            )
        }

        SyncProblems(uiState)
        AccentSwitcher(accentId, onAccentChange, Modifier.align(Alignment.CenterHorizontally))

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
                    Text(label, modifier = Modifier.weight(1f).padding(end = 8.dp), fontSize = 14.sp, fontWeight = FontWeight(620), color = DucklogTokens.Ink)
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, "在浏览器中打开", modifier = Modifier.size(18.dp), tint = DucklogTokens.Faint)
                }
                if (idx < items.lastIndex) {
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.6.dp, color = DucklogTokens.GlassOutline)
                }
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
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

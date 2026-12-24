package cn.feifeiduck.ducklog.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.feifeiduck.ducklog.data.*
import cn.feifeiduck.ducklog.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal fun mediaLabel(item: MediaItem): String {
    val type = when (item.type) {
        "movie" -> "电影"
        "show" -> "剧集"
        else -> "条目"
    }
    val source = when (item.source) {
        MediaSource.IMDB -> "IMDb · 待核对"
        MediaSource.BANGUMI -> "Bangumi · 待核对"
        else -> null
    }
    return listOfNotNull(type, item.year?.toString(), source).joinToString(" · ")
}

@Composable
private fun MediaGrid(results: List<MediaItem>, onOpenDetail: (MediaItem) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(126.dp), contentPadding = PaddingValues(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        gridItems(results, key = { it.key }) { raw ->
            MediaTile(localized(raw), onOpenDetail)
        }
    }
}

@Composable
internal fun MediaTile(item: MediaItem, onOpenDetail: (MediaItem) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable { onOpenDetail(item) }) {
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
                    Text("★ ${item.score}", color = Color(0xFFFFD584), fontSize = 12.sp, fontWeight = FontWeight(700))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            item.displayTitle,
            fontSize = 14.sp,
            fontWeight = FontWeight(680),
            color = DucklogTokens.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            mediaLabel(item),
            fontSize = 12.sp,
            color = DucklogTokens.Faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun SearchScreen(
    ui: DucklogUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    search: suspend (String) -> List<MediaItem>,
    onOpenDetail: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var local by remember(query) { mutableStateOf(emptyList<MediaItem>()) }
    var online by remember(query) { mutableStateOf(emptyList<MediaItem>()) }
    var isSearching by remember(query) { mutableStateOf(query.isNotBlank()) }
    var failed by remember(query) { mutableStateOf(false) }
    val translations = if (query.isBlank()) emptyMap() else LocalEnricher.current?.snapshot().orEmpty()
    LaunchedEffect(query, ui.watchlist, ui.continueWatching, ui.recentHistory, translations) {
        local = withContext(Dispatchers.Default) { localSearch(query.trim(), ui, translations) }
    }
    LaunchedEffect(query) {
        if (query.isBlank()) return@LaunchedEffect
        delay(350)
        val result = attempt { search(query) }
        online = result.getOrDefault(emptyList())
        failed = result.isFailure
        isSearching = false
    }
    val results = remember(local, online) { (local + online).distinctBy { it.key } }
    Column(modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp).padding(top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("发现", fontSize = 24.sp, fontWeight = FontWeight(780), color = DucklogTokens.Ink)
        TextField(
            value = query,
            onValueChange = onQueryChange,
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            placeholder = { Text("片名、TMDB 或 IMDb 编号", fontSize = 14.sp) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Outlined.Close, "清空搜索")
                    }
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
        if (isSearching) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (failed) Text("在线查询失败，请稍后重试", fontSize = 12.sp, color = DucklogTokens.Error)
        if (results.isEmpty() && !isSearching) {
            EmptyPanel(Icons.Outlined.Search, if (query.isBlank()) "发现电影和剧集" else "未找到相关作品",
                if (query.isBlank()) "输入片名或编号开始搜索" else "试试原片名或作品编号")
        } else {
            SectionTitle(if (query.isBlank()) "我的片库推荐" else "搜索结果", "${results.size} 部")
            key(query) { MediaGrid(results, onOpenDetail) }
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
    var filter by rememberSaveable { mutableIntStateOf(0) } // 0 全部, 1 电影, 2 剧集
    val filtered = remember(uiState.watchlist, filter) {
        when (filter) {
            1 -> uiState.watchlist.filter { it.type != "show" }
            2 -> uiState.watchlist.filter { it.type == "show" }
            else -> uiState.watchlist
        }
    }
    Column(modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp).padding(top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("我的片单", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = DucklogTokens.Ink,
                modifier = Modifier.weight(1f))
            if (!uiState.isLoading && "片单" !in uiState.failures) GlassChip("${filtered.size} 部")
        }
        Segments(listOf("全部", "电影", "剧集"), filter, { filter = it })
        if ("片单" in uiState.failures) Text("片单同步失败，请回首页刷新", color = DucklogTokens.Error)
        if (filtered.isEmpty()) {
            if ("片单" !in uiState.failures) {
                EmptyPanel(Icons.Outlined.BookmarkBorder, if (uiState.isLoading) "正在同步片单…" else "当前分类暂无作品")
            }
        } else key(filter) { MediaGrid(filtered, onOpenDetail) }
    }
}

@Composable
fun TimelineScreen(
    uiState: DucklogUiState,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenDetail: ((MediaItem) -> Unit)? = null,
) {
    val levels by produceState(List(56) { 0 }, uiState.recentHistory, uiState.today) {
        value = withContext(Dispatchers.Default) {
            val counts = uiState.recentHistory.groupingBy { it.watchedAt?.take(10) }.eachCount()
            List(56) { (counts[uiState.today.minusDays(55L - it).toString()] ?: 0).coerceAtMost(3) }
        }
    }
    LazyColumn(modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    Text("近 8 周观影热力图", fontSize = 11.5.sp, color = DucklogTokens.Faint)
                    HeatmapGrid(levels)
                }
                if ("历史" in uiState.failures) Text("历史同步失败，请回首页刷新", color = DucklogTokens.Error)
            }
        }
        items(uiState.recentHistory) { entry ->
            Box(Modifier.fillMaxWidth().glassSurface(18.dp)) { HistoryRow(entry, onOpenDetail) }
        }
    }
}

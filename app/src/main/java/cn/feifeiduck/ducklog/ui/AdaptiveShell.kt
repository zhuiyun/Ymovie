package cn.feifeiduck.ducklog.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowHeightSizeClass
import cn.feifeiduck.ducklog.theme.DucklogTokens
import cn.feifeiduck.ducklog.theme.LocalAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 自适应布局形态。 */
enum class WindowLayout {
    COMPACT,             // 手机：单列 + 悬浮胶囊 Dock
    FOLDABLE_UNFOLDED,   // 折叠屏展开：Rail + 列表 + 详情，跨折痕布局
    EXPANDED,            // 平板 / 桌面：Rail + 列表 + 详情（三栏）
    FOLDABLE_FLEX,       // 折叠屏半开桌面模式：上下双屏，铰链分割
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** 结合 WindowSizeClass 与 FoldingFeature 判定当前窗口形态。 */
@Composable
fun rememberWindowLayout(): WindowLayout {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var foldingState by remember { mutableStateOf<FoldingFeature?>(null) }

    LaunchedEffect(activity) {
        if (activity == null) return@LaunchedEffect
        withContext(Dispatchers.Main) {
            WindowInfoTracker.getOrCreate(context)
                .windowLayoutInfo(activity)
                .collect { info ->
                    foldingState = info.displayFeatures
                        .filterIsInstance<FoldingFeature>()
                        .firstOrNull { it.isSeparating }
                }
        }
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    val sizeClass: WindowSizeClass? = activity?.let { calculateWindowSizeClass(it) }
    val fold = foldingState
    return when {
        fold?.orientation == FoldingFeature.Orientation.HORIZONTAL -> WindowLayout.FOLDABLE_FLEX
        fold?.orientation == FoldingFeature.Orientation.VERTICAL -> WindowLayout.FOLDABLE_UNFOLDED
        sizeClass?.widthSizeClass == WindowWidthSizeClass.Compact &&
            sizeClass.heightSizeClass != WindowHeightSizeClass.Compact -> WindowLayout.COMPACT
        sizeClass?.widthSizeClass == WindowWidthSizeClass.Compact -> WindowLayout.COMPACT
        else -> WindowLayout.EXPANDED
    }
}

/**
 * 大屏与折叠屏自适应外壳：
 * - COMPACT：单屏内容 + 底部悬浮胶囊 Dock
 * - FOLDABLE_UNFOLDED / EXPANDED：导航 Rail + 列表窗格 + 详情窗格（跨折痕连续布局）
 * - FOLDABLE_FLEX：上半屏选片，下半屏详情/打点，铰链区域留白避免误触
 */
@Composable
fun AdaptiveShell(
    layout: WindowLayout,
    tabs: List<Pair<String, androidx.compose.ui.graphics.vector.ImageVector>>,
    selectedTab: Int,
    onTabSelect: (Int) -> Unit,
    listPane: @Composable () -> Unit,
    detailPane: @Composable () -> Unit,
    compactContent: @Composable () -> Unit,
) {
    val accent = LocalAccent.current
    Box(Modifier.fillMaxSize()) {
        AuroraBackground()
        when (layout) {
            WindowLayout.COMPACT -> {
                Box(Modifier.fillMaxSize()) {
                    compactContent()
                    FloatingDock(
                        tabs = tabs, selected = selectedTab, onSelect = onTabSelect,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
                    )
                }
            }

            WindowLayout.FOLDABLE_UNFOLDED, WindowLayout.EXPANDED -> {
                Row(Modifier.fillMaxSize()) {
                    NavRail(tabs = tabs, selected = selectedTab, onSelect = onTabSelect)
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .width(320.dp)
                            .background(Color(0x9EFFFFFF))
                            .padding(16.dp)
                    ) { listPane() }
                    if (layout == WindowLayout.FOLDABLE_UNFOLDED) {
                        // 折痕视觉指示：细渐变线 + 白色高光，不遮挡内容
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .width(2.dp)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, accent.deep.copy(alpha = 0.22f), Color.Transparent)
                                    )
                                )
                        )
                    }
                    Box(Modifier.fillMaxSize().padding(18.dp)) { detailPane() }
                }
            }

            WindowLayout.FOLDABLE_FLEX -> {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 22.dp, vertical = 16.dp)) {
                        listPane()
                    }
                    // 铰链区域留白，避免误触
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0x1A96735A),
                                        Color(0x4296735A),
                                        Color(0xCCFFFFFF),
                                        Color(0x0F96735A),
                                    )
                                )
                            )
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(Color(0x74FFFFFF))
                            .padding(horizontal = 22.dp, vertical = 24.dp)
                    ) { detailPane() }
                }
            }
        }
    }
}

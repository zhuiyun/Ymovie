package cn.feifeiduck.ducklog.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.*
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowHeightSizeClass
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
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
        sizeClass?.heightSizeClass == WindowHeightSizeClass.Compact -> WindowLayout.COMPACT
        sizeClass?.widthSizeClass != WindowWidthSizeClass.Expanded -> WindowLayout.COMPACT
        else -> WindowLayout.EXPANDED
    }
}

/** All layouts use the same tab content. Only home supports side-by-side details. */
@Composable
fun AdaptiveShell(
    layout: WindowLayout,
    tabs: List<Pair<String, androidx.compose.ui.graphics.vector.ImageVector>>,
    selectedTab: Int,
    onTabSelect: (Int) -> Unit,
    splitHome: Boolean,
    listPane: @Composable () -> Unit,
    detailPane: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        AuroraBackground()
        when (layout) {
            WindowLayout.COMPACT, WindowLayout.FOLDABLE_FLEX -> {
                if (layout == WindowLayout.FOLDABLE_FLEX && splitHome) {
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxWidth().weight(1f)) { listPane() }
                        Spacer(Modifier.height(16.dp))
                        Box(Modifier.fillMaxWidth().weight(1f)) { detailPane() }
                    }
                } else content()
                FloatingDock(tabs, selectedTab, onTabSelect,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
            }
            WindowLayout.FOLDABLE_UNFOLDED, WindowLayout.EXPANDED -> {
                val split = splitHome && maxWidth >= 800.dp
                Row(Modifier.fillMaxSize()) {
                    NavRail(tabs, selectedTab, onTabSelect)
                    if (split) {
                        Box(Modifier.weight(1f).fillMaxHeight()) { listPane() }
                        Spacer(Modifier.width(12.dp))
                        Box(Modifier.weight(1f).fillMaxHeight()) { detailPane() }
                    } else Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                        val maxContent = if (selectedTab == 1 || selectedTab == 3) 1200.dp else 760.dp
                        Box(Modifier.widthIn(max = maxContent).fillMaxHeight()) { content() }
                    }
                }
            }
        }
    }
}

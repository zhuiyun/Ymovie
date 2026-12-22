package cn.feifeiduck.ducklog.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.feifeiduck.ducklog.theme.AccentId
import cn.feifeiduck.ducklog.theme.DucklogMotion
import cn.feifeiduck.ducklog.theme.DucklogTokens
import cn.feifeiduck.ducklog.theme.LocalAccent
import cn.feifeiduck.ducklog.theme.glassSurface
import cn.feifeiduck.ducklog.theme.isReduceMotionEnabled

/** 极光背景：4 个径向光斑，18s 缓慢漂移；减少动态效果时静止。 */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    val reduce = isReduceMotionEnabled()
    val transition = rememberInfiniteTransition("aurora")
    val driftX by transition.animateFloat(
        initialValue = 0f, targetValue = 26f,
        animationSpec = infiniteRepeatable(tween(DucklogMotion.AmbientDrift), RepeatMode.Reverse),
        label = "driftX",
    )
    val driftY by transition.animateFloat(
        initialValue = 0f, targetValue = -22f,
        animationSpec = infiniteRepeatable(tween(DucklogMotion.AmbientDrift), RepeatMode.Reverse),
        label = "driftY",
    )
    BoxWithConstraints(modifier.fillMaxSize().background(DucklogTokens.ScreenTop)) {
        val w = maxWidth
        val h = maxHeight
        val spots = listOf(
            Quad(accent.glow1, 0.08f, -0.04f, 340.dp),
            Quad(accent.a2, 0.96f, 0.12f, 320.dp),
            Quad(accent.glow2, 0.62f, 0.92f, 300.dp),
            Quad(DucklogTokens.ScreenBottom, 0.22f, 0.68f, 280.dp),
        )
        spots.forEachIndexed { idx, (color, fx, fy, size) ->
            val shift = if (reduce) 0f else (if (idx % 2 == 0) driftX else driftY)
            Box(
                Modifier
                    .offset(
                        x = w * fx - size / 2 + shift.dp,
                        y = h * fy - size / 2 - (shift * 0.8f).dp,
                    )
                    .size(size)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(color.copy(alpha = 0.48f), Color.Transparent),
                        )
                    ),
            )
        }
    }
}

private data class Quad(val color: Color, val fx: Float, val fy: Float, val size: Dp)

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp = DucklogTokens.RadiusCard,
    elevated: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(modifier.glassSurface(corner, elevated)) { content() }
}

/** 主 CTA：香槟金（随主色调联动）渐变，按下 scale(.96) 回弹。 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val accent = LocalAccent.current
    var pressed by remember { mutableFloatStateOf(1f) }
    Box(
        modifier
            .height(44.dp)
            .scale(pressed)
            .clip(RoundedCornerShape(DucklogTokens.RadiusButton))
            .background(Brush.linearGradient(accent.ctaGradient))
            .border(1.dp, Color.White, RoundedCornerShape(DucklogTokens.RadiusButton))
            .pointerInput(enabled) {
                detectTapGestures(
                    onPress = { pressed = 0.96f; tryAwaitRelease(); pressed = 1f },
                    onTap = { if (enabled) onClick() },
                )
            }
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = accent.dark, fontSize = 13.sp, fontWeight = FontWeight(640))
    }
}

@Composable
fun GlassChip(
    text: String,
    modifier: Modifier = Modifier,
    live: Boolean = false,
) {
    val accent = LocalAccent.current
    val transition = rememberInfiniteTransition("live")
    val pulse by transition.animateFloat(
        initialValue = 1f, targetValue = 0.4f,
        animationSpec = infiniteRepeatable(tween(DucklogMotion.LivePulse), RepeatMode.Reverse),
    )
    Row(
        modifier
            .clip(CircleShape)
            .background(if (live) Color(0x21D8C78C) else Color(0xBFFFFFFF))
            .border(1.dp, Color.White, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (live) {
            Box(
                Modifier.size(6.dp).scale(if (isReduceMotionEnabled()) 1f else pulse)
                    .clip(CircleShape).background(DucklogTokens.LiveDot)
            )
        }
        Text(
            text, fontSize = 11.sp, fontWeight = FontWeight(600),
            color = if (live) DucklogTokens.Live else accent.deep,
        )
    }
}

/** 进度条 + 播放中流光。 */
@Composable
fun AccentProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    flowing: Boolean = false,
) {
    val accent = LocalAccent.current
    val transition = rememberInfiniteTransition("flow")
    val shift by transition.animateFloat(
        initialValue = -1f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(DucklogMotion.ProgressFlow)),
    )
    Box(
        modifier.height(6.dp).clip(CircleShape).background(Color(0x1A3E2E20))
    ) {
        Box(
            Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxSize()
                .clip(CircleShape)
                .background(Brush.horizontalGradient(accent.progressGradient))
        )
        if (flowing && !isReduceMotionEnabled()) {
            Box(
                Modifier.offset(x = (shift * 120).dp)
                    .width(60.dp).fillMaxSize()
                    .background(Brush.horizontalGradient(listOf(Color.Transparent, Color(0xCCFFFFFF), Color.Transparent)))
            )
        }
    }
}

@Composable
fun ProgressRing(percent: Int, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    Box(modifier.size(62.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawArc(Color(0x1A3E2E20), 0f, 360f, false, style = Stroke(6.dp.toPx()))
            drawArc(
                accent.a3, -90f, 360f * percent / 100f, false,
                style = Stroke(6.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$percent%", color = accent.deep, fontSize = 14.sp, fontWeight = FontWeight(760))
        }
    }
}

/** 年度热力图：4 级色阶。 */
@Composable
fun HeatmapGrid(levels: List<Int>, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    val cols = 14
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        levels.chunked(cols).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEach { level ->
                    val color = when (level) {
                        1 -> accent.a2.copy(alpha = 0.30f)
                        2 -> accent.a3.copy(alpha = 0.55f)
                        3 -> accent.a4
                        else -> Color(0x0F3E2E20)
                    }
                    Box(
                        Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color)
                    )
                }
            }
        }
    }
}

/** 主色调切换器：6 套预设，常驻于设置页与大屏顶栏。 */
@Composable
fun AccentSwitcher(
    current: AccentId,
    onSelect: (AccentId) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.glassSurface(999.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("主色调", fontSize = 11.sp, fontWeight = FontWeight(660), color = DucklogTokens.Muted)
        AccentId.entries.forEach { id ->
            val selected = id == current
            Box(
                Modifier.size(26.dp)
                    .scale(if (selected) 1.14f else 1f)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            cn.feifeiduck.ducklog.theme.AccentPalette.getValue(id).let {
                                listOf(it.a1, it.a2, it.a3, it.a4)
                            }
                        )
                    )
                    .border(2.dp, Color.White, CircleShape)
                    .clickable { onSelect(id) },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White))
            }
        }
        Text(current.label, fontSize = 11.sp, fontWeight = FontWeight(700), color = LocalAccent.current.deep)
    }
}

/** Compact 形态：悬浮胶囊 Dock。 */
@Composable
fun FloatingDock(
    tabs: List<Pair<String, ImageVector>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    Row(
        modifier
            .height(64.dp)
            .fillMaxWidth(0.88f)
            .glassSurface(999.dp, elevated = true)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, (label, icon) ->
            val on = index == selected
            Column(
                Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (on) Brush.linearGradient(accent.activeGradient) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                    .clickable { onSelect(index) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(icon, null, tint = if (on) accent.deep else DucklogTokens.Faint, modifier = Modifier.size(20.dp))
                Text(label, fontSize = 9.5.sp, fontWeight = FontWeight(600), color = if (on) accent.deep else DucklogTokens.Faint)
            }
        }
    }
}

/** Expanded 形态：常驻导航 Rail（大屏与折叠屏展开态）。 */
@Composable
fun NavRail(
    tabs: List<Pair<String, ImageVector>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    Column(
        modifier.width(76.dp).background(Color(0x9EFFFFFF))
            .padding(vertical = 16.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(13.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFFFF9EE), accent.a2)))
                .border(1.dp, Color.White, RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center,
        ) { Text("D", color = accent.dark, fontWeight = FontWeight(800)) }
        Spacer(Modifier.height(8.dp))
        tabs.forEachIndexed { index, (label, icon) ->
            val on = index == selected
            Column(
                Modifier.size(52.dp).clip(RoundedCornerShape(16.dp))
                    .background(if (on) Brush.linearGradient(accent.activeGradient) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                    .clickable { onSelect(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(icon, null, tint = if (on) accent.deep else DucklogTokens.Faint, modifier = Modifier.size(18.dp))
                Text(label, fontSize = 9.sp, color = if (on) accent.deep else DucklogTokens.Faint)
            }
        }
    }
}

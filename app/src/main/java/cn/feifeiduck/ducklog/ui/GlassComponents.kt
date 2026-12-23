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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.navigationBarsPadding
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

/** 浅色通透极简扁平 Ymovie 品牌标识（随主色调动态联动）。 */
@Composable
fun YmovieLogo(
    size: Dp = 64.dp,
    corner: Dp = size * 0.28f,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFFFFFDF9), accent.soft2, accent.soft)
                )
            )
            .border(1.dp, Color(0xCCFFFFFF), RoundedCornerShape(corner)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(size * 0.17f)) {
            val w = this.size.width
            val h = this.size.height

            // 右上→左下 丝带（浅暖金/主色渐变）
            val rightRibbon = Path().apply {
                moveTo(w * 0.62f, h * 0.06f)
                lineTo(w * 0.88f, h * 0.06f)
                quadraticTo(w * 0.94f, h * 0.06f, w * 0.91f, h * 0.14f)
                lineTo(w * 0.44f, h * 0.92f)
                quadraticTo(w * 0.41f, h * 0.97f, w * 0.35f, h * 0.97f)
                lineTo(w * 0.19f, h * 0.97f)
                quadraticTo(w * 0.13f, h * 0.97f, w * 0.16f, h * 0.89f)
                lineTo(w * 0.56f, h * 0.11f)
                quadraticTo(w * 0.58f, h * 0.06f, w * 0.62f, h * 0.06f)
                close()
            }
            drawPath(
                path = rightRibbon,
                brush = Brush.linearGradient(
                    colors = listOf(accent.a2.copy(alpha = 0.90f), accent.a4.copy(alpha = 0.86f)),
                    start = Offset(w * 0.85f, 0f),
                    end = Offset(w * 0.2f, h),
                ),
            )

            // 左上→中下 丝带（通透暖珊瑚/主色）
            val leftRibbon = Path().apply {
                moveTo(w * 0.12f, h * 0.06f)
                lineTo(w * 0.36f, h * 0.06f)
                quadraticTo(w * 0.41f, h * 0.06f, w * 0.44f, h * 0.12f)
                lineTo(w * 0.64f, h * 0.50f)
                lineTo(w * 0.51f, h * 0.72f)
                quadraticTo(w * 0.48f, h * 0.77f, w * 0.44f, h * 0.71f)
                lineTo(w * 0.09f, h * 0.14f)
                quadraticTo(w * 0.06f, h * 0.06f, w * 0.12f, h * 0.06f)
                close()
            }
            drawPath(
                path = leftRibbon,
                brush = Brush.linearGradient(
                    colors = listOf(accent.a3.copy(alpha = 0.86f), accent.a4.copy(alpha = 0.82f)),
                    start = Offset(w * 0.1f, 0f),
                    end = Offset(w * 0.6f, h * 0.75f),
                ),
            )

            // 叠层通透播放三角（带镂空负空间）
            val playPrism = Path().apply {
                fillType = PathFillType.EvenOdd
                moveTo(w * 0.36f, h * 0.25f)
                quadraticTo(w * 0.36f, h * 0.18f, w * 0.43f, h * 0.22f)
                lineTo(w * 0.82f, h * 0.45f)
                quadraticTo(w * 0.88f, h * 0.49f, w * 0.82f, h * 0.53f)
                lineTo(w * 0.43f, h * 0.76f)
                quadraticTo(w * 0.36f, h * 0.80f, w * 0.36f, h * 0.73f)
                close()

                // 内部留白小播放键
                moveTo(w * 0.47f, h * 0.37f)
                lineTo(w * 0.68f, h * 0.49f)
                lineTo(w * 0.47f, h * 0.61f)
                close()
            }
            drawPath(
                path = playPrism,
                brush = Brush.linearGradient(
                    colors = listOf(accent.a3.copy(alpha = 0.78f), accent.blue.copy(alpha = 0.78f)),
                    start = Offset(w * 0.36f, h * 0.22f),
                    end = Offset(w * 0.86f, h * 0.65f),
                ),
            )
        }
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
            .navigationBarsPadding()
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
        YmovieLogo(size = 40.dp, corner = 13.dp)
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

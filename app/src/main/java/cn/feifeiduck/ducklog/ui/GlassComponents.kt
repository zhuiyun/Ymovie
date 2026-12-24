package cn.feifeiduck.ducklog.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.feifeiduck.ducklog.theme.AccentId
import cn.feifeiduck.ducklog.theme.DucklogMotion
import cn.feifeiduck.ducklog.theme.DucklogTokens
import cn.feifeiduck.ducklog.theme.LocalAccent
import cn.feifeiduck.ducklog.theme.glassSurface
import cn.feifeiduck.ducklog.theme.isReduceMotionEnabled

@Composable
fun AuroraBackground(modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    val drift = if (isReduceMotionEnabled()) null else rememberInfiniteTransition("aurora").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(DucklogMotion.AmbientDrift), RepeatMode.Reverse),
        label = "light",
    )
    Canvas(modifier.fillMaxSize().background(DucklogTokens.ScreenTop)) {
        val shift = (drift?.value ?: 0f) * 24.dp.toPx()
        fun light(color: Color, x: Float, y: Float, radius: Float) {
            val center = Offset(size.width * x + shift, size.height * y - shift)
            drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
        }
        light(accent.glow1.copy(alpha = 0.38f), 0.03f, 0f, 304.dp.toPx())
        light(accent.a2.copy(alpha = 0.27f), 0.97f, 0.25f, 255.dp.toPx())
        light(accent.glow2.copy(alpha = 0.23f), 0.8f, 0.98f, 312.dp.toPx())
    }
}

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
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    Box(
        modifier
            .heightIn(min = 50.dp)
            .scale(if (pressed) 0.96f else 1f)
            .alpha(if (enabled) 1f else 0.6f)
            .clip(RoundedCornerShape(DucklogTokens.RadiusButton))
            .background(Brush.linearGradient(accent.ctaGradient))
            .border(1.dp, Color.White, RoundedCornerShape(DucklogTokens.RadiusButton))
            .clickable(interactionSource = interactions, indication = null,
                enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = accent.dark, fontSize = 15.sp, fontWeight = FontWeight(640))
    }
}

@Composable
fun GlassChip(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.clip(CircleShape).background(Color(0xE6FFFFFF))
        .border(1.dp, Color.White, CircleShape).padding(horizontal = 11.dp, vertical = 6.dp),
        fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        maxLines = 1, overflow = TextOverflow.Ellipsis, color = LocalAccent.current.deep)
}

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
                        Modifier.weight(1f).height(13.dp).clip(RoundedCornerShape(3.dp)).background(color)
                    )
                }
            }
        }
    }
}

@Composable
fun AccentSwitcher(current: AccentId, onSelect: (AccentId) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.widthIn(max = 420.dp).fillMaxWidth().glassSurface(22.dp).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("主题色", color = DucklogTokens.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(current.label, color = LocalAccent.current.deep, fontSize = 13.sp)
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            AccentId.entries.forEach { id ->
                val palette = cn.feifeiduck.ducklog.theme.AccentPalette.getValue(id)
                val active = current == id
                Box(Modifier.weight(1f).height(48.dp).clip(CircleShape)
                    .selectable(selected = active, role = Role.RadioButton) { onSelect(id) }
                    .semantics { contentDescription = id.label }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(38.dp).border(1.5.dp, if (active) palette.deep else Color.Transparent, CircleShape)
                        .padding(3.dp).clip(CircleShape).background(Brush.linearGradient(palette.ctaGradient)),
                        contentAlignment = Alignment.Center) {
                        if (active) Icon(Icons.Outlined.Check, null, tint = palette.dark, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

/** 浅色通透极简扁平 Ymovie 品牌标识（随主色调动态联动）。 */
@Composable
fun YmovieLogo(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    corner: Dp = size * 0.28f,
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

@Composable
fun Segments(labels: List<String>, selected: Int, select: (Int) -> Unit, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    Row(modifier.fillMaxWidth().glassSurface(20.dp).padding(4.dp).selectableGroup()) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            val fill by animateColorAsState(if (active) accent.soft else Color.Transparent, label = "selection")
            Box(Modifier.weight(1f).heightIn(min = 42.dp).clip(RoundedCornerShape(16.dp)).background(fill)
                .selectable(active, role = Role.Tab) { select(index) }, contentAlignment = Alignment.Center) {
                Text(label, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 14.sp, color = if (active) accent.deep else DucklogTokens.Muted)
            }
        }
    }
}

@Composable
private fun TabButton(label: String, icon: ImageVector, active: Boolean, onSelect: () -> Unit,
    modifier: Modifier = Modifier, compact: Boolean = false) {
    val accent = LocalAccent.current
    val tint by animateColorAsState(if (active) accent.deep else DucklogTokens.Muted, tween(160), label = "tab color")
    val fill by animateColorAsState(if (active) accent.soft else Color.Transparent, tween(180), label = "tab fill")
    val shape = RoundedCornerShape(20.dp)
    Column(modifier.clip(shape).background(fill)
        .border(1.dp, if (active) accent.a3.copy(alpha = 0.6f) else Color.Transparent, shape)
        .selectable(active, role = Role.Tab, onClick = onSelect),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, if (compact) label else null, tint = tint, modifier = Modifier.size(22.dp))
        if (!compact) Text(label, fontSize = 11.sp, lineHeight = 16.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, color = tint, maxLines = 1)
    }
}

@Composable
fun FloatingDock(
    tabs: List<Pair<String, ImageVector>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.navigationBarsPadding().padding(horizontal = 16.dp).widthIn(max = 440.dp).fillMaxWidth()) {
        val compact = maxHeight < 440.dp
        Row(Modifier.fillMaxWidth().glassSurface(34.dp, elevated = true)
            .background(Color(0x9EFFFFFF)).padding(6.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { index, (label, icon) ->
                TabButton(label, icon, selected == index, { onSelect(index) },
                    Modifier.weight(1f).height(if (compact) 48.dp else 54.dp), compact)
            }
        }
    }
}

@Composable
fun NavRail(
    tabs: List<Pair<String, ImageVector>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.width(80.dp).fillMaxHeight().background(Color(0x99FFFFFF))
        .statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())
        .padding(vertical = 18.dp, horizontal = 9.dp).selectableGroup(),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        YmovieLogo(size = 40.dp, corner = 13.dp)
        Spacer(Modifier.height(12.dp))
        tabs.forEachIndexed { index, (label, icon) ->
            TabButton(label, icon, selected == index, { onSelect(index) }, Modifier.size(60.dp))
        }
    }
}

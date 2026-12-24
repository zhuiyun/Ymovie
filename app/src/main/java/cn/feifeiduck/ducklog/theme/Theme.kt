package cn.feifeiduck.ducklog.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

object DucklogTokens {
    val Canvas = Color(0xFFF6EFE4)
    val ScreenTop = Color(0xFFFDF7EE)
    val ScreenMid = Color(0xFFFBF0E6)
    val ScreenBottom = Color(0xFFFFF3EE)
    val Ink = Color(0xFF2B2016)
    val Muted = Color(0xFF625951)
    val Faint = Color(0xFF746960)
    val Error = Color(0xFFAC3610)
    val Live = Color(0xFF0D8A60)
    val LiveDot = Color(0xFF22C58B)
    val White = Color(0xFFFFFFFF)
    val GlassShadow = Color(0x218C6946)
    val GlassOutline = Color(0x1AA07D5A)

    val RadiusCard = 26.dp
    val RadiusSheet = 28.dp
    val RadiusHero = 30.dp
    val RadiusRow = 18.dp
    val RadiusPoster = 18.dp
    val RadiusButton = 16.dp

    val Typography = Typography(
        displayLarge = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight(760)),
        titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight(680)),
        titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight(680)),
        bodyLarge = TextStyle(fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight(560)),
        bodyMedium = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp, fontWeight = FontWeight(560)),
        labelLarge = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight(600)),
        labelSmall = TextStyle(fontSize = 9.5.sp, lineHeight = 13.sp, fontWeight = FontWeight(600)),
    )
}

@Composable
fun ducklogColorScheme(accent: AccentColors): ColorScheme = lightColorScheme(
    primary = accent.deep,
    onPrimary = Color.White,
    primaryContainer = accent.a1,
    onPrimaryContainer = accent.dark,
    secondary = accent.deep,
    onSecondary = Color.White,
    secondaryContainer = accent.a2,
    onSecondaryContainer = accent.dark,
    tertiary = accent.a4,
    onTertiary = accent.dark,
    tertiaryContainer = accent.soft,
    onTertiaryContainer = accent.dark,
    background = DucklogTokens.Canvas,
    onBackground = DucklogTokens.Ink,
    surface = DucklogTokens.ScreenTop,
    onSurface = DucklogTokens.Ink,
    surfaceVariant = DucklogTokens.ScreenMid,
    onSurfaceVariant = DucklogTokens.Muted,
    surfaceTint = accent.a3,
    outline = DucklogTokens.GlassOutline,
    outlineVariant = DucklogTokens.GlassOutline,
    error = DucklogTokens.Error,
    onError = Color.White,
    errorContainer = Color(0xFFFFE8DE),
    onErrorContainer = DucklogTokens.Error,
    inverseSurface = DucklogTokens.Ink,
    inverseOnSurface = DucklogTokens.ScreenTop,
    inversePrimary = accent.a2,
    scrim = Color(0x521E1610),
)

/**
 * 全局主题入口：主色调通过 DataStore 持久化，切换时以 spring 平滑过渡。
 * 支持系统「减少动态效果」——关闭所有装饰性动画。
 */
@Composable
fun DucklogTheme(
    accentId: AccentId,
    content: @Composable () -> Unit,
) {
    val target = AccentPalette.getValue(accentId)
    val animated = animateAccentColors(target)
    ProvideAccent(animated) {
        MaterialTheme(
            colorScheme = ducklogColorScheme(animated),
            typography = DucklogTokens.Typography,
            content = content,
        )
    }
}

/** 记住当前主色调与切换动作，DataStore 持久化。 */
@Composable
fun rememberAccentState(): Pair<AccentId, (AccentId) -> Unit> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var accentId by remember { mutableStateOf(AccentId.CHAMPAGNE) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        accentId = context.accentDataStore.accentId()
    }
    val setAccent: (AccentId) -> Unit = { id ->
        accentId = id
        scope.launch { context.accentDataStore.setAccent(id) }
    }
    return accentId to setAccent
}

/**
 * 液态玻璃材质：高透白渐变 + 纯白内描边 + 斜向镜面高光 + 暖灰柔和阴影。
 * API 31+ 可对底层背景图层启用 RenderEffect 模糊（见 GlassLayer）。
 */
fun Modifier.glassSurface(
    corner: Dp = DucklogTokens.RadiusCard,
    elevated: Boolean = false,
): Modifier = this.then(
    Modifier
        .graphicsLayer {
            clip = true
            shape = RoundedCornerShape(corner)
            ambientShadowColor = DucklogTokens.GlassShadow
            spotShadowColor = DucklogTokens.GlassShadow
            shadowElevation = if (elevated) 10.dp.toPx() else 3.dp.toPx()
        }
        .drawBehind {
            val w = size.width
            val h = size.height
            val radius = corner.toPx()
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xDBFFFFFF),
                        Color(0x80FFFBFA),
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h),
                ),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
            )
            // 斜向镜面高光
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xD1FFFFFF),
                        Color(0x1AFFFFFF),
                        Color.Transparent,
                        Color(0x3DFFF8EE),
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w * 0.85f, h),
                ),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
            )
            // 纯白内高光描边
            drawRoundRect(
                color = Color.White,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
                style = Stroke(width = 1.2.dp.toPx()),
            )
        }
)

/** 真实背景模糊层：在 API 31+ 对传入的背景内容应用 RenderEffect 模糊。 */
@Composable
fun GlassLayer(
    modifier: Modifier = Modifier,
    radius: Dp = 28.dp,
    background: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(modifier) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = android.graphics.RenderEffect
                            .createBlurEffect(
                                radius.toPx(),
                                radius.toPx(),
                                android.graphics.Shader.TileMode.CLAMP,
                            )
                            .asComposeRenderEffect()
                    }
            ) { background() }
        } else {
            background()
        }
        content()
    }
}

package cn.feifeiduck.ducklog.theme

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.firstOrNull

val Context.accentDataStore: DataStore<Preferences> by preferencesDataStore("ducklog_appearance")

private val ACCENT_KEY = stringPreferencesKey("accent_id")

/** 6 套主色调：玻璃基底保持浅色通透，仅强调色与极光联动。 */
enum class AccentId(val label: String, val swatch: Color) {
    CHAMPAGNE("香槟金", Color(0xFFFFB476)),
    GLACIER("冰海蓝", Color(0xFF7CC4F5)),
    MINT("薄荷绿", Color(0xFF74D7B4)),
    ROSE("樱雾粉", Color(0xFFFF9FBB)),
    IRIS("暮光紫", Color(0xFFB89CFA)),
    TEAL("青瓷绿", Color(0xFF77D5CF));

    companion object {
        fun fromKey(key: String?): AccentId =
            entries.firstOrNull { it.name == key } ?: CHAMPAGNE
    }
}

data class AccentColors(
    val a1: Color,
    val a2: Color,
    val a3: Color,
    val a4: Color,
    val deep: Color,
    val dark: Color,
    val soft: Color,
    val soft2: Color,
    val glow1: Color,
    val glow2: Color,
    val blue: Color,
) {
    /** 主 CTA 香槟金 / 主题渐变 */
    val ctaGradient: List<Color> get() = listOf(a1, a2, a3, a4)
    /** 玻璃高亮激活渐变 */
    val activeGradient: List<Color> get() = listOf(soft2, soft)
    /** 进度条渐变 */
    val progressGradient: List<Color> get() = listOf(a1, a3, a4)
}

val AccentPalette = mapOf(
    AccentId.CHAMPAGNE to AccentColors(
        Color(0xFFFFF3DA), Color(0xFFFFD99B), Color(0xFFFFB476), Color(0xFFFF9E6E),
        Color(0xFF8A5A20), Color(0xFF3A2410), Color(0xFFFFEEDA), Color(0xFFFFFAF2),
        Color(0xFFFFC08A), Color(0xFFBFE9FF), Color(0xFF6FC8F5),
    ),
    AccentId.GLACIER to AccentColors(
        Color(0xFFE8F7FF), Color(0xFFB8E3FF), Color(0xFF7CC4F5), Color(0xFF4EA4E8),
        Color(0xFF1C6EA4), Color(0xFF103A58), Color(0xFFE3F3FF), Color(0xFFF4FBFF),
        Color(0xFF9ED8FF), Color(0xFFD9D0FF), Color(0xFF5AA8F0),
    ),
    AccentId.MINT to AccentColors(
        Color(0xFFE8FBF3), Color(0xFFB7F0D9), Color(0xFF74D7B4), Color(0xFF48C39A),
        Color(0xFF187A5C), Color(0xFF0F4233), Color(0xFFE2F8EE), Color(0xFFF3FDF8),
        Color(0xFF9CE8CB), Color(0xFFCFE9FF), Color(0xFF5AA8F0),
    ),
    AccentId.ROSE to AccentColors(
        Color(0xFFFFF0F5), Color(0xFFFFD0E0), Color(0xFFFF9FBB), Color(0xFFF4779B),
        Color(0xFFA63D62), Color(0xFF5C1F36), Color(0xFFFFE8F0), Color(0xFFFFF6FA),
        Color(0xFFFFB8CF), Color(0xFFD9D0FF), Color(0xFF6FC8F5),
    ),
    AccentId.IRIS to AccentColors(
        Color(0xFFF3EEFF), Color(0xFFD9C8FF), Color(0xFFB89CFA), Color(0xFF9A78EC),
        Color(0xFF6343A8), Color(0xFF342263), Color(0xFFECE3FF), Color(0xFFF8F4FF),
        Color(0xFFC9B0FF), Color(0xFFBFE9FF), Color(0xFF6FC8F5),
    ),
    AccentId.TEAL to AccentColors(
        Color(0xFFE6FAF8), Color(0xFFB3ECE8), Color(0xFF77D5CF), Color(0xFF4BB8B2),
        Color(0xFF187A75), Color(0xFF0F4643), Color(0xFFDFF6F3), Color(0xFFF2FCFB),
        Color(0xFF9AE3DD), Color(0xFFCFE9FF), Color(0xFF5AA8F0),
    ),
)

val LocalAccent = compositionLocalOf { AccentPalette.getValue(AccentId.CHAMPAGNE) }

/** 切换主色调时全 App 颜色以 spring 平滑过渡（350ms 物理感）。 */
@Composable
fun animateAccentColors(target: AccentColors): AccentColors {
    val spec = spring<Color>(dampingRatio = 0.82f, stiffness = 380f)
    @Composable fun anim(value: Color): State<Color> = animateColorAsState(value, spec)
    val a1 by anim(target.a1)
    val a2 by anim(target.a2)
    val a3 by anim(target.a3)
    val a4 by anim(target.a4)
    val deep by anim(target.deep)
    val dark by anim(target.dark)
    val soft by anim(target.soft)
    val soft2 by anim(target.soft2)
    val glow1 by anim(target.glow1)
    val glow2 by anim(target.glow2)
    val blue by anim(target.blue)
    return AccentColors(a1, a2, a3, a4, deep, dark, soft, soft2, glow1, glow2, blue)
}

suspend fun DataStore<Preferences>.setAccent(id: AccentId) {
    edit { it[ACCENT_KEY] = id.name }
}

suspend fun DataStore<Preferences>.accentId(): AccentId =
    data.firstOrNull()?.let { AccentId.fromKey(it[ACCENT_KEY]) } ?: AccentId.CHAMPAGNE

/** 提供 LocalAccent 的便捷封装。 */
@Composable
fun provideAccent(colors: AccentColors, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAccent provides colors, content = content)
}

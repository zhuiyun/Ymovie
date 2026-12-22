package cn.feifeiduck.ducklog.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset

/** 与组件规范一致的动效参数；系统「减少动态效果」开启时自动降级。 */
object DucklogMotion {
    val DockSpring = spring<IntOffset>(dampingRatio = 0.82f, stiffness = 380f)
    val SheetSpring = spring<IntOffset>(dampingRatio = 0.86f, stiffness = 320f)
    val PressSpec = tween<Float>(durationMillis = 150)
    val PageEnter = tween<Float>(durationMillis = 240)
    val Toast = tween<Float>(durationMillis = 220)
    val AmbientDrift = 18_000
    val Shimmer = 7_000
    val LivePulse = 1_900
    val Floaty = 6_000
    val Ripple = 5_000
    val ProgressFlow = 2_400

    fun <T> springSpec(): FiniteAnimationSpec<T> =
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 380f)
}

@Composable
fun isReduceMotionEnabled(): Boolean {
    val ctx = LocalContext.current
    return android.provider.Settings.Global.getFloat(
        ctx.contentResolver,
        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
}

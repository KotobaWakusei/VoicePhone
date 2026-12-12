package dev.ygkali.vocalchat.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * VocalChat 统一动效语言：曲线与时长集中在此，页面切换、按压缩放、列表进场共用一套节奏。
 * public 供全 app 复用；命名避开 androidx 的同名顶层函数（如 tween/spring）。
 */
object Motion {
    /** 标准时长（ms）：淡入淡出、页面位移等普通过渡。 */
    const val DURATION_STANDARD = 240

    /** 列表进场：相邻档位的延迟步长（ms）。 */
    const val STAGGER_STEP_MS = 40L

    /** 列表进场：延迟上限（ms），避免长列表末项等太久。 */
    const val STAGGER_MAX_MS = 400L

    /** 标准补间（Float）：fadeIn/fadeOut、透明度、缩放等用。 */
    val standardTween = tween<Float>(DURATION_STANDARD, easing = FastOutSlowInEasing)

    /** 标准补间（IntOffset）：slideInHorizontally/slideOutHorizontally 等 int 位移动画用。 */
    val standardTweenOffset = tween<IntOffset>(DURATION_STANDARD, easing = FastOutSlowInEasing)

    /** 按压缩放的弹性曲线：回弹利落不拖沓。 */
    val pressSpring = spring<Float>(dampingRatio = 0.8f, stiffness = 380f)

    /** 列表项进场的错峰延迟：同排（columnCount 每排项数）共享一档，封顶 [STAGGER_MAX_MS]。 */
    fun staggerDelayMs(index: Int, columnCount: Int = 1): Long =
        ((index.toLong() / columnCount.coerceAtLeast(1)) * STAGGER_STEP_MS).coerceAtMost(STAGGER_MAX_MS)
}

/**
 * 按压缩放反馈：按下缩到 [pressedScale]，松手以 spring 弹回。
 * 默认自建 InteractionSource；控件已持有 interactionSource 时（如自定义 Button）传入同一个，
 * 避免出现两套按下状态。
 */
@Composable
fun Modifier.pressScale(
    pressedScale: Float = 0.97f,
    interactionSource: MutableInteractionSource? = null,
): Modifier {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = Motion.pressSpring,
        label = "pressScale",
    )
    // 在绘制层读状态：缩放变化不触发重组，直接走重绘。
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * 列表项进场：淡入 + 上滑 24dp，按 [index]（columnCount 为每排项数，同排共享延迟）错峰。
 * 只在首次进入时播放（rememberSaveable 标志，转屏与返回不重播）。
 */
@Composable
fun Modifier.staggerIn(index: Int, columnCount: Int = 1): Modifier {
    var played by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!played) {
            delay(Motion.staggerDelayMs(index, columnCount))
            progress.animateTo(1f, Motion.standardTween)
            played = true
        }
    }
    // 绘制层读取 Animatable 状态，逐帧位移不经过重组。
    return graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * 24.dp.toPx()
    }
}

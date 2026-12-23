package com.kingzcheung.xime.ui.menubar

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt

// 松手后自动到底/归位的弹簧（12-20 他）：不再用固定时长 + 前重后轻的缓动——
// 那样左滑过阈值松手，前一两帧冲掉大半、后面拖着慢慢挪；右滑归位时手指还带着速度，
// 动画却从 0 速重新起步，前几帧像被按停。改成临界阻尼弹簧并从松手速度接着走：
// 起步速度与剩余距离一起决定时长，单调减速到端点；阻尼比 1 不冲过头（露出三键处不会多露一截）。
private const val CLIPBOARD_SWIPE_STIFFNESS = 480f
private val ClipboardSwipeSettleSpec = spring<Float>(
    dampingRatio = 1f,
    stiffness = CLIPBOARD_SWIPE_STIFFNESS,
    visibilityThreshold = 0.5f,
)

/**
 * 一条剪贴板卡片的横向位移与归位动画（12-23 从 ClipboardBoardView 收出来，见精简方案 C-4）。
 * 拖动时直接写 [swipeX]（绘制阶段读，不触发重组）；松手后由 [settleTo] 用临界阻尼弹簧收敛到目标。
 */
@Stable
internal class ClipboardCardSwipeState {
    var swipeX by mutableFloatStateOf(0f)
        private set

    private var settleJob: Job? = null
    private var settleTarget: Float? = null

    /** 手指接管：掐掉还没跑完的动画与目标，保证同一时刻只有一个写者。 */
    fun dragTo(x: Float) {
        settleJob?.cancel()
        settleJob = null
        settleTarget = null
        swipeX = x
    }

    /**
     * 收敛到 [target]。同一个目标已经在跑就不再重启（否则带初速度的动画会被 LaunchedEffect 掐掉重开、速度清零）。
     * [releaseVelocity] 是松手瞬间手指的横向速度（px/s）：朝目标方向的接上，掉头的不接；
     * 朝目标速度上限取 omega*|剩余距离|，临界阻尼下超过它会冲过端点再弹回来，所以封顶。
     */
    fun settleTo(target: Float, scope: CoroutineScope, releaseVelocity: Float = 0f) {
        if (settleJob?.isActive == true && settleTarget == target) return
        settleTarget = target
        settleJob?.cancel()
        val from = swipeX
        val delta = target - from
        if (delta == 0f) { settleJob = null; return }
        val direction = sign(delta)
        val maxStartSpeed = sqrt(CLIPBOARD_SWIPE_STIFFNESS) * abs(delta)
        val startVelocity = direction * (releaseVelocity * direction).coerceIn(0f, maxStartSpeed)
        settleJob = scope.launch {
            animate(from, target, initialVelocity = startVelocity,
                animationSpec = ClipboardSwipeSettleSpec) { value, _ -> swipeX = value }
        }
    }
}

@Composable
internal fun rememberClipboardCardSwipeState(key: Any?): ClipboardCardSwipeState =
    remember(key) { ClipboardCardSwipeState() }

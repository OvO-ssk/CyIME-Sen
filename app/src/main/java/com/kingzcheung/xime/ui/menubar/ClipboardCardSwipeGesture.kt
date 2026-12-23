package com.kingzcheung.xime.ui.menubar

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.ui.composed
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.abs

/**
 * 文字条左右滑：右滑收藏到收藏分组并自动缩回，左滑拉出右侧三个快捷键。
 * 只吞掉已判定为横向的手势，纵向滚动和面板收起照旧由父级处理。
 *
 * 用户 12-06 反馈「左右拖动仍然抽搐」，这里改掉两处会看到跳变的写法：
 * 1) 位移按「按下点到当前点的绝对距离」算，不再逐帧累加增量——中间有一帧事件被别的处理器
 *    吃掉、或少了几个事件时，累加值会和手指位置错开，回拖时就会先「追」一段再跟上；
 * 2) 判定横滑时容忍一点纵向偏移（|dx| 只要达到 |dy| 的 0.7 倍），并且一旦判定为横滑就不再
 *    因为别的处理器消费事件而中途放弃；真要放弃（第二根指头、父级抢先滚动）就用 onCollapse()
 *    把偏移送回 0，绝不留半拉子偏移——留着的话下一次触摸会从那个偏移「咔」地跳过去。
 */
internal fun Modifier.clipboardCardSwipe(
    enabled: Boolean,
    revealWidthPx: Float,
    /** 右滑多少像素算收藏：比左滑的拉出距离更短，指头点一下就能改收藏状态。 */
    favoriteThresholdPx: Float,
    /** 左滑多少像素算拉出三个快捷键（不必拖到底）。 */
    revealThresholdPx: Float,
    startOffset: () -> Float,
    onOffsetChange: (Float) -> Unit,
    onDraggingChange: (Boolean) -> Unit,
    /** 松手瞬间卡片横向速度 px/s：自动到底/归位按它接着走，避免松手时速度从手指速度突变到 0（12-20 他：速度不均匀发顿）。 */
    onReveal: (velocity: Float) -> Unit,
    onFavorite: () -> Unit,
    onCollapse: (velocity: Float) -> Unit,
    /**
     * 已经拉出三个快捷键后，点在露出来的那一条上的回调，参数是这一条里的相对位置
     * （0 = 最左那个键，1 = 最右那个键）。
     *
     * 卡片位移是画的时候平移的，布局位置没变，所以「置顶 / 分词 / 删除」三个按钮虽然看得见，
     * 摸到的仍然是卡片本身（以及卡片右边那个展开功能条2 的 (ˇ)）——用户 12-06 反馈三个键
     * 「无实际效果」，而且删除键正好和 (ˇ) 重合。这里在抬手时按露出来的条带自己判一次，
     * 判中就消费掉这次点击，卡片和 (ˇ) 都不会再收到。
     */
    onStripTap: (Float) -> Unit = {},
): Modifier = composed {
    // pointerInput 里捕获的是首帧的 lambda：三个键的动作会随记录变（置顶/取消置顶），
    // 用 rememberUpdatedState 保证读到的是最新的那一份。
    val stripTap by androidx.compose.runtime.rememberUpdatedState(onStripTap)
    if (!enabled || revealWidthPx <= 0f) this else pointerInput(revealWidthPx, favoriteThresholdPx, revealThresholdPx) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val base = startOffset()
            // 从按下就开始攒采样：很短的快划在越过触摸阈值后可能只剩一两个移动事件，只记那些算不出速度。
            val velocityTracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
            val slop = viewConfiguration.touchSlop
            var dragging = false
            // 已经判定为横滑后就不再理会「事件被消费」：那一刻控制权已经在我们手上。
            var owned = false
            var finished = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.id != down.id && it.pressed }) break
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed && !owned) break
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    val totalX = change.position.x - down.position.x
                    val totalY = change.position.y - down.position.y
                    if (!owned) {
                        // 还没判方向就抬手：这是点击，交回 clickable。必须先判抬手再等 Final，
                        // 否则抬手后没有下一个事件，协程会挂在这里吞掉后面的手势。
                        if (!change.pressed) {
                            // 已经拉出三个键时，露出来的那一条自己接管点击（见 onStripTap）。
                            if (base < 0f) {
                                val start = size.width - revealWidthPx
                                val x = change.position.x
                                if (x >= start) {
                                    stripTap(((x - start) / revealWidthPx).coerceIn(0f, .9999f))
                                    change.consume()
                                }
                            }
                            break
                        }
                        if (abs(totalX) <= slop && abs(totalY) <= slop) {
                            // 还没过触摸阈值：让父级（列表滚动、面板收起）先表态。
                            val final = awaitPointerEvent(PointerEventPass.Final)
                                .changes.firstOrNull { it.id == down.id }
                            if (final == null || final.isConsumed) break
                            continue
                        }
                        // 纵向占优就整条手势交给父级，这一条不再介入。
                        if (abs(totalX) < abs(totalY) * .7f) break
                        owned = true
                        dragging = true
                        onDraggingChange(true)
                    }
                    onOffsetChange((base + totalX).coerceIn(-revealWidthPx, revealWidthPx))
                    change.consume()
                    if (!change.pressed) {
                        finished = true
                        dragging = false
                        onDraggingChange(false)
                        val releaseVelocity = velocityTracker.calculateVelocity().x
                        when {
                            totalX < -revealThresholdPx -> onReveal(releaseVelocity)
                            // 已经拉出三个键的条目往右划，意思就是收回去，别再触发收藏。
                            base < 0f && totalX > 0f -> onCollapse(releaseVelocity)
                            totalX > favoriteThresholdPx -> onFavorite()
                            else -> onCollapse(releaseVelocity)
                        }
                        break
                    }
                }
            } finally {
                // 半路被打断：把还露在外面的偏移收回去，别让它停在那里等下一次触摸跳变。
                if (dragging) onDraggingChange(false)
                if (owned && !finished) onCollapse(0f)
            }
        }
    }
}

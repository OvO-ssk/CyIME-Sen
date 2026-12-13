package com.kingzcheung.xime.ui.keyboard

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

internal class KeyboardPanelRevealState(
    val visibility: MutableTransitionState<Boolean>,
    val progress: State<Float>,
) {
    var boundsInWindow by mutableStateOf(Rect.Zero)
}

/** [instant] swaps a keyboard page in one frame: no curtain, and no touch shield while it moves. */
@Composable
internal fun rememberKeyboardPanelRevealState(
    visible: Boolean,
    visibility: MutableTransitionState<Boolean> = remember { MutableTransitionState(false) },
    instant: Boolean = false,
): KeyboardPanelRevealState {
    visibility.targetState = visible
    val transition = updateTransition(visibility, label = "keyboard-panel")
    val progress = transition.animateFloat(
        transitionSpec = { if (instant) snap() else keyboardPanelMotion(targetState) }, label = "downward-reveal",
    ) { if (it) 1f else 0f }
    // snap() 也要等到下一个动画帧才把值落到位：打开剪贴板这一帧面板还被裁成 0 高，
    // 而窗口已经先长到 47% 了，看到的就是一块空白/黑框（用户 12-06）。瞬间换页直接报 1。
    // 收起同理，必须同一帧报 0：还留着 1 的话，剪贴板会在已经缩回键盘高度的窗口里被压扁一帧
    // 才消失，看到的就是「剪贴板压缩到键盘原高度」的画面（用户 12-06）。
    val shown = remember(progress, instant, visible) {
        object : State<Float> {
            override val value: Float get() = if (instant) (if (visible) 1f else 0f) else progress.value
        }
    }
    return remember(visibility, shown) { KeyboardPanelRevealState(visibility, shown) }
}

/** Reveal inside an already measured slot: never resize the IME window or reflow its keys. */
@Composable
internal fun KeyboardPanelReveal(
    visible: Boolean,
    modifier: Modifier = Modifier,
    visibility: MutableTransitionState<Boolean> = remember { MutableTransitionState(false) },
    revealState: KeyboardPanelRevealState? = null,
    /** 手柄焦点的层（见 GamepadFocus.kt）：面板开着时只在它里面走；正在收起时不算，焦点回到键盘。 */
    gamepadLayer: Int = 1,
    content: @Composable () -> Unit,
) {
    val state = revealState ?: rememberKeyboardPanelRevealState(visible, visibility)
    val active = state.visibility
    if (!active.isIdle || active.currentState || active.targetState) {
        // Opening blocks the entire slot, including the not-yet-revealed area. Closing gives the
        // uncovered keys back at once: the curtain only takes touches where it is still drawn,
        // so typing right after closing a panel is never eaten by the closing animation.
        val closing = !active.targetState
        Box(modifier.then(if (closing) Modifier.graphicsLayer {
            clip = true
            shape = PanelCurtainShape(state.progress.value)
        } else Modifier)) {
            // A sibling shield avoids merging the candidate list into a single clickable node.
            Box(Modifier.matchParentSize().clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
            ) {})
            Box(Modifier.fillMaxSize().onGloballyPositioned {
                state.boundsInWindow = Rect(it.positionInWindow(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
            }.drawWithContent {
                clipRect(bottom = size.height * state.progress.value) { this@drawWithContent.drawContent() }
            }.graphicsLayer {
                val p = state.progress.value.coerceIn(0f, 1f)
                alpha = if (closing) p else (0.5f + 0.5f * p)
                translationY = -(1f - p) * 10.dp.toPx()
            }) {
                if (!closing) {
                    val layerToken = remember { Any() }
                    androidx.compose.runtime.DisposableEffect(layerToken, gamepadLayer) {
                        GamepadFocus.openLayer(layerToken, gamepadLayer)
                        onDispose { GamepadFocus.closeLayer(layerToken) }
                    }
                }
                androidx.compose.runtime.CompositionLocalProvider(LocalGamepadLayer provides if (closing) -1 else gamepadLayer) {
                    content()
                }
            }
            if (!active.isIdle) {
                // Invisible candidates must not be selectable while the curtain is moving.
                Box(Modifier.matchParentSize().clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null,
                ) {})
            }
        }
    }
}

/** The still-covered top part of a closing panel: its drawing and its touch area. */
private data class PanelCurtainShape(val fraction: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, 0f, size.width, size.height * fraction.coerceIn(0f, 1f)))
}

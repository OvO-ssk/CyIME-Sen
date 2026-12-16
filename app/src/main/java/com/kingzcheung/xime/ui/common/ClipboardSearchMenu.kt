package com.kingzcheung.xime.ui.common

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.PopupPositionProvider
import com.kingzcheung.xime.clipboard.ClipboardLinkChoices
import com.kingzcheung.xime.util.WebSearch

/** 一段剪贴板文字里识别到的可执行目标：链接、号码（都没有时点搜索直接去浏览器搜）。 */
internal data class ClipboardSearchTargets(val link: String?, val phone: String?)

internal fun clipboardSearchTargets(text: String): ClipboardSearchTargets =
    ClipboardSearchTargets(
        link = ClipboardLinkChoices.firstLink(text),
        phone = ClipboardLinkChoices.numberChoices(text).firstOrNull(),
    )

/**
 * 剪贴板「搜索」按钮的状态（候选栏胶囊和剪贴板功能条2 共用）：点一下先看这段文字里有没有链接/号码，
 * 没有就直接去浏览器搜（用户 12-16：默认跳转浏览器搜索）；识别到了就弹二级菜单
 * （搜索 / 打开链接 / 拨号，号码填进拨号界面不直接呼出）。
 */
@Stable
internal class ClipboardSearchMenuState {
    var text by mutableStateOf("")
        private set
    var open by mutableStateOf(false)
        private set

    fun onClick(context: Context, text: String) {
        this.text = text
        val targets = clipboardSearchTargets(text)
        if (targets.link == null && targets.phone == null) {
            open = false
            WebSearch.launch(context, text)
        } else {
            open = true
        }
    }

    fun dismiss() {
        open = false
    }
}

/** 二级菜单贴着按钮正下方；下面放不下就翻到按钮上方。 */
private class SearchMenuPosition : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = (anchorBounds.center.x - popupContentSize.width / 2)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val below = anchorBounds.bottom
        val y = if (below + popupContentSize.height <= windowSize.height) below
        else (anchorBounds.top - popupContentSize.height).coerceAtLeast(0)
        return IntOffset(x, y)
    }
}

/** 搜索按钮的二级菜单：放在按钮的 Composable 里面，菜单就贴着这个按钮弹。 */
@Composable
internal fun ClipboardSearchMenu(state: ClipboardSearchMenuState) {
    if (!state.open) return
    val context = LocalContext.current
    val density = LocalDensity.current
    val text = state.text
    val targets = remember(text) { clipboardSearchTargets(text) }
    val position = remember { SearchMenuPosition() }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = { state.dismiss() },
        properties = PopupProperties(focusable = false, dismissOnBackPress = true,
            dismissOnClickOutside = true, clippingEnabled = false),
    ) {
        CompositionLocalProvider(LocalDensity provides density) {
            Surface(
                shape = CompactMenuStyle.Shape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 0.dp,
                shadowElevation = CompactMenuStyle.Elevation,
            ) {
                Column(Modifier.width(IntrinsicSize.Max)) {
                    CompactMenuRow("搜索", {
                        state.dismiss()
                        WebSearch.launch(context, text)
                    }, icon = Icons.Default.Search)
                    targets.link?.let { link ->
                        CompactMenuRow("打开链接", {
                            state.dismiss()
                            WebSearch.openLink(context, link)
                        }, icon = Icons.Default.Link)
                    }
                    targets.phone?.let { phone ->
                        CompactMenuRow("拨号", {
                            state.dismiss()
                            WebSearch.dial(context, phone)
                        }, icon = Icons.Default.Phone)
                    }
                }
            }
        }
    }
}

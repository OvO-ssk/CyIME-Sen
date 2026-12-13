package com.kingzcheung.xime.ui.menubar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.clipboard.ClipboardItem
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 长按卡片现在是「进入多选并选中这一条」（用户 12-05），不再是弹出带高亮框的菜单：
 * 原来那条 `clipboard-item-menu-highlight` 的用例随旧菜单一起作废（主源码里已没有这个 tag）。
 * 这里只留真正还有价值的一条——删掉一条固定内容时，下面的历史不许跳动。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w800dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClipboardLongPressTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    // Pins are old records; recent history is newer, so an unpinned pin would sort to the bottom.
    private val records = mutableStateOf(
        (1L..4L).map { ClipboardItem(it, "固定内容 $it", timestamp = 5 - it, isPinned = true) } +
            (11L..40L).map { ClipboardItem(it, "最近记录 $it", timestamp = 1000 - it) })
    private val pins = mutableStateOf((1L..4L).mapTo(mutableSetOf()) { "text:$it" } as Set<String>)

    private fun show(width: Int = 360, height: Int = 300) = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(1f),
            LocalKeyboardInputPreferences provides KeyboardInputPreferences()) {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.requiredSize(width.dp, height.dp)) {
                    ClipboardBoardView(records.value, emptyList(), false, false, pins.value, false, null,
                        onBack = {}, onQuickSend = {}, onSelectText = {}, onSelectImage = {},
                        onSplit = { _, _ -> }, onAddQuick = {}, onPinsChange = { pins.value = it },
                        // The database delete lands later, as on the device.
                        onRemove = {},
                        onPhotoAccess = {}, onPick = {}, onSystemPaste = {}, onShare = { _, _ -> },
                        onPullRemote = null)
                }
            }
        }
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    // 旧版长按菜单里的高亮框（clipboard-item-menu-highlight）已随菜单去掉，这条用例不再成立；
    // 保留文字留着记录原因，别照着旧 tag 再写一遍。
    // @Test fun highlightIsExactlyThePressedCard() { … }

    @Test fun deletingAPinDoesNotScrollTheBoard() {
        show()
        rule.waitForIdle()
        // 长按＝多选并选中这一条（用户 12-05）。多选时固定区是展开的（要能一起勾），
        // 删掉一条会让下面的内容整体上移一行——这是列表内容变短，不是「滚动跑掉」。
        // 所以这里只证两点：只删了这一条，并且删完还停在同一段（第一条历史仍在屏幕上）。
        rule.onNodeWithTag("clipboard-card:text:1").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag("clipboard-selected-count").assertExists()
        // 只勾一条时删除不再弹确认（用户 12-10），点了就删。
        rule.onNodeWithTag("clipboard-delete-selected").performClick()
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        rule.onAllNodesWithTag("clipboard-card:text:1").assertCountEquals(0)
        rule.onNodeWithTag("clipboard-card:text:2").assertExists()
        rule.onNodeWithTag("clipboard-card:text:11").assertIsDisplayed()
        // The database delete arrives afterwards: still the same place in the list.
        records.value = records.value.filterNot { it.id == 1L }
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        rule.onNodeWithTag("clipboard-card:text:2").assertExists()
        rule.onNodeWithTag("clipboard-card:text:11").assertIsDisplayed()
    }
}

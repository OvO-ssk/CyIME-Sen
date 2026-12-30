package com.kingzcheung.xime.ui.render

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.ui.keyboard.CandidateBarVisuals
import com.kingzcheung.xime.ui.keyboard.PreeditLabel
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 调「气泡大小」时整个气泡要一起缩（12-30 他：合并 1.16.14 后只有气泡里的拼音变小，气泡本身不动）。
 * 量 `candidate-preedit` 这个节点的实际大小：一半大小下高、宽都得跟着下来（圆角和内边距量不出来，靠实现一起乘）。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w640dp-h400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreeditBubbleSizeTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun smallerBubbleShrinksTheWholeSurfaceNotJustTheText() {
        val visuals = CandidateBarVisuals(Color.Transparent, Color(0xFF222222), Color.Gray)
        rule.setContent {
            Column {
                // 100%（默认原样）：实底气泡最小高 32dp。
                PreeditLabel("nihao", visuals, solidBackground = Color(0xFFFAFAFA), bubbleScale = 1f)
                // 50%：字、内边距、圆角、最小高都按比例缩。
                PreeditLabel("nihao", visuals, solidBackground = Color(0xFFFAFAFA), bubbleScale = 0.5f)
            }
        }
        val sizes = rule.onAllNodesWithTag("candidate-preedit").fetchSemanticsNodes().map { it.size }
        assertTrue("应该量到两个气泡，实际 ${sizes.size}", sizes.size == 2)
        val full = sizes[0]
        val half = sizes[1]
        assertTrue("100% 气泡高应该还是 32dp（实际 ${full.height}px）", full.height in 31..33)
        assertTrue("50% 气泡高应该跟着缩到一半左右（实际 ${half.height}px，100% 是 ${full.height}px）",
            half.height <= (full.height * 0.6f).toInt())
        assertTrue("50% 气泡宽应该跟着缩（实际 ${half.width}px，100% 是 ${full.width}px）",
            half.width <= (full.width * 0.75f).toInt())
    }
}

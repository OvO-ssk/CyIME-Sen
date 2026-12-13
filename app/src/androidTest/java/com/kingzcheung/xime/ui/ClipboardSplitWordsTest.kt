package com.kingzcheung.xime.ui

import android.app.Application
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.ui.keyboard.SplitWordsView
import com.kingzcheung.xime.ui.theme.XimeTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ClipboardSplitWordsTest {
    @get:Rule val rule = createComposeRule()

    @Test fun installedDictionaryAndSelectionComposesAtOnce() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val composed = mutableListOf<String>()
        var finished = 0
        rule.setContent { XimeTheme {
            SplitWordsView("今天天气不错", Color.Black,
                onBack = {}, onComposeText = { composed.add(it) }, onFinishCompose = { finished++ },
                modifier = Modifier.size(360.dp, 260.dp))
        } }
        rule.waitUntil(30000) { rule.onAllNodesWithText("今天").fetchSemanticsNodes().isNotEmpty() }
        // 用户 12-06：选中一段就临时上屏（组合区带下划线），页面里没有「确定」按钮。
        rule.onNodeWithText("今天").performTouchInput { click() }
        rule.runOnIdle { assertEquals(listOf("今天"), composed.filter { it.isNotEmpty() }) }
        rule.onNodeWithText("确定").assertDoesNotExist()
        rule.onNodeWithText("固定选中文字").assertDoesNotExist()
        java.io.File(app.filesDir, "clipboard-split-test.png").outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        // 再点一下取消选择：组合区清空。
        rule.onNodeWithText("今天").performTouchInput { click() }
        rule.runOnIdle { assertEquals("", composed.last()) }

        // 「按字分」逐字切开：同一个字单独成块，和按词分的结果不同。
        rule.onNodeWithText("按字分").performClick()
        rule.onNodeWithText("今").assertExists()
        assertEquals(0, finished)
    }
}

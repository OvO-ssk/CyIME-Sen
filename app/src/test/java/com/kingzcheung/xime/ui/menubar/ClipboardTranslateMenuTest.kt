package com.kingzcheung.xime.ui.menubar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.clipboard.ClipboardItem
import com.kingzcheung.xime.tts.*
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 剪贴板单条记录的「翻译 / 朗读 / 显示」：12-05 起长按直接进多选（不再弹长按菜单），
 * 这些操作由卡片右侧 (ˇ) 展开的功能条2 提供。翻译只在给了翻译入口时出现，密码记录没有翻译和朗读。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w800dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClipboardTranslateMenuTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @After fun restoreSpeech() {
        AppSpeech.setForTest(null)
    }

    private val records = listOf(
        ClipboardItem(1L, "明天见", timestamp = 3),
        ClipboardItem(2L, "secret-pass", timestamp = 2, sensitive = true),
    )

    private val bar2 = ClipboardQuickBarConfig.DEFAULT_BAR2 +
        listOf(ClipboardQuickBarConfig.BAR2_SPEAK, ClipboardQuickBarConfig.BAR2_REVEAL)

    private fun show(onTranslate: ((String) -> Unit)?) = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(1f),
            LocalKeyboardInputPreferences provides KeyboardInputPreferences()) {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.requiredSize(360.dp, 300.dp)) {
                    ClipboardBoardView(records, emptyList(), false, false, emptySet(), false, null,
                        onBack = {}, onQuickSend = {}, onSelectText = {}, onSelectImage = {},
                        onSplit = { _, _ -> }, onAddQuick = {}, onPinsChange = {}, onRemove = {},
                        onPhotoAccess = {}, onPick = {}, onSystemPaste = {}, onShare = { _, _ -> },
                        onPullRemote = null, onTranslateText = onTranslate,
                        bar2Actions = bar2)
                }
            }
        }
    }

    private fun expand(key: String) {
        rule.onNodeWithTag("clipboard-actions-toggle:$key").performClick()
        rule.waitForIdle()
    }

    @Test fun noTranslateEntryWithoutTranslator() {
        show(null)
        rule.waitForIdle()
        expand("text:1")
        rule.onNodeWithTag("clipboard-quick-split").assertExists()
        rule.onAllNodesWithTag("clipboard-quick-translate").assertCountEquals(0)
    }

    @Test fun translateHandsOverTheRecordText() {
        val asked = mutableListOf<String>()
        show { asked += it }
        rule.waitForIdle()
        expand("text:1")
        rule.onNodeWithTag("clipboard-quick-translate").performClick()
        rule.waitForIdle()
        assertEquals(listOf("明天见"), asked)
        // 翻译面板打开后展开条收起。
        rule.onAllNodesWithTag("clipboard-quick-translate").assertCountEquals(0)
    }

    @Test fun keptPasswordHasNoTranslateEntry() {
        show { }
        rule.waitForIdle()
        expand("text:2")
        rule.onNodeWithTag("clipboard-quick-reveal").assertTextEquals("显示")
        rule.onAllNodesWithTag("clipboard-quick-translate").assertCountEquals(0)
        rule.onAllNodesWithTag("clipboard-quick-speak").assertCountEquals(0)
    }

    @Test fun speakEntryReadsAndTogglesToStop() {
        val spoken = mutableListOf<SpeechRequest>()
        val fakeEngine = object : TtsEngine {
            override val maxChunkLength: Int = 500
            override val availability: EngineAvailability = EngineAvailability.READY
            private var events: TtsEngineEvents? = null
            override fun attach(events: TtsEngineEvents) { this.events = events }
            override fun say(chunks: List<SpeechChunk>, flush: Boolean) {
                spoken += SpeechRequest(chunks.joinToString("") { it.text }, SpeechSource.CLIPBOARD)
            }
            override fun halt() {}
        }
        val hub = SpeechHub(fakeEngine)
        AppSpeech.setForTest(hub)
        show { }
        rule.waitForIdle()
        expand("text:1")
        rule.onNodeWithTag("clipboard-quick-speak").assertTextEquals("朗读").performClick()
        rule.waitForIdle()
        assertEquals(1, spoken.size)
        assertEquals("明天见", spoken.first().text)
        assertEquals(SpeechNow(SpeechSource.CLIPBOARD, "text:1"), hub.speaking)

        // 正在读这条时，展开条应显示「停止朗读」并可停掉
        expand("text:1")
        rule.onNodeWithTag("clipboard-quick-speak").assertTextEquals("停止朗读").performClick()
        rule.waitForIdle()
        assertEquals(null, hub.speaking)
    }
}

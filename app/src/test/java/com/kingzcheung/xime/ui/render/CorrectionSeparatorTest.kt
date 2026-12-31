package com.kingzcheung.xime.ui.render

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertEquals
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.CandidateCommentMode
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.CandidateBar
import com.kingzcheung.xime.ui.keyboard.CandidateBarCallbacks
import com.kingzcheung.xime.ui.keyboard.CandidateBarState
import com.kingzcheung.xime.ui.keyboard.CandidateBarVisuals
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LocalCorrectedCandidates
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LocalPreeditLineCorrections
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.LocalKeyboardPalette
import com.kingzcheung.xime.ui.theme.resolveKeyboardPalette
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 「拼音分隔符」选 ' 后，触发「显示纠错标记」时纠错读音的音节分隔符也得是 '，不能临时变回空格（12-31 修）。
 * 气泡、候选注释两处都量；两套分隔符设置（拼音分隔符 / 拼音用分词号分隔）任一为 ' 都生效。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w900dp-h400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CorrectionSeparatorTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setUp() {
        SettingsPreferences.setPreeditApostropheSeparator(context, false)
        SettingsPreferences.setPreeditSeparatorApostrophe(context, false)
        SettingsPreferences.setCandidateCommentMode(context, CandidateCommentMode.SHOW)
        KeyboardThemes.initFromConfig(context)
    }

    @After fun tearDown() {
        SettingsPreferences.setPreeditApostropheSeparator(context, false)
        SettingsPreferences.setPreeditSeparatorApostrophe(context, false)
        SettingsPreferences.setCandidateCommentMode(context, CandidateCommentMode.AUTO)
    }

    @Test fun correctionReadingKeepsApostropheSeparator() {
        val revision = mutableStateOf(0)
        rule.setContent {
            revision.value // 触发重组重读偏好
            val palette = resolveKeyboardPalette("soft_blue", false)
            CompositionLocalProvider(
                LocalKeyboardPalette provides palette,
                LocalKeyboardInputPreferences provides KeyboardInputPreferences.read(context),
                LocalPreeditLineCorrections provides mapOf("成功" to "chen=cheng gong"),
                LocalCorrectedCandidates provides mapOf("成功" to "chen=cheng gong"),
            ) {
                CandidateBar(
                    state = CandidateBarState.ChineseCandidates(listOf("成功"), listOf("chen gong"),
                        inputText = "chenggong", preeditText = "chen gong", hasMore = false),
                    visuals = CandidateBarVisuals(Color.Transparent, palette.candidateText, Color.Gray,
                        palette.accent, palette.selectedText),
                    callbacks = CandidateBarCallbacks(onCandidateSelect = {}, onCancelInput = {}, onShowMoreCandidates = {}),
                    onEditPreedit = {},
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        // 默认空格：气泡和候选注释两处纠错读音都是空格。
        assertEquals(2, shownCount("cheng gong"))
        assertEquals(0, shownCount("cheng'gong"))

        // 「拼音分隔符」选 '：气泡和候选注释都跟着用 '，不能变回空格。
        rule.runOnIdle {
            SettingsPreferences.setPreeditSeparatorApostrophe(context, true)
            revision.value++
        }
        rule.waitForIdle()
        assertEquals("气泡和候选注释都用 '，不该留空格形式", 2, shownCount("cheng'gong"))
        assertEquals(0, shownCount("cheng gong"))

        // 关掉「拼音分隔符」，只开另一套「拼音用分词号分隔」：也应保持 '。
        rule.runOnIdle {
            SettingsPreferences.setPreeditSeparatorApostrophe(context, false)
            SettingsPreferences.setPreeditApostropheSeparator(context, true)
            revision.value++
        }
        rule.waitForIdle()
        assertEquals("气泡和候选注释都用 '，不该留空格形式", 2, shownCount("cheng'gong"))
        assertEquals(0, shownCount("cheng gong"))
    }

    /** 气泡里和候选注释里各有一处纠错读音。 */
    private fun shownCount(text: String) =
        rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size
}

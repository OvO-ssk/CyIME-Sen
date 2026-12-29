package com.kingzcheung.xime.ui.render

import android.app.Application
import android.widget.EditText
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.service.*
import com.kingzcheung.xime.settings.*
import com.kingzcheung.xime.ui.keyboard.*
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 合并 1.16.14 后九键 0 键的两种状态叠在一起（我们 12-23 的要点 + 上游的「下一项」）：
 * 没在打字时点它是 0；打着字、有候选时它是「下一项」（上游拖动选词、长按换中英都挂在它上面）。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "sw800dp-w1024dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlypyNineNavigationTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun zeroKeyTypesZeroWhenIdleAndNavigatesCandidatesWhileComposing() {
        val app = rule.activity.application
        KeysConfigHelper.loadConfig(app)
        KeyboardThemes.initFromConfig(app)
        AppFonts.initialize(app)
        val id = DoublePinyinScheme.t9Id("double_pinyin_flypy")
        val profile = InputProfiles.current(id)
        assertEquals(InputScheme.DOUBLE_PINYIN, profile.scheme)
        val candidate = mutableStateOf(CandidateState())
        val editor = EditText(rule.activity)
        val connection = editor.onCreateInputConnection(android.view.inputmethod.EditorInfo())
        val vm = spy(KeyboardViewModel(app))
        var nexts = 0
        val callbacks = KeyboardCallbacks(onKeyPress = { _, _ -> },
            onCommitText = { connection.commitText(it, 1) },
            onCandidateSelect = { index ->
                connection.commitText(candidate.value.candidates[index], 1)
            }, onNextCandidate = { nexts++ })
        val t9 = mock<T9InputController> {
            on { leftPanelState } doReturn T9InputController.LeftPanelState.IDLE
            on { firstOptions } doReturn emptyList()
        }
        doReturn(t9).whenever(vm).bindT9Controller(callbacks)
        vm.dispatch(KeyboardDispatchAction.InputSessionStarted(false, id))
        rule.setContent {
            KeyboardView(vm, KeyboardUiState(currentSchemaId = id, keyboardHeightDp = 300),
                callbacks, Modifier.size(740.dp, 300.dp).testTag("keyboard"),
                candidateState = candidate, inputSessionManagedByHost = true)
        }
        val zero = rule.onNodeWithTag("t9-zero-key", true)
        // 空闲没有候选：0 键就是 0。
        rule.onNodeWithContentDescription("下一项", true).assertDoesNotExist()
        zero.performTouchInput { click(center) }
        assertEquals("0", editor.text.toString())
        rule.runOnIdle {
            editor.setText("")
            candidate.value = CandidateState(inputText = "dm'nc", preeditText = "dm'nc", isComposing = true,
                candidates = listOf("电", "电脑", "点"), engineRevision = 1)
        }
        // 打字有候选：0 键变成「下一项」，点它切下一项、不插 0。
        rule.onNodeWithContentDescription("下一项", true).assertExists()
        zero.performTouchInput { click(center) }
        assertEquals("打着字时点 0 键是下一项", 1, nexts)
        assertEquals("下一项不往编辑器插 0", "", editor.text.toString())
    }
}

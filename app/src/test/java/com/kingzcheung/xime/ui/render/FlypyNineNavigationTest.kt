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

/** 12-23 起九键 0 键不再有「下一项」/拖动选词：空闲和选词时点它都只打 0。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "sw800dp-w1024dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlypyNineNavigationTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun zeroKeyAlwaysTypesZeroWithoutNextCandidateNavigation() {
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
        val callbacks = KeyboardCallbacks(onKeyPress = { _, _ -> },
            onCommitText = { connection.commitText(it, 1) },
            onCandidateSelect = { index ->
                connection.commitText(candidate.value.candidates[index], 1)
            })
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
        rule.onNodeWithContentDescription("下一项", true).assertDoesNotExist()
        zero.performTouchInput { click(center) }
        assertEquals("0", editor.text.toString())
        rule.runOnIdle {
            editor.setText("")
            candidate.value = CandidateState(inputText = "dm'nc", preeditText = "dm'nc", isComposing = true,
                candidates = listOf("电", "电脑", "点"), engineRevision = 1)
        }
        rule.onNodeWithContentDescription("下一项", true).assertDoesNotExist()
        zero.performTouchInput { click(center) }
        assertEquals("选词时点 0 只打 0，不切候选高亮", 0, candidate.value.highlightedCandidateIndex)
        assertEquals("0", editor.text.toString())
    }
}

package com.kingzcheung.xime.ui.render

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.CornerVariant
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.QwertySwipeSymbols
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.settings.QwertySymbolEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 「自定义按键」26 键页（用户 11-15）：「键上显示」里的三个开关切到哪种情形就编辑哪一套。设了 CYIME_RENDER_OUT 时另存截图。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = SymbolEditorVariantsRenderTest.IsolatedApplication::class,
    qualifiers = "w420dp-h1400dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SymbolEditorVariantsRenderTest {
    /** 独立 Application 让 Robolectric 用干净沙箱，避免同 fork 前序用例的静态偏好/配置缓存卡住异步加载。 */
    class IsolatedApplication : Application()

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String) {
        val out = System.getenv("CYIME_RENDER_OUT") ?: return
        val bounds = rule.onNodeWithTag("settings-root").fetchSemanticsNode().boundsInRoot
        val root = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        rule.runOnIdle { root.draw(android.graphics.Canvas(bitmap)) }
        val crop = Bitmap.createBitmap(bitmap, bounds.left.toInt(), bounds.top.toInt(),
            bounds.width.toInt().coerceAtMost(bitmap.width - bounds.left.toInt()),
            bounds.height.toInt().coerceAtMost(bitmap.height - bounds.top.toInt()))
        File(out).mkdirs()
        File(out, "$name.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
        crop.recycle(); bitmap.recycle()
    }

    private fun waitForVariant(variant: CornerVariant) {
        fun ready() = rule.onAllNodesWithText(variant.label, substring = true).fetchSemanticsNodes().isNotEmpty() &&
            rule.onAllNodesWithTag("symbol-row-input").fetchSemanticsNodes().isNotEmpty() &&
            runCatching { rule.onNodeWithTag("symbol-row-input").assertIsEnabled() }.isSuccess
        val deadline = System.nanoTime() + 60_000_000_000L
        rule.waitForIdle()
        while (!ready()) {
            if (System.nanoTime() > deadline) {
                val shown = rule.onAllNodesWithTag("symbol-variant", true).fetchSemanticsNodes()
                    .joinToString { node -> node.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString() }
                val rowInput = rule.onAllNodesWithTag("symbol-row-input", true).fetchSemanticsNodes()
                    .joinToString { node ->
                        if (runCatching { node.config[androidx.compose.ui.semantics.SemanticsProperties.Disabled] }.isSuccess) "disabled"
                        else "enabled"
                    }
                val workers = Thread.getAllStackTraces().entries
                    .filter { "DefaultDispatcher" in it.key.name || "kotlinx.coroutines" in it.key.name }
                    .joinToString("\n") { (t, st) ->
                        "${t.name} ${t.state}: " + st.take(8).joinToString(" <- ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
                    }
                throw AssertionError("等不到「${variant.label}」：symbol-variant=$shown, symbol-row-input=$rowInput\n$workers")
            }
            // 编辑页在 Dispatchers.IO 里读配置，读完要把 loaded 投回主线程（AndroidUiDispatcher 走 Choreographer 帧）。
            // Robolectric 的主 Looper 不会自己空转：这里每轮显式推 Compose 帧并空转主线程，投回来的任务才会执行。
            rule.waitForIdle()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            rule.mainClock.advanceTimeByFrame()
            Thread.sleep(10)
        }
    }

    @Test fun switchesPickTheLayoutAndEditsStayInIt() {
        val app = rule.activity
        SettingsPreferences.getPrefsPublic(app).edit().clear().commit()
        // 显式落一次默认开关，避免同一 fork 里前序用例的偏好静态缓存把初始变体带偏。
        SettingsPreferences.setNumberRowEnabled(app, false)
        SettingsPreferences.setSwipeUpHintsEnabled(app, true)
        SettingsPreferences.setSwipeDownHintsEnabled(app, true)
        AppFonts.initialize(app)
        KeysConfigHelper.loadConfig(app)
        rule.setContent {
            MaterialTheme {
                Surface(Modifier.requiredSize(400.dp, 1300.dp).testTag("settings-root")) { QwertySymbolEditor(onBack = {}) }
            }
        }
        waitForVariant(CornerVariant.BOTH)
        shot("symbol-editor-both")

        // 打开数字行：换到另一套，第一排上方不再是数字。
        // 页底浮着「显示键盘」按钮，刚滚进来的行在按钮底下，按坐标点会点到按钮：走语义点击。
        rule.onNodeWithTag("symbol-switch-number-row").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitForVariant(CornerVariant.NR_BOTH)
        assertTrue(SettingsPreferences.isNumberRowEnabled(app))
        assertTrue(rule.onAllNodesWithText("“", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        shot("symbol-editor-number-row-both")

        // 关掉下方角标：又是另一套（12-07 合并为「键上显示的角标」四选一）。
        rule.onNodeWithTag("corner-hints:up").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitForVariant(CornerVariant.NR_UP)
        shot("symbol-editor-number-row-up")

        // 只换了设置页看的那一套，没有往任何一套里写东西。
        for (variant in CornerVariant.entries) assertEquals(emptyMap<String, String>(), QwertySwipeSymbols.load(app, false, variant))
        // 弹框（整排输入、单键修改）在这个测试环境里等不到空闲，不在这里点；整排文字的读写见 CornerVariantSymbolsTest。
    }
}

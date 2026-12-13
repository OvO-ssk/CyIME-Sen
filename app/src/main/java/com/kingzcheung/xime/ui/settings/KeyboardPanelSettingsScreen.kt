package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.CallToAction
import androidx.compose.material.icons.twotone.Edit
import androidx.compose.material.icons.twotone.Lock
import androidx.compose.material.icons.twotone.Opacity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.kingzcheung.xime.keyboard.KeyboardPanelLaunch
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.rememberBottomRowEnabled
import com.kingzcheung.xime.ui.keyboard.rememberFloatingGeometryLocked
import com.kingzcheung.xime.ui.keyboard.rememberInlineQuickActionEditing

internal fun keyboardPanelTitle(panel: KeyboardPanelLaunch.Panel) = when (panel) {
    KeyboardPanelLaunch.Panel.RESIZE -> "键盘尺寸与位置"
    KeyboardPanelLaunch.Panel.ARRANGE -> "工具栏与菜单排列"
}

@Composable
internal fun KeyboardPanelSettingsContent(panel: KeyboardPanelLaunch.Panel, onBack: () -> Unit) {
    KeyboardSettingsScaffold(keyboardPanelTitle(panel), onBack, preview = true, editPanel = panel) { modifier ->
        if (panel == KeyboardPanelLaunch.Panel.RESIZE) {
            val context = LocalContext.current
            SettingsToggleItem(Icons.TwoTone.Lock, "锁定悬浮键盘位置和大小",
                "锁定后不能移动或缩放，长按顶部横条解锁",
                checked = rememberFloatingGeometryLocked(),
                onCheckedChange = { SettingsPreferences.setFloatingGeometryLocked(context, it) })
            // 12-13 他：自动透明度——悬浮键盘三秒没有操作就降到他设的透明度，碰一下立刻回来。
            // 「在原透明度的基础上」：这里是倍率，乘在滑条的透明度上。
            var autoDim by remember { mutableStateOf(SettingsPreferences.isFloatingAutoOpacityEnabled(context)) }
            var autoDimValue by remember { mutableFloatStateOf(SettingsPreferences.floatingAutoOpacity(context)) }
            SettingsToggleItem(Icons.TwoTone.Opacity, "自动透明度",
                "悬浮键盘三秒没有操作时降到下面的透明度，碰一下立刻恢复",
                checked = autoDim,
                onCheckedChange = {
                    autoDim = it
                    SettingsPreferences.setFloatingAutoOpacityEnabled(context, it)
                })
            if (autoDim) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp)
                        .testTag("floating-auto-opacity-row"),
                ) {
                    Text("无操作时透明度：${(autoDimValue * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = 4.dp))
                    Text("在原透明度上再乘这个比例，调低更透",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(
                        value = autoDimValue,
                        onValueChange = { autoDimValue = it },
                        onValueChangeFinished = { SettingsPreferences.setFloatingAutoOpacity(context, autoDimValue) },
                        valueRange = 0.2f..1f,
                        steps = 15,
                        modifier = Modifier.testTag("floating-auto-opacity-slider"),
                    )
                }
            }
        }
        if (panel == KeyboardPanelLaunch.Panel.ARRANGE) {
            val context = LocalContext.current
            SettingsToggleItem(Icons.TwoTone.Edit, "在菜单里直接编辑",
                "在展开的菜单里直接调整按钮顺序和显示",
                checked = rememberInlineQuickActionEditing(),
                onCheckedChange = { SettingsPreferences.setInlineQuickActionEditing(context, it) })
            // 键盘下方那排按钮（用户 12-01，默认关）：共用底部留白，放什么在「编辑排列」里拖。
            SettingsToggleItem(Icons.TwoTone.CallToAction, "键盘底部按钮",
                "只在竖屏固定键盘时出现在键盘下方；横屏、悬浮或屏幕不够高时不出，按钮放进菜单",
                checked = rememberBottomRowEnabled(),
                onCheckedChange = { SettingsPreferences.setBottomRowEnabled(context, it) })
        }
        Text(
            when (panel) {
                KeyboardPanelLaunch.Panel.RESIZE -> "点「调整尺寸」后拖动边框，调好点「确认」。"
                KeyboardPanelLaunch.Panel.ARRANGE -> "点「编辑排列」后拖动按钮，点勾号保存。按钮少又想靠边时，拖几个「空位」占住其他格。"
            },
            modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

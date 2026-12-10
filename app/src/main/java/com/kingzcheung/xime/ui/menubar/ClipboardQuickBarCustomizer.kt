package com.kingzcheung.xime.ui.menubar

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.ui.common.CompactActionMenu
import com.kingzcheung.xime.ui.common.CompactActionMenuEntry
import com.kingzcheung.xime.ui.keyboard.keyboardPanelBackground

/** 「更多」菜单里的快捷条编辑：增删、替换功能条1和功能条2的按钮，保存在剪贴板偏好里。 */
@Composable
internal fun ClipboardQuickBarCustomizer(
    initialBar1: List<String>,
    initialBar2: List<String>,
    onDismiss: () -> Unit,
    onSave: (List<String>, List<String>) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    if (LocalOnBackPressedDispatcherOwner.current != null) BackHandler(onBack = onDismiss)
    var bar1 by remember { mutableStateOf(initialBar1) }
    var bar2 by remember { mutableStateOf(initialBar2) }
    // first = 1/2 号功能条；second = 要替换的下标，-1 表示新增。
    var chooser by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    fun current(bar: Int): List<String> = if (bar == 1) bar1 else bar2
    fun update(bar: Int, ids: List<String>) {
        if (bar == 1) bar1 = ids else bar2 = ids
    }

    @Composable
    fun BarSection(title: String, bar: Int, ids: List<String>) {
        Text(title, color = colors.primary, fontSize = 14.sp,
            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
        ids.forEachIndexed { index, id ->
            val action = ClipboardQuickBarConfig.action(id) ?: return@forEachIndexed
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(action.icon, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(action.label, color = colors.onSurface, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("更改", color = colors.primary, fontSize = 12.sp,
                    modifier = Modifier.clickable { chooser = bar to index }.padding(horizontal = 8.dp, vertical = 6.dp))
                Text("删除", color = colors.error, fontSize = 12.sp,
                    modifier = Modifier.clickable { update(bar, ids.filterIndexed { i, _ -> i != index }) }
                        .padding(horizontal = 8.dp, vertical = 6.dp))
            }
        }
        Text("+ 添加按钮", color = colors.primary, fontSize = 13.sp,
            modifier = Modifier.clickable { chooser = bar to -1 }.padding(vertical = 10.dp))
    }

    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxSize().keyboardPanelBackground(colors.surface)
            .clickable(onClick = onDismiss)
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp)
            .clickable(onClick = {})) {
            Text("自定义快捷条", color = colors.onSurface, fontSize = 17.sp)
            Text("点按钮右侧的「更改」替换功能，「删除」移除，或「添加按钮」补进来。",
                color = colors.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            BarSection("功能条1（底部）", 1, bar1)
            BarSection("功能条2（单条展开）", 2, bar2)
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Text("取消", color = colors.onSurfaceVariant, fontSize = 14.sp,
                    modifier = Modifier.weight(1f).clickable(onClick = onDismiss)
                        .padding(vertical = 10.dp))
                Text("保存", color = colors.primary, fontSize = 14.sp,
                    modifier = Modifier.weight(1f).clickable { onSave(bar1, bar2) }
                        .padding(vertical = 10.dp))
            }
        }
    }

    chooser?.let { (bar, index) ->
        val density = LocalDensity.current
        val anchor = Rect(Offset(with(density) { 12.dp.toPx() }, with(density) { 72.dp.toPx() }), Offset.Zero)
        val ids = current(bar)
        val available = ClipboardQuickBarConfig.actionsFor(bar).filter { action ->
            if (index >= 0) action.id == ids.getOrNull(index) || action.id !in ids else action.id !in ids
        }
        val entries = available.map { action ->
            CompactActionMenuEntry(action.icon, action.label, tag = "clipboard-custom-action:${action.id}") {
                val next = if (index >= 0) ids.mapIndexed { i, old -> if (i == index) action.id else old }
                else ids + action.id
                update(bar, next)
                chooser = null
            }
        }
        CompactActionMenu(anchor, entries, onDismiss = { chooser = null },
            title = if (index >= 0) "更改按钮" else "添加按钮",
            tag = "clipboard-custom-action-menu")
    }
}

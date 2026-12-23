package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.ClipboardWordSegmenter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 剪贴板文字的分词页（用户 12-06 照视频改的布局）：
 *
 * ```
 *  ←            按词分   按字分
 *  [词块] [词块] [词块] …
 *  全选     复制     翻译     搜索
 * ```
 *
 * 键盘顶上那条工具栏（候选栏 / 快捷按钮）在这一页不画（见 KeyboardView），这里只有返回和两种分法；
 * 底部是照视频加的一条操作栏：全选、复制、翻译、搜索，四项等分。**选中就是上屏**，走组合区（带下划线），
 * 再选或取消整段替换，离开这一页时落成正文。
 */
@Composable
fun SplitWordsView(
    text: String,
    backgroundColor: Color,
    onBack: () -> Unit,
    onComposeText: (String) -> Unit,
    onFinishCompose: () -> Unit,
    /** 底部「复制」：把选中的文字写回系统剪贴板。 */
    onCopy: ((String) -> Unit)? = null,
    /** 底部「翻译」：和功能条2 的翻译同一个入口；没有翻译入口时这一项不出现。 */
    onTranslate: ((String) -> Unit)? = null,
    /** 底部「搜索」：拿选中的文字去搜剪贴板。 */
    onSearch: ((String) -> Unit)? = null,
    bottomPaddingDp: Int = 0,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val textColor = colors.onSurface
    // 恢复原来那套配色（用户 12-06）：没选中的是浅一号的底，选中的是主题强调色配白字。
    val chipBgColor = colors.surfaceContainerLow
    val context = LocalContext.current
    // 每次都从「按词分」开始（用户 12-10：不要记住上次选的分法）。页面一关就离开组合，
    // 重进时这里本来就是新的一份 state，所以直接把初值写死，不再记到页面外面。
    var byCharacter by remember(text) { mutableStateOf(false) }
    var wordParts by remember(text) { mutableStateOf<List<String>>(emptyList()) }
    // 按字分不查词库，逐字切开就行（一个 emoji、一个标点都算一块）。以前在 composition 里
    // 同步切整段，文字一大就把主线程卡住：窗口已长高、旧键盘帧还没被新画面替掉，就被拉长几帧。
    var charParts by remember(text) { mutableStateOf<List<String>?>(null) }
    var loading by remember(text) { mutableStateOf(true) }
    var error by remember(text) { mutableStateOf<String?>(null) }
    val selectedIndices = remember(text) { mutableStateListOf<Int>() }
    LaunchedEffect(text) {
        try { wordParts = ClipboardWordSegmenter.split(context, text) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = "分词失败：${e.message}" }
        finally { loading = false }
    }
    LaunchedEffect(text, byCharacter) {
        if (!byCharacter || charParts != null) return@LaunchedEffect
        try {
            charParts = withContext(Dispatchers.Default) { splitByCharacter(text) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "按字拆分失败：${e.message}"
            charParts = emptyList()
        }
    }
    val splitParts = if (byCharacter) charParts.orEmpty() else wordParts
    val splitLoading = if (byCharacter) charParts == null else loading
    val selectedText = selectedIndices.joinToString("") { splitParts.getOrNull(it).orEmpty() }
    val allSelected = splitParts.isNotEmpty() && selectedIndices.size == splitParts.size

    fun addSelected(index: Int) {
        val pos = selectedIndices.binarySearch(index)
        if (pos < 0) selectedIndices.add(-(pos + 1), index)
    }
    fun toggleSelected(index: Int) {
        if (!selectedIndices.remove(index)) addSelected(index)
    }

    // 换一种分法后原来的下标没有意义，选择清空。
    LaunchedEffect(byCharacter) { selectedIndices.clear() }
    // 选一段就临时上屏一段：组合区带下划线，还没落字。
    val compose by rememberUpdatedState(onComposeText)
    LaunchedEffect(selectedText) { compose(selectedText) }
    // 离开这一页（返回、切页、收起键盘）：选好的落成正文，下划线消失。
    val finish by rememberUpdatedState(onFinishCompose)
    DisposableEffect(Unit) { onDispose { finish() } }

    BoxWithConstraints(modifier.fillMaxWidth().keyboardPanelBackground(backgroundColor)) {
        val density = LocalDensity.current
        val panelWidthPx = with(density) { maxWidth.toPx() }
        val chipFontPx = with(density) { SPLIT_CHIP_FONT_SIZE.toPx() }
        val chipHPaddingPx = with(density) { SPLIT_CHIP_H_PADDING.toPx() }
        val chipGapPx = with(density) { SPLIT_CHIP_GAP.toPx() }
        val rowSafetyPx = with(density) { 1.dp.toPx() }
        // 先按行折好（后台算），LazyColumn 只组合看得见的几行：以前整页 FlowRow 一次摆全部词块，
        // 文字一大就要卡一帧甚至更久，正是「字越多越长、非常大卡顿」的来源。
        var rowLayout by remember(splitParts, panelWidthPx, density) { mutableStateOf<List<IntArray>?>(null) }
        LaunchedEffect(splitParts, panelWidthPx, density) {
            if (splitParts.isEmpty()) { rowLayout = emptyList(); return@LaunchedEffect }
            val maxRowPx = (panelWidthPx - with(density) { 12.dp.toPx() }).coerceAtLeast(1f)
            rowLayout = withContext(Dispatchers.Default) {
                wrapSplitRows(splitParts, maxRowPx, chipFontPx, chipHPaddingPx, chipGapPx, rowSafetyPx)
            }
        }
        val rows = rowLayout ?: emptyList()
        Column(Modifier.fillMaxSize()) {
            // 导航区：返回 + 分开方式。上方那条键盘工具栏在这一页不画（用户 12-06）。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clipboardPanelExpandGesture()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClickLabel = "返回", onClick = onBack)
                        .testTag("split-words-back"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "返回", Modifier.size(26.dp), tint = textColor)
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    SplitModeTab("按词分", !byCharacter, colors.primary, textColor) {
                        byCharacter = false
                    }
                    Spacer(Modifier.width(24.dp))
                    SplitModeTab("按字分", byCharacter, colors.primary, textColor) {
                        byCharacter = true
                    }
                }
                // 和返回键同宽，让两个选项真正居中。
                Spacer(Modifier.size(40.dp))
            }

            // 词块：铺满面板，竖着滚动；词块本身就大，不再套一层白卡片。
            val chipBounds = remember(splitParts) { mutableMapOf<Int, Rect>() }
            var containerRootPos by remember { mutableStateOf(Offset.Zero) }
            fun findChipAt(pos: Offset): Int? {
                val rootPos = pos + containerRootPos
                return chipBounds.entries.firstOrNull { (_, bounds) -> bounds.contains(rootPos) }?.key
            }
            val listState = rememberLazyListState()
            Box(Modifier.fillMaxWidth().weight(1f)) {
                // 按字分不用等词库，别拿「正在按词库拆词…」盖住已经分好的字。
                when {
                    splitLoading && !byCharacter -> Text("正在按词库拆词…", color = textColor, modifier = Modifier.padding(16.dp))
                    splitLoading && byCharacter -> Text("正在按字拆分…", color = textColor, modifier = Modifier.padding(16.dp))
                    rowLayout == null && splitParts.isNotEmpty() -> Text("正在整理词块…", color = textColor, modifier = Modifier.padding(16.dp))
                }
                error?.takeIf { !byCharacter }?.let { Text(it, color = colors.error, modifier = Modifier.padding(16.dp)) }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { containerRootPos = it.positionInRoot() }
                        .pointerInput(splitParts) {
                            // 点一下切换一个词；横着拖从按下的词连选到手指下的词。竖着拖是滚动看内容。
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val firstChip = findChipAt(down.position)
                                // 滑动开始前的选择快照：每次滑动都按「到过的区段」对这份快照做异或，
                                // 所以滑到之前已经选中的词块也会立刻取消，反向滑回则复原（12-23 他）。
                                var baseSelection: Set<Int>? = null
                                var mode = SplitGesture.PENDING
                                while (true) {
                                    // Main 先于外层滚动：连选时先消费，滚动就不会接手。
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        if (mode == SplitGesture.PENDING && firstChip != null && !change.isConsumed) {
                                            toggleSelected(firstChip)
                                        }
                                        break
                                    }
                                    if (mode == SplitGesture.PENDING) {
                                        if (change.isConsumed) { mode = SplitGesture.SCROLL; continue }
                                        val moved = change.position - down.position
                                        if (moved.getDistance() <= viewConfiguration.touchSlop) continue
                                        mode = splitGestureMode(firstChip != null, moved.x, moved.y,
                                            listState.canScrollForward || listState.canScrollBackward)
                                    }
                                    if (mode != SplitGesture.SELECT) continue
                                    change.consume()
                                    val chipIndex = findChipAt(change.position) ?: continue
                                    val from = minOf(firstChip!!, chipIndex)
                                    val to = maxOf(firstChip, chipIndex)
                                    val base = baseSelection ?: selectedIndices.toSet().also { baseSelection = it }
                                    val target = base.toMutableSet()
                                    for (i in from..to) {
                                        if (!target.add(i)) target.remove(i)
                                    }
                                    if (target != selectedIndices.toSet()) {
                                        selectedIndices.clear()
                                        selectedIndices.addAll(target.sorted())
                                    }
                                }
                            }
                        },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(SPLIT_CHIP_GAP),
                ) {
                    items(rows, key = { row -> row.firstOrNull() ?: -1 }) { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(SPLIT_CHIP_GAP),
                        ) {
                            row.forEach { index ->
                                val part = splitParts.getOrNull(index) ?: return@forEach
                                val isSelected = index in selectedIndices
                                Box(
                                    modifier = Modifier
                                        .onGloballyPositioned { chipBounds[index] = it.boundsInRoot() }
                                        .testTag("split-word:$index")
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected) colors.primary else chipBgColor)
                                        .padding(horizontal = SPLIT_CHIP_H_PADDING, vertical = SPLIT_CHIP_V_PADDING),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = splitPartLabel(part),
                                        color = if (isSelected) colors.onPrimary else textColor,
                                        fontSize = SPLIT_CHIP_FONT_SIZE,
                                        lineHeight = SPLIT_CHIP_LINE_HEIGHT,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    DisposableEffect(index) { onDispose { chipBounds.remove(index) } }
                                }
                            }
                        }
                    }
                }
            }

            // 底部操作栏（用户 12-06：照视频放全选、复制、翻译、搜索，四项等分）。
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SplitActionButton("全选", Icons.Default.SelectAll, splitParts.isNotEmpty(),
                    if (allSelected) "取消全选" else "全选") {
                    if (allSelected) selectedIndices.clear()
                    else { selectedIndices.clear(); selectedIndices.addAll(splitParts.indices) }
                }
                SplitActionButton("复制", Icons.Default.ContentCopy, selectedText.isNotEmpty(), "复制所选",
                    tint = colors.onSurface) { onCopy?.invoke(selectedText) }
                // 「翻译」只在按词分时出现（用户 12-10）：按字分是拆单个字，翻了没有意义。
                if (!byCharacter && onTranslate != null) SplitActionButton("翻译", Icons.Default.Translate, selectedText.isNotEmpty(),
                    "翻译所选", tint = colors.onSurface) { onTranslate.invoke(selectedText) }
                if (onSearch != null) SplitActionButton("搜索", Icons.Default.Search, selectedText.isNotEmpty(),
                    "搜索所选", tint = colors.onSurface) { onSearch.invoke(selectedText) }
            }
            Spacer(Modifier.height(bottomPaddingDp.dp))
        }
    }
}

/** 底部操作栏的一项：图标在上、文字在下，四项等分（视频里就是这一条）。 */
@Composable
private fun RowScope.SplitActionButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClickLabel: String,
    tint: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    val color = if (enabled) tint else tint.copy(alpha = .38f)
    Column(
        modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, enabled = enabled, onClickLabel = onClickLabel, onClick = onClick)
            .testTag("split-action:$label")
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = color)
        Spacer(Modifier.height(2.dp))
        Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** 分开方式：选中的字加粗，下面一条短横线（视频里就是这两条）。 */
@Composable
private fun SplitModeTab(label: String, selected: Boolean, accent: Color, textColor: Color, onClick: () -> Unit) {
    Column(
        modifier = Modifier.testTag(if (label == "按字分") "split-mode-char" else "split-mode-word")
            .clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = label, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, color = if (selected) accent else textColor.copy(alpha = .75f),
            fontSize = 16.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
        Spacer(Modifier.height(3.dp))
        Box(Modifier.width(28.dp).height(2.dp).clip(RoundedCornerShape(1.dp))
            .background(if (selected) accent else Color.Transparent))
    }
}

// 词块的字号和留白（用户 12-07 定的这套）：15sp、横 10dp 竖 8dp、不设行高、块间距 4dp。
private val SPLIT_CHIP_FONT_SIZE = 15.sp
private val SPLIT_CHIP_LINE_HEIGHT = TextUnit.Unspecified
private val SPLIT_CHIP_H_PADDING = 10.dp
// 上下只比文字高一点点（用户 12-07「略微凸出文字即可」）：8dp 的块太高，字显得飘在中间。
private val SPLIT_CHIP_V_PADDING = 3.dp
private val SPLIT_CHIP_GAP = 4.dp

/** 按可用宽度把词块折成行：在后台线程用系统字体量文字宽，LazyColumn 只需要画可见的几行。 */
private fun wrapSplitRows(
    parts: List<String>,
    maxWidthPx: Float,
    fontPx: Float,
    hPaddingPx: Float,
    gapPx: Float,
    safetyPx: Float,
): List<IntArray> {
    if (parts.isEmpty()) return emptyList()
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textSize = fontPx
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, 500, false)
    }
    val rows = ArrayList<IntArray>()
    var line = ArrayList<Int>()
    var lineWidth = 0f
    for (index in parts.indices) {
        val width = paint.measureText(splitPartLabel(parts[index])) + hPaddingPx * 2f + safetyPx
        val next = if (line.isEmpty()) width else lineWidth + gapPx + width
        if (line.isNotEmpty() && next > maxWidthPx) {
            rows.add(line.toIntArray())
            line = ArrayList()
            lineWidth = width
        } else {
            lineWidth = next
        }
        line.add(index)
    }
    if (line.isNotEmpty()) rows.add(line.toIntArray())
    return rows
}

internal enum class SplitGesture { PENDING, SELECT, SCROLL }

/**
 * What a drag past the touch slop does: sideways from a word selects a run of words; up or down
 * scrolls the list and selects nothing, unless the list cannot scroll, where it still selects.
 */
internal fun splitGestureMode(onChip: Boolean, dx: Float, dy: Float, canScroll: Boolean): SplitGesture = when {
    !onChip -> SplitGesture.SCROLL
    canScroll && kotlin.math.abs(dy) >= kotlin.math.abs(dx) -> SplitGesture.SCROLL
    else -> SplitGesture.SELECT
}

/**
 * 按字分：逐字符切开，一个汉字、一个字母、一个标点各一块。
 * 代理对（emoji）不拆开；组合记号跟着它的基字走，免得把「一个字」拆成两块看不出来。
 * 上一版加了整类组合记号的处理，用户 12-06 要求回退到这一版（当时以为是「词还没拆开」，
 * 其实是换行块显示的「换行」两个字像词，见 [splitPartLabel]）。
 */
internal fun splitByCharacter(text: String): List<String> = buildList {
    var i = 0
    while (i < text.length) {
        var end = i + Character.charCount(text.codePointAt(i)).coerceAtLeast(1)
        // 组合记号（声调、变音符）不是单独一个字，跟前面那块并在一起。
        while (end < text.length && Character.getType(text.codePointAt(end)) == Character.NON_SPACING_MARK.toInt()) {
            end += Character.charCount(text.codePointAt(end))
        }
        add(text.substring(i, end.coerceAtMost(text.length)))
        i = end.coerceAtMost(text.length).coerceAtLeast(i + 1)
    }
}

private val NO_BREAK_SPACE = Char(0x00A0)

/**
 * 换行不再是「换行」两个汉字（用户 12-06：那个块看着像没拆开的词），改成一个段落标记符。
 * 用 ⏎（RETURN SYMBOL）而不是 ↲：字形左右对称、在暗色和亮色底上都清楚，和空格块也不会混。
 * 只是显示用，复制/上屏仍用原文的 '\n'。
 */
internal const val LINE_BREAK_MARK = "⏎"

/** 空白词块按原样占宽显示；普通空格换成不换行空格，避免被当作行尾空白而不计宽度。 */
internal fun splitPartLabel(part: String): String {
    if (part.isEmpty()) return part
    if (part.any { it == '\n' || it == '\r' }) {
        // 「\r\n」和「\n」都算一个换行，一次只画一个 ⏎。
        val rest = part.filterNot { it == '\n' || it == '\r' }
        return if (rest.isBlank()) LINE_BREAK_MARK else rest + LINE_BREAK_MARK
    }
    if (part.isBlank()) return part.replace(' ', NO_BREAK_SPACE).replace("\t", NO_BREAK_SPACE.toString().repeat(4))
    return part
}

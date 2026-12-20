package com.kingzcheung.xime.ui.menubar

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.kingzcheung.xime.ui.common.ClipboardSearchMenu
import com.kingzcheung.xime.ui.common.ClipboardSearchMenuState
import com.kingzcheung.xime.ui.common.CompactActionMenu
import com.kingzcheung.xime.ui.common.CompactActionMenuEntry
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.kingzcheung.xime.ui.settings.idleBorderAlpha
import com.kingzcheung.xime.ui.settings.isNearBlack
import com.kingzcheung.xime.ui.theme.liquidGlassEdge
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.focused
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kingzcheung.xime.clipboard.*
import com.kingzcheung.xime.tts.AppSpeech
import com.kingzcheung.xime.tts.SpeechRequest
import com.kingzcheung.xime.tts.SpeechSource
import com.kingzcheung.xime.ui.keyboard.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 剪贴板面板内点击按钮、分类标签、记录与片段时的按键音与振动反馈（同表情面板与主键盘）。 */
internal val LocalClipboardFeedback = compositionLocalOf<(() -> Unit)?> { null }

private data class ClipboardMenuAnchor(val bounds: Rect = Rect.Zero, val occupied: List<Rect> = emptyList(),
    val preferSide: Boolean = true, val corner: Dp = 8.dp)

/** Corner of a record card; the long-press highlight uses the same one so its outline matches the card. */
internal fun clipboardCardCorner(oneLine: Boolean): Dp = if (oneLine) 10.dp else 12.dp
/** 右滑收藏露出的底色：星星黄，配深棕字，深浅主题下都清楚。 */
private val ClipboardFavoriteYellow = Color(0xFFFFC107)
// 松手后自动到底/归位的弹簧（12-20 他）：不再用固定时长 + 前重后轻的缓动——
// 那样左滑过阈值松手，前一两帧冲掉大半、后面拖着慢慢挪；右滑归位时手指还带着速度，
// 动画却从 0 速重新起步，前几帧像被按停。改成临界阻尼弹簧并从松手速度接着走：
// 起步速度与剩余距离一起决定时长，单调减速到端点；阻尼比 1 不冲过头（露出三键处不会多露一截）。
private const val CLIPBOARD_SWIPE_STIFFNESS = 480f
private val ClipboardSwipeSettleSpec = spring<Float>(
    dampingRatio = 1f,
    stiffness = CLIPBOARD_SWIPE_STIFFNESS,
    visibilityThreshold = 0.5f,
)

// 左滑露出的三个快捷键底色：用户 12-06 指定色值（原色偏淡，蓝/橙/红都提了饱和度）。
// 三个都带 FF 不透明前缀，压在文字条后面才不透出毛玻璃色。rgb/cmyk/hsv 对照见注释，改色只改这里。
private val ClipboardSwipePinColor = Color(0xFF4080FE)    // rgb(64,128,254)  cmyk(74,49,0,0)   hsv(219.8,74.8,99.6)
private val ClipboardSwipeSplitColor = Color(0xFFFB9A4B)  // rgb(251,154,75)  cmyk(0,38,70,1)   hsv(26.9,70.1,98.4)
private val ClipboardSwipeDeleteColor = Color(0xFFEA636A) // rgb(234,99,106)  cmyk(0,57,54,8)   hsv(356.9,57.7,91.8)

private data class ClipboardItemMenuAnchor(val card: ClipboardCard, val position: ClipboardMenuAnchor)

@Composable
internal fun ConnectedClipboardBoard(
    textItems: List<ClipboardItem>, initialImages: Boolean, expanded: Boolean,
    onBack: () -> Unit, onQuickSend: () -> Unit, onSelectText: (String) -> Unit,
    onRemoveText: (List<Long>) -> Unit, onAddQuick: (Long) -> Unit, onSplit: (String, Long) -> Unit,
    onImageSelect: (ClipboardImage) -> Unit, onImageShare: (ClipboardImage, String?) -> Unit,
    onSystemPaste: () -> Unit, onPullRemote: (() -> Unit)?, modifier: Modifier = Modifier,
    onAddPinned: (() -> Unit)? = null, onEditText: ((Long, String, String) -> Unit)? = null,
    onRecognizeDocument: (() -> Unit)? = null,
    onOpenSearch: (() -> Unit)? = null,
    /** 功能条2 的「收藏」：存进常用语。 */
    onAddQuickSend: ((String, String) -> Unit)? = null,
    /** 功能条2 的「复制」：写回系统剪贴板（历史不新增，去重靠 ClipboardManager）。 */
    onCopyText: ((String) -> Unit)? = null,
    /** 长按菜单的「翻译」：交给 AI 改写的翻译；null（没装或没开 AI 改写）不显示这一项。 */
    onTranslateText: ((String) -> Unit)? = null,
    /** The search view above the keyboard hands its query on to the board when Enter is pressed. */
    keepQueryOnDispose: Boolean = false,
    /** The keyboard search field, typed live (composition included); null when the board is not searching from it. */
    liveQuery: ClipboardLiveQuery? = null,
    /** False in a short search results area (phone landscape): no category row, records only. */
    showControls: Boolean = true,
    /** True when opened from the toolbar 常用语 button (#874): opens on the first group without polluting ordinary clipboard position. */
    phrases: Boolean = false,
    /**
     * 点记录下的一小块上屏（他 12-13，参照微信输入法）：(那一段, 原来那条记录)。按粘贴上屏，固定/分组记录照旧不进学习。
     * null 不画那一排（剪贴板搜索结果）。
     */
    onSelectPart: ((String, String) -> Unit)? = null,
    /** 点击面板内按钮、标签与记录时的按键音与振动反馈。 */
    onFeedback: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val store = remember(context) { ClipboardImages.getInstance(context) }
    val prefs = remember(context) { context.getSharedPreferences("clipboard_board", Context.MODE_PRIVATE) }
    // Image items and their source mode must reach Compose atomically.
    val imageBoard by store.boardSnapshot.collectAsState()
    val images = imageBoard.images
    val galleryPhotosEnabled = imageBoard.galleryPhotosEnabled
    val photoAccess = imageBoard.screenshotsEnabled
    val failure by store.pasteFailure.collectAsState()
    val screenshotsNeedAccess by store.screenshotsNeedAccess.collectAsState()
    var storedPins by remember { mutableStateOf(prefs.getStringSet("pins", emptySet()).orEmpty().toSet()) }
    // 固定内容拖好的顺序（用户 12-01），存在 board prefs 里。
    var pinOrder by remember { mutableStateOf(decodePinOrder(prefs.getString(CLIPBOARD_PIN_ORDER_KEY, null))) }
    var pendingTextPins by remember { mutableStateOf(emptyMap<Long, Boolean>()) }
    var pendingPinJobs by remember { mutableStateOf(emptyMap<Long, Job>()) }
    val scope = rememberCoroutineScope()
    // 行数、图片高度、图片张数 12-07 起不再是设置，按面板大小自己算（见 clipboardAutoCardLines / clipboardAutoImageCount）。
    var cardTextPercent by remember(prefs) { mutableIntStateOf(clipboardCardTextPercent(prefs.getInt(CLIPBOARD_CARD_TEXT_SIZE_KEY, 100))) }
    // 平铺 / 列表，顶栏按钮切换，记住上次选的（用户 11-14）。选过旧「1 行」的人第一次打开换成列表。
    var listLayout by remember(prefs) { mutableStateOf(migrateClipboardDisplayPrefs(prefs)) }
    var listPreviewLines by remember(prefs) {
        mutableIntStateOf(clipboardListPreviewLines(prefs.getInt(CLIPBOARD_LIST_PREVIEW_LINES_KEY, 1)))
    }
    var closeAfterPaste by remember(prefs) { mutableStateOf(clipboardClosesAfterPaste(prefs)) }
    var showSnippets by remember(prefs) { mutableStateOf(clipboardShowsSnippets(prefs)) }
    fun syncDisplayPrefs() {
        cardTextPercent = clipboardCardTextPercent(prefs.getInt(CLIPBOARD_CARD_TEXT_SIZE_KEY, 100))
        listLayout = prefs.getBoolean(CLIPBOARD_LIST_LAYOUT_KEY, false)
        listPreviewLines = clipboardListPreviewLines(prefs.getInt(CLIPBOARD_LIST_PREVIEW_LINES_KEY, 1))
        closeAfterPaste = clipboardClosesAfterPaste(prefs)
        showSnippets = clipboardShowsSnippets(prefs)
    }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                CLIPBOARD_CARD_TEXT_SIZE_KEY -> cardTextPercent = clipboardCardTextPercent(prefs.getInt(CLIPBOARD_CARD_TEXT_SIZE_KEY, 100))
                CLIPBOARD_LIST_LAYOUT_KEY -> listLayout = prefs.getBoolean(CLIPBOARD_LIST_LAYOUT_KEY, false)
                CLIPBOARD_LIST_PREVIEW_LINES_KEY -> listPreviewLines = clipboardListPreviewLines(prefs.getInt(CLIPBOARD_LIST_PREVIEW_LINES_KEY, 1))
                CLIPBOARD_CLOSE_AFTER_PASTE_KEY -> closeAfterPaste = clipboardClosesAfterPaste(prefs)
                CLIPBOARD_SNIPPETS_KEY -> showSnippets = clipboardShowsSnippets(prefs)
                null -> syncDisplayPrefs()
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        store.refresh()
        syncDisplayPrefs()
    }
    LaunchedEffect(Unit) { store.refresh() }
    // 分词的词频索引在这里就备好：第一次要建（几秒），之后只读一个小文件，
    // 进分词页不用再等 40MB 词典读一遍（用户 12-06）。
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1200)
        com.kingzcheung.xime.settings.ClipboardWordSegmenter.prepare(context)
    }
    val manager = remember(context) { ClipboardManager.getInstance(context) }
    // 短信里点链接、电话「复制」时键盘可能一直没收起，监听又没读到：打开面板时补读那一条（用户 11-03）。
    LaunchedEffect(manager) { runCatching { manager.readMissedCopy(boardOpened = true) } }
    val groupStore = remember(context) { ClipboardGroupStore.getInstance(context) }
    val groups by groupStore.state.collectAsState()
    // 右滑收藏进来的固定分组；和自定义分组共用一套成员关系，右滑再滑一次就移出。
    val favoriteId = groups.groups.firstOrNull { it.name == CLIPBOARD_FAVORITE_GROUP }?.id
    // 收藏是内置分组：被删掉或改名后自动补回来，旧版的「常用语」就地改名。
    LaunchedEffect(groupStore, groups.groups) {
        if (favoriteId == null) groupStore.ensureFavorite()
    }
    // Back from the add / edit form: the board opens on the tab it was closed from.
    val returnTab = remember(groupStore) { if (showControls) groupStore.takeReturnTab() else null }
    val unpinnedTotal by manager.unpinnedCount.collectAsState()
    val room by manager.room.collectAsState()
    // 手动开的无痕（不含密码框、剪贴板搜索自动生效的那种）：面板顶上说明新复制的为什么没进来。
    val incognito = com.kingzcheung.xime.ui.keyboard.rememberQuickToggleStates().incognito
    // 常规 / 紧凑：常规每条一张卡片；紧凑一条一行，只用横线分隔（用户 12-06）。
    val compactLayout = remember(prefs) {
        clipboardCardLayout(prefs.getString(CLIPBOARD_CARD_LAYOUT_KEY, null)) == ClipboardCardLayout.Compact
    }
    var bar1Actions by remember(prefs) { mutableStateOf(ClipboardQuickBarConfig.read(prefs, 1)) }
    var bar2Actions by remember(prefs) { mutableStateOf(ClipboardQuickBarConfig.read(prefs, 2)) }
    // A search submitted from the keyboard search bar shows only its matches (fixed records too).
    val boardQuery by manager.boardQuery.collectAsState()
    // 常用语、图片、表单返回和搜索都有明确的打开位置，不能被上次普通浏览覆盖，也不能反过来把常用语位置写成普通浏览记忆（#874）。
    val phrasesTab = remember(phrases, groups) {
        if (phrases && showControls) clipboardTabs(groups).firstOrNull { it is ClipboardTab.Group }?.key else null
    }
    val targetTab = returnTab ?: phrasesTab
    val normalBoard = liveQuery == null && boardQuery.isBlank() && !initialImages && !incognito && !phrases
    val pendingCopy by manager.pendingBoardCopy.collectAsState()
    // 进剪贴板一律从最顶上开始（用户 12-07），不再恢复上次翻到的深处；打开时也只读第一页。
    DisposableEffect(manager) {
        onDispose { manager.resetHistoryWindow() }
    }
    var searchResults by remember { mutableStateOf<List<ClipboardItem>?>(null) }
    LaunchedEffect(boardQuery, liveQuery, textItems) {
        if (liveQuery != null) {
            if (!liveQuery.isBlank) kotlinx.coroutines.delay(120) // Typing a word does not query per key.
            searchResults = if (liveQuery.isBlank) null else manager.search(liveQuery)
            return@LaunchedEffect
        }
        if (boardQuery.isNotBlank()) kotlinx.coroutines.delay(120) // Typing a word does not query per key.
        searchResults = if (boardQuery.isBlank()) null else manager.search(boardQuery)
    }
    DisposableEffect(manager) { onDispose { if (!keepQueryOnDispose) manager.boardQuery.value = "" } }
    val shownText = searchResults ?: textItems
    val pins = remember(shownText, storedPins, pendingTextPins) {
        clipboardPinnedKeys(shownText, storedPins, pendingTextPins)
    }
    LaunchedEffect(textItems, pendingPinJobs) {
        val inFlight = pendingTextPins.filterKeys { it in pendingPinJobs }
        val completed = pendingTextPins.filterKeys { it !in pendingPinJobs }
        pendingTextPins = inFlight + pendingClipboardTextPins(textItems, completed)
    }
    ClipboardBoardView(shownText, if (searchResults != null) emptyList() else images, initialImages, expanded, pins, photoAccess, failure,
        onBack, onQuickSend, onSelectText, onImageSelect, onSplit, onAddQuick,
        onPinsChange = { updated ->
            val changedTextPins = ((pins - updated) + (updated - pins)).mapNotNull { key ->
                key.takeIf { it.startsWith("text:") }?.removePrefix("text:")?.toLongOrNull()
                    ?.let { id -> id to (key in updated) }
            }.toMap()
            pendingTextPins = pendingTextPins + changedTextPins
            storedPins = updated.filterTo(mutableSetOf()) { it.startsWith("image:") }
            synchronized(prefs) {
                val unmigratedTextPins = prefs.getStringSet("pins", emptySet()).orEmpty()
                    .filterTo(mutableSetOf()) { it.startsWith("text:") }
                prefs.edit().putStringSet("pins", storedPins + unmigratedTextPins).apply()
            }
            val manager = ClipboardManager.getInstance(context)
            changedTextPins.forEach { (id, pinned) ->
                val job = manager.setClipboardPinned(id, pinned)
                pendingPinJobs = pendingPinJobs + (id to job)
                scope.launch {
                    job.join()
                    if (pendingPinJobs[id] === job) {
                        if (job.isCancelled) {
                            pendingTextPins = pendingTextPins - id
                            Toast.makeText(context, "无法保存固定状态，请重试", Toast.LENGTH_SHORT).show()
                        }
                        pendingPinJobs = pendingPinJobs - id
                    }
                }
            }
        },
        onRemove = { cards ->
            onRemoveText(cards.filterIsInstance<ClipboardCard.Text>().map { it.item.id })
            store.removeImages(cards.filterIsInstance<ClipboardCard.Image>().map { it.item.uri }.toSet())
        },
        onPhotoAccess = {
            if (store.recentScreenshotsEnabled()) store.enableRecentScreenshots(false)
            else context.startActivity(Intent(context, ImageAccessActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        },
        onPick = { context.startActivity(Intent(context, ImageAccessActivity::class.java)
            .putExtra("pick_image", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
        onSystemPaste = onSystemPaste, onShare = onImageShare, onPullRemote = onPullRemote, modifier = modifier,
        onAddPinned = onAddPinned, onEditText = onEditText, onDismissFailure = store::clearPasteFailure,
        onRecognizeDocument = onRecognizeDocument, onTranslateText = onTranslateText,
        onToggleFavorite = { key, add ->
            favoriteId?.let { id ->
                groupStore.assign(setOf(key), if (add) id else null)
                // 收藏分组被关掉时右滑收藏，顺手把它打开，否则存进去却看不到（用户 12-06）。
                if (add && id in groups.hiddenGroups) groupStore.setGroupHidden(id, false)
            }
        },
        favoriteGroupId = favoriteId,
        onCopyText = { text -> manager.copyToSystemClipboard(text) },
        bar1Actions = bar1Actions, bar2Actions = bar2Actions,
        onQuickBarsSaved = { b1, b2 ->
            bar1Actions = b1; bar2Actions = b2
            ClipboardQuickBarConfig.write(prefs, 1, b1)
            ClipboardQuickBarConfig.write(prefs, 2, b2)
        },
        unpinnedTextTotal = unpinnedTotal, onLoadMore = { if (searchResults == null) manager.loadMoreHistory() },
        onClearUnpinned = { images ->
            // Clearing means all unfixed history in the database, not only the pages read so far.
            manager.clearAll()
            store.removeImages(images.filterIsInstance<ClipboardCard.Image>().map { it.item.uri }.toSet())
        },
        onClearCategory = { filter, records ->
            // 这一类的文字整个历史都删（没读进面板的页也算），图片只删这一类里没固定的。
            manager.clearCategory(filter)
            store.removeImages(records.filterIsInstance<ClipboardCard.Image>().map { it.item.uri }.toSet())
        },
        countCategory = { filter -> manager.countCategory(filter) }, cardMaxLines = CLIPBOARD_AUTO, cardTextPercent = cardTextPercent, imageHeight = ClipboardImageHeight.FULL,
        recentImageCount = CLIPBOARD_AUTO,
        compactLayout = compactLayout,
        onSelectPart = onSelectPart?.takeIf { showSnippets },
        listLayout = true,
        listPreviewLines = listPreviewLines,
        searchQuery = (liveQuery?.display ?: boardQuery).takeIf { it.isNotBlank() },
        onClearSearch = { manager.boardQuery.value = "" }, searchChip = liveQuery == null,
        onOpenSearch = onOpenSearch, full = room.full, showControls = showControls,
        incognito = incognito && showControls,
        onIncognitoOff = { com.kingzcheung.xime.settings.SettingsPreferences.setIncognito(context, false) },
        screenshotAccess = screenshotsNeedAccess && showControls,
        onAllowScreenshots = { context.startActivity(Intent(context, ImageAccessActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
        onHideScreenshots = { store.enableRecentScreenshots(false) },
        closeAfterPaste = closeAfterPaste, onCloseAfterPasteChange = { value ->
            closeAfterPaste = value
            prefs.edit().putBoolean(CLIPBOARD_CLOSE_AFTER_PASTE_KEY, value).apply()
        },
        groups = groups, initialTabKey = targetTab,
        phrasesMissingGroup = phrases && showControls && groups.groups.isEmpty(),
        newCopyAt = pendingCopy.takeIf { normalBoard && targetTab == null },
        onCopyLocated = manager::acknowledgeBoardCopy,
        // Source changes must not reuse grid animation state from the text-only board.
        galleryPhotosEnabled = galleryPhotosEnabled,
        onAssignGroup = groupStore::assign,
        onHideFromHome = groupStore::hideFromHome,
        onShowOnHome = groupStore::showOnHome,
        onManageGroups = { record ->
            groupStore.setKeyboardEntry(record)
            context.startActivity(com.kingzcheung.xime.service.settingsActivityIntent(context,
                com.kingzcheung.xime.ui.settings.SettingsRoutes.ClipboardGroups))
            // The keyboard left open covered 新建分组 on the settings page (tablet 11-05); Back there returns here.
            hideKeyboardFrom(context)
        },
        onOpenSettings = {
            context.startActivity(com.kingzcheung.xime.service.settingsActivityIntent(context,
                com.kingzcheung.xime.ui.settings.SettingsRoutes.ClipboardPanel))
        },
        onFormOpen = { tab, adding ->
            groupStore.setReturnTab(tab.key)
            if (adding) groupStore.setAddTarget((tab as? ClipboardTab.Group)?.group?.id)
        },
        onReorderGroup = groupStore::setRecordOrder,
        pinOrder = pinOrder,
        onReorderPins = { keys ->
            pinOrder = keys
            prefs.edit().putString(CLIPBOARD_PIN_ORDER_KEY, encodePinOrder(keys)).apply()
        },
        onFeedback = onFeedback)
}

/** Closes the keyboard this board is in (it runs inside the input method service). */
internal fun hideKeyboardFrom(context: Context) {
    generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
        .filterIsInstance<android.inputmethodservice.InputMethodService>().firstOrNull()?.requestHideSelf(0)
}

/** [ClipboardBoardView] 的 cardMaxLines / recentImageCount 传这个：按面板大小自己算。 */
internal const val CLIPBOARD_AUTO = -1

/**
 * 剪贴板列表的两种版式（用户 12-06）：常规是每条一张带圆角边框的卡片，紧凑是一条一行、
 * 只用一条细横线分隔，一屏能看到更多条。
 */
internal const val CLIPBOARD_CARD_LAYOUT_KEY = "card_layout"

internal enum class ClipboardCardLayout(val key: String, val label: String, val caption: String) {
    Regular("regular", "常规布局", "每条一张卡片，带圆角边框"),
    Compact("compact", "紧凑布局", "一条一行，只用横线分隔"),
}

internal fun clipboardCardLayout(stored: String?): ClipboardCardLayout =
    ClipboardCardLayout.entries.firstOrNull { it.key == stored } ?: ClipboardCardLayout.Regular

/**
 * 多选时每一栏自己的全选（用户 11-11：圈圈放到分栏那里）：固定栏的全选只选固定的，下面那栏只选没固定的，
 * 互不影响。[fixed] 选哪一栏。
 */
internal fun clipboardSectionKeys(cards: List<ClipboardCard>, pins: Set<String>, fixed: Boolean): Set<String> =
    cards.filter { (it.key in pins) == fixed }.mapTo(mutableSetOf()) { it.key }

/** 点一栏的全选圈：这栏没全选上就补齐，已全选就只取消这一栏，另一栏选了的留着。 */
internal fun toggleClipboardSection(selected: Set<String>, section: Set<String>): Set<String> =
    if (section.isNotEmpty() && selected.containsAll(section)) selected - section else selected + section

/** 剪贴板卡片字号（#497，默认 100 = 和现在一样）：给老人看的放大几档，只放大卡片里的字。 */
internal const val CLIPBOARD_CARD_TEXT_SIZE_KEY = "card_text_percent"
internal val CLIPBOARD_CARD_TEXT_SIZE_CHOICES = listOf(100, 115, 130, 150)

internal fun clipboardCardTextPercent(stored: Int): Int = if (stored in CLIPBOARD_CARD_TEXT_SIZE_CHOICES) stored else 100

/**
 * Preference (board prefs): close the clipboard after a text record is put into the text. On by
 * default, as before; off keeps the clipboard (or the search's matches) open to paste several.
 */
internal const val CLIPBOARD_CLOSE_AFTER_PASTE_KEY = "close_after_paste"

/**
 * 卡片上只画得下几行，交给 Text 的只取开头一段。整段长文（几万字的复制）每次排版都要量完整段，
 * 主线程一量几秒，按键排队超时（#536 ColorOS 17 ANR，栈在剪贴板瀑布流测量文字）。点了照样用完整内容。
 */
internal fun clipboardPreviewText(text: String, limit: Int = CLIPBOARD_PREVIEW_CHARS): String {
    val start = firstNonBlankLineStart(text)
    if (text.length - start <= limit) return if (start == 0) text else text.substring(start)
    val maxEnd = start + limit
    val end = if (Character.isHighSurrogate(text[maxEnd - 1])) maxEnd - 1 else maxEnd
    return text.substring(start, end) + "…"
}

/** #941：跳过开头空白行（保留正文首行前导缩进与粘贴原文），O(前导空白行) 扫描零大串切分。 */
private fun firstNonBlankLineStart(text: String): Int {
    var lineStart = 0
    var lineHasNonSpace = false
    for (i in text.indices) {
        val c = text[i]
        if (c == '\n') {
            if (lineHasNonSpace) return lineStart
            lineStart = i + 1
            lineHasNonSpace = false
        } else if (c != '\r' && !c.isWhitespace()) {
            lineHasNonSpace = true
        }
    }
    return if (lineHasNonSpace) lineStart else 0
}

internal const val CLIPBOARD_PREVIEW_CHARS = 400

internal fun clipboardClosesAfterPaste(prefs: android.content.SharedPreferences): Boolean =
    prefs.getBoolean(CLIPBOARD_CLOSE_AFTER_PASTE_KEY, true)

internal fun clipboardClosesAfterPaste(context: Context): Boolean =
    clipboardClosesAfterPaste(context.getSharedPreferences("clipboard_board", Context.MODE_PRIVATE))

/**
 * 「记录下显示可点的片段」（他 12-13，参照微信输入法）：每条文字记录下面一排小块（网址、号码、邮箱、短语、英文词组），
 * 点一块只上屏那一段。默认开。拆法见 [com.kingzcheung.xime.clipboard.ClipboardSnippets]。
 */
internal const val CLIPBOARD_SNIPPETS_KEY = "snippet_chips"

internal fun clipboardShowsSnippets(prefs: android.content.SharedPreferences): Boolean =
    prefs.getBoolean(CLIPBOARD_SNIPPETS_KEY, true)

/** 「粘贴后移到最前」（#299）：点一条历史记录上屏后，这条排回最前面。默认关，顺序照复制时间。 */
internal const val CLIPBOARD_PASTE_TO_TOP_KEY = "paste_to_top"

internal fun clipboardMovesPastedToTop(context: Context): Boolean =
    context.getSharedPreferences("clipboard_board", Context.MODE_PRIVATE).getBoolean(CLIPBOARD_PASTE_TO_TOP_KEY, false)

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ClipboardBoardView(
    textItems: List<ClipboardItem>, images: List<ClipboardImage>, initialImages: Boolean, expanded: Boolean,
    pins: Set<String>, photoAccess: Boolean, failure: ImagePasteFailure?,
    onBack: () -> Unit, onQuickSend: () -> Unit, onSelectText: (String) -> Unit,
    onSelectImage: (ClipboardImage) -> Unit, onSplit: (String, Long) -> Unit, onAddQuick: (Long) -> Unit,
    onPinsChange: (Set<String>) -> Unit, onRemove: (List<ClipboardCard>) -> Unit,
    onPhotoAccess: () -> Unit, onPick: () -> Unit, onSystemPaste: () -> Unit,
    onShare: (ClipboardImage, String?) -> Unit, onPullRemote: (() -> Unit)?, modifier: Modifier = Modifier,
    onAddPinned: (() -> Unit)? = null, onEditText: ((Long, String, String) -> Unit)? = null,
    onDismissFailure: () -> Unit = {},
    onRecognizeDocument: (() -> Unit)? = null,
    /** 长按菜单的「翻译」；null 不显示。密码记录没有这一项。 */
    onTranslateText: ((String) -> Unit)? = null,
    /** 右滑和功能条2 的「收藏」：加入/移出常用语分组。 */
    onToggleFavorite: (String, Boolean) -> Unit = { _, _ -> },
    /** 当前常用语分组 id；成员在这条记录上有黄星。 */
    favoriteGroupId: String? = null,
    /** 展开功能条2 的「复制」：写回系统剪贴板。 */
    onCopyText: ((String) -> Unit)? = null,
    /** 两条功能条的按钮配置；null 表示用默认配置。 */
    bar1Actions: List<String> = ClipboardQuickBarConfig.DEFAULT_BAR1,
    bar2Actions: List<String> = ClipboardQuickBarConfig.DEFAULT_BAR2,
    onQuickBarsSaved: ((List<String>, List<String>) -> Unit)? = null,
    /** Unfixed text records in the whole history; -1 when only [textItems] is known. */
    unpinnedTextTotal: Int = -1,
    onLoadMore: () -> Unit = {},
    /** Clears all unfixed history; receives the unfixed images to remove. Null deletes [textItems] only. */
    onClearUnpinned: ((List<ClipboardCard>) -> Unit)? = null,
    /**
     * 「清空这一类」（12-13）：删掉这一类里没固定、没分组的记录，整个历史都算（没读进面板的页也删）；收到这一类
     * 没固定的图片另删。null 时只删面板里读到的 [textItems]。
     */
    onClearCategory: ((ClipboardFilter, List<ClipboardCard>) -> Unit)? = null,
    /** 这一类在整个历史里有几条没固定、没分组的文字记录，确认框用；null 时只数读到的。 */
    countCategory: (suspend (ClipboardFilter) -> Int)? = null,
    /** 点记录下的一小块上屏：(那一段, 原文)；null 不画那一排小块。 */
    onSelectPart: ((String, String) -> Unit)? = null,
    /** 文字卡片最多几行；[CLIPBOARD_AUTO] 按记录区高度和字号自己算（12-07 起面板都这样）。 */
    cardMaxLines: Int = 4,
    /** 记录卡片的字号，100 = 跟键盘一样（#497）。只放大卡片里的字，顶栏、分栏不变。 */
    cardTextPercent: Int = 100,
    imageHeight: ClipboardImageHeight = ClipboardImageHeight.STANDARD,
    /** 「全部」shows only this many of the newest unfixed pictures; 0 shows them all, [CLIPBOARD_AUTO] two rows' worth. */
    recentImageCount: Int = 0,
    /** 文字固定为一条一横排；图片仍可按来源拼成最近图片横排。 */
    listLayout: Boolean = true,
    /** 紧凑布局：文字一条一行、只靠横线分隔，不画卡片边框（用户 12-06）。 */
    compactLayout: Boolean = false,
    /** 列表模式下每条预览几行（上游 1.16.11）：只参与 [clipboardAutoCardLines] 的行数计算。 */
    listPreviewLines: Int = 1,
    /** The search shown in the board, or null; its chip clears it. */
    searchQuery: String? = null,
    onClearSearch: () -> Unit = {},
    onOpenSearch: (() -> Unit)? = null,
    /** False while the keyboard search field above shows the query: no second copy of it here. */
    searchChip: Boolean = true,
    /** History has reached its capacity: new copies are not being saved. */
    full: Boolean = false,
    /** The manual incognito switch is on: new copies are not being saved; existing records still work. */
    incognito: Boolean = false,
    onIncognitoOff: () -> Unit = {},
    /** 最近截图开着但没有相册权限：「全部」「图片」顶上一行「允许」。 */
    screenshotAccess: Boolean = false,
    onAllowScreenshots: () -> Unit = {},
    onHideScreenshots: () -> Unit = {},
    /** False hides the category / actions row (a short search results area). */
    showControls: Boolean = true,
    /** The "close after paste" switch shown in the more menu; null hides it. */
    closeAfterPaste: Boolean? = null,
    onCloseAfterPasteChange: (Boolean) -> Unit = {},
    /** The user's groups: tabs after the built-in categories, and what is in each. */
    groups: ClipboardGroupState = ClipboardGroupState(),
    /** Tab key to open on instead of 全部 / 图片 (back from the add / edit form). */
    initialTabKey: String? = null,
    /** 工具栏点「常用语」打开但用户尚未建任何分组时，在「全部」顶上给一行新建分组提示（#1135）。 */
    phrasesMissingGroup: Boolean = false,
    newCopyAt: Long? = null,
    onCopyLocated: (Long) -> Unit = {},
    /** Puts records into a group (null: out of their group); they are not fixed. */
    onAssignGroup: (Set<String>, String?) -> Unit = { _, _ -> },
    /** 主页删掉的收藏记录留在收藏里，只是不再出现在主页（用户 12-06）。 */
    onHideFromHome: (Collection<String>) -> Unit = {},
    /** 在收藏里真删了，清掉「只在收藏里」的标记。 */
    onShowOnHome: (Collection<String>) -> Unit = {},
    /**
     * Opens the group settings (new, rename, delete); null hides those entries. The argument is the
     * record whose 分组 menu offered 新建分组 (the new group takes it); null from 管理分组.
     */
    onManageGroups: ((String?) -> Unit)? = null,
    /** Opens Settings › 剪贴板面板 (the switches of this menu and the board's other settings); null hides it. */
    onOpenSettings: (() -> Unit)? = null,
    /** The add (true) or edit form is about to open from this tab. */
    onFormOpen: (ClipboardTab, Boolean) -> Unit = { _, _ -> },
    /** Saves the order a group's records were dragged to while selecting (group id, record keys); null: no sorting. */
    onReorderGroup: ((String, List<String>) -> Unit)? = null,
    /** The order the fixed records were dragged to (record keys); see [inPinOrder]. */
    pinOrder: List<String> = emptyList(),
    /** Saves the dragged order of the fixed records (「排序」 on a fixed record); null: no sorting. */
    onReorderPins: ((List<String>) -> Unit)? = null,
    /** Whether recent gallery photos are included in the screenshot feed. */
    galleryPhotosEnabled: Boolean = false,
    /** 点击面板内按钮、标签与记录时的按键音与振动反馈。 */
    onFeedback: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val appContext = LocalContext.current.applicationContext
    val speaker = remember(appContext) { AppSpeech.get(appContext) }
    // 正在朗读的剪贴板记录（它的 key）；别处的朗读或没在读为 null。
    var speakingKey by remember(speaker) { mutableStateOf(speaker.speaking?.takeIf { it.source == SpeechSource.CLIPBOARD }?.tag) }
    DisposableEffect(speaker) {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val listening = speaker.listen {
            main.post { speakingKey = speaker.speaking?.takeIf { it.source == SpeechSource.CLIPBOARD }?.tag }
        }
        onDispose { listening.close() }
    }
    val tabs = remember(groups) { clipboardTabs(groups) }
    var chosenTab by remember(initialImages) { mutableStateOf<ClipboardTab>(
        tabs.firstOrNull { it.key == initialTabKey }
            ?: ClipboardTab.Category(if (initialImages) ClipboardFilter.IMAGE else ClipboardFilter.ALL)) }
    var manuallyChosen by remember(initialImages) { mutableStateOf(false) }
    fun chooseTab(item: ClipboardTab) {
        manuallyChosen = true
        chosenTab = item
    }
    // A renamed group keeps its tab; a deleted group or hidden category falls back to 全部.
    val tab = tabs.resolve(chosenTab)
    var menu by remember { mutableStateOf(false) }
    var moreAnchor by remember { mutableStateOf(ClipboardMenuAnchor()) }
    var deleteAnchor by remember { mutableStateOf(ClipboardMenuAnchor()) }
    val boardCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val recordsCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val moreBounds = remember { arrayOf(Rect.Zero) }
    val deleteBounds = remember { arrayOf(Rect.Zero) }
    // Each record's drawn bounds, so the long-press highlight is exactly the card (grid cell offsets
    // leave out the grid's content padding).
    val cardBounds = remember { mutableMapOf<String, Rect>() }
    // Deleted records leave at once. Unpinning them first would move a pin into recent history before
    // the delete lands, and the grid would scroll after it.
    var removing by remember { mutableStateOf(emptySet<String>()) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var selecting by remember { mutableStateOf(false) }
    // 「排序」：多选时固定内容排成一条一行，长按拖动（和分组排序一样）；退出多选就结束。
    var sortingPins by remember { mutableStateOf(false) }
    LaunchedEffect(selecting) { if (!selecting) sortingPins = false }
    // Kept passwords the user chose to see (#95); hidden again when the board closes.
    var revealed by remember { mutableStateOf(emptySet<String>()) }
    var pinsExpanded by remember(initialImages) { mutableStateOf(false) }
    // 底部快捷条随浏览方向显隐：上滑隐藏、下滑显示；展开条一次只开一条。
    val quickBarVisible = remember { mutableStateOf(true) }
    // 多选时快捷条常驻：滚动不再把它收起。
    val selectingNow = rememberUpdatedState(selecting)
    LaunchedEffect(selecting) { if (selecting) quickBarVisible.value = true }
    val quickBarScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!selectingNow.value && source == NestedScrollSource.UserInput && kotlin.math.abs(available.y) > 0.5f) {
                    val show = available.y > 0f
                    if (show != quickBarVisible.value) quickBarVisible.value = show
                }
                return Offset.Zero
            }
        }
    }
    var expandedKey by remember { mutableStateOf<String?>(null) }
    // 左滑拉出置顶/分词/删除三项；同一时刻只显示一条，右滑收藏后自动缩回。
    var revealedKey by remember { mutableStateOf<String?>(null) }
    var swipingKey by remember { mutableStateOf<String?>(null) }
    var customizing by remember { mutableStateOf(false) }
    var itemMenu by remember { mutableStateOf<ClipboardItemMenuAnchor?>(null) }
    // The 分组 choice opened from a record's menu, in the same place.
    var groupMenu by remember { mutableStateOf<ClipboardItemMenuAnchor?>(null) }
    // 多选时「分组」键把所选一起放进分组：锚点跟着那颗键走（用户 12-10）。
    var batchGroupAnchor by remember { mutableStateOf<ClipboardMenuAnchor?>(null) }
    val batchGroupBounds = remember { arrayOf(Rect.Zero) }
    // Physical-keyboard focus inside an open record menu or confirmation, and its entries.
    var menuFocus by remember { mutableStateOf(0) }
    val keyboardMenuEntries = remember { arrayOf<List<com.kingzcheung.xime.ui.common.CompactActionMenuEntry>>(emptyList()) }
    var deleting by remember { mutableStateOf<List<ClipboardCard>?>(null) }
    // True while the delete confirmation is the "clear all unfixed" one.
    var clearingAll by remember { mutableStateOf(false) }
    // The category whose unfixed records the delete confirmation clears (「清空「电话」」), or null.
    var clearingCategory by remember { mutableStateOf<ClipboardFilter?>(null) }
    // 确认框不管从哪条路关掉（返回键、实体键盘取消、面板收起），清空的范围都跟着作废；不然下一次删单条会按
    // 「清空未固定」「清空这一类」去删一大片。删单条、删多选的入口也各自先清掉。
    LaunchedEffect(deleting == null) { if (deleting == null) { clearingAll = false; clearingCategory = null } }
    val all = remember(textItems, images, pins, removing, pinOrder) {
        clipboardCards(textItems, images, ClipboardFilter.ALL, pins, pinOrder).filterNot { it.key in removing }
    }
    LaunchedEffect(textItems, images) {
        if (removing.isNotEmpty()) removing = removing.intersect(
            clipboardCards(textItems, images, ClipboardFilter.ALL, pins).mapTo(mutableSetOf()) { it.key })
    }
    // 自动张数要知道面板多宽：先按屏幕宽估，量到真宽度后（悬浮、分屏更窄）再改一次。
    val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.toFloat()
    var boardWidthDp by remember { mutableStateOf(screenWidthDp) }
    val imageCount = if (recentImageCount == CLIPBOARD_AUTO) clipboardAutoImageCount(boardWidthDp, listLayout) else recentImageCount
    val cards = remember(all, tab, groups, pins, imageCount) {
        all.filter { clipboardMatches(it, tab, groups) }.let { shown ->
            // A group's tab shows its records in the order they were dragged to (user 11-14).
            (tab as? ClipboardTab.Group)?.let { groups.inRecordOrder(it.group.id, shown) } ?: shown
        }.let { shown ->
            // 「全部」只留最新几张没固定的图片（用户 11-17）；「图片」页照旧全部显示。
            if ((tab as? ClipboardTab.Category)?.filter == ClipboardFilter.ALL) withRecentImageCount(shown, pins, imageCount)
            else shown
        }
    }
    // 等数据库列表带回这次复制，再决定是否恢复旧分类。主动点选的分类和专用入口优先。
    val newCopy = remember(newCopyAt, textItems) {
        newCopyAt?.let { at -> textItems.firstOrNull { it.timestamp == at && !it.sensitive && !it.isKept } }
    }
    val latestKey = newCopy?.let { ClipboardCard.Text(it).key }
    LaunchedEffect(newCopy, tab.key) {
        val card = ClipboardCard.Text(newCopy ?: return@LaunchedEffect)
        if (!clipboardMatches(card, tab, groups)) {
            // 当前主动浏览别的分类时不抢位置，留到下次普通打开再定位。
            if (manuallyChosen || selecting) return@LaunchedEffect
            chosenTab = tabs.first() // 全部
            pinsExpanded = false
        }
    }
    val keyboard = LocalClipboardKeyboardNavigation.current
    var focusedKey by remember(keyboard?.active, tab.key) { mutableStateOf<String?>(null) }
    // Switching categories or photo feeds must discard outgoing lazy item animations.
    // Keep the grid alive for ordinary history updates and in-category pin folding.
    val gridState = key(tab.key, searchQuery, listLayout, photoAccess, galleryPhotosEnabled) {
        rememberLazyStaggeredGridState()
    }
    // Near the end of what is loaded, read the next page of older history (again after each page
    // arrives, so a sparse category keeps filling until the whole history is read).
    val nearEnd by remember(gridState) { derivedStateOf {
        val info = gridState.layoutInfo
        info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: -1) >= info.totalItemsCount - 30
    } }
    LaunchedEffect(gridState, nearEnd, textItems.size) { if (nearEnd) onLoadMore() }
    val scope = rememberCoroutineScope()
    fun menuPosition(anchorInRoot: Rect, preferSide: Boolean): ClipboardMenuAnchor {
        val boardOrigin = boardCoordinates[0]?.boundsInRoot()?.topLeft ?: Offset.Zero
        val records = recordsCoordinates[0]?.boundsInRoot() ?: Rect.Zero
        val visible = gridState.layoutInfo.visibleItemsInfo.mapNotNull { cell ->
            if (all.none { it.key == cell.key }) return@mapNotNull null
            val rect = Rect(records.left + cell.offset.x, records.top + cell.offset.y,
                records.left + cell.offset.x + cell.size.width, records.top + cell.offset.y + cell.size.height)
                .intersect(records)
            rect.takeIf { it.width > 0 && it.height > 0 }?.translate(-boardOrigin)
        }
        return ClipboardMenuAnchor(anchorInRoot.translate(-boardOrigin), visible, preferSide)
    }
    fun changePinsExpansion(value: Boolean) {
        scope.launch {
            // Reset the scroll anchor before changing the keyed rows. A scrollToItem
            // after removal would reset the lazy item animator and discard fade-out.
            if (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset != 0) {
                gridState.scrollToItem(0)
            }
            pinsExpanded = value
        }
    }
    // 在收藏分组里删是真删；从主页删时，收藏里的记录只从主页移除（用户 12-06）。
    val isFavoriteTab = favoriteGroupId != null && (tab as? ClipboardTab.Group)?.group?.id == favoriteGroupId
    /**
     * 真正执行删除。确认框里的「删除」和不需确认的单条删除共用这一份，
     * 保证两条路径的分流（收藏内真删 / 主页只隐藏 / 清空未固定）完全一致。
     */
    fun deleteRecords(records: List<ClipboardCard>) {
        // 「清空未固定」/「清空某一类」只有接上了回调才算清空；否则按普通删除走。
        val clearAll = onClearUnpinned?.takeIf { clearingAll }
        val clearCategory = clearingCategory?.takeIf { onClearCategory != null }
        clearingAll = false; clearingCategory = null
        val keys = records.mapTo(mutableSetOf()) { it.key }
        // 在收藏里删就是真删；在主页删收藏里的记录，记录留在收藏里，只是不再出现在主页（用户 12-06）。
        val keep = if (clearAll != null || clearCategory != null || isFavoriteTab) emptyList() else records.filter {
            favoriteGroupId != null && groups.members[it.key] == favoriteGroupId
        }
        val gone = records.filterNot { it in keep }
        // 12-19 他：右滑收藏后立即在主页删除，收藏里没有记录，要关掉剪贴板重进才出现。
        // 主页删收藏记录只是隐藏（记录还在库里），不能放进 removing：all 会在所有页过滤掉它，
        // 而清理又在 textItems 里查得到它，removing 永远清不掉；只把真删掉的记录放进 removing。
        removing = (removing - keep.mapTo(mutableSetOf()) { it.key }) + gone.map { it.key }
        if (keep.isNotEmpty()) onHideFromHome(keep.map { it.key })
        when {
            clearCategory != null -> onClearCategory?.invoke(clearCategory, gone)
            clearAll != null -> clearAll.invoke(gone)
            else -> if (gone.isNotEmpty()) onRemove(gone)
        }
        val goneKeys = gone.mapTo(mutableSetOf()) { it.key }
        if (goneKeys.isNotEmpty()) {
            onPinsChange(pins - goneKeys)
            // A deleted record leaves its group.
            goneKeys.filter { it in groups.members }.takeIf { it.isNotEmpty() }?.let { onAssignGroup(it.toSet(), null) }
        }
        if (isFavoriteTab) onShowOnHome(keys)
        selected = emptySet(); selecting = false
    }
    /**
     * 删除入口统一走这里：**只有多选（含全选）并且超过一条**才弹二次确认（用户 12-10）。
     * 左滑删除、功能条/长按菜单的「删除」、多选里只勾了一条，都直接删——都是单条、可再复制回来的操作。
     */
    fun requestDelete(records: List<ClipboardCard>, anchor: ClipboardMenuAnchor) {
        if (records.size > 1) {
            deleteAnchor = anchor
            deleting = records
        } else {
            deleteRecords(records)
        }
    }
    LaunchedEffect(cards) {
        selected = selected.intersect(cards.mapTo(mutableSetOf()) { it.key })
    }
    LaunchedEffect(all, tab.key, pinsExpanded, failure) {
        // Anchors capture the visible grid at opening time. A background copy/update
        // can move a surviving record too; do not keep an obsolete source rectangle.
        menu = false; itemMenu = null; groupMenu = null; deleting = null; expandedKey = null; revealedKey = null
    }
    // A group keeps its records (never cleared or trimmed with history) without fixing them.
    fun assignGroup(keys: Set<String>, groupId: String?) = onAssignGroup(keys, groupId)
    val addPinned = onAddPinned?.let { add -> { onFormOpen(tab, true); add() } }
    val editText = onEditText?.let { edit -> { id: Long, text: String, code: String -> onFormOpen(tab, false); edit(id, text, code) } }
    DisposableEffect(keyboard) { onDispose { keyboard?.attach(null) } }
    CompositionLocalProvider(LocalClipboardFeedback provides onFeedback) {
    BoxWithConstraints(modifier.fillMaxSize().keyboardPanelBackground(colors.surface).testTag("clipboard-board")
        .onGloballyPositioned { boardCoordinates[0] = it }) {
        val menuDensity = LocalDensity.current
        LaunchedEffect(constraints.maxWidth, constraints.maxHeight, menuDensity.density, menuDensity.fontScale) {
            // The source rectangles are opening-time snapshots. Resizing must not reuse stale anchors.
            menu = false; itemMenu = null; groupMenu = null; deleting = null
        }
        val list = remember(cards, listLayout) { clipboardListLayout(listLayout, cards) }
        val columns = if (list) 1 else clipboardColumnCount(maxWidth.value)
        val measuredWidth = maxWidth.value
        SideEffect { if (boardWidthDp != measuredWidth) boardWidthDp = measuredWidth }
        val compactControls = maxWidth.value / LocalDensity.current.fontScale < 360f
        val content = remember(cards, pins, columns, pinsExpanded) {
            clipboardBoardContent(cards, pins, columns, pinsExpanded)
        }
        val pinsActuallyExpanded = pinsExpanded && content.pinsCollapsible
        // 列表: recent pictures share one sideways row (user 11-14).
        val strip = remember(content, list) { if (list) clipboardImageStrip(content.recent) else null }
        val visibleCards = remember(content, strip) { if (strip == null) content.visible else content.pinned + strip.ordered }
        fun inStrip(key: String?) = strip?.images?.any { it.key == key } == true
        /** The grid cell showing [key]: its own, or the picture row for a picture in it. */
        fun visibleCell(key: String) = gridState.layoutInfo.visibleItemsInfo.firstOrNull {
            it.key == key || (inStrip(key) && it.key == CLIPBOARD_IMAGE_STRIP_KEY)
        }
        val focused = focusedKey?.takeIf { key -> visibleCards.any { it.key == key } }
            ?: visibleCards.firstOrNull()?.key
        val showScreenshotAccess = screenshotAccess && searchQuery == null &&
            (tab as? ClipboardTab.Category)?.filter.let { it == ClipboardFilter.ALL || it == ClipboardFilter.IMAGE }
        val gridKeys = remember(content, strip, failure != null, full, incognito, showScreenshotAccess, selecting) {
            buildList {
                if (incognito) add("incognito")
                if (full) add("full")
                if (failure != null) add("failure")
                if (showScreenshotAccess) add("screenshot-access")
                if (selecting && content.pinned.isNotEmpty()) add("select-fixed")
                addAll(content.pinned.map { it.key })
                if (content.pinned.isNotEmpty() && content.recent.isNotEmpty()) add("pins-end")
                if (selecting && content.recent.isNotEmpty()) add("select-recent")
                if (strip == null) addAll(content.recent.map { it.key })
                else {
                    addAll(strip.before.map { it.key })
                    if (strip.images.isNotEmpty()) add(CLIPBOARD_IMAGE_STRIP_KEY)
                    addAll(strip.after.map { it.key })
                }
            }
        }
        // 卡片实际可见才算看过：停留在旧记录又收起时，下次仍能跳到新复制。
        val latestVisible by remember(gridState, latestKey) { derivedStateOf {
            latestKey != null && gridState.layoutInfo.visibleItemsInfo.any { it.key == latestKey }
        } }
        LaunchedEffect(newCopy, latestVisible) {
            if (latestVisible && newCopy != null) onCopyLocated(newCopy.timestamp)
        }
        LaunchedEffect(focused, keyboard?.active, gridKeys) {
            if (keyboard?.active == true) {
                val index = gridKeys.indexOf(if (inStrip(focused)) CLIPBOARD_IMAGE_STRIP_KEY else focused)
                val visible = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == gridKeys.getOrNull(index) }
                if (index >= 0 && (visible == null || visible.offset.y < gridState.layoutInfo.viewportStartOffset ||
                    visible.offset.y + visible.size.height > gridState.layoutInfo.viewportEndOffset)) gridState.scrollToItem(index)
            }
        }
        fun itemAnchor(card: ClipboardCard, oneLine: Boolean): ClipboardItemMenuAnchor? {
            val cell = visibleCell(card.key) ?: return null
            val region = recordsCoordinates[0]?.boundsInRoot() ?: return null
            val bounds = (cardBounds[card.key] ?: Rect(region.left + cell.offset.x, region.top + cell.offset.y,
                region.left + cell.offset.x + cell.size.width, region.top + cell.offset.y + cell.size.height))
                .intersect(region)
            return ClipboardItemMenuAnchor(card, menuPosition(bounds, true).copy(corner = clipboardCardCorner(oneLine)))
        }
        fun openItemMenu(card: ClipboardCard, oneLine: Boolean) {
            val anchor = itemAnchor(card, oneLine) ?: return
            menuFocus = 0
            itemMenu = anchor
        }
        // 功能条2 的按钮，与长按菜单共用同一套锚点、确认弹窗和分组菜单。
        fun quickActions(card: ClipboardCard.Text): List<ClipboardQuickAction> {
            val text = card.item.text
            val id = card.item.id
            val code = card.item.code
            val pinned = card.key in pins
            val favorite = favoriteGroupId != null && groups.members[card.key] == favoriteGroupId
            val anchor = itemAnchor(card, card.key in pins)
            val all = buildList {
                add(ClipboardQuickAction(Icons.Default.ContentCut, "分词", "clipboard-quick-split",
                    configId = ClipboardQuickBarConfig.BAR2_SPLIT) { onSplit(text, id) })
                if (!card.item.sensitive) onTranslateText?.let { translate ->
                    add(ClipboardQuickAction(Icons.Default.Translate, "翻译", "clipboard-quick-translate",
                        configId = ClipboardQuickBarConfig.BAR2_TRANSLATE) { translate(text) })
                }
                if (favoriteGroupId != null) {
                    add(ClipboardQuickAction(Icons.Default.Star, if (favorite) "取消收藏" else "收藏", "clipboard-quick-favorite",
                        configId = ClipboardQuickBarConfig.BAR2_FAVORITE) { onToggleFavorite(card.key, !favorite) })
                }
                editText?.let { edit ->
                    add(ClipboardQuickAction(Icons.Default.Edit, "编辑", "clipboard-quick-edit",
                        configId = ClipboardQuickBarConfig.BAR2_EDIT) { edit(id, text, code) })
                }
                add(ClipboardQuickAction(Icons.Default.PushPin, if (pinned) "取消置顶" else "置顶", "clipboard-quick-pin",
                    configId = ClipboardQuickBarConfig.BAR2_PIN) {
                    onPinsChange(if (pinned) pins - card.key else pins + card.key)
                })
                add(ClipboardQuickAction(Icons.Default.DoneAll, "多选", "clipboard-quick-select",
                    configId = ClipboardQuickBarConfig.BAR2_SELECT) {
                    selecting = true; selected = setOf(card.key); expandedKey = null
                })
                if (anchor != null) {
                    add(ClipboardQuickAction(Icons.Default.DeleteOutline, "删除", "clipboard-quick-delete", colors.error,
                        configId = ClipboardQuickBarConfig.BAR2_DELETE) {
                        requestDelete(listOf(card), anchor.position); expandedKey = null
                    })
                    if (groups.groups.isNotEmpty() || onManageGroups != null)
                        add(ClipboardQuickAction(Icons.Default.Folder, "分组", "clipboard-quick-group",
                            configId = ClipboardQuickBarConfig.BAR2_GROUP) {
                            groupMenu = anchor; expandedKey = null
                        })
                }
                onCopyText?.let { copy ->
                    add(ClipboardQuickAction(Icons.Default.ContentCopy, "复制", "clipboard-quick-copy",
                        configId = ClipboardQuickBarConfig.BAR2_COPY) {
                        copy(text); expandedKey = null
                    })
                }
            }
            return bar2Actions.mapNotNull { id -> all.firstOrNull { it.configId == id } }
        }
        SideEffect {
            keyboard?.attach { action ->
                val focusedCard = visibleCards.firstOrNull { it.key == (focusedKey?.takeIf { key -> key in gridKeys } ?: focused) }
                // Physical keys: Space opens the record menu, arrows move inside it, Enter runs the
                // highlighted action, Delete asks to delete the record, Esc closes the menu first.
                val openMenu = itemMenu ?: groupMenu
                if (openMenu != null || deleting != null) {
                    val entries = keyboardMenuEntries[0]
                    when (action) {
                        ClipboardNavigation.UP, ClipboardNavigation.LEFT ->
                            menuFocus = (menuFocus - 1).coerceAtLeast(0)
                        ClipboardNavigation.DOWN, ClipboardNavigation.RIGHT ->
                            menuFocus = (menuFocus + 1).coerceAtMost((entries.size - 1).coerceAtLeast(0))
                        ClipboardNavigation.CONFIRM -> entries.getOrNull(menuFocus)?.takeIf { it.enabled }?.let { entry ->
                            itemMenu = null; groupMenu = null; deleting = null; menuFocus = 0; entry.onClick()
                        }
                        ClipboardNavigation.CANCEL -> { itemMenu = null; groupMenu = null; deleting = null }
                        else -> Unit
                    }
                    return@attach true
                }
                if (menu && action == ClipboardNavigation.CANCEL) { menu = false; return@attach true }
                if (!menu && !selecting && action == ClipboardNavigation.MENU) {
                    // 文字框不再弹菜单；图片仍保留原来的操作入口。
                    focusedCard?.let { card ->
                        if (card !is ClipboardCard.Text) openItemMenu(card, content.pinned.any { it.key == card.key })
                    }
                    return@attach true
                }
                if (!menu && !selecting && action == ClipboardNavigation.DELETE) {
                    focusedCard?.let { card ->
                        val cell = visibleCell(card.key)
                        val region = recordsCoordinates[0]?.boundsInRoot()
                        if (cell != null && region != null) {
                            requestDelete(listOf(card), menuPosition(Rect(region.left + cell.offset.x,
                                region.top + cell.offset.y, region.left + cell.offset.x + cell.size.width,
                                region.top + cell.offset.y + cell.size.height).intersect(region), true))
                            menuFocus = 0
                        }
                    }
                    return@attach true
                }
                if (!menu && !selecting && itemMenu == null && groupMenu == null && deleting == null) {
                    if (action == ClipboardNavigation.CONFIRM) {
                        visibleCards.firstOrNull { it.key == (focusedKey?.takeIf { key -> key in gridKeys } ?: focused) }?.let { card ->
                            when (card) {
                                is ClipboardCard.Text -> onSelectText(card.item.text)
                                is ClipboardCard.Image -> onSelectImage(card.item)
                            }
                            keyboard.close()
                        }
                    } else {
                        focusedKey = nextClipboardKey(visibleCards.map { it.key }, focusedKey?.takeIf { it in gridKeys } ?: focused, action, columns,
                            gridState.layoutInfo.visibleItemsInfo.map { ClipboardCell(it.key.toString(),
                                it.offset.x, it.offset.y, it.size.width, it.size.height) })
                    }
                }
                false
            }
        }

        Column(Modifier.fillMaxSize()) {
            if (showControls) Row(Modifier.fillMaxWidth().clipboardPanelExpandGesture()
                .testTag("clipboard-controls").padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (selecting) {
                    // 退出、删除都挪到下方常驻条（用户 12-05）；这行只留计数和固定所选。
                    Text("已选 ${selected.size}", color = colors.onSurface,
                        fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp)
                            .testTag("clipboard-selected-count"))
                    Spacer(Modifier.weight(1f))
                    val unpin = selected.isNotEmpty() && selected.all { it in pins }
                    // 批量收藏 / 放入分组 / 固定，三键并排，固定仍在最右（用户 12-10）。
                    if (favoriteGroupId != null) {
                        val allFavorite = selected.isNotEmpty() && selected.all { groups.members[it] == favoriteGroupId }
                        CompactClipboardAction(Icons.Default.Star,
                            if (allFavorite) "取消收藏所选" else "收藏所选", {
                            selected.forEach { onToggleFavorite(it, !allFavorite) }
                            selecting = false
                            selected = emptySet()
                        }, "clipboard-favorite", enabled = selected.isNotEmpty(),
                            label = if (compactControls) null else if (allFavorite) "取消收藏" else "收藏")
                    }
                    if (onManageGroups != null || groups.ownGroups.isNotEmpty()) {
                        CompactClipboardAction(Icons.Default.Folder, "把所选放入分组", {
                            batchGroupAnchor = menuPosition(batchGroupBounds[0], false)
                        }, "clipboard-batch-group", enabled = selected.isNotEmpty(),
                            label = if (compactControls) null else "分组",
                            modifier = Modifier.onGloballyPositioned { batchGroupBounds[0] = it.boundsInRoot() })
                    }
                    CompactClipboardAction(if (unpin) Icons.Default.LockOpen else Icons.Default.PushPin,
                        if (unpin) "取消固定所选" else "固定所选", {
                        onPinsChange(if (unpin) pins - selected else pins + selected)
                        selecting = false
                        selected = emptySet()
                    }, "clipboard-pin", enabled = selected.isNotEmpty(),
                        label = if (compactControls) null else if (unpin) "取消固定" else "固定")
                } else {
                    // 深处不再顶「最新」按钮（用户 12-07）：进剪贴板一律从最顶上开始，翻下去就是往下看历史。
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        searchQuery?.takeIf { searchChip }?.let { query ->
                            CompactClipboardFilter("🔍 $query ✕", true, onClearSearch,
                                Modifier.testTag("clipboard-search-chip"))
                        }
                        tabs.forEach { item ->
                            CompactClipboardFilter(item.label, tab.key == item.key, { chooseTab(item) },
                                Modifier.testTag("clipboard-filter:${item.key}"))
                        }
                    }
                    if (content.pinsCollapsible) {
                        Box(Modifier.heightIn(min = PanelCategoryHeight).clip(RoundedCornerShape(50))
                            .semantics { stateDescription = if (pinsActuallyExpanded) "已展开" else "已收起" }
                            .clickable(role = Role.Button,
                                onClickLabel = if (pinsActuallyExpanded) "收起" else "展开全部 ${content.pinnedCount} 条固定内容") {
                                onFeedback?.invoke()
                                changePinsExpansion(!pinsExpanded)
                            }.testTag("clipboard-pins-toggle").padding(horizontal = 2.dp),
                            contentAlignment = Alignment.Center) {
                            PinsFoldPill(if (pinsActuallyExpanded) "收起"
                                else if (compactControls) "${content.pinnedCount}" else "固定 ${content.pinnedCount}",
                                pinsActuallyExpanded, colors.onSurface)
                        }
                    }
                    // 顶部只留设置：搜索、新增 (+) 都挪到下方功能条1，更多 (…) 也挪到功能条1。
                    onOpenSettings?.let {
                        CompactClipboardAction(Icons.Default.Settings, "设置剪贴板", it, "clipboard-top-settings")
                    }
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().testTag("clipboard-records-region")
                .onGloballyPositioned { recordsCoordinates[0] = it }
                // 左右滑改由每条文字自己处理（右滑收藏、左滑出快捷键），不再整页切换分组。
                .clipboardPanelCollapseGesture(!selecting && !menu && itemMenu == null && groupMenu == null && deleting == null &&
                    expandedKey == null && revealedKey == null && swipingKey == null) {
                    !gridState.canScrollBackward
                }) {
                val expansion = LocalClipboardPanelExpansion.current
                val density = LocalDensity.current
                // Expanding exposes more records, not taller cards. Use the normal keyboard's
                // records area even at the expanded endpoint, so releasing cannot reflow the grid.
                val chromeHeight = remember(expansion, maxWidth, density.fontScale) {
                    expansion?.let { kotlin.math.round(it.height) - maxHeight.value } ?: 0f
                }
                val stableRecordsHeight = expansion?.let { (it.collapsedHeight - chromeHeight).coerceAtLeast(0f) }
                    ?: maxHeight.value
                val pinnedHeight = clipboardPinnedPreviewHeight(stableRecordsHeight).dp
                // The list layout's picture row: every picture the same small square, the row scrolls sideways.
                val stripHeight = pinnedHeight.coerceAtLeast(ClipboardImageMinHeight.dp)
                val lines = if (cardMaxLines == CLIPBOARD_AUTO)
                    clipboardAutoCardLines(stableRecordsHeight, cardTextPercent, density.fontScale, list, listPreviewLines) else cardMaxLines
                @Composable
                fun RecordCard(card: ClipboardCard, fixedRecords: Boolean, previewHeight: Dp?, modifier: Modifier,
                               divider: Boolean = false, firstRow: Boolean = false) {
                    val chosen = card.key in selected
                    val cardDensity = if (cardTextPercent == 100) density
                        else androidx.compose.ui.unit.Density(density.density, density.fontScale * cardTextPercent / 100f)
                    val isText = card is ClipboardCard.Text
                    // 紧凑布局只作用于文字记录：一条一行、不画卡片框；图片仍然是一张图。
                    val compact = compactLayout && isText
                    val pinned = card.key in pins
                    val favorite = favoriteGroupId != null && groups.members[card.key] == favoriteGroupId
                    val itemExpanded = isText && expandedKey == card.key && !selecting
                    val swipeRevealed = revealedKey == card.key
                    // 右侧常驻「搜索 + 展开」两个键（加右边 4dp 内距）：文字右侧要让出它们的位置，
                    // 否则文字截断到这儿会和 🔍 叠在一起（12-18 他：🔍 与文字重叠，缩短截断为它让位）。
                    val actionsReserve = if (isText && !selecting) with(cardDensity) { 48.sp.toDp() + 8.dp } else 0.dp
                    val context = LocalContext.current
                    val searchState = remember(card.key) { ClipboardSearchMenuState() }
                    // 左滑拉出三个快捷键：一块刚好放下三个 56dp 方块的宽度（用户 12-05 要求滑动距离短一些）。
                    val revealWidth = 168.dp
                    val revealWidthPx = with(density) { revealWidth.toPx() }
                    // 右滑收藏只要拖过一个半汉字的距离；左滑拉出及拖回关闭的阈值提前到四分之一，不必推到底（12-21 他：只提前左滑来回，右滑收藏不变）。
                    val favoriteThresholdPx = with(density) { 52.dp.toPx() }
                    val revealThresholdPx = revealWidthPx * .25f
                    // 位移只有一个来源：拖动时直接写，松手后才用动画收敛到端点。
                    // 旧写法「拖动读一份、松手换另一套 animateFloatAsState」会在松手瞬间跳回 0 再滑过去，
                    // 看起来就是抽搐；而且每帧在 composition 里读位移会让 pointerInput 跟着重建，
                    // 手势被自己打断（用户 12-06）。这里位移只在绘制阶段读，拖动不触发重组。
                    var swipeX by remember(card.key) { mutableFloatStateOf(0f) }
                    val settleJob = remember(card.key) { arrayOfNulls<Job>(1) }
                    // 正在收敛的目标：同一个目标已经在跑就不再重启。
                    // 右滑归位时 collapse() 带着手指速度起了弹簧，紧接着 revealedKey 变化让下面的
                    // LaunchedEffect 又喊一次 settleTo(0f)；不拦住的话会把带初速度的动画掐掉重开，
                    // 速度又被清零（12-20 他：顿感主要不是这里，但这里不拦，新换的初速度弹簧也会被废掉）。
                    val settleTarget = remember(card.key) { arrayOfNulls<Float>(1) }
                    // 左滑露出的三个键：绘制和命中都走同一份动作，点条带和点按钮是同一件事。
                    val textCard = card as? ClipboardCard.Text
                    val pinAction = { onPinsChange(if (pinned) pins - card.key else pins + card.key) }
                    val splitAction = { textCard?.let { onSplit(it.item.text, it.item.id) } }
                    val deleteAction = {
                        val anchor = itemAnchor(card, previewHeight == ClipboardPinnedRowHeight)
                        if (anchor != null) requestDelete(listOf(card), anchor.position)
                    }
                    // 收藏状态与回调走 rememberUpdatedState：手势若沿用旧的 lambda，读到的仍是最新值，
                    // 不会出现「收藏后再右滑变成又收藏一次、取消不掉」（用户 12-06）。
                    val favoriteNow by rememberUpdatedState(favorite)
                    val toggleFavorite by rememberUpdatedState(onToggleFavorite)
                    // 自动归位 / 拉出到底共用同一个临界阻尼弹簧（12-20 他：不再固定时长 tween）。
                    // releaseVelocity 是松手瞬间手指的横向速度（px/s）：朝目标方向的接上，掉头的不接
                    // （不然松手前在往反方向甩，卡片会先顺着手指多走一截再回头）。
                    // 朝目标速度上限取 omega*|剩余距离|：临界阻尼下超过它就会冲过端点再弹回来。
                    fun settleTo(target: Float, releaseVelocity: Float = 0f) {
                        if (settleJob[0]?.isActive == true && settleTarget[0] == target) return
                        settleTarget[0] = target
                        settleJob[0]?.cancel()
                        val from = swipeX
                        val delta = target - from
                        if (delta == 0f) { settleJob[0] = null; return }
                        val direction = kotlin.math.sign(delta)
                        val maxStartSpeed = kotlin.math.sqrt(CLIPBOARD_SWIPE_STIFFNESS) * kotlin.math.abs(delta)
                        val startVelocity = direction * (releaseVelocity * direction).coerceIn(0f, maxStartSpeed)
                        settleJob[0] = scope.launch {
                            animate(from, target, initialVelocity = startVelocity,
                                animationSpec = ClipboardSwipeSettleSpec) { value, _ -> swipeX = value }
                        }
                    }
                    fun collapse(releaseVelocity: Float = 0f) {
                        revealedKey = null
                        settleTo(0f, releaseVelocity)
                    }
                    fun reveal(releaseVelocity: Float) {
                        expandedKey = null
                        revealedKey = card.key
                        settleTo(-revealWidthPx, releaseVelocity)
                    }
                    // 展开功能条2、多选、弹菜单时这一条不能再滑：一旦关掉，把还露在外面的部分收回去。
                    val swipeEnabled = isText && !selecting && itemMenu == null && groupMenu == null &&
                        deleting == null && !itemExpanded
                    // 别的条目被拉出、这一条不能再滑时，自己收回去。
                    // 照旧走 settleTo(0f) 的平滑归位动画（12-16 他：不要瞬间归位太生硬）。
                    // 另一条开始滑时就把这条的 revealedKey 清掉，让它在手指滑新条的时候就平滑收回去，
                    // 不再等新条松手后两条回弹动画一起跑（之前 120Hz 下这时会闪出三键）。
                    LaunchedEffect(swipeRevealed, swipeEnabled) {
                        if ((!swipeRevealed || !swipeEnabled) && swipeX != 0f) settleTo(0f)
                    }
                    androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides cardDensity) {
                    BoxWithConstraints(modifier) {
                        // 紧凑布局没有卡片框，圆角只留给左右滑时露出的黄底和三个键（比卡片小一点，
                        // 因为它只映着一条文字的高度）。
                        val cornerDp = if (compact) 8.dp else clipboardCardCorner(previewHeight == ClipboardPinnedRowHeight)
                        val shape = RoundedCornerShape(cornerDp)
                        val cornerPx = with(density) { cornerDp.toPx() }
                        // 紧凑布局一条一行、上下都没有卡片框，露出层就画成一块方角色带（圆角只留在卡片
                        // 自己的裁剪上），这样色带的上下边是直的，能一路顶到上下两条分割线（用户 12-10）。
                        val bandCornerPx = if (compact) 0f else cornerPx
                        // 紧凑布局每条卡片下面还有一条分隔线，也在这一格的范围内：露出层要把它让出来，
                        // 否则底色会盖住分隔线（用户 12-10）。
                        val dividerPx = with(density) { if (compact && divider) .5.dp.toPx() else 0f }
                        // 相邻两条之间还留着 6dp 行距（见 records 里的 verticalItemSpacing）：色带要往上
                        // 补出这段行距，恰好贴上一条的分割线；每栏第一条上面没有线，不补（用户 12-10）。
                        val rowGapPx = with(density) { 6.dp.toPx() }
                        val topOutsetPx = if (compact && !firstRow) rowGapPx else 0f
                        // 左滑三键、右滑收藏的底和三键文字都画进卡片自己那一个 drawWithContent（卡片平移也在那）：
                        // 以前分成两个兄弟节点各自读 swipeX，前一条回位动画和另一条拖动叠加时，120Hz 下
                        // 偶发一帧底色/按钮比卡片慢半拍，置顶/分词/删除键从卡片底下闪出来（用户 12-16）。
                        // 同一节点同一次 read 同一个 x，绘制指令永远是同一帧的。
                        val swipeLabelStyle = LocalTextStyle.current.merge(TextStyle(color = Color.White,
                            fontSize = 14.sp, fontWeight = FontWeight.Medium))
                        val swipeTextMeasurer = rememberTextMeasurer()
                        val swipeLabels = remember(swipeTextMeasurer, swipeLabelStyle, favorite) {
                            listOf("置顶", "分词", "删除", if (favorite) "取消收藏" else "收藏")
                                .map { swipeTextMeasurer.measure(it, swipeLabelStyle, maxLines = 1, softWrap = false) }
                        }
                        val highlighted = chosen || keyboard?.active == true && card.key == focused
                        val liquid = com.kingzcheung.xime.ui.theme.LiquidGlass.surfacesOn()
                        val cardBackground = frostedKeyColor(
                            if (highlighted) colors.secondaryContainer else clipboardCardColor(),
                            colors.onSurface, LocalKeyboardInputPreferences.current.frostedGlass)
                        // 展开时外层这张就是文字框：底色/描边画在这里，里面的卡片只负责内容。
                        // 位移、露出的底色和三键文字全在这一个 drawWithContent 里按同一个 x 画：
                        // 不用 graphicsLayer 的 translationX（渲染线程异步取值会和同帧烘进 canvas 的底色错开），
                        // 也不拆成兄弟节点各读一次 swipeX（前一条回位和另一条拖动叠加时 120Hz 会闪出三键）。
                        // 也不用 offset（那会每帧重新布局）。
                        Box(Modifier.fillMaxWidth()
                            .drawWithContent {
                                val x = swipeX
                                // 露出的底色/三键只在真正滑开时画：归位动画最后两帧 |x| 不到半个像素，
                                // 圆角矩形布尔差集在这种几乎重合的路径上容易退化，这一层直接收掉（卡片照常平移）。
                                if (isText && !selecting && kotlin.math.abs(x) >= 0.5f) {
                                    val top = -topOutsetPx
                                    val bottom = (size.height - dividerPx).coerceAtLeast(top)
                                    val height = (bottom - top).coerceAtLeast(0f)
                                    val cell = Path().apply {
                                        addRoundRect(RoundRect(0f, top, size.width, bottom, bandCornerPx, bandCornerPx))
                                    }
                                    val movedCard = Path().apply {
                                        addRoundRect(RoundRect(x, top, size.width + x, bottom, bandCornerPx, bandCornerPx))
                                    }
                                    // 用两层裁剪（先裁到这一格，再把卡片占的区域挖掉）代替 Path.op 布尔差集（12-18）：
                                    // 常规布局圆角 12dp，归位最后两帧两个圆角矩形几乎重合，Path.op 偶尔退化成异常路径，
                                    // 那一帧露出的色带/按钮就会闪一下；紧凑布局圆角是 0 的直角矩形，所以一直正常。
                                    clipPath(cell) {
                                        clipPath(movedCard, ClipOp.Difference) {
                                            if (x > 0f) {
                                                // 右滑收藏：星星黄只铺在卡片右移后空出来的那一块，文字靠左跟着卡片左边界裁。
                                                drawRect(ClipboardFavoriteYellow, Offset(0f, top), Size(size.width, height))
                                                val favoriteLabel = swipeLabels[3]
                                                drawText(favoriteLabel, topLeft = Offset(12.dp.toPx(),
                                                    (size.height - favoriteLabel.size.height) / 2f))
                                            } else {
                                                // 左滑露出的三项快捷键：三个等宽色带和文字列同一几何；第一块往左多画
                                                // cornerPx 垫在卡片后面，填平圆角缺口露出的月牙（用户 12-10）。
                                                val buttonWidthPx = revealWidthPx / 3f
                                                val start = size.width - revealWidthPx
                                                drawRect(ClipboardSwipePinColor, Offset(start - cornerPx, top),
                                                    Size(buttonWidthPx + cornerPx, height))
                                                drawRect(ClipboardSwipeSplitColor, Offset(start + buttonWidthPx, top),
                                                    Size(buttonWidthPx, height))
                                                drawRect(ClipboardSwipeDeleteColor, Offset(start + 2 * buttonWidthPx, top),
                                                    Size((size.width - start - 2 * buttonWidthPx).coerceAtLeast(0f), height))
                                                for (i in 0 until 3) {
                                                    val layout = swipeLabels[i]
                                                    val centerX = start + (i + 0.5f) * buttonWidthPx
                                                    drawText(layout, topLeft = Offset(
                                                        centerX - layout.size.width / 2f,
                                                        (size.height - layout.size.height) / 2f))
                                                }
                                            }
                                        }
                                    }
                                }
                                // x 是否为 0 都走同一条平移绘制路径，归位最后一帧不再在两个绘制分支之间切换。
                                withTransform({ translate(left = x) }) { this@drawWithContent.drawContent() }
                            }
                            .then(if (compact) Modifier else Modifier.clip(shape).background(cardBackground)
                                .then(if (!highlighted && liquid) Modifier.liquidGlassEdge(clipboardCardCorner(previewHeight == ClipboardPinnedRowHeight))
                                    else Modifier.border(if (highlighted) 2.dp else .5.dp,
                                        if (highlighted) colors.primary
                                        else colors.onSurface.copy(alpha = if (colors.surface.isNearBlack()) idleBorderAlpha(colors.surface) else .08f), shape)))
                            .then(if (compact) Modifier.clip(shape) else Modifier)
                            .clipboardCardSwipe(
                                enabled = swipeEnabled,
                                revealWidthPx = revealWidthPx,
                                favoriteThresholdPx = favoriteThresholdPx,
                                revealThresholdPx = revealThresholdPx,
                                startOffset = { if (revealedKey == card.key) -revealWidthPx else 0f },
                                onOffsetChange = {
                                    // 拖动接管时先掐掉还没跑完的回弹动画，保证同一时刻只有一个写者
                                    // （否则动画和手指各写一份，卡片会在两个位置之间来回跳）。
                                    settleJob[0]?.cancel(); settleJob[0] = null; settleTarget[0] = null
                                    swipeX = it
                                },
                                onDraggingChange = {
                                    swipingKey = if (it) card.key else null
                                    // 开始滑另一条：清掉前一条的 revealedKey，它的 LaunchedEffect 会平滑动画归位，
                                    // 不瞬间跳回 0（12-16 他：保留归位动画），也不留在旁边等新条松手。
                                    if (it && revealedKey != null && revealedKey != card.key) revealedKey = null
                                },
                                onFavorite = { toggleFavorite(card.key, !favoriteNow); collapse() },
                                onReveal = { reveal(it) },
                                onCollapse = { collapse(it) },
                                // 卡片位移只是绘制阶段的平移，布局位置没变，三个键的点击区仍然被卡片和
                                // 卡片右侧的 (ˇ) 压着（用户 12-06：三个键没反应，删除键还和 (ˇ) 重合）。
                                // 手势这边按露出来的条带自己判，判中就消费掉，两个都收不到。
                                onStripTap = { fraction ->
                                    when {
                                        fraction < 1f / 3f -> pinAction()
                                        fraction < 2f / 3f -> splitAction()
                                        else -> deleteAction()
                                    }
                                    collapse()
                                })
                            .onGloballyPositioned { cardBounds[card.key] = it.boundsInRoot() }
                            .testTag("clipboard-card-wrap:${card.key}")) {
                            Column {
                                Box(Modifier.fillMaxWidth()
                                    .then(if (previewHeight != null) Modifier.height(previewHeight) else Modifier)) {
                                    ClipboardRecordCard(card = card, pinned = pinned, chosen = chosen, maxLines = lines,
                                        masked = card is ClipboardCard.Text && card.item.sensitive && card.key !in revealed,
                                        selecting = selecting, keyboardFocused = keyboard?.active == true && card.key == focused,
                                        previewHeight = previewHeight, imageHeight = imageHeight, recordsHeightDp = stableRecordsHeight,
                                        favorite = favorite, transparent = isText && itemExpanded,
                                        compact = compact, trailingActions = actionsReserve,
                                        // 小块（上游 1.16.12）：紧凑布局不显示，记下的密码、多选、固定行也不显示。
                                        onSnippet = (card as? ClipboardCard.Text)?.takeIf {
                                            !it.item.sensitive && !selecting && previewHeight == null && !compact
                                        }?.let { text -> onSelectPart?.let { select -> { part: String -> select(part, text.item.text) } } },
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = {
                                            focusedKey = card.key
                                            if (swipeRevealed) collapse()
                                            else if (selecting) selected = if (chosen) selected - card.key else selected + card.key
                                            else when (card) {
                                                is ClipboardCard.Text -> onSelectText(card.item.text)
                                                is ClipboardCard.Image -> onSelectImage(card.item)
                                            }
                                        }, onLongClick = {
                                            // 文字和图片长按都进多选（用户 12-05）：图片不再弹长按菜单。
                                            if (!selecting) {
                                                selecting = true
                                                selected = setOf(card.key)
                                                expandedKey = null
                                                revealedKey = null
                                            } else {
                                                selected = if (chosen) selected - card.key else selected + card.key
                                            }
                                        })
                                    // 搜索 + (ˇ)：搜索按钮常驻在展开键左侧（用户 12-16），点一下默认去浏览器搜，
                                    // 识别到链接/号码时弹二级菜单（搜索 / 打开链接 / 拨号）。
                                    // (ˇ) 命中区：宽约一个半汉字，高等于一行文字，多行时在这块文字区垂直居中。
                                    if (isText && !selecting) {
                                        val toggleWidth = with(cardDensity) { 24.sp.toDp() }
                                        val toggleHeight = with(cardDensity) { 23.sp.toDp() }
                                        Row(Modifier.align(Alignment.CenterEnd)
                                            // 这里只在未多选时画；置顶的文字条此时锁在文字最左边，
                                            // 右边没有角标，不能再多让 28dp（用户 12-10：置顶时 (ˇ) 向左错位）。
                                            .padding(end = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            val searchText = (card as? ClipboardCard.Text)?.item?.text.orEmpty()
                                            Box(Modifier.width(toggleWidth).height(toggleHeight)
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable(role = Role.Button, enabled = !swipeRevealed,
                                                    onClickLabel = "搜索",
                                                    onClick = { searchState.onClick(context, searchText) })
                                                .testTag("clipboard-actions-search:${card.key}"),
                                                contentAlignment = Alignment.Center) {
                                                Icon(Icons.Default.Search, null,
                                                    Modifier.size(with(cardDensity) { 18.sp.toDp() }),
                                                    tint = colors.onSurfaceVariant)
                                                ClipboardSearchMenu(searchState)
                                            }
                                            Box(Modifier.width(toggleWidth).height(toggleHeight)
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable(role = Role.Button, enabled = !swipeRevealed,
                                                    onClickLabel = if (itemExpanded) "收起操作" else "展开操作",
                                                    onClick = { expandedKey = if (itemExpanded) null else card.key })
                                                .testTag("clipboard-actions-toggle:${card.key}"),
                                                contentAlignment = Alignment.Center) {
                                                Icon(if (itemExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                                    null, Modifier.size(with(cardDensity) { 18.sp.toDp() }), tint = colors.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                                if (itemExpanded) {
                                    ClipboardQuickActionsBar(quickActions(card as ClipboardCard.Text),
                                        Modifier.fillMaxWidth().testTag("clipboard-actions-bar:${card.key}"),
                                        insideCard = true)
                                }
                                // 紧凑布局的分隔线：跟卡片一起平移（按钮露出来时不会横穿那几个方块）。
                                if (compact && divider) {
                                    HorizontalDivider(Modifier.fillMaxWidth(), thickness = .5.dp,
                                        color = colors.onSurface.copy(alpha = .12f))
                                }
                            }
                        }
                    }
                    }
                }
                // 多选时在自定义分组里：记录排成「排列」面板那样的一条一行，点选、长按拖动排序（用户 11-14）。
                val sortGroup = (tab as? ClipboardTab.Group)?.group?.id?.takeIf { selecting && onReorderGroup != null }
                // 「全部」里排序固定内容：只列固定的（折起来的也列全），拖完松手就存（用户 12-01）。
                val sortPins = selecting && sortingPins && onReorderPins != null && sortGroup == null &&
                    (tab as? ClipboardTab.Category)?.filter == ClipboardFilter.ALL
                if (sortGroup != null) ClipboardGroupSortList(cards, selected, revealed,
                    onToggle = { key -> selected = if (key in selected) selected - key else selected + key },
                    onToggleAll = { selected = toggleClipboardSection(selected, cards.mapTo(mutableSetOf()) { it.key }) },
                    onSave = { onReorderGroup?.invoke(sortGroup, it) })
                else if (sortPins) {
                    val fixed = cards.filter { it.key in pins }
                    ClipboardGroupSortList(fixed, selected, revealed,
                        onToggle = { key -> selected = if (key in selected) selected - key else selected + key },
                        onToggleAll = { selected = toggleClipboardSection(selected, fixed.mapTo(mutableSetOf()) { it.key }) },
                        onSave = { onReorderPins?.invoke(it) })
                }
                // A different category or photo feed must own a different lazy composition.
                // Merely clearing records does not immediately clear fade-out item layers.
                else key(tab.key, searchQuery, listLayout, photoAccess, galleryPhotosEnabled) {
                    LazyVerticalStaggeredGrid(StaggeredGridCells.Fixed(columns),
                    Modifier.fillMaxSize().testTag("clipboard-records").nestedScroll(quickBarScroll),
                    state = gridState,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalItemSpacing = 6.dp) {
                    if (incognito) item(key = "incognito", span = StaggeredGridItemSpan.FullLine) {
                        ClipboardIncognitoNotice(onIncognitoOff)
                    }
                    if (phrasesMissingGroup && searchQuery == null && groups.groups.isEmpty() &&
                        (tab as? ClipboardTab.Category)?.filter == ClipboardFilter.ALL) {
                        item(key = "phrases-no-group", span = StaggeredGridItemSpan.FullLine) {
                            ClipboardPhrasesNoGroupNotice(onManageGroups?.let { manage -> { manage(null) } })
                        }
                    }
                    if (full) item(key = "full", span = StaggeredGridItemSpan.FullLine) {
                        Text("固定和分组的记录占满了剪贴板，新复制的内容存不下。删掉一些后恢复。",
                            Modifier.padding(horizontal = 4.dp, vertical = 6.dp).testTag("clipboard-full"),
                            color = colors.error, fontSize = 13.sp)
                    }
                    if (failure != null) item(key = "failure", span = StaggeredGridItemSpan.FullLine) {
                        ClipboardImageFailureNotice(failure, onSystemPaste, onShare, onDismissFailure)
                    }
                    if (showScreenshotAccess) item(key = "screenshot-access", span = StaggeredGridItemSpan.FullLine) {
                        ClipboardScreenshotAccessNotice(onAllowScreenshots, onHideScreenshots)
                    }
                    if (cards.isEmpty()) item(span = StaggeredGridItemSpan.FullLine) {
                        Text(if (searchQuery != null) "没有找到「$searchQuery」" else when (val shown = tab) {
                            is ClipboardTab.Group -> "「${shown.label}」里还没有内容。长按记录选「分组」放进来，或点 + 新增。"
                            is ClipboardTab.Category ->
                                "暂无${if (shown.filter == ClipboardFilter.ALL) "剪贴板记录" else shown.label}，复制后会显示在这里。"
                        },
                            Modifier.padding(vertical = 24.dp), color = colors.onSurfaceVariant, fontSize = 14.sp)
                    }
                    fun LazyStaggeredGridScope.records(records: List<ClipboardCard>, fixedRecords: Boolean) {
                        itemsIndexed(records, key = { _, card -> card.key }) { index, card ->
                            RecordCard(card, fixedRecords,
                                // Pins are one line; a recent picture follows 「图片高度」 (user 11-09), never
                                // taller than part of the board, so a tall screenshot does not fill it.
                                // 紧凑布局里置顶的文字也走紧凑单行（34dp、上下 6dp）：原来固定成 40dp，里面卡片只有
                                // 内容高 23dp、默认顶对齐，文字和按钮都压在行顶，没在行内居中（12-19 他）。
                                previewHeight = if (fixedRecords && !(compactLayout && card is ClipboardCard.Text)) ClipboardPinnedRowHeight
                                    else if (card is ClipboardCard.Image && imageHeight == ClipboardImageHeight.LOW) pinnedHeight
                                    else null,
                                // Lazy layout retains removed keyed items through fade-out. Keep one
                                // grid so collapsing pins does not flash or replace recent history.
                                modifier = Modifier.animateItem(
                                    fadeInSpec = keyboardPanelMotion(true),
                                    placementSpec = keyboardPanelMotion(pinsActuallyExpanded),
                                    fadeOutSpec = keyboardPanelMotion(false)),
                                // 紧凑布局：每两条之间一条细横线，最后一条不画。
                                divider = index < records.lastIndex,
                                // 每栏第一条：露出层不用往上补行距（上面没有分割线）。
                                firstRow = index == 0)
                        }
                    }
                    // 多选时每一栏前面一行自己的全选圈（用户 11-11）。
                    fun LazyStaggeredGridScope.sectionSelectAll(fixed: Boolean) {
                        item(key = if (fixed) "select-fixed" else "select-recent", span = StaggeredGridItemSpan.FullLine) {
                            val section = clipboardSectionKeys(cards, pins, fixed)
                            val all = section.isNotEmpty() && selected.containsAll(section)
                            ClipboardSectionSelectAll(
                                label = when {
                                    fixed -> "全选固定"
                                    content.pinned.isEmpty() -> "全选"
                                    else -> "全选未固定"
                                } + " ${section.size}",
                                all = all, tag = if (fixed) "clipboard-select-fixed" else "clipboard-select-recent",
                                modifier = Modifier.animateItem(placementSpec = keyboardPanelMotion(pinsActuallyExpanded))) {
                                selected = toggleClipboardSection(selected, section)
                                // Folded pins: show what was selected before it can be deleted.
                                if (fixed && !all && content.pinsCollapsible) changePinsExpansion(true)
                            }
                        }
                    }
                    if (selecting && content.pinned.isNotEmpty()) sectionSelectAll(fixed = true)
                    records(content.pinned, fixedRecords = true)
                    if (content.pinned.isNotEmpty() && content.recent.isNotEmpty()) {
                        item(key = "pins-end", span = StaggeredGridItemSpan.FullLine) {
                            val motion = Modifier.animateItem(placementSpec = keyboardPanelMotion(pinsActuallyExpanded))
                            if (!content.pinsCollapsible) HorizontalDivider(motion.testTag("clipboard-pins-divider"), thickness = .5.dp,
                                color = colors.onSurface.copy(alpha = .18f))
                            else PinsFoldDivider(pinsActuallyExpanded, content.pinnedCount - content.pinned.size,
                                colors.onSurface, motion) { changePinsExpansion(!pinsExpanded) }
                        }
                    }
                    if (selecting && content.recent.isNotEmpty()) sectionSelectAll(fixed = false)
                    if (strip == null) records(content.recent, fixedRecords = false)
                    else {
                        records(strip.before, fixedRecords = false)
                        if (strip.images.isNotEmpty()) item(key = CLIPBOARD_IMAGE_STRIP_KEY, span = StaggeredGridItemSpan.FullLine) {
                            androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().height(stripHeight)
                                .animateItem(fadeInSpec = keyboardPanelMotion(true),
                                    placementSpec = keyboardPanelMotion(pinsActuallyExpanded),
                                    fadeOutSpec = keyboardPanelMotion(false))
                                .testTag("clipboard-image-strip"),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(strip.images.size, key = { strip.images[it].key }) { index ->
                                    RecordCard(strip.images[index], fixedRecords = false, previewHeight = stripHeight,
                                        modifier = Modifier.width(stripHeight))
                                }
                            }
                        }
                        records(strip.after, fixedRecords = false)
                    }
                    }
                }
            }
            // 底部快捷功能条：上滑浏览时隐藏、下滑时显示。隐藏时连整行高度一起收起，
            // 让下层的剪贴板文字露出来（用户 12-05）。按钮组成可以在「更多」里改。
            if (showControls) {
                val quickBarHeight by animateDpAsState(
                    targetValue = if (quickBarVisible.value) 44.dp else 0.dp,
                    animationSpec = keyboardPanelMotion(quickBarVisible.value), label = "clipboard-quick-bar-height")
                @Composable
                fun Bar1Button(id: String) {
                    when (id) {
                        ClipboardQuickBarConfig.BAR1_LOCK -> CompactClipboardAction(
                            if (closeAfterPaste == true) Icons.Default.LockOpen else Icons.Default.Lock,
                            if (closeAfterPaste == true) "解锁剪贴板（上屏后关闭）" else "锁定剪贴板（上屏后不关闭）",
                            { closeAfterPaste?.let { onCloseAfterPasteChange(!it) } },
                            "clipboard-quick-lock", enabled = closeAfterPaste != null)
                        ClipboardQuickBarConfig.BAR1_SEARCH -> onOpenSearch?.let {
                            CompactClipboardAction(Icons.Default.Search, "搜索剪贴板", it, "clipboard-quick-search")
                        }
                        ClipboardQuickBarConfig.BAR1_ADD -> addPinned?.let {
                            CompactClipboardAction(Icons.Default.Add,
                                (tab as? ClipboardTab.Group)?.let { group -> "新增到「${group.label}」" } ?: "新增固定内容",
                                it, "clipboard-add-pinned")
                        }
                        ClipboardQuickBarConfig.BAR1_MORE -> CompactClipboardAction(Icons.Default.MoreHoriz, "更多操作", {
                            moreAnchor = menuPosition(moreBounds[0], false); menu = !menu
                        }, "clipboard-more", modifier = Modifier.onGloballyPositioned { moreBounds[0] = it.boundsInRoot() })
                        ClipboardQuickBarConfig.BAR1_SETTINGS -> onOpenSettings?.let {
                            CompactClipboardAction(Icons.Default.Settings, "设置剪贴板", it, "clipboard-quick-settings")
                        }
                        // 「…」菜单里的整板操作，也都能放到功能条1（用户 12-05）。
                        ClipboardQuickBarConfig.BAR1_SELECT -> CompactClipboardAction(Icons.Default.DoneAll, "多选", {
                            selecting = true; selected = emptySet(); expandedKey = null; revealedKey = null
                        }, "clipboard-quick-select", enabled = cards.isNotEmpty())
                        ClipboardQuickBarConfig.BAR1_CUSTOMIZE -> CompactClipboardAction(Icons.Default.Edit, "自定义快捷条", {
                            customizing = true
                        }, "clipboard-quick-customize")
                        // 回到顶部：滑到很下面时一键回第一条。故意不按「是否已滚动」置灰——
                        // 那要在这一行里读滚动状态，滑一下整个快捷条都会重组，反而卡。
                        ClipboardQuickBarConfig.BAR1_TOP -> CompactClipboardAction(
                            Icons.Default.VerticalAlignTop, "回到顶部", {
                                scope.launch { gridState.animateScrollToItem(0) }
                            }, "clipboard-quick-top")
                        ClipboardQuickBarConfig.BAR1_IMAGE -> CompactClipboardAction(Icons.Default.Image,
                            "添加图片", onPick, "clipboard-quick-pick")
                        ClipboardQuickBarConfig.BAR1_OCR -> onRecognizeDocument?.let { action ->
                            CompactClipboardAction(Icons.Default.DocumentScanner, "拍照识别", action, "clipboard-quick-ocr")
                        }
                        ClipboardQuickBarConfig.BAR1_PHOTOS -> CompactClipboardAction(Icons.Default.PhotoLibrary,
                            if (photoAccess) "关闭最近截图" else "启用最近截图", onPhotoAccess, "clipboard-quick-photos")
                        ClipboardQuickBarConfig.BAR1_SYNC -> onPullRemote?.let { action ->
                            CompactClipboardAction(Icons.Default.Sync, "同步", action, "clipboard-quick-sync")
                        }
                        ClipboardQuickBarConfig.BAR1_GROUPS -> onManageGroups?.let { action ->
                            CompactClipboardAction(Icons.Default.Folder, "管理分组", { action(null) }, "clipboard-quick-groups")
                        }
                        ClipboardQuickBarConfig.BAR1_CLOSE_PASTE -> closeAfterPaste?.let { on ->
                            CompactClipboardAction(Icons.Default.CheckBox, "上屏后自动关闭剪贴板",
                                { onCloseAfterPasteChange(!on) }, "clipboard-quick-close-paste")
                        }
                        ClipboardQuickBarConfig.BAR1_CLEAR -> {
                            val unfixed = all.filterNot { it.key in pins || it.key in groups.members }
                            CompactClipboardAction(Icons.Default.DeleteOutline, "清空未固定", {
                                deleteAnchor = moreAnchor
                                clearingAll = onClearUnpinned != null
                                deleting = unfixed
                            }, "clipboard-quick-clear", enabled = unfixed.isNotEmpty())
                        }
                        ClipboardQuickBarConfig.BAR1_CLOSE_BOARD -> CompactClipboardAction(Icons.Default.Close,
                            "关闭剪贴板", onBack, "clipboard-quick-close")
                    }
                }
                if (selecting) {
                    // 多选时这条常驻（不随滚动隐藏），换成 全选 / 取消 / 删除(n)（用户 12-05 图2）。
                    val allChosen = cards.isNotEmpty() && cards.all { it.key in selected }
                    Row(Modifier.fillMaxWidth().height(44.dp).testTag("clipboard-selection-bar")
                        .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        CompactClipboardAction(
                            if (allChosen) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            if (allChosen) "取消全选" else "全选", {
                                selected = if (allChosen) emptySet() else cards.mapTo(mutableSetOf()) { it.key }
                            }, "clipboard-select-all", enabled = cards.isNotEmpty(),
                            label = if (compactControls) null else "全选")
                        Spacer(Modifier.weight(1f))
                        CompactClipboardAction(Icons.Default.Close, "取消多选", {
                            selecting = false
                            selected = emptySet()
                        }, "clipboard-cancel-selection", label = if (compactControls) null else "取消")
                        CompactClipboardAction(Icons.Default.DeleteOutline, "删除所选 ${selected.size} 条", {
                            requestDelete(cards.filter { it.key in selected }, menuPosition(deleteBounds[0], false))
                        }, "clipboard-delete-selected", enabled = selected.isNotEmpty(),
                            label = if (compactControls) null else "删除(${selected.size})",
                            modifier = Modifier.onGloballyPositioned { deleteBounds[0] = it.boundsInRoot() })
                    }
                } else {
                Box(Modifier.fillMaxWidth().height(quickBarHeight).testTag("clipboard-quick-bar")
                    .combinedClickable(onClick = {}, onLongClick = { customizing = true },
                        onLongClickLabel = "自定义快捷条"),
                    contentAlignment = Alignment.Center) {
                    if (quickBarVisible.value) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically) {
                        bar1Actions.forEach { Bar1Button(it) }
                    }
                }
                }
            }
        }
        itemMenu?.let { anchor ->
            val card = anchor.card
            val actions = buildList {
                add(LongPressMenuEntry(Icons.Default.PushPin, if (card.key in pins) "取消固定" else "固定") {
                    onPinsChange(if (card.key in pins) pins - card.key else pins + card.key)
                })
                // 删除放在第二个（#414：最常用，放最底下要滑才看得到）。单条删除不必再确认（用户 12-10）。
                add(LongPressMenuEntry(Icons.Default.DeleteOutline, "删除", colors.error) {
                    requestDelete(listOf(card), anchor.position)
                })
                if (groups.groups.isNotEmpty() || onManageGroups != null) {
                    add(LongPressMenuEntry(Icons.Default.Folder, groups.groupOf(card.key)?.let { "分组：${it.name}" } ?: "分组",
                        tag = "clipboard-item-group") { menuFocus = 0; groupMenu = anchor })
                }
                if (card is ClipboardCard.Text && card.item.sensitive) {
                    // A kept password: no 分词 (its pieces would be ordinary records), shown only on request.
                    val shown = card.key in revealed
                    add(LongPressMenuEntry(if (shown) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        if (shown) "隐藏" else "显示", tag = "clipboard-item-reveal") {
                        revealed = if (shown) revealed - card.key else revealed + card.key
                    })
                    // Ordinary text hidden by mistake (user 11-09): back to an ordinary record, kept past the hour.
                    add(LongPressMenuEntry(Icons.Default.NoEncryption, "不是密码", tag = "clipboard-item-not-password") {
                        revealed = revealed - card.key
                        ClipboardManager.getInstance(appContext).markNotSensitive(card.item.id, card.item.text)
                    })
                } else if (card is ClipboardCard.Text) {
                    add(LongPressMenuEntry(Icons.Default.ContentCut, "分词") { onSplit(card.item.text, card.item.id) })
                    editText?.let { edit -> add(LongPressMenuEntry(Icons.Default.Edit, "编辑") {
                        edit(card.item.id, card.item.text, card.item.code)
                    }) }
                    onTranslateText?.let { translate -> add(LongPressMenuEntry(Icons.Default.Translate, "翻译",
                        tag = "clipboard-item-translate") { translate(card.item.text) }) }
                    // 朗读走全应用共用的系统 TTS 入口；正在读这一条时变成「停止朗读」。
                    val reading = speakingKey == card.key
                    add(LongPressMenuEntry(if (reading) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                        if (reading) "停止朗读" else "朗读", tag = "clipboard-item-speak") {
                        if (reading) speaker.stop(SpeechSource.CLIPBOARD)
                        else AppSpeech.speakForUser(appContext, SpeechRequest(card.item.text, SpeechSource.CLIPBOARD, tag = card.key))
                    })
                }
                add(LongPressMenuEntry(Icons.Default.DoneAll, "多选") {
                    selecting = true; selected = setOf(card.key)
                })
                // 固定的记录在「全部」里可以排序：拖成自己要的先后（用户 12-01）。
                if (onReorderPins != null && card.key in pins && (tab as? ClipboardTab.Category)?.filter == ClipboardFilter.ALL &&
                    content.pinnedCount > 1) {
                    add(LongPressMenuEntry(Icons.Default.SwapVert, "排序", tag = "clipboard-item-sort-pins") {
                        selecting = true; sortingPins = true; selected = emptySet()
                    })
                }
            }
            keyboardMenuEntries[0] = actions
            LongPressMenuOverlay(anchor.position.bounds, anchor.position.occupied,
                onDismiss = { itemMenu = null }, menuItems = actions, highlightCorner = anchor.position.corner,
                focusedIndex = menuFocus.takeIf { keyboard?.active == true })
        }
        groupMenu?.let { anchor ->
            val key = anchor.card.key
            val current = groups.groupOf(key)?.id
            val actions = buildList {
                // 「收藏」是内置分组，和自带分类一样不进「放入分组」（用户 12-10）：收藏走⭐/右滑。
                groups.ownGroups.forEach { group ->
                    add(LongPressMenuEntry(if (group.id == current) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        group.name, tag = "clipboard-group:${group.id}") { assignGroup(setOf(key), group.id) })
                }
                if (current != null) add(LongPressMenuEntry(Icons.Default.Close, "移出分组", tag = "clipboard-group-leave") {
                    assignGroup(setOf(key), null)
                })
                onManageGroups?.let { manage ->
                    // No group yet: the group made on the settings page takes this record (tablet 11-05).
                    val creating = groups.ownGroups.isEmpty()
                    add(LongPressMenuEntry(if (creating) Icons.Default.Add else Icons.Default.Settings,
                        if (creating) "新建分组" else "管理分组", tag = "clipboard-group-manage") {
                        manage(key.takeIf { creating })
                    })
                }
            }
            keyboardMenuEntries[0] = actions
            LongPressMenuOverlay(anchor.position.bounds, anchor.position.occupied,
                onDismiss = { groupMenu = null }, menuItems = actions, title = "放入分组",
                highlightCorner = anchor.position.corner, tag = "clipboard-group-menu",
                focusedIndex = menuFocus.takeIf { keyboard?.active == true })
        }
        // 多选时「分组」键：同一套「放入分组」，只是把所选的全部一起放进去（用户 12-10）。
        batchGroupAnchor?.let { anchor ->
            val keys = selected
            val actions = buildList {
                groups.ownGroups.forEach { group ->
                    add(LongPressMenuEntry(
                        if (keys.isNotEmpty() && keys.all { groups.members[it] == group.id }) Icons.Default.CheckCircle
                        else Icons.Default.RadioButtonUnchecked,
                        group.name, tag = "clipboard-group:${group.id}") {
                        assignGroup(keys, group.id)
                        batchGroupAnchor = null; selecting = false; selected = emptySet()
                    })
                }
                if (keys.any { it in groups.members }) add(LongPressMenuEntry(Icons.Default.Close, "移出分组",
                    tag = "clipboard-group-leave") {
                    assignGroup(keys, null)
                    batchGroupAnchor = null; selecting = false; selected = emptySet()
                })
                onManageGroups?.let { manage ->
                    val creating = groups.ownGroups.isEmpty()
                    add(LongPressMenuEntry(if (creating) Icons.Default.Add else Icons.Default.Settings,
                        if (creating) "新建分组" else "管理分组", tag = "clipboard-group-manage") {
                        // 新建的分组要给一批记录用：先建好，回来再点一次「分组」。
                        batchGroupAnchor = null
                        manage(null)
                    })
                }
            }
            keyboardMenuEntries[0] = actions
            LongPressMenuOverlay(anchor.bounds, anchor.occupied,
                onDismiss = { batchGroupAnchor = null }, menuItems = actions, title = "放入分组",
                highlightCorner = anchor.corner, tag = "clipboard-group-menu",
                focusedIndex = menuFocus.takeIf { keyboard?.active == true })
        }
        if (menu) {
            val actions = buildList {
                add(CompactActionMenuEntry(Icons.Default.DoneAll, "多选", enabled = cards.isNotEmpty(), tag = "clipboard-select") {
                    selecting = true; selected = emptySet()
                })
                // 「新增固定内容」顶栏已有 + 按钮，菜单里不再重复一条（12-07 菜单走查）。
                add(CompactActionMenuEntry(Icons.Default.Image, "添加图片", tag = "clipboard-pick", onClick = onPick))
                onRecognizeDocument?.let { action -> add(CompactActionMenuEntry(Icons.Default.DocumentScanner,
                    "拍照识别", tag = "clipboard-ocr", onClick = action)) }
                add(CompactActionMenuEntry(Icons.Default.PhotoLibrary, if (photoAccess) "关闭最近截图" else "启用最近截图",
                    tag = "clipboard-photos", onClick = onPhotoAccess))
                onPullRemote?.let { action -> add(CompactActionMenuEntry(Icons.Default.Sync, "同步", tag = "clipboard-sync", onClick = action)) }
                onManageGroups?.let { action -> add(CompactActionMenuEntry(Icons.Default.Folder, "管理分组",
                    tag = "clipboard-manage-groups") { action(null) }) }
                onOpenSettings?.let { action -> add(CompactActionMenuEntry(Icons.Default.Settings, "剪贴板设置",
                    tag = "clipboard-settings", onClick = action)) }
                closeAfterPaste?.let { on -> add(CompactActionMenuEntry(
                    if (on) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank, "上屏后自动关闭剪贴板",
                    tag = "clipboard-close-after-paste") { onCloseAfterPasteChange(!on) }) }
                // Records in a group stay, like fixed ones.
                // 在「电话」「邮箱」这类分类里，清空只清这一类（群友 12-13：只想删「电话」下面的）；
                // 在「全部」「未分类」和自建分组里照旧是清空所有没固定的。
                val category = (tab as? ClipboardTab.Category)?.filter?.takeIf { it.clearable }
                if (category != null) {
                    val unfixed = cards.filterNot { it.key in pins || it.key in groups.members }
                    // 历史分页读：读到的里面没有，没读到的页里可能还有。
                    val moreUnread = category != ClipboardFilter.IMAGE && unpinnedTextTotal >
                        textItems.count { !it.isPinned && !it.grouped }
                    add(CompactActionMenuEntry(Icons.Default.DeleteOutline, "清空「${category.label}」", colors.error,
                        enabled = unfixed.isNotEmpty() || moreUnread, tag = "clipboard-clear-category") {
                        deleteAnchor = moreAnchor; clearingAll = false; clearingCategory = category
                        deleting = unfixed
                    })
                } else {
                    add(CompactActionMenuEntry(Icons.Default.DeleteOutline, "清空未固定", colors.error,
                        enabled = all.any { it.key !in pins && it.key !in groups.members }, tag = "clipboard-clear") {
                        deleteAnchor = moreAnchor; clearingAll = onClearUnpinned != null; clearingCategory = null
                        deleting = all.filterNot { it.key in pins || it.key in groups.members }
                    })
                }
                add(CompactActionMenuEntry(Icons.Default.Close, "关闭菜单", tag = "clipboard-close-menu") {})
            }
            // 「…」菜单固定在按钮下方靠右（#414）：不再绕开当时看得到的记录找空位，记录一变位置就跟着变。
            CompactActionMenu(moreAnchor.bounds, actions, onDismiss = { menu = false },
                occupiedBounds = emptyList(), preferSide = false, minWidthFraction = 0.5f, tag = "clipboard-more-menu",
                surfaceTag = "clipboard-board-action-card")
        }
        deleting?.let { records ->
            val imageCount = records.count { it is ClipboardCard.Image }
            val keptInFavorites = if (isFavoriteTab || clearingAll) 0 else records.count {
                favoriteGroupId != null && groups.members[it.key] == favoriteGroupId
            }
            val category = clearingCategory
            val loadedText = records.size - imageCount
            // 清空一类：整个历史里这一类有几条（没读进面板的页也算），数出来之前先说读到的。
            val categoryText by produceState(loadedText, category, records) {
                if (category != null && countCategory != null) value = maxOf(loadedText, countCategory(category))
            }
            // Clearing all counts the whole unfixed history, including pages not read yet.
            val textCount = when {
                category != null -> categoryText
                clearingAll && unpinnedTextTotal >= 0 -> unpinnedTextTotal
                else -> loadedText
            }
            val where = category?.let { "「${it.label}」里" }.orEmpty()
            val title = when {
                imageCount == 0 -> "删除${where} $textCount 条文本记录？"
                textCount == 0 -> "删除${where} $imageCount 条图片记录？"
                else -> "删除${where} $textCount 条文本和 $imageCount 条图片记录？"
            }
            val actions = listOf(
                CompactActionMenuEntry(Icons.Default.DeleteOutline, "删除", colors.error, tag = "clipboard-confirm-delete") {
                    deleteRecords(records)
                },
                CompactActionMenuEntry(Icons.Default.Close, "取消", tag = "clipboard-cancel-delete") {},
            )
            // Same anchored card as the record actions, in the same place, at full touch size.
            if (itemMenu == null) keyboardMenuEntries[0] = actions
            LongPressMenuOverlay(deleteAnchor.bounds, deleteAnchor.occupied,
                onDismiss = { deleting = null; clearingAll = false; clearingCategory = null },
                menuItems = actions, title = title, focusedIndex = menuFocus.takeIf { keyboard?.active == true },
                highlightCorner = deleteAnchor.corner,
                message = listOfNotNull(
                    "其中 $keptInFavorites 条在收藏里，只从主页移除，收藏里仍保留。".takeIf { keptInFavorites > 0 },
                    "固定的和分组里的保留，删除后无法恢复。".takeIf { category != null },
                    "只移除剪贴板记录，保留原始图片。".takeIf { imageCount > 0 },
                ).joinToString("").ifEmpty { null },
                tag = "clipboard-delete-menu", surfaceTag = "clipboard-board-action-card")
        }
        if (customizing) {
            menu = false
            // 这一页没有取消 / 保存：每改一条就写一次偏好，返回（或点空白处）就是收起来。
            ClipboardQuickBarCustomizer(bar1Actions, bar2Actions,
                onDismiss = { customizing = false },
                onChange = { b1, b2 -> onQuickBarsSaved?.invoke(b1, b2) })
        }
    }
    }
}

@Composable
private fun CompactClipboardFilter(label: String, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalKeyboardInputPreferences.current.frostedGlass
    val feedback = LocalClipboardFeedback.current
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(isSelected) {
        if (isSelected) {
            // 重新打开时分类栏可能尚未测量，等首帧后再让靠右的当前分组露出来。
            withFrameNanos { }
            bringIntoView.bringIntoView()
        }
    }
    Box(modifier.bringIntoViewRequester(bringIntoView).heightIn(min = PanelCategoryHeight).clip(RoundedCornerShape(6.dp))
        .background(if (isSelected) frostedKeyColor(colors.secondaryContainer, colors.onSurface, glass) else Color.Transparent)
        .semantics { selected = isSelected }
        .clickable(role = Role.Tab) { feedback?.invoke(); onClick() }
        .padding(horizontal = 6.dp, vertical = PanelCategoryVerticalPadding), contentAlignment = Alignment.Center) {
        Text(label, color = if (isSelected) colors.onSecondaryContainer else colors.onSurfaceVariant,
            fontSize = 13.sp, lineHeight = 18.sp, fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1)
    }
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClipboardRecordCard(
    card: ClipboardCard, pinned: Boolean, chosen: Boolean, selecting: Boolean,
    keyboardFocused: Boolean, previewHeight: Dp?, maxLines: Int = 4,
    /** A recent picture without [previewHeight]: how tall, from its width, the records area and the picture. */
    imageHeight: ClipboardImageHeight = ClipboardImageHeight.STANDARD, recordsHeightDp: Float = Float.MAX_VALUE,
    /** A kept password not asked to be shown: dots instead of its text (#95). */
    masked: Boolean = false,
    /** 在常用语分组里：文字前的小黄星。 */
    favorite: Boolean = false,
    /** 展开后外层已经画了整张卡片，这里只画内容。 */
    transparent: Boolean = false,
    /** 紧凑布局：一条一行、不画圆角边框和底色，只留内容（用户 12-06）。 */
    compact: Boolean = false,
    /** 右端常驻操作键（搜索 + 展开）占的宽度，文字右留白至少让出这么多（12-18）。 */
    trailingActions: Dp = 0.dp,
    /** 点记录下的一小块（他 12-13）；null 不画那一排。 */
    onSnippet: ((String) -> Unit)? = null,
    onClick: () -> Unit, onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalKeyboardInputPreferences.current.frostedGlass
    val feedback = LocalClipboardFeedback.current
    val highlighted = chosen || keyboardFocused
    val shape = RoundedCornerShape(clipboardCardCorner(previewHeight == ClipboardPinnedRowHeight))
    val oneLine = previewHeight == ClipboardPinnedRowHeight
    val liquid = com.kingzcheung.xime.ui.theme.LiquidGlass.surfacesOn()
    BoxWithConstraints(modifier.fillMaxWidth()
        .then(if (previewHeight != null) Modifier.height(previewHeight) else Modifier)
        .then(if (transparent || compact) Modifier else Modifier
            .clip(shape)
            .background(frostedKeyColor(if (highlighted) colors.secondaryContainer else clipboardCardColor(),
                colors.onSurface, glass))
            // 黑白主题深色是纯黑底：卡片不铺灰，靠描边看出边界（与设置页卡片的 idleBorderAlpha 一致，#82）。
            // 液态玻璃：没选中的卡片用按键同款细亮边代替淡描边；选中、键盘焦点的 2dp 强调色描边不变。
            .then(if (!highlighted && liquid) Modifier.liquidGlassEdge(clipboardCardCorner(oneLine))
                else Modifier.border(if (highlighted) 2.dp else .5.dp,
                    if (highlighted) colors.primary
                    else colors.onSurface.copy(alpha = if (colors.surface.isNearBlack()) idleBorderAlpha(colors.surface) else .08f), shape)))
        .semantics { focused = keyboardFocused; if (selecting) selected = chosen }
        .testTag("clipboard-card:${card.key}")
        .combinedClickable(role = if (selecting) Role.Checkbox else Role.Button,
            onClick = { feedback?.invoke(); onClick() }, onLongClick = onLongClick,
            onLongClickLabel = if (selecting) "切换选择" else "更多操作")) {
        // 多选时左上角有个 (o) 角标（见文件末尾的 Badge，从 4dp 起、20dp 宽），它压在文字和
        // 前面那排⭐🔒上很难看：文字和图标一起让开 28dp，多出来的那几个图标再往后顺延（用户 12-10）。
        val iconCount = (if (favorite) 1 else 0) + (if (pinned) 1 else 0)
        val iconStart = if (selecting) 30.dp else 6.dp
        // 一个 15dp 图标 + 4dp 间隔；两个再加中间 3dp 的间距。
        val iconSpan = when (iconCount) {
            2 -> 32.dp
            1 -> 20.dp
            else -> 0.dp
        }
        val textStart = when {
            selecting -> if (iconCount == 0) 28.dp else iconStart + iconSpan
            iconCount >= 2 -> 40.dp
            iconCount == 1 -> 26.dp
            compact -> 12.dp
            else -> 8.dp
        }
        when (card) {
            is ClipboardCard.Text -> {
                // 收藏的⭐和置顶的锁排成一小排（用户 12-06）：两个都显示时不再叠在一起，
                // 起点都从 6dp 起、跟着第一行文字垂直居中；字数按几个图标留（见下面的 start）。
                if (favorite || pinned) {
                    val onOneLine = oneLine || compact
                    Row(
                        modifier = Modifier
                            .align(if (onOneLine) Alignment.CenterStart else Alignment.TopStart)
                            .padding(start = iconStart, top = if (onOneLine) 0.dp else 11.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (favorite) Icon(Icons.Default.Star, "已收藏", Modifier.size(15.dp),
                            tint = Color(0xFFFFC107))
                        if (pinned) Box(Modifier.testTag("clipboard-pin:${card.key}")) {
                            Icon(Icons.Default.Lock, "已固定", Modifier.size(14.dp),
                                tint = colors.onSurfaceVariant)
                        }
                    }
                }
                val text = card.item.text
                // 紧凑布局一条一行，不画小块（上游 1.16.12 的小块功能在紧凑里没有位置）。
                val snippetAction = onSnippet?.takeIf { !compact && previewHeight == null }
                // 只在要画时拆，放到后台线程（长的一条手机上可能要几毫秒），拆过的从缓存直接拿，卡片高度不跳。
                val snippets by produceState(
                    if (snippetAction == null) emptyList() else com.kingzcheung.xime.clipboard.ClipboardSnippets.cached(text).orEmpty(),
                    text, snippetAction != null) {
                    value = if (snippetAction == null) emptyList()
                        else com.kingzcheung.xime.clipboard.ClipboardSnippets.cached(text)
                            ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                com.kingzcheung.xime.clipboard.ClipboardSnippets.of(text)
                            }
                }
                Column(Modifier.align(Alignment.CenterStart).fillMaxWidth()) {
                    Text(if (masked) com.kingzcheung.xime.clipboard.ClipboardLinkChoices.SENSITIVE_MASK
                        else clipboardPreviewText(text),
                        // A one-line record is as tall as a pinned row and its line sits in the middle; the old
                        // 48dp floor left a strip under the text (user 10-30). Longer text grows the card.
                        Modifier.fillMaxWidth()
                            .heightIn(min = when {
                                // 固定内容那一栏本身已经固定成一行高（40dp），这里不再压自己的最小高度。
                                compact -> if (previewHeight == null) CompactClipboardRowHeight else 0.dp
                                previewHeight == null && snippets.isEmpty() -> ClipboardPinnedRowHeight
                                else -> 0.dp
                            })
                            .wrapContentHeight(Alignment.CenterVertically)
                            .padding(start = textStart,
                                // 右侧给搜索 + (ˇ) 留位置（见 trailingActions），紧凑时同样让出。
                                end = when {
                                    compact -> if (trailingActions > 0.dp) trailingActions else 26.dp
                                    !selecting -> if (trailingActions > 0.dp) trailingActions else 16.dp
                                    pinned -> 26.dp
                                    else -> 8.dp
                                },
                                // 紧凑一条一行：上下只留一点（12-19 他：再紧凑些，上下 10dp 收到 6dp），行高见 CompactClipboardRowHeight。
                                top = if (compact && previewHeight == null) 6.dp else if (oneLine) 0.dp else 8.dp,
                                bottom = if (compact && previewHeight == null) 6.dp else if (oneLine) 0.dp
                                    else if (snippets.isNotEmpty()) 4.dp else 8.dp),
                        color = if (highlighted) colors.onSecondaryContainer else colors.onSurface,
                        fontSize = if (compact) 15.sp else 16.sp, lineHeight = if (compact) 21.sp else 23.sp,
                        maxLines = if (compact || oneLine) 1 else if (previewHeight != null) 3 else maxLines,
                        overflow = TextOverflow.Ellipsis)
                    if (snippets.isNotEmpty() && snippetAction != null) ClipboardSnippetRow(snippets, card.key, snippetAction,
                        Modifier.padding(start = textStart, end = 24.dp, bottom = 8.dp))
                }
            }
            is ClipboardCard.Image -> {
                val context = LocalContext.current
                val density = LocalDensity.current
                val widthPx = constraints.maxWidth.coerceAtLeast(1)
                val uri = card.item.uri
                // Only 「完整」「按图片比例」 read the picture's size; a known one is used at once, so reopening never jumps.
                val aspect by produceState(ClipboardImageAspect.cached(uri), uri, imageHeight) {
                    if (imageHeight.followsPicture && value == null)
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            ClipboardImageAspect.read(context, uri)
                        }
                }
                val cardHeight = previewHeight ?: clipboardImageCardHeight(imageHeight,
                    with(density) { widthPx.toDp().value }, recordsHeightDp, aspect).dp
                val heightPx = with(density) { cardHeight.roundToPx() }
                val thumbnail = remember(context, card.item.uri, widthPx, heightPx) {
                    ImageRequest.Builder(context).data(card.item.uri)
                        .size(widthPx, heightPx.coerceAtLeast(1)).build()
                }
                // 「完整」fills the card's width like the others (user 11-18: a tall screenshot shown whole left wide
                // empty strips on both sides). The card already follows the picture's shape, so only a picture taller
                // than the board is cut, and it keeps its top (a screenshot's top is what tells it apart).
                val keepTop = previewHeight == null && imageHeight == ClipboardImageHeight.FULL
                AsyncImage(thumbnail, card.item.label, contentScale = ContentScale.Crop,
                    alignment = if (keepTop) Alignment.TopCenter else Alignment.Center,
                    modifier = if (previewHeight == null) Modifier.fillMaxWidth().height(cardHeight)
                    else Modifier.fillMaxSize())
                Canvas(Modifier.matchParentSize().testTag("clipboard-image-hatch:${card.key}")) {
                    val spacing = 36.dp.toPx()
                    var x = -size.height
                    while (x < size.width) {
                        val start = Offset(x, size.height)
                        val end = Offset(x + size.height, 0f)
                        drawLine(Color.Black.copy(alpha = .14f), start, end, 1.5.dp.toPx())
                        drawLine(Color.White.copy(alpha = .16f), start, end, .5.dp.toPx())
                        x += spacing
                    }
                }
            }
        }
        // 文字条的锁已经跟着⭐排在文字前（见上），这里只处理图片和多选时的角标。
        if (pinned && (selecting || card !is ClipboardCard.Text)) {
            val atStart = !selecting && card is ClipboardCard.Text
            val corner = if (atStart) Alignment.CenterStart else if (oneLine) Alignment.CenterEnd else Alignment.TopEnd
            ClipboardCardBadge(Icons.Default.Lock, "已固定",
                Modifier.align(corner).padding(4.dp), "clipboard-pin:${card.key}")
        }
        if (selecting) {
            ClipboardCardBadge(if (chosen) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                if (chosen) "已选" else "未选", Modifier.align(Alignment.TopStart).padding(4.dp)
                    .semantics { selected = chosen; role = Role.Checkbox }, "clipboard-selection:${card.key}")
        }
    }
}

/** 功能条2 的一个按钮：图标在上、文字在下，横向排列可滑。 */
private data class ClipboardQuickAction(
    val icon: ImageVector, val label: String, val tag: String,
    val tint: Color? = null, val configId: String = "", val onClick: () -> Unit,
)

/**
 * 展开某条文字后出现的功能条2：按钮固定宽度、彼此留间隔，LazyRow 横向滚动，
 * 右侧放不下的按钮滑一下就能看到（用户 12-05）。
 */
@Composable
private fun ClipboardQuickActionsBar(actions: List<ClipboardQuickAction>, modifier: Modifier = Modifier,
    insideCard: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalKeyboardInputPreferences.current.frostedGlass
    // 展开时整条（文字 + 功能条）是同一张卡片，条本身不再画自己的底色和圆角。
    val barModifier = if (insideCard) modifier.padding(vertical = 2.dp) else modifier
        .clip(RoundedCornerShape(10.dp))
        .background(frostedKeyColor(clipboardCardColor(), colors.onSurface, glass))
        .padding(vertical = 4.dp)
    LazyRow(barModifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(horizontal = 6.dp)) {
        items(actions.size, key = { actions[it].tag }) { index ->
            val action = actions[index]
            val tint = action.tint ?: colors.onSurfaceVariant
            Column(Modifier.width(64.dp).clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClickLabel = action.label, onClick = action.onClick)
                .testTag(action.tag)
                .padding(vertical = 4.dp, horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Icon(action.icon, null, Modifier.size(22.dp), tint = tint)
                Spacer(Modifier.height(2.dp))
                Text(action.label, color = tint, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1)
            }
        }
    }
}


/**
 * 记录下面的小块（他 12-13，参照微信输入法）：点一块只上屏那一段，小块自己吃掉点击，不会同时上屏整条记录。
 * 不做成左右滑的一排：记录区左右滑是换分类（clipboardCategorySwipe 在 Initial 阶段先拿手势），会抢掉横滑；
 * 所以折行排，最多两行，放不下的不显示（最多 [com.kingzcheung.xime.clipboard.ClipboardSnippets.MAX_SNIPPETS] 块）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClipboardSnippetRow(snippets: List<String>, key: String, onSnippet: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val feedback = LocalClipboardFeedback.current
    FlowRow(modifier.fillMaxWidth().testTag("clipboard-snippets:$key"), maxLines = 2,
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        snippets.forEachIndexed { index, part ->
            Box(Modifier.heightIn(min = 30.dp).widthIn(max = 220.dp).clip(RoundedCornerShape(8.dp))
                .background(colors.onSurface.copy(alpha = .07f))
                .clickable(role = Role.Button, onClickLabel = "只上屏这一段") { feedback?.invoke(); onSnippet(part) }
                .padding(horizontal = 10.dp, vertical = 5.dp)
                .testTag("clipboard-snippet:$key:$index"), contentAlignment = Alignment.CenterStart) {
                Text(part, color = colors.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun CompactClipboardAction(icon: ImageVector, description: String, onClick: () -> Unit, tag: String,
    enabled: Boolean = true, label: String? = null, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else .38f)
    val feedback = LocalClipboardFeedback.current
    Row(modifier.heightIn(min = PanelCategoryHeight).widthIn(min = 28.dp).clip(RoundedCornerShape(6.dp))
        .testTag(tag).clickable(enabled = enabled, role = Role.Button) { feedback?.invoke(); onClick() }
        .padding(horizontal = 4.dp), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, description, Modifier.size(16.dp), tint = color)
        if (label != null) Text(label, color = color, fontSize = 12.sp, lineHeight = 18.sp,
            maxLines = 1, modifier = Modifier.padding(start = 2.dp))
    }
}

/**
 * 自定义分组里多选（用户 11-14：多选时长按可以排序，交互照「排列」面板）：一条一行，左边选择圈，点一下选中或取消，
 * 长按拖到新位置，松手就存；拖着的那条和「排列」一样带强调色描边。固定的在分组页照旧排在上面，
 * 它们之间、没固定的之间按这里的顺序。
 */
@Composable
private fun ClipboardGroupSortList(cards: List<ClipboardCard>, chosenKeys: Set<String>, revealed: Set<String>,
    onToggle: (String) -> Unit, onToggleAll: () -> Unit, onSave: (List<String>) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val rowColor = clipboardCardColor()
    val byKey = remember(cards) { cards.associateBy { it.key } }
    val drag = rememberDragOrder(cards.map { it.key }, onSave)
    val rows = drag.order.mapNotNull(byKey::get)
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize().testTag("clipboard-sort-list"), state = drag.list,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item(key = "#sort-header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val all = cards.isNotEmpty() && chosenKeys.containsAll(cards.map { it.key })
                ClipboardSectionSelectAll("全选 ${cards.size}", all, "clipboard-select-group", Modifier.weight(1f), onToggleAll)
                Text("长按拖动排序", color = colors.onSurfaceVariant.copy(alpha = .8f), fontSize = 12.sp,
                    modifier = Modifier.padding(end = 8.dp))
            }
        }
        items(rows.size, key = { rows[it].key }) { index ->
            val card = rows[index]
            val chosen = card.key in chosenKeys
            val dragging = drag.dragging == card.key
            val shape = RoundedCornerShape(12.dp)
            Row(Modifier.fillMaxWidth().then(dragOrderItem(drag, card.key)).clip(shape)
                .background(if (dragging) androidx.compose.ui.graphics.lerp(rowColor, colors.primary, .2f) else rowColor)
                .border(if (dragging) 2.dp else 0.dp, if (dragging) colors.primary else Color.Transparent, shape)
                .semantics { selected = chosen }
                .clickable(role = Role.Checkbox, onClickLabel = if (chosen) "取消选择" else "选择") { onToggle(card.key) }
                .heightIn(min = ClipboardPinnedRowHeight).padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("clipboard-sort:${card.key}"),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(if (chosen) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    if (chosen) "已选" else "未选", Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                when (card) {
                    is ClipboardCard.Text -> Text(
                        if (card.item.sensitive && card.key !in revealed) com.kingzcheung.xime.clipboard.ClipboardLinkChoices.SENSITIVE_MASK
                        else clipboardPreviewText(card.item.text).lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty(),
                        Modifier.weight(1f), color = colors.onSurface, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    is ClipboardCard.Image -> {
                        AsyncImage(card.item.uri, card.item.label, Modifier.size(32.dp).clip(RoundedCornerShape(4.dp)),
                            contentScale = ContentScale.Crop)
                        Text(card.item.label, Modifier.weight(1f).padding(start = 8.dp), color = colors.onSurface,
                            fontSize = 15.sp, maxLines = 1)
                    }
                }
                Icon(Icons.Default.DragIndicator, "长按拖动", Modifier.size(20.dp), tint = colors.onSurfaceVariant.copy(alpha = .6f))
            }
        }
    }
}

/** 多选时一栏的全选：圈 + 「全选固定 3」，整行可点。 */
@Composable
private fun ClipboardSectionSelectAll(label: String, all: Boolean, tag: String, modifier: Modifier, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier.fillMaxWidth().heightIn(min = 32.dp).clip(RoundedCornerShape(6.dp))
        .semantics { selected = all }
        .clickable(role = Role.Checkbox, onClickLabel = if (all) "取消这一栏的全选" else "全选这一栏", onClick = onClick)
        .testTag(tag).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (all) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null, Modifier.size(18.dp), tint = color)
        Text(label, color = color, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun ClipboardCardBadge(icon: ImageVector, description: String, modifier: Modifier, tag: String) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.testTag(tag).clip(RoundedCornerShape(4.dp))
        .background(frostedKeyColor(clipboardCardColor(), colors.onSurface,
            LocalKeyboardInputPreferences.current.frostedGlass)).padding(2.dp)) {
        Icon(icon, description, Modifier.size(16.dp), tint = colors.onSurface)
    }
}

/**
 * 固定内容折叠时，分隔线中间放一个带箭头的标签（“展开 N 条”/“收起”），整条线都可点：
 * 一眼能看出下面还有内容、这里可以展开；展开后箭头朝上，点一下收起。
 */
@androidx.compose.runtime.Composable
private fun PinsFoldDivider(expanded: Boolean, hidden: Int, content: androidx.compose.ui.graphics.Color,
    modifier: Modifier, onToggle: () -> Unit) {
    val line = content.copy(alpha = .22f)
    androidx.compose.foundation.layout.Row(
        modifier.fillMaxWidth().heightIn(min = 24.dp).testTag("clipboard-pins-divider")
            .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
            .clickable(role = androidx.compose.ui.semantics.Role.Button,
                onClickLabel = if (expanded) "收起" else "展开 $hidden 条", onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(Modifier.weight(1f), thickness = .5.dp, color = line)
        PinsFoldPill(if (expanded) "收起" else "展开 $hidden 条", expanded, content,
            Modifier.padding(horizontal = 8.dp).testTag("clipboard-pins-fold"))
        HorizontalDivider(Modifier.weight(1f), thickness = .5.dp, color = line)
    }
}

/** 固定内容的展开/收起胶囊：分隔线中间和工具栏右上角共用同一个样子。 */
@Composable
private fun PinsFoldPill(label: String, expanded: Boolean, content: Color, modifier: Modifier = Modifier) {
    val line = content.copy(alpha = .22f)
    val tint = content.copy(alpha = .78f)
    Row(modifier.clip(RoundedCornerShape(50)).border(.5.dp, line, RoundedCornerShape(50))
        .padding(start = 10.dp, end = 6.dp, top = 1.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = tint, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null,
            Modifier.size(18.dp), tint = tint)
    }
}

/** One fixed height for a pinned record: a single line of text, or a thin strip of a picture. */
internal val ClipboardPinnedRowHeight = 40.dp

/** 紧凑布局一条文字的高度（用户 12-06）：一行字 + 上下各 6dp；12-19 他：再紧凑一些，42dp 收到 34dp。 */
internal val CompactClipboardRowHeight = 34.dp
/**
 * Cards sit just above the panel in the theme's own colors (dark panel → slightly lighter dark
 * card, light panel → slightly darker light card), instead of a fixed mid gray.
 */
@Composable
private fun clipboardCardColor(): Color {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .5f
    return androidx.compose.ui.graphics.lerp(colors.surface, colors.onSurface, if (dark) .10f else .06f)
        .copy(alpha = 1f)
}

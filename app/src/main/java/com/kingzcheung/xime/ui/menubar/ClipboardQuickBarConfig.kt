package com.kingzcheung.xime.ui.menubar

import android.content.SharedPreferences
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.ui.graphics.vector.ImageVector

/** 功能条按钮定义。[bar] 为 1（底部快捷条）或 2（单条展开条）。 */
internal data class ClipboardBarAction(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val bar: Int,
)

internal object ClipboardQuickBarConfig {
    const val BAR1_LOCK = "lock"
    const val BAR1_SEARCH = "search"
    const val BAR1_ADD = "add"
    const val BAR1_MORE = "more"
    const val BAR1_SETTINGS = "settings"
    // 「…」菜单里的整板操作，也都可以放进底部快捷条（用户 12-05 要求按钮选项齐全）。
    const val BAR1_SELECT = "select"
    const val BAR1_CUSTOMIZE = "customize"
    /** 记录列表回到顶部（用户 12-06）。 */
    const val BAR1_TOP = "to_top"
    const val BAR1_IMAGE = "image"
    const val BAR1_OCR = "ocr"
    const val BAR1_PHOTOS = "photos"
    const val BAR1_SYNC = "sync"
    const val BAR1_GROUPS = "groups"
    const val BAR1_CLOSE_PASTE = "close_paste"
    const val BAR1_CLEAR = "clear_unpinned"
    const val BAR1_CLOSE_BOARD = "close_board"

    const val BAR2_SPLIT = "split"
    const val BAR2_TRANSLATE = "translate"
    const val BAR2_FAVORITE = "favorite"
    const val BAR2_EDIT = "edit"
    const val BAR2_PIN = "pin"
    const val BAR2_SELECT = "select"
    const val BAR2_DELETE = "delete"
    const val BAR2_GROUP = "group"
    const val BAR2_COPY = "copy"
    /** 12-05 移除文字长按菜单后，朗读与密码显示改由展开条提供（用户 12-18 的朗读入口）。 */
    const val BAR2_SPEAK = "speak"
    const val BAR2_REVEAL = "reveal"

    private const val KEY_BAR1 = "quick_bar1"
    private const val KEY_BAR2 = "quick_bar2"
    /** 「回到顶部」补进已存配置的一次性标记（见 read）。 */
    private const val KEY_BAR1_TOP_ADDED = "quick_bar1_top_added"

    val ACTIONS = listOf(
        ClipboardBarAction(BAR1_LOCK, "锁定剪贴板", Icons.Default.Lock, 1),
        ClipboardBarAction(BAR1_SEARCH, "搜索剪贴板", Icons.Default.Search, 1),
        ClipboardBarAction(BAR1_ADD, "新增固定内容", Icons.Default.Add, 1),
        ClipboardBarAction(BAR1_MORE, "更多操作", Icons.Default.MoreHoriz, 1),
        ClipboardBarAction(BAR1_SETTINGS, "剪贴板设置", Icons.Default.Settings, 1),
        ClipboardBarAction(BAR1_SELECT, "多选", Icons.Default.DoneAll, 1),
        ClipboardBarAction(BAR1_CUSTOMIZE, "自定义快捷条", Icons.Default.Edit, 1),
        ClipboardBarAction(BAR1_TOP, "回到顶部", Icons.Default.VerticalAlignTop, 1),
        ClipboardBarAction(BAR1_IMAGE, "添加图片", Icons.Default.Image, 1),
        ClipboardBarAction(BAR1_OCR, "拍照识别", Icons.Default.DocumentScanner, 1),
        ClipboardBarAction(BAR1_PHOTOS, "启用最近截图", Icons.Default.PhotoLibrary, 1),
        ClipboardBarAction(BAR1_SYNC, "同步", Icons.Default.Sync, 1),
        ClipboardBarAction(BAR1_GROUPS, "管理分组", Icons.Default.Folder, 1),
        ClipboardBarAction(BAR1_CLOSE_PASTE, "上屏后自动关闭剪贴板", Icons.Default.CheckBox, 1),
        ClipboardBarAction(BAR1_CLEAR, "清空未固定", Icons.Default.DeleteOutline, 1),
        ClipboardBarAction(BAR1_CLOSE_BOARD, "关闭剪贴板", Icons.Default.Close, 1),
        ClipboardBarAction(BAR2_SPLIT, "分词", Icons.Default.ContentCut, 2),
        ClipboardBarAction(BAR2_TRANSLATE, "翻译", Icons.Default.Translate, 2),
        ClipboardBarAction(BAR2_FAVORITE, "收藏", Icons.Default.Star, 2),
        ClipboardBarAction(BAR2_EDIT, "编辑", Icons.Default.Edit, 2),
        ClipboardBarAction(BAR2_PIN, "置顶", Icons.Default.PushPin, 2),
        ClipboardBarAction(BAR2_SELECT, "多选", Icons.Default.DoneAll, 2),
        ClipboardBarAction(BAR2_DELETE, "删除", Icons.Default.DeleteOutline, 2),
        ClipboardBarAction(BAR2_GROUP, "分组", Icons.Default.Folder, 2),
        ClipboardBarAction(BAR2_COPY, "复制", Icons.Default.ContentCopy, 2),
        ClipboardBarAction(BAR2_SPEAK, "朗读", Icons.AutoMirrored.Filled.VolumeUp, 2),
        ClipboardBarAction(BAR2_REVEAL, "显示", Icons.Default.Visibility, 2),
    )

    // 默认值 = 用户 12-10 定下的那套（设置页里现在就长这样）：底部锁定、搜索、新增固定、回到顶部；
    // 单条展开编辑、分组、翻译、置顶、分词（搜索按钮常驻在展开键左边，不再放进功能条2 —— 12-16）。
    val DEFAULT_BAR1 = listOf(BAR1_LOCK, BAR1_SEARCH, BAR1_ADD, BAR1_TOP)
    val DEFAULT_BAR2 = listOf(
        BAR2_EDIT, BAR2_GROUP, BAR2_TRANSLATE, BAR2_PIN, BAR2_SPLIT,
    )

    fun actionsFor(bar: Int): List<ClipboardBarAction> = ACTIONS.filter { it.bar == bar }

    fun action(id: String): ClipboardBarAction? = ACTIONS.firstOrNull { it.id == id }

    fun defaults(bar: Int): List<String> = if (bar == 1) DEFAULT_BAR1 else DEFAULT_BAR2

    fun read(prefs: SharedPreferences, bar: Int): List<String> {
        val key = if (bar == 1) KEY_BAR1 else KEY_BAR2
        if (!prefs.contains(key)) return defaults(bar)
        val valid = actionsFor(bar).mapTo(mutableSetOf()) { it.id }
        val stored = prefs.getString(key, "").orEmpty().split(',')
            .map { it.trim() }.filter { it in valid }.distinct()
        if (bar != 1 || stored.contains(BAR1_TOP)) return stored
        // 用户原来存下的按钮表里没有「回到顶部」：补一次并落盘，之后他自己删掉就真的删掉了
        // （每次读都硬塞回去会让他改不掉）。
        if (prefs.getBoolean(KEY_BAR1_TOP_ADDED, false)) return stored
        val filled = stored + BAR1_TOP
        prefs.edit().putString(key, filled.joinToString(",")).putBoolean(KEY_BAR1_TOP_ADDED, true).apply()
        return filled
    }

    fun write(prefs: SharedPreferences, bar: Int, ids: List<String>) {
        val key = if (bar == 1) KEY_BAR1 else KEY_BAR2
        prefs.edit().putString(key, ids.joinToString(",")).apply()
    }
}

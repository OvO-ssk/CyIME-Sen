package com.kingzcheung.xime.ui.keyboard

/**
 * 九键、笔画、数字键盘共用的骨架：左栏 | 主键区 | 右栏。
 * 键盘本身和「按键符号」编辑页的布局示意都从这里取宽高比例，改了这里两边一起变，编辑页画出的位置和键盘对得上。
 */
internal object NineGridFrame {
    /** 左栏、主键区、右栏的宽度比。 */
    const val SIDE = 0.8f
    const val MAIN = 3.4f
    const val ACTION = 0.8f
    /** 九键、笔画左栏：上面三排高是符号面板，最下一排是 !@# 键。 */
    const val SIDE_PANEL_ROWS = 3f
    /**
     * 旧式底排（12-13 六键底排之前）：123 | 空格 | 语言。
     * 现在只剩笔画键盘底排、侧栏符号编辑页和注音/注音对齐底排在用；26 键、九键、数字键盘、符号键盘都用下面六键那一套。
     */
    const val BOTTOM_MODE = 0.8f
    const val BOTTOM_SPACE = 1.8f
    const val BOTTOM_LANGUAGE = 0.8f

    /**
     * 12-13 他：26 键和九键的六键底排共用这一套比例（总份 5.0），两边的键位才对得齐。
     * 空格左边三个键（符号 / 数字 / 🌐）均分；回车缩回一点，把宽度让给（，。）。
     * 5.0 = 0.54×3 + 1.8 + 0.62 + 0.96。26 键底排也用这五个数（weight 是行内相对值，总份一样位置就一样）。
     */
    const val BOTTOM_LEAD = 0.54f
    const val BOTTOM_COMMA = 0.62f
    /**
     * 九键底排的回车（12-13 他）：原来在右栏里只能用 ACTION 的 0.8，和清空/重输一样宽；
     * 现在站到底排。底排总份数仍是 5.0。
     */
    const val BOTTOM_ENTER = 0.96f
    /**
     * 底排总份数 = SIDE + MAIN + ACTION = 0.8 + 3.4 + 0.8 = 5.0，
     * 也等于六键底排 0.54×3 + 1.8 + 0.62 + 0.96 = 5.0（同 [BOTTOM_LEAD]/[BOTTOM_SPACE]/[BOTTOM_COMMA]/[BOTTOM_ENTER]）。
     */
    const val TOTAL_UNITS = SIDE + MAIN + ACTION
    /** 左栏符号面板一屏放几格，多出的上下滑。 */
    const val SIDE_VISIBLE_SLOTS = 4
}

/**
 * 手写键盘的骨架：画板 + 右侧一列（删除 + 手写侧栏三格），底下一排和 26 键底排同权重；
 * 全屏手写时右侧一列收起，底部多一排（手写展开栏六格 + 删除）。键盘和「按键符号 › 手写」的示意都从这里取。
 */
internal object HandwritingFrame {
    val bottom: QwertyBottomRowWeights get() = QwertyBottomRowWeights.Standard
    /** 底排占整块高度的比例；右侧一列每格和它一样高（删除 + 三格 = 画板高）。 */
    const val FOOTER_FRACTION = 0.2f
    /** 右侧一列、全屏时那一排的删除键宽：和回车一样宽，占整宽的比例。 */
    val sideKeyFraction: Float get() = bottom.enter / bottom.total

    /** 底排从左到右：!@#、123、全屏（全屏时是收起，占 26 键标点键的位置）、空格、语言、回车。 */
    fun bottomKeys(expanded: Boolean): List<Pair<String, Float>> = listOf(
        "symbol" to bottom.mode, "number" to bottom.mode,
        (if (expanded) "collapse" else "expand") to bottom.punctuation,
        "space" to bottom.space, "ime_switch" to bottom.language, "enter" to bottom.enter)
}

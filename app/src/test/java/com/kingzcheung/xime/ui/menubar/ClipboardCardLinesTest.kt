package com.kingzcheung.xime.ui.menubar

import com.kingzcheung.xime.clipboard.CLIPBOARD_LIST_PREVIEW_CHOICES
import com.kingzcheung.xime.clipboard.CLIPBOARD_RECENT_IMAGE_LIMIT
import com.kingzcheung.xime.clipboard.clipboardAutoCardLines
import com.kingzcheung.xime.clipboard.clipboardListPreviewLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 12-07 & #940：文字行数按面板大小和字号算；列表模式默认 1 行并支持 1/2/4/自动(8) 预览行数。 */
class ClipboardCardLinesTest {
    /** 常见手机记录区约 220dp，正好是原来默认的 4 行；字放大行数变少；预览行数默认 1 行且可配。 */
    @Test fun linesFollowTheRecordsAreaAndTheTextSize() {
        assertEquals(4, clipboardAutoCardLines(220f, 100, 1f, listPreviewLines = 8))
        assertEquals(2, clipboardAutoCardLines(220f, 150, 1f, listPreviewLines = 8))
        assertEquals(2, clipboardAutoCardLines(220f, 100, 1.6f, listPreviewLines = 8))
        assertEquals(1, clipboardAutoCardLines(220f, 100, 1f))
        assertEquals(2, clipboardAutoCardLines(220f, 100, 1f, listPreviewLines = 2))
        assertEquals(4, clipboardAutoCardLines(220f, 100, 1f, listPreviewLines = 4))
        assertEquals(7, clipboardAutoCardLines(360f, 100, 1f, listPreviewLines = 8))
        assertEquals(8, clipboardAutoCardLines(2000f, 100, 1f, listPreviewLines = 8))
        assertEquals(1, clipboardListPreviewLines(0))
        assertEquals(1, clipboardListPreviewLines(99))
        assertEquals(listOf(1, 2, 4, 8), CLIPBOARD_LIST_PREVIEW_CHOICES)
        // 再矮也至少 1 行；自动时再高最多 8 行。
        assertEquals(1, clipboardAutoCardLines(60f, 100, 1f, listPreviewLines = 4))
        assertEquals(8, clipboardAutoCardLines(2000f, 100, 1f, listPreviewLines = 8))
        // 一张卡最多占记录区一半。
        listOf(160f, 220f, 300f, 400f).forEach { area ->
            val lines = clipboardAutoCardLines(area, 100, 1f, listPreviewLines = 8)
            assertTrue("$area → $lines", lines == 1 || lines * 23f + 16f <= area * .5f)
        }
    }

    /** 12-23 去掉平铺多列后，「全部」里没固定的图片固定拼一排，最多 8 张，不再按宽度算张数。 */
    @Test fun picturesInAllAreCappedAtOneRowOfEight() {
        assertEquals(8, CLIPBOARD_RECENT_IMAGE_LIMIT)
    }

    /** #497：卡片字号几档，没存过、存了别的数照旧 100（和现在一样大）。 */
    @Test fun cardTextSizeDefaultsToTheCurrentSize() {
        assertEquals(listOf(100, 115, 130, 150), CLIPBOARD_CARD_TEXT_SIZE_CHOICES)
        assertEquals(100, clipboardCardTextPercent(100))
        assertEquals(150, clipboardCardTextPercent(150))
        assertEquals(100, clipboardCardTextPercent(0))
        assertEquals(100, clipboardCardTextPercent(120))
    }
}

package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

/** 按字分（用户 12-06）：一个汉字、一个字母、一个标点各一块，词库不参与。 */
class SplitWordsCharacterTest {
    @Test fun everyHanCharacterIsItsOwnChip() {
        assertEquals(listOf("今", "天", "天", "气", "不", "错"), splitByCharacter("今天天气不错"))
    }

    @Test fun lettersNumbersAndPunctuationAlsoSplit() {
        assertEquals(listOf("a", "b", "c", "1", "，", "中"), splitByCharacter("abc1，中"))
    }

    @Test fun surrogatePairsStayWhole() {
        assertEquals(listOf("😀", "𠀀", "！"), splitByCharacter("😀𠀀！"))
        assertEquals("😀𠀀！", splitByCharacter("😀𠀀！").joinToString(""))
    }

    @Test fun combiningMarkFollowsItsBaseLetter() {
        val text = "e\u0301x" // é（分解写法）+ x
        assertEquals(listOf("e\u0301", "x"), splitByCharacter(text))
    }

    @Test fun joinedTextIsTheOriginal() {
        val text = "你好，world 123\n😀"
        assertEquals(text, splitByCharacter(text).joinToString(""))
    }

    /** 换行块不再显示「换行」两个字（用户 12-06 以为那是没拆开的词），改成一个段落标记符。 */
    @Test fun lineBreakChipShowsParagraphMark() {
        assertEquals("⏎", splitPartLabel("\n"))
        assertEquals("⏎", splitPartLabel("\r\n"))
        assertEquals("你好⏎", splitPartLabel("你好\n"))
        // 普通空格块照旧按原样占宽。
        assertEquals(Char(0x00A0).toString(), splitPartLabel(" "))
    }
}

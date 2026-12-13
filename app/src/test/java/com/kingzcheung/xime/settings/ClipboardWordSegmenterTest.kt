package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipboardWordSegmenterTest {
    @Test fun linkSegmentsKeepHanWordsLettersAndNumbersIndependentlySelectable() {
        val text = "https://abc123中文45xyz网站.test/a𠀀B９９"
        val tokens = ClipboardWordSegmenter.segment(text, mapOf("中文" to 100.0, "网站" to 80.0), 1000.0)
        assertEquals(listOf("https", ":", "/", "/", "abc", "123", "中文", "45", "xyz", "网站", ".",
            "test", "/", "a", "𠀀", "B", "９９"), tokens)
        assertEquals(text, tokens.joinToString(""))
    }

    @Test fun installedDictionaryCommentsDoNotHideImportTables() {
        assertEquals(listOf("cn_dicts/8105", "cn_dicts/base", "cn_dicts/ext"), ClipboardWordSegmenter.imports("""
            import_tables:
              - cn_dicts/8105 # 字表
              # - cn_dicts/41448
              - cn_dicts/base # 常用词

              - cn_dicts/ext
            ...
        """.trimIndent()))
    }
    @Test fun rareSentenceEntryDoesNotSwallowCommonWords() {
        val words = mapOf("今天" to 501272.0, "天气" to 492855.0, "不错" to 500601.0,
            "今天天气" to 10240.0, "今天天气不错" to 100.0)
        assertEquals(listOf("今天", "天气", "不错"), ClipboardWordSegmenter.segment("今天天气不错", words, 1e11))
    }
    @Test fun dictionaryWordsBeatIndividualCharacters() {
        val words = mapOf("今天" to 1000.0, "天气" to 900.0, "不错" to 500.0)
        assertEquals(listOf("今天", "天气", "不错"), ClipboardWordSegmenter.segment("今天天气不错", words, 100000.0))
    }
    @Test fun frequencyResolvesCompetingWordBoundaries() {
        val words = mapOf("研究" to 10000.0, "生命" to 9000.0, "起源" to 5000.0, "研究生" to 100.0)
        assertEquals(listOf("研究", "生命", "起源"), ClipboardWordSegmenter.segment("研究生命起源", words, 100000.0))
    }
    @Test fun spacesNewlinesPunctuationAndEmojiAreNotLost() {
        val text = "你好 world 123\n😀𠀀！"
        val tokens = ClipboardWordSegmenter.segment(text, mapOf("你好" to 10.0), 100.0)
        assertEquals(text, tokens.joinToString(""))
        assertEquals(listOf("你好", " ", "world", " ", "123", "\n", "😀", "𠀀", "！"), tokens)
    }

    /** 索引按「翻过符号位的哈希」排序后二分查找：正负哈希都要找得到（用户 12-06 改成索引查词）。 */
    @Test fun indexFindsEveryWordWhateverTheHashSign() {
        val words = LinkedHashMap<String, Double>()
        // 一千六百个两字词：哈希有正有负，排序/查找必须都正确。
        for (high in 0x4E00..0x4E00 + 39) for (low in 0x4E00..0x4E00 + 39) {
            words[String(Character.toChars(high)) + String(Character.toChars(low))] = (high * 7 + low).toDouble()
        }
        words["今天天气"] = 1234.5
        val index = ClipboardWordSegmenter.indexOf(words, 1e9)
        words.forEach { (word, frequency) ->
            assertEquals("找不到 $word", frequency.toFloat().toDouble(), index.frequency(word)!!, 0.0)
        }
        assertEquals(null, index.frequency("没有这个词"))
    }
}

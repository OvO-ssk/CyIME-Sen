package com.kingzcheung.xime.rime

/**
 * How a corrected candidate's pinyin differs from what was typed, letter by letter.
 *
 * The engine reports a corrected candidate's syllables as "typed=correct" (corrected) or "typed"
 * (kept as typed), space separated. Each corrected syllable is aligned with optimal string
 * alignment (insert, delete, replace, swap of two neighbours, each costing 1). Pure and
 * platform free so the Windows client can share the same rule.
 */
sealed interface CorrectionMark {
    /** Typed and correct agree. */
    data class Keep(val letter: Char) : CorrectionMark
    /** Typed one letter too many: shown struck through. */
    data class Extra(val letter: Char) : CorrectionMark
    /** Left a letter out: shown added in red. */
    data class Missing(val letter: Char) : CorrectionMark
    /** Typed a wrong letter: struck through, the right one shown with it. */
    data class Replace(val typed: Char, val correct: Char) : CorrectionMark
    /** Typed two neighbours the wrong way round; [correct] is the right order. */
    data class Swap(val correct: String) : CorrectionMark
    /** Boundary between syllables. */
    data object Gap : CorrectionMark
}

object CorrectionMarks {
    /**
     * 九键的纠错标记里没被纠错的音节写的是按键数字（如 "64=ni 426=hao" 里没有 '=' 的段）：
     * 显示改正后的读音时，把这些数字段换成候选注释里的字母读音（12-21 他：继续打字时拼音处出现数字）。
     * 没有数字段、或注释的音节数对不上时不猜，原样返回。
     */
    fun t9Readings(marks: String, reading: String): String {
        val syllables = marks.trim().split(' ').filter { it.isNotEmpty() }
        if (syllables.none { '=' !in it && it.any(Char::isDigit) }) return marks
        val letters = reading.trim().split(' ', '\'').filter { it.isNotEmpty() }
        if (letters.size != syllables.size) return marks
        return syllables.mapIndexed { index, syllable ->
            if ('=' !in syllable && syllable.any(Char::isDigit)) letters[index] else syllable
        }.joinToString(" ")
    }

    /** The engine's typed side is already keys; its corrected side is dictionary pinyin. */
    fun doublePinyin(marks: String, scheme: com.kingzcheung.xime.settings.DoublePinyinScheme): String =
        marks.split(' ').joinToString(" ") { syllable ->
            val eq = syllable.indexOf('=')
            if (eq < 0) syllable else {
                val corrected = syllable.substring(eq + 1)
                syllable.substring(0, eq + 1) + (scheme.code(corrected.lowercase().replace('ü', 'v')) ?: corrected)
            }
        }

    /** Map changes in the two keys back onto their corresponding pinyin components. */
    fun doublePinyinFull(marks: String, scheme: com.kingzcheung.xime.settings.DoublePinyinScheme): List<CorrectionMark> = buildList {
        marks.trim().split(' ').filter { it.isNotEmpty() }.forEachIndexed { index, syllable ->
            if (index > 0) add(CorrectionMark.Gap)
            val eq = syllable.indexOf('=')
            if (eq < 0) { syllable.forEach { add(CorrectionMark.Keep(it)) }; return@forEachIndexed }
            val typed = syllable.substring(0, eq)
            val correct = syllable.substring(eq + 1)
            val keys = scheme.code(correct.lowercase().replace('ü', 'v'))
            if (keys == null) { addAll(align(typed, correct)); return@forEachIndexed }
            val initialLength = if (correct.startsWith("zh") || correct.startsWith("ch") || correct.startsWith("sh")) 2 else 1
            correct.forEachIndexed { letterIndex, letter ->
                val keyIndex = if (letterIndex < initialLength) 0 else 1
                if (typed.length == 2 && typed[keyIndex] == keys[keyIndex]) add(CorrectionMark.Keep(letter))
                else add(CorrectionMark.Missing(letter))
            }
        }
    }

    fun parse(marks: String): List<CorrectionMark> {
        if (marks.isBlank()) return emptyList()
        val result = ArrayList<CorrectionMark>()
        marks.trim().split(' ').filter { it.isNotEmpty() }.forEachIndexed { i, syllable ->
            if (i > 0) result += CorrectionMark.Gap
            val eq = syllable.indexOf('=')
            if (eq < 0) syllable.forEach { result += CorrectionMark.Keep(it) }
            else {
                val typed = syllable.substring(0, eq)
                val correct = syllable.substring(eq + 1)
                // 九键（T9）的纠正音节打的这一侧是按键数字（如 "64=ni"）：拿数字和字母直接做编辑距离
                // 每个字母都对不上，会把整个音节都标红（12-22 他：只标打错的那一个字母）。
                result += if (typed.isNotEmpty() && typed.all { it in '2'..'9' } &&
                    correct.isNotEmpty() && correct.all { it.isLetter() }) t9Aligned(typed, correct)
                    else align(typed, correct)
            }
        }
        return result
    }

    /**
     * 九键纠正音节：把正确读音每个字母换成它所在的数字键（[t9KeyOf]，ü 算 8）再和按下的数字对齐，
     * 只把键位对不上的字母标成改动；多按的键仍按 [CorrectionMark.Extra] 丢掉不显示。
     */
    private fun t9Aligned(digits: String, correct: String): List<CorrectionMark> {
        val keys = String(CharArray(correct.length) { i ->
            val lower = correct[i].lowercaseChar()
            if (lower == 'ü') '8' else t9KeyOf(lower)
        })
        val out = ArrayList<CorrectionMark>(correct.length)
        var at = 0
        for (mark in align(digits, keys)) when (mark) {
            is CorrectionMark.Keep -> { out += CorrectionMark.Keep(correct[at]); at++ }
            is CorrectionMark.Missing -> { out += CorrectionMark.Missing(correct[at]); at++ }
            is CorrectionMark.Replace -> { out += CorrectionMark.Replace(mark.typed, correct[at]); at++ }
            is CorrectionMark.Swap -> { out += CorrectionMark.Swap(correct.substring(at, at + 2)); at += 2 }
            is CorrectionMark.Extra -> out += mark
            CorrectionMark.Gap -> out += mark
        }
        return out
    }

    fun align(typed: String, correct: String): List<CorrectionMark> {
        val n = typed.length
        val m = correct.length
        val d = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) d[i][0] = i
        for (j in 0..m) d[0][j] = j
        for (i in 1..n) for (j in 1..m) {
            var best = minOf(
                d[i - 1][j] + 1,
                d[i][j - 1] + 1,
                d[i - 1][j - 1] + if (typed[i - 1] == correct[j - 1]) 0 else 1,
            )
            if (i > 1 && j > 1 && typed[i - 1] == correct[j - 2] && typed[i - 2] == correct[j - 1] &&
                typed[i - 1] != typed[i - 2]
            ) best = minOf(best, d[i - 2][j - 2] + 1)
            d[i][j] = best
        }
        val out = ArrayList<CorrectionMark>()
        var i = n
        var j = m
        while (i > 0 || j > 0) {
            when {
                i > 0 && j > 0 && typed[i - 1] == correct[j - 1] && d[i][j] == d[i - 1][j - 1] -> {
                    out += CorrectionMark.Keep(typed[i - 1]); i--; j--
                }
                i > 1 && j > 1 && typed[i - 1] == correct[j - 2] && typed[i - 2] == correct[j - 1] &&
                    typed[i - 1] != typed[i - 2] && d[i][j] == d[i - 2][j - 2] + 1 -> {
                    out += CorrectionMark.Swap(correct.substring(j - 2, j)); i -= 2; j -= 2
                }
                i > 0 && j > 0 && d[i][j] == d[i - 1][j - 1] + 1 -> {
                    out += CorrectionMark.Replace(typed[i - 1], correct[j - 1]); i--; j--
                }
                j > 0 && d[i][j] == d[i][j - 1] + 1 -> {
                    out += CorrectionMark.Missing(correct[j - 1]); j--
                }
                else -> {
                    out += CorrectionMark.Extra(typed[i - 1]); i--
                }
            }
        }
        return out.asReversed()
    }
}

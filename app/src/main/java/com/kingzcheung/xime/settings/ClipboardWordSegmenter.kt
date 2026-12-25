package com.kingzcheung.xime.settings

import android.content.Context
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.ln
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 剪贴板分词用的词频索引。
 *
 * 用户 12-06：开分词页要等好几秒。原来的写法每次都把 rime_ice 和它 import 的
 * base / ext / tencent 三个词典（约 40MB、上百万行）整份读一遍，再逐行比对候选词。
 *
 * 现在只在词典文件变化后建一次索引：把 1~8 字的词条压成「(词, 词频) 的排序数组」，
 * 存成 filesDir 下一个约 2MB 的小文件；之后打开分词页只按文字里的候选串做二分查找，
 * 40MB 词典不再参与。索引在剪贴板打开时就在后台备好，进分词页基本不用等。
 */
object ClipboardWordSegmenter {
    /** 索引里最长的词。更长的多是整句词条，分词时本来就按两字一档打折，收进来只占内存。 */
    private const val MAX_WORD = 8
    private const val INDEX_MAGIC = 0x43574931 // "CWI1"
    private const val INDEX_VERSION = 2
    private const val INDEX_FILE = "clipboard_word_index.bin"
    /** 词典没写频率时的默认值 100f 的 IEEE-754 位模式：索引里近一半词条都是它，文件里用位图标记、不逐条存。 */
    private const val DEFAULT_FREQ_BITS = 0x42C80000

    private val mutex = Mutex()
    @Volatile private var cached: WordIndex? = null
    @Volatile private var cachedStamp: String? = null

    private val hanRun = Regex("[\\p{script=Han}]+")
    private val parts = Regex("\\p{script=Han}+|[\\p{L}&&[^\\p{script=Han}]]+|\\p{N}+|\\s+|[^\\p{L}\\p{N}\\s]")

    /** 能和数字合成一块的符号：ASCII 标点符号（- + . / _ # [ ] ( ) 等）和常见全角括号。 */
    private fun isJoinSymbol(ch: Char): Boolean {
        if (ch.code in 0x21..0x7E) return !ch.isLetterOrDigit()
        return ch in "（）【】〔〕《》〈〉「」『』"
    }

    /** 剪贴板打开时顺手把索引备好（后台线程，失败不影响别的）。 */
    suspend fun prepare(context: Context) {
        runCatching { withContext(Dispatchers.IO) { index(context) } }
    }

    suspend fun split(context: Context, text: String): List<String> = withContext(Dispatchers.IO) {
        val index = index(context)
        // 先按文字里出现的候选串查一遍索引，做成一张小表交给 DP；不再扫词典。
        val words = HashMap<String, Double>()
        hanRun.findAll(text).forEach { match ->
            val run = match.value
            var i = 0
            while (i < run.length) {
                if (!Character.isLowSurrogate(run[i])) {
                    for (len in 1..minOf(MAX_WORD, run.length - i)) {
                        val word = run.substring(i, i + len)
                        val frequency = index.frequency(word) ?: continue
                        val old = words[word]
                        if (old == null || frequency > old) words[word] = frequency
                    }
                }
                i++
            }
        }
        segment(text, words, index.total)
    }

    internal fun imports(header: String): List<String> = DictionaryHelper.parseImportTables(
        header.lineSequence().map { it.substringBefore('#').trimEnd() }
            .filter { it.isNotBlank() }.joinToString("\n"))

    internal fun segment(text: String, words: Map<String, Double>, total: Double): List<String> {
        val result = mutableListOf<String>()
        // 12-23 他：数字和紧挨着的符号要在一个块里，如 [3-2-9935]。
        // 先把连续的「纯数字 / 可合并符号」凑成一组，组里有数字就整组合成一块，没有数字仍逐个符号分开。
        fun flushGroup(group: List<String>) {
            if (group.isEmpty()) return
            if (group.any { token -> token.all { it.isDigit() } }) {
                result.add(group.joinToString(""))
            } else {
                result.addAll(group)
            }
        }
        var symbolGroup = mutableListOf<String>()
        fun endGroup() { flushGroup(symbolGroup); symbolGroup = mutableListOf() }
        // Han is also a letter. A Latin run must stop before both Han and numbers (#667).
        parts.findAll(text).forEach { match ->
            val run = match.value
            val isNumber = run.all { it.isDigit() }
            val isSymbol = run.all { isJoinSymbol(it) }
            if (isNumber || isSymbol) {
                symbolGroup.add(run)
                return@forEach
            }
            endGroup()
            if (!Character.UnicodeScript.of(run.codePointAt(0)).equals(Character.UnicodeScript.HAN)) {
                result.add(run)
            } else {
                val cost = DoubleArray(run.length + 1) { Double.POSITIVE_INFINITY }
                val next = IntArray(run.length)
                cost[run.length] = 0.0
                for (i in run.length - 1 downTo 0) {
                    if (Character.isLowSurrogate(run[i])) continue
                    val singleEnd = i + Character.charCount(run.codePointAt(i))
                    cost[i] = ln(total) + 5 + cost[singleEnd]
                    next[i] = singleEnd
                    for (end in singleEnd..minOf(run.length, i + MAX_WORD)) {
                        val frequency = words[run.substring(i, end)] ?: continue
                        // Sentence entries are useful for typing, but must not swallow common words
                        // when extracting clipboard text. Compare longer entries per two-character unit.
                        val score = ln(total / frequency.coerceAtMost(total)) * maxOf(1.0, (end - i) / 2.0) + cost[end]
                        if (score < cost[i]) { cost[i] = score; next[i] = end }
                    }
                }
                var i = 0
                while (i < run.length) { result.add(run.substring(i, next[i])); i = next[i] }
            }
        }
        endGroup()
        return result
    }

    /** 当前词典对应的索引；第一次要给词典建索引（几秒），之后只读那个小文件。 */
    private suspend fun index(context: Context): WordIndex = mutex.withLock {
        val files = dictionaryFiles(context)
        val stamp = stampOf(files)
        cached?.let { if (cachedStamp == stamp) return@withLock it }
        val file = File(context.filesDir, INDEX_FILE)
        load(file, stamp)?.let {
            cached = it
            cachedStamp = stamp
            return@withLock it
        }
        val built = buildIndex(files)
        runCatching { save(file, stamp, built) }
        cached = built
        cachedStamp = stamp
        built
    }

    private suspend fun dictionaryFiles(context: Context): List<File> {
        val dir = SchemaManager.getRimeDir(context).canonicalFile
        val root = SchemaManager.getReferencedDictName(context, "rime_ice") ?: "rime_ice"
        val pending = ArrayDeque(listOf(root))
        val seen = HashSet<String>()
        val files = ArrayList<File>()
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val name = pending.removeFirst()
            if (!seen.add(name)) continue
            val file = File(dir, "$name.dict.yaml").canonicalFile
            require(file.path.startsWith(dir.path + File.separator)) { "词典路径不在方案目录内" }
            check(file.isFile) { "缺少已安装词典：$name" }
            files.add(file)
            pending.addAll(imports(headerOf(file)))
        }
        return files
    }

    /** 词典头部（到 `...` 为止）：只有这里写着 import 了哪些词典，几十行，读起来不心疼。 */
    private fun headerOf(file: File): String {
        val header = StringBuilder()
        file.bufferedReader().useLines { lines ->
            for (raw in lines) {
                val line = raw.trim()
                header.appendLine(line)
                if (line == "...") break
            }
        }
        return header.toString()
    }

    /** 文件变了（重装方案、更新词库）就重建；名字 + 大小 + 修改时间足够判断。 */
    private fun stampOf(files: List<File>): String = buildString {
        append(INDEX_VERSION).append('|')
        files.forEach { append(it.name).append(':').append(it.length()).append(':').append(it.lastModified()).append(';') }
    }

    private suspend fun buildIndex(files: List<File>): WordIndex {
        val scopeContext = currentCoroutineContext()
        var hashes = IntArray(1 shl 12)
        var frequencies = FloatArray(1 shl 12)
        var count = 0
        var total = 0.0
        for (file in files) {
            file.bufferedReader().use { reader ->
                var data = false
                var lineNo = 0
                while (true) {
                    val raw = reader.readLine() ?: break
                    if (++lineNo and 0x3FF == 0) scopeContext.ensureActive()
                    if (!data) {
                        if (raw.trim() == "...") data = true
                        continue
                    }
                    if (raw.isEmpty() || raw[0] == '#') continue
                    val firstTab = raw.indexOf('\t')
                    val head = if (firstTab < 0) raw else raw.substring(0, firstTab)
                    val word = head.substringBefore(' ')
                    if (word.isEmpty()) continue
                    val frequency = if (firstTab < 0) 100.0 else {
                        val secondTab = raw.indexOf('\t', firstTab + 1)
                        if (secondTab < 0) 100.0
                        else raw.substring(secondTab + 1).trim().toDoubleOrNull()?.coerceAtLeast(1.0) ?: 100.0
                    }
                    total += frequency
                    // 只要 1~8 字的词条：更长的整句在分词里也用不上。
                    if (word.length > MAX_WORD) continue
                    if (count == hashes.size) {
                        hashes = hashes.copyOf(count * 2)
                        frequencies = frequencies.copyOf(count * 2)
                    }
                    hashes[count] = hash(word)
                    frequencies[count] = frequency.toFloat()
                    count++
                }
            }
        }
        return pack(hashes, frequencies, count, total.coerceAtLeast(1.0))
    }

    /** 把「词哈希 + 词频」压成排序数组：排序、同词留最高词频。 */
    private fun pack(hashes: IntArray, frequencies: FloatArray, count: Int, total: Double): WordIndex {
        val packed = LongArray(count)
        for (i in 0 until count) {
            packed[i] = (hashes[i].toLong() shl 32) or (frequencies[i].toRawBits().toLong() and 0xFFFFFFFFL)
        }
        packed.sort()
        var size = 0
        for (i in packed.indices) {
            if (size > 0 && (packed[size - 1] shr 32) == (packed[i] shr 32)) {
                if ((packed[i] and 0xFFFFFFFFL) > (packed[size - 1] and 0xFFFFFFFFL)) packed[size - 1] = packed[i]
            } else {
                packed[size++] = packed[i]
            }
        }
        return WordIndex(packed.copyOf(size), total)
    }

    /** 单测用：直接拿一张「词 → 词频」的小表建索引。 */
    internal fun indexOf(words: Map<String, Double>, total: Double): WordIndex {
        val hashes = IntArray(words.size)
        val frequencies = FloatArray(words.size)
        var count = 0
        words.forEach { (word, frequency) ->
            hashes[count] = hash(word)
            frequencies[count] = frequency.toFloat()
            count++
        }
        return pack(hashes, frequencies, count, total)
    }

    private fun load(file: File, stamp: String): WordIndex? {
        if (!file.isFile) return null
        return runCatching {
            DataInputStream(BufferedInputStream(file.inputStream())).use { input ->
                if (input.readInt() != INDEX_MAGIC || input.readInt() != INDEX_VERSION) return null
                if (input.readUTF() != stamp) return null
                val total = input.readDouble()
                val count = input.readInt()
                if (count < 0 || count > 4_000_000) return null
                val hashes = IntArray(count)
                var prev = 0
                for (i in 0 until count) {
                    val hash = prev + readVarInt(input).toInt()
                    hashes[i] = hash
                    prev = hash
                }
                val defaultMask = ByteArray((count + 7) ushr 3)
                input.readFully(defaultMask)
                val packed = LongArray(count) { i ->
                    val bits = if ((defaultMask[i ushr 3].toInt() shr (i and 7)) and 1 == 1) DEFAULT_FREQ_BITS else input.readInt()
                    (hashes[i].toLong() shl 32) or (bits.toLong() and 0xFFFFFFFFL)
                }
                WordIndex(packed, total)
            }
        }.getOrNull()
    }

    /**
     * 索引文件（v2，约 6.8 MB；v1 直接存 8 字节一条要 13 MB）：
     * 排序后的 32 位词哈希存相邻差值（varint，平均不到 2 字节），词频先存「是否默认值 100」的位图，
     * 其余才写 4 字节原始浮点——词频一位不差，和内存里的 [WordIndex] 完全一致。
     */
    private fun save(file: File, stamp: String, index: WordIndex) {
        DataOutputStream(BufferedOutputStream(file.outputStream())).use { output ->
            output.writeInt(INDEX_MAGIC)
            output.writeInt(INDEX_VERSION)
            output.writeUTF(stamp)
            output.writeDouble(index.total)
            val count = index.packed.size
            output.writeInt(count)
            var prev = 0
            for (entry in index.packed) {
                val hash = (entry shr 32).toInt()
                writeVarInt(output, (hash - prev).toLong() and 0xFFFFFFFFL)
                prev = hash
            }
            val defaultMask = ByteArray((count + 7) ushr 3)
            for (i in 0 until count) {
                if (index.packed[i].toInt() == DEFAULT_FREQ_BITS) {
                    defaultMask[i ushr 3] = (defaultMask[i ushr 3].toInt() or (1 shl (i and 7))).toByte()
                }
            }
            output.write(defaultMask)
            for (i in 0 until count) {
                val bits = index.packed[i].toInt()
                if (bits != DEFAULT_FREQ_BITS) output.writeInt(bits)
            }
        }
    }

    private fun writeVarInt(output: DataOutputStream, value: Long) {
        var v = value
        while (v >= 0x80) {
            output.write(((v and 0x7FL) or 0x80L).toInt())
            v = v ushr 7
        }
        output.write(v.toInt())
    }

    private fun readVarInt(input: DataInputStream): Long {
        var result = 0L
        var shift = 0
        while (true) {
            val b = input.read()
            if (b < 0) throw java.io.EOFException()
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
            if (shift > 35) throw java.io.IOException("bad varint")
        }
    }

    /** 排序数组里的一条：高 32 位是（翻过符号位的）词哈希，低 32 位是词频的浮点位。 */
    internal class WordIndex(val packed: LongArray, val total: Double) {
        fun frequency(word: String): Double? {
            val key = hash(word)
            var low = 0
            var high = packed.size - 1
            while (low <= high) {
                val mid = (low + high) ushr 1
                val at = (packed[mid] shr 32).toInt()
                when {
                    at < key -> low = mid + 1
                    at > key -> high = mid - 1
                    else -> return Float.fromBits((packed[mid] and 0xFFFFFFFFL).toInt()).toDouble()
                }
            }
            return null
        }
    }

    /**
     * 稳定的 32 位词哈希（FNV-1a）。翻符号位后按有符号整数排，二分查找直接用同一个值比较。
     * 32 位对上几十万词条偶尔会撞一两次，撞到的只是某个词的词频，不影响切分。
     */
    private fun hash(word: String): Int {
        var hash = -0x7ee3623b // 2166136261, FNV-1a 起点
        for (element in word) {
            hash = hash xor element.code
            hash *= 16777619
        }
        return hash xor Int.MIN_VALUE
    }
}

package com.catime.pinyin

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.min

data class Candidate(
    val text: String,
    val consumedLen: Int,
    val isEmoji: Boolean = false
)

data class T9QueryResult(
    val displayPinyin: String,
    val matchedSyllables: List<String>,
    val candidates: List<Candidate>
)

/**
 * Pure-Kotlin offline Chinese Pinyin + T9 9-Grid + Phrase + Emoji candidate engine.
 * Supports both Full 26-Key Pinyin and T9 9-Grid digit sequences (2..9) with left-column syllable filtering.
 */
class OfflinePinyinEngine(context: Context) {

    private val appContext = context.applicationContext

    // syllable -> ordered Chinese characters
    private val syllableChars = HashMap<String, List<String>>(512)
    // exact pinyin or initial abbr -> list of (word, score)
    private val phraseMap = HashMap<String, MutableList<Pair<String, Int>>>(1024)
    // pinyin -> associated emojis
    private val emojiMap = HashMap<String, List<String>>(64)
    // session frequency boost for selected words
    private val userBoost = HashMap<String, Int>()

    // T9 indexes: digitString ("22", "64426") -> matching syllables or phrases
    private val t9SyllableMap = HashMap<String, MutableList<String>>(512)
    private val t9PhraseMap = HashMap<String, MutableList<Pair<String, Int>>>(1024)
    private val t9EmojiMap = HashMap<String, MutableList<String>>(64)

    @Volatile
    private var loaded = false

    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            loadChars()
            loadPhrases()
            loadEmojis()
            buildT9Indexes()
            loaded = true
        }
    }

    private fun charToT9(c: Char): Char = when (c) {
        'a', 'b', 'c' -> '2'
        'd', 'e', 'f' -> '3'
        'g', 'h', 'i' -> '4'
        'j', 'k', 'l' -> '5'
        'm', 'n', 'o' -> '6'
        'p', 'q', 'r', 's' -> '7'
        't', 'u', 'v' -> '8'
        'w', 'x', 'y', 'z' -> '9'
        else -> '0'
    }

    private fun toT9Digits(py: String): String {
        val sb = StringBuilder(py.length)
        for (ch in py) {
            val d = charToT9(ch)
            if (d in '2'..'9') sb.append(d)
        }
        return sb.toString()
    }

    private fun t9DigitLetters(d: Char): List<String> = when (d) {
        '2' -> listOf("a", "b", "c")
        '3' -> listOf("d", "e", "f")
        '4' -> listOf("g", "h", "i")
        '5' -> listOf("j", "k", "l")
        '6' -> listOf("m", "n", "o")
        '7' -> listOf("p", "q", "r", "s")
        '8' -> listOf("t", "u", "v")
        '9' -> listOf("w", "x", "y", "z")
        else -> emptyList()
    }

    private fun loadChars() {
        try {
            appContext.assets.open("pinyin_chars.tsv").use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).forEachLine { line ->
                    val tab = line.indexOf('\t')
                    if (tab > 0 && tab < line.length - 1) {
                        val py = line.substring(0, tab)
                        val chars = line.substring(tab + 1)
                        val list = ArrayList<String>(chars.length)
                        for (c in chars) list.add(c.toString())
                        syllableChars[py] = list
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun loadPhrases() {
        try {
            appContext.assets.open("pinyin_phrases.tsv").use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).forEachLine { line ->
                    val parts = line.split('\t')
                    if (parts.size >= 3) {
                        val py = parts[0]
                        val word = parts[1]
                        val score = parts[2].toIntOrNull() ?: 100
                        phraseMap.getOrPut(py) { ArrayList() }.add(word to score)
                    }
                }
            }
            for (list in phraseMap.values) {
                list.sortByDescending { it.second }
            }
        } catch (_: Exception) {
        }
    }

    private fun loadEmojis() {
        try {
            appContext.assets.open("emoji_pinyin.tsv").use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).forEachLine { line ->
                    val tab = line.indexOf('\t')
                    if (tab > 0 && tab < line.length - 1) {
                        val py = line.substring(0, tab)
                        val emojis = line.substring(tab + 1).split(',').filter { it.isNotBlank() }
                        emojiMap[py] = emojis
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun buildT9Indexes() {
        // Index valid syllables by their T9 digit string
        for (py in syllableChars.keys) {
            val d = toT9Digits(py)
            if (d.isNotEmpty()) {
                t9SyllableMap.getOrPut(d) { ArrayList() }.add(py)
            }
        }
        for (list in t9SyllableMap.values) {
            list.sortByDescending { syllablePriority(it) }
        }

        // Index phrases by T9 digits
        for ((py, entries) in phraseMap) {
            val d = toT9Digits(py)
            if (d.isNotEmpty()) {
                val target = t9PhraseMap.getOrPut(d) { ArrayList() }
                for (pair in entries) {
                    if (target.none { it.first == pair.first }) {
                        target.add(pair)
                    }
                }
            }
        }
        for (list in t9PhraseMap.values) {
            list.sortByDescending { it.second }
        }

        // Index emojis by T9 digits
        for ((py, emojis) in emojiMap) {
            val d = toT9Digits(py)
            if (d.isNotEmpty()) {
                val target = t9EmojiMap.getOrPut(d) { ArrayList() }
                for (e in emojis) {
                    if (e !in target) target.add(e)
                }
            }
        }
    }

    private fun syllablePriority(py: String): Int {
        // Prioritize common everyday syllables cleanly in T9
        return when (py) {
            "shi", "de", "yi", "bu", "wo", "ni", "ta", "zai", "you", "le", "ren", "zhe", "zhong", "da",
            "lai", "shang", "guo", "ge", "dao", "shuo", "men", "wei", "zi", "he", "hao", "ba", "ma",
            "qu", "hui", "ke", "kan", "xiang", "yao", "mei", "hen", "shen", "me", "zen", "duo", "xiao",
            "xin", "tian", "xia", "zuo", "wan", "chi", "shui", "ai", "mao" -> 1000
            else -> (syllableChars[py]?.size ?: 0)
        }
    }

    fun recordSelection(word: String) {
        userBoost[word] = (userBoost[word] ?: 0) + 500
    }

    /**
     * 26-Key Pinyin Query.
     */
    fun query(rawInput: String, maxCount: Int = 24): List<Candidate> {
        ensureLoaded()
        val input = rawInput.lowercase().filter { it in 'a'..'z' }
        if (input.isEmpty()) return emptyList()

        val result = ArrayList<Candidate>(maxCount)
        val seen = HashSet<String>(maxCount * 2)

        fun addCandidate(text: String, consumed: Int, isEmoji: Boolean = false) {
            if (result.size >= maxCount) return
            if (text.isNotEmpty() && seen.add(text)) {
                result.add(Candidate(text, consumed, isEmoji))
            }
        }

        // 1. Exact phrase matches
        val exactPhrases = phraseMap[input]
        if (exactPhrases != null) {
            val sorted = exactPhrases.sortedByDescending { it.second + (userBoost[it.first] ?: 0) }
            if (sorted.isNotEmpty()) {
                addCandidate(sorted[0].first, input.length)
            }
            if (input.length == 1) {
                emojiMap[input]?.forEach { addCandidate(it, input.length, isEmoji = true) }
            }
            for (i in 1 until sorted.size) {
                addCandidate(sorted[i].first, input.length)
            }
        }

        // 2. Multi-syllable greedy composition
        val segments = segmentPinyin(input)
        if (segments.size >= 2) {
            val composed = StringBuilder()
            var consumed = 0
            val maxPrefixLen = min(input.length, 8)
            var matchedPrefix = false
            for (len in maxPrefixLen downTo 2) {
                val sub = input.substring(0, len)
                val pList = phraseMap[sub]
                if (!pList.isNullOrEmpty()) {
                    addCandidate(pList[0].first, len)
                    matchedPrefix = true
                    break
                }
            }
            for (seg in segments) {
                val top = syllableChars[seg]?.firstOrNull()
                    ?: phraseMap[seg]?.firstOrNull()?.first
                if (top != null) {
                    composed.append(top)
                    consumed += seg.length
                } else {
                    break
                }
            }
            if (composed.isNotEmpty() && consumed > 0) {
                addCandidate(composed.toString(), consumed)
            }
            for (len in min(input.length - 1, 6) downTo 2) {
                val sub = input.substring(0, len)
                phraseMap[sub]?.take(4)?.forEach { (w, _) ->
                    addCandidate(w, len)
                }
            }
            if (!matchedPrefix) {
                val firstSeg = segments[0]
                syllableChars[firstSeg]?.take(8)?.forEach { addCandidate(it, firstSeg.length) }
            }
        }

        // 3. Exact single syllable characters + inline emoji
        val exactChars = syllableChars[input]
        val exactEmojis = if (input.length > 1) emojiMap[input] else null
        if (exactChars != null) {
            exactChars.forEachIndexed { idx, ch ->
                addCandidate(ch, input.length)
                if (idx == 2 && exactEmojis != null) {
                    exactEmojis.forEach { addCandidate(it, input.length, isEmoji = true) }
                }
            }
            exactEmojis?.forEach { addCandidate(it, input.length, isEmoji = true) }
        } else if (exactEmojis != null) {
            exactEmojis.forEach { addCandidate(it, input.length, isEmoji = true) }
        }

        // 4. Prefix syllable matches
        if (result.size < maxCount) {
            val prefixKey = if (input.length <= 4 && syllableChars.keys.any { it.startsWith(input) }) {
                input
            } else {
                input.substring(0, 1)
            }
            val consumedForPrefix = if (prefixKey == input) input.length else 1
            val prefixMatches = syllableChars.entries
                .asSequence()
                .filter { it.key.startsWith(prefixKey) && it.key != input }
                .sortedBy { it.key.length }
                .take(10)
            for ((_, chars) in prefixMatches) {
                chars.take(2).forEach { addCandidate(it, consumedForPrefix) }
            }
        }

        if (result.isEmpty()) {
            addCandidate(rawInput, rawInput.length)
        }
        return result
    }

    /**
     * T9 9-Grid Pinyin Query (digits '2'..'9', with optional pinned left-column syllable filter!).
     */
    fun queryT9(rawDigits: String, pinnedSyllable: String? = null, maxCount: Int = 28): T9QueryResult {
        ensureLoaded()
        val digits = rawDigits.filter { it in '2'..'9' }
        if (digits.isEmpty()) {
            return T9QueryResult("", emptyList(), emptyList())
        }

        // 1. Collect matching first-segment syllables for the 9-grid left filter column (e.g. BA, CA, A, B, C)
        val sylSet = LinkedHashSet<String>()
        for (len in min(6, digits.length) downTo 1) {
            val sub = digits.substring(0, len)
            t9SyllableMap[sub]?.forEach { sylSet.add(it) }
        }
        if (digits.isNotEmpty()) {
            t9DigitLetters(digits[0]).forEach { sylSet.add(it) }
        }
        val matchedSyllables = sylSet.take(10).map { it.uppercase() }

        val result = ArrayList<Candidate>(maxCount)
        val seen = HashSet<String>(maxCount * 2)

        fun addCand(text: String, consumed: Int, isEmoji: Boolean = false) {
            if (result.size >= maxCount) return
            if (text.isNotEmpty() && seen.add(text)) {
                result.add(Candidate(text, consumed, isEmoji))
            }
        }

        val pinnedLower = pinnedSyllable?.lowercase()

        // 2. If user tapped a specific syllable in the left filter column (e.g. "CA" on "22"), prioritize it!
        if (!pinnedLower.isNullOrEmpty()) {
            val pLen = pinnedLower.length.coerceAtMost(digits.length)
            // Phrases starting with pinned syllable
            phraseMap.entries
                .filter { it.key.startsWith(pinnedLower) && toT9Digits(it.key) == digits }
                .flatMap { it.value }
                .sortedByDescending { it.second + (userBoost[it.first] ?: 0) }
                .forEach { addCand(it.first, digits.length) }

            emojiMap[pinnedLower]?.forEach { addCand(it, pLen, isEmoji = true) }
            syllableChars[pinnedLower]?.take(16)?.forEach { addCand(it, pLen) }
            // Prefix syllable chars if user pinned single letter like "B"
            if (pinnedLower.length == 1) {
                phraseMap[pinnedLower]?.take(5)?.forEach { addCand(it.first, 1) }
                syllableChars.entries
                    .filter { it.key.startsWith(pinnedLower) }
                    .sortedBy { it.key.length }
                    .take(6)
                    .forEach { (_, chars) -> chars.take(3).forEach { addCand(it, 1) } }
            }
        }

        // 3. Exact full-length T9 phrase matches (e.g. "64426" -> 你好, "2242" -> 巴哈, "64" -> 你好)
        t9PhraseMap[digits]
            ?.sortedByDescending { it.second + (userBoost[it.first] ?: 0) }
            ?.forEach { addCand(it.first, digits.length) }

        // 4. Exact single-syllable T9 matches + inline Emoji
        val exactSyls = t9SyllableMap[digits]
        val exactEmojis = t9EmojiMap[digits]
        if (!exactSyls.isNullOrEmpty()) {
            for (syl in exactSyls) {
                syllableChars[syl]?.take(8)?.forEachIndexed { idx, ch ->
                    addCand(ch, digits.length)
                    if (idx == 2 && !exactEmojis.isNullOrEmpty()) {
                        exactEmojis.take(2).forEach { addCand(it, digits.length, isEmoji = true) }
                    }
                }
            }
        }

        // 5. Greedy T9 multi-syllable segmentation (e.g. "96944826" -> 我喜欢)
        val t9Segs = segmentT9(digits)
        if (t9Segs.size >= 2) {
            val composed = StringBuilder()
            var consumed = 0
            val previewPy = StringBuilder()
            for (segDigits in t9Segs) {
                val bestSyl = t9SyllableMap[segDigits]?.firstOrNull()
                val topChar = if (bestSyl != null) syllableChars[bestSyl]?.firstOrNull() else null
                if (bestSyl != null && topChar != null) {
                    composed.append(topChar)
                    if (previewPy.isNotEmpty()) previewPy.append("'")
                    previewPy.append(bestSyl)
                    consumed += segDigits.length
                } else {
                    break
                }
            }
            if (composed.isNotEmpty() && consumed > 0) {
                addCand(composed.toString(), consumed)
            }
            // Shorter prefix T9 phrases
            for (len in min(digits.length - 1, 6) downTo 2) {
                t9PhraseMap[digits.substring(0, len)]?.take(3)?.forEach { (w, _) ->
                    addCand(w, len)
                }
            }
            // Characters for the first T9 segment
            val firstD = t9Segs[0]
            t9SyllableMap[firstD]?.take(3)?.forEach { syl ->
                syllableChars[syl]?.take(6)?.forEach { addCand(it, firstD.length) }
            }
        }

        // 6. Single-digit / prefix syllable expansion (e.g. pressing '2' -> 吧/把/不/啊/爱...)
        if (result.size < maxCount) {
            for (letter in t9DigitLetters(digits[0])) {
                phraseMap[letter]?.take(2)?.forEach { addCand(it.first, 1) }
                emojiMap[letter]?.take(2)?.forEach { addCand(it, 1, isEmoji = true) }
            }
            val prefixSyls = t9SyllableMap.entries
                .asSequence()
                .filter { it.key.startsWith(digits) && it.key != digits }
                .sortedBy { it.key.length }
                .take(8)
            for ((_, syls) in prefixSyls) {
                for (syl in syls.take(2)) {
                    syllableChars[syl]?.take(3)?.forEach { addCand(it, digits.length) }
                }
            }
        }

        if (result.isEmpty()) {
            addCand(digits, digits.length)
        }

        // Compute readable Pinyin preview string at top of candidate bar
        val displayPy = when {
            !pinnedLower.isNullOrEmpty() -> {
                val rem = digits.drop(pinnedLower.length.coerceAtMost(digits.length))
                if (rem.isEmpty()) pinnedLower else "$pinnedLower'${bestPinyinPreviewForT9(rem)}"
            }
            else -> bestPinyinPreviewForT9(digits)
        }

        return T9QueryResult(
            displayPinyin = displayPy,
            matchedSyllables = matchedSyllables,
            candidates = result
        )
    }

    private fun bestPinyinPreviewForT9(digits: String): String {
        if (digits.isEmpty()) return ""
        // Check if exact syllable exists
        t9SyllableMap[digits]?.firstOrNull()?.let { return it }
        val segs = segmentT9(digits)
        return segs.joinToString("'") { seg ->
            t9SyllableMap[seg]?.firstOrNull()
                ?: t9DigitLetters(seg[0]).firstOrNull()
                ?: seg
        }
    }

    private fun segmentT9(digits: String): List<String> {
        val res = ArrayList<String>()
        var i = 0
        val n = digits.length
        while (i < n) {
            var matched: String? = null
            val maxLen = min(6, n - i)
            for (len in maxLen downTo 1) {
                val sub = digits.substring(i, i + len)
                if (t9SyllableMap.containsKey(sub)) {
                    matched = sub
                    break
                }
            }
            if (matched != null) {
                res.add(matched)
                i += matched.length
            } else {
                res.add(digits.substring(i, i + 1))
                i += 1
            }
        }
        return res
    }

    fun formatComposing(rawInput: String): String = rawInput.lowercase()

    private fun segmentPinyin(input: String): List<String> {
        val res = ArrayList<String>()
        var i = 0
        val n = input.length
        while (i < n) {
            var matched: String? = null
            val maxLen = min(6, n - i)
            for (len in maxLen downTo 1) {
                val sub = input.substring(i, i + len)
                if (syllableChars.containsKey(sub)) {
                    matched = sub
                    break
                }
            }
            if (matched != null) {
                res.add(matched)
                i += matched.length
            } else {
                res.add(input.substring(i, i + 1))
                i += 1
            }
        }
        return res
    }
}

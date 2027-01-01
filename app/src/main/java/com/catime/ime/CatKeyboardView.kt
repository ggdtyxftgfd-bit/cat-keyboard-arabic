package com.catime.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.catime.cat.KeyFeedbackType
import com.catime.cat.KeyboardLayoutMode

enum class KeyCode {
    CHAR,
    T9_DIGIT,
    T9_SYLLABLE,
    T9_PUNCT,
    CLEAR_COMPOSING,
    SHIFT,
    BACKSPACE,
    MODE_SYMBOLS,
    NUMERAL_TOGGLE,
    ARABIC_TASHKEEL_TOGGLE,
    COMMA,
    SPACE,
    LANG_TOGGLE,
    ACTION
}

data class KeySpec(
    val code: KeyCode,
    val label: String,
    val value: String = label,
    val subLabel: String = "",
    val weight: Float = 1f,
    val isFunction: Boolean = false,
    val isAction: Boolean = false,
    val isHighlighted: Boolean = false,
    val popupVariants: List<String> = emptyList()
)

/**
 * High-speed custom Canvas keyboard view supporting 4 core layouts + Symbols:
 * 1. PINYIN_9   (Chinese 9-Grid T9: uppercase ABC..WXYZ, left dynamic syllable/punct column)
 * 2. PINYIN_26  (Chinese 26-Key QWERTY: uppercase Q..M display, lowercase pinyin input)
 * 3. ENGLISH_26 (English 26-Key QWERTY: lowercase q..m default, Shift toggles Q..M)
 * 4. ARABIC     (Gboard-style 11/11/10+Backspace Arabic layout with Row 1 digit hints, long-press variants, and Tashkeel layer in Symbols)
 */
class CatKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface Listener {
        fun onKeyTriggered(key: KeySpec, centerX: Float, centerY: Float, feedbackType: KeyFeedbackType)
    }

    var listener: Listener? = null

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private var colors: CatKeyboardColors = CatKeyboardThemes.LIGHT
    private var layoutMode: KeyboardLayoutMode = KeyboardLayoutMode.PINYIN_26
    private var isSymbolsMode: Boolean = false
    private var forceAsciiSymbols: Boolean = false
    private var useArabicIndicDigits: Boolean = false
    private var isArabicTashkeelPage: Boolean = false
    private var isShiftOn: Boolean = false
    private var isCompactLandscape: Boolean = false
    private var actionLabel: String = "Send"
    private var copy: LocalizedCopy = AppStrings.current(context)
    private var isComposingActive: Boolean = false
    private var t9Syllables: List<String> = emptyList()
    private var pinnedT9Syllable: String? = null
    var hapticEnabled: Boolean = true

    private class KeyBox(val spec: KeySpec, val rect: RectF = RectF())

    private var rows: List<List<KeyBox>> = emptyList()
    private val activePointers = HashMap<Int, KeyBox>()

    // Repeat backspace & long-press variant popup handler
    private val handler = Handler(Looper.getMainLooper())
    private var repeatingBackspaceBox: KeyBox? = null
    private val backspaceRepeater = object : Runnable {
        override fun run() {
            val box = repeatingBackspaceBox ?: return
            dispatchKey(box)
            handler.postDelayed(this, 62L)
        }
    }

    private var pendingLongPressPointerId: Int = -1
    private var pendingLongPressBox: KeyBox? = null
    private var activePopupBox: KeyBox? = null
    private var activePopupPointerId: Int = -1
    private var popupVariants: List<String> = emptyList()
    private var popupItemRects: List<RectF> = emptyList()
    private val popupBgRect = RectF()
    private var popupSelectedIndex: Int = 0
    private val longPressRunnable = Runnable { openLongPressPopup() }

    private val keyBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.4f)
    }
    private val keyTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val smallTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val iconStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = dp(1.55f)
    }

    private val shiftPath = Path()
    private val backspacePath = Path()

    init {
        // Keep keyboard canvas coordinates strictly LTR even when app/OS is in RTL Arabic mode
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        rebuildModel()
    }

    fun setTheme(newColors: CatKeyboardColors) {
        colors = newColors
        invalidate()
    }

    fun setLayoutMode(mode: KeyboardLayoutMode) {
        if (layoutMode != mode || isSymbolsMode || isArabicTashkeelPage) {
            clearLongPressState()
            layoutMode = mode
            isSymbolsMode = false
            forceAsciiSymbols = false
            isArabicTashkeelPage = false
            if (mode.isChinese || mode.isArabic) {
                isShiftOn = false
            }
            t9Syllables = emptyList()
            pinnedT9Syllable = null
            isComposingActive = false
            rebuildAndRelayout()
        }
    }

    fun getLayoutMode(): KeyboardLayoutMode = layoutMode

    fun isChinese(): Boolean = layoutMode.isChinese

    fun isArabic(): Boolean = layoutMode.isArabic

    fun toggleArabicIndicDigits() {
        clearLongPressState()
        useArabicIndicDigits = !useArabicIndicDigits
        if (layoutMode.isArabic) {
            rebuildAndRelayout()
        }
    }

    fun toggleArabicTashkeelPage() {
        if (isSymbolsMode && layoutMode.isArabic && !forceAsciiSymbols) {
            clearLongPressState()
            isArabicTashkeelPage = !isArabicTashkeelPage
            rebuildAndRelayout()
        }
    }

    fun setT9State(composing: Boolean, syllables: List<String>, pinned: String?) {
        if (isComposingActive != composing || t9Syllables != syllables || pinnedT9Syllable != pinned) {
            isComposingActive = composing
            t9Syllables = syllables
            pinnedT9Syllable = pinned
            if (layoutMode == KeyboardLayoutMode.PINYIN_9 && !isSymbolsMode) {
                rebuildAndRelayout()
            }
        }
    }

    fun setComposingActive(composing: Boolean) {
        if (isComposingActive != composing) {
            isComposingActive = composing
            if (layoutMode.isChinese && !isSymbolsMode) {
                rebuildAndRelayout()
            }
        }
    }

    fun setShift(on: Boolean) {
        if (isShiftOn != on) {
            clearLongPressState()
            isShiftOn = on
            rebuildAndRelayout()
        }
    }

    fun isShift(): Boolean = isShiftOn

    fun setSymbolsMode(symbols: Boolean, forceAscii: Boolean = false) {
        val nextForceAscii = if (symbols) forceAscii else false
        val nextTashkeel = if (symbols && !nextForceAscii) isArabicTashkeelPage else false
        if (isSymbolsMode != symbols || forceAsciiSymbols != nextForceAscii || isArabicTashkeelPage != nextTashkeel) {
            clearLongPressState()
            isSymbolsMode = symbols
            forceAsciiSymbols = nextForceAscii
            isArabicTashkeelPage = nextTashkeel
            rebuildAndRelayout()
        }
    }

    fun isSymbols(): Boolean = isSymbolsMode

    fun setLocalizedCopy(newCopy: LocalizedCopy) {
        if (copy.lang != newCopy.lang) {
            copy = newCopy
            rebuildAndRelayout()
        }
    }

    fun setActionLabel(label: String) {
        if (actionLabel != label) {
            actionLabel = label
            rebuildAndRelayout()
        }
    }

    fun setCompactLandscape(compact: Boolean) {
        if (isCompactLandscape != compact) {
            isCompactLandscape = compact
            requestLayout()
        }
    }

    fun cancelAllTouches() {
        activePointers.clear()
        stopBackspaceRepeat()
        clearLongPressState()
        invalidate()
    }

    private fun clearLongPressState() {
        handler.removeCallbacks(longPressRunnable)
        pendingLongPressPointerId = -1
        pendingLongPressBox = null
        activePopupBox = null
        activePopupPointerId = -1
        popupVariants = emptyList()
        popupItemRects = emptyList()
        popupSelectedIndex = 0
    }

    private fun rebuildAndRelayout() {
        rebuildModel()
        layoutKeys(width, height)
        invalidate()
    }

    private fun rebuildModel() {
        val modelRows: List<List<KeySpec>> = when {
            isSymbolsMode -> buildSymbolsRows()
            layoutMode == KeyboardLayoutMode.PINYIN_9 -> buildPinyin9Rows()
            layoutMode == KeyboardLayoutMode.PINYIN_26 -> buildQwertyRows(chineseUppercase = true)
            layoutMode == KeyboardLayoutMode.ARABIC -> buildArabicRows()
            else -> buildQwertyRows(chineseUppercase = false)
        }
        rows = modelRows.map { r -> r.map { KeyBox(it) } }
    }

    private fun buildQwertyRows(chineseUppercase: Boolean): List<List<KeySpec>> {
        fun makeLetterKey(ch: Char): KeySpec {
            return if (chineseUppercase) {
                // Chinese 26-Key: UPPERCASE visual label ("Q"), lowercase pinyin value ("q")
                KeySpec(KeyCode.CHAR, label = ch.uppercase(), value = ch.toString())
            } else {
                // English 26-Key: lowercase default ("q"), Shift -> uppercase ("Q")
                val s = if (isShiftOn) ch.uppercase() else ch.toString()
                KeySpec(KeyCode.CHAR, label = s, value = s)
            }
        }

        val r1 = "qwertyuiop".map { makeLetterKey(it) }
        val r2 = "asdfghjkl".map { makeLetterKey(it) }
        val r3 = buildList {
            if (chineseUppercase) {
                add(
                    if (isComposingActive) {
                        KeySpec(KeyCode.CLEAR_COMPOSING, copy.keyClear, weight = 1.48f, isFunction = true)
                    } else {
                        KeySpec(KeyCode.CHAR, "？", "？", weight = 1.48f, isFunction = true)
                    }
                )
            } else {
                add(KeySpec(KeyCode.SHIFT, "⇧", weight = 1.48f, isFunction = true))
            }
            "zxcvbnm".forEach { add(makeLetterKey(it)) }
            add(KeySpec(KeyCode.BACKSPACE, "⌫", weight = 1.48f, isFunction = true))
        }
        val r4 = listOf(
            KeySpec(KeyCode.MODE_SYMBOLS, "123", weight = 1.55f, isFunction = true),
            KeySpec(KeyCode.COMMA, if (chineseUppercase) "，" else ",", weight = 1.0f),
            KeySpec(KeyCode.SPACE, if (!chineseUppercase && copy.lang == UiLanguage.EN) copy.keySpace else "", value = " ", weight = 3.85f),
            KeySpec(KeyCode.LANG_TOGGLE, "EN/AR", weight = 1.45f, isFunction = true),
            KeySpec(KeyCode.ACTION, actionLabel, weight = 2.15f, isAction = true)
        )
        return listOf(r1, r2, r3, r4)
    }

    /**
     * Gboard-style mobile Arabic layout (exact 11 / 11 / 10+Backspace grid in strict LTR array order 0..10):
     * - Row 1 (0..10): Dad, Sad, Theh, Qaf, Feh, Ghain, Ain, Heh, Khah, Hah, Jeem (digits 1..0 on 0..9, none on 10)
     * - Row 2 (0..10): Sheen, Seen, Yeh, Beh, Lam, Alef, Teh, Noon, Meem, Kaf, Tah
     * - Row 3 (0..10): Thal, Hamza, Waw-Hamza, Reh, Alef-Maksura, Teh-Marbuta, Waw, Zain, Zah, Dal, Backspace (1.0f)
     * - Extra letters, ligatures, and Tashkeel live in long-press popups and the Symbols -> تشكيل page.
     */
    private fun buildArabicRows(): List<List<KeySpec>> {
        val digitChars = if (useArabicIndicDigits && !forceAsciiSymbols) "\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669\u0660" else "1234567890"
        fun d(idx: Int): String = digitChars[idx].toString()

        // Row 1 (11 equal keys, weight = 1.0f each, LTR index 0 = far left .. 10 = far right)
        val r1 = listOf(
            KeySpec(KeyCode.CHAR, "\u0636", weight = 1.0f, subLabel = d(0), popupVariants = listOf(d(0))),            // 0: Dad (1)
            KeySpec(KeyCode.CHAR, "\u0635", weight = 1.0f, subLabel = d(1), popupVariants = listOf(d(1))),            // 1: Sad (2)
            KeySpec(KeyCode.CHAR, "\u062B", weight = 1.0f, subLabel = d(2), popupVariants = listOf(d(2))),            // 2: Theh (3)
            KeySpec(KeyCode.CHAR, "\u0642", weight = 1.0f, subLabel = d(3), popupVariants = listOf(d(3))),            // 3: Qaf (4)
            KeySpec(KeyCode.CHAR, "\u0641", weight = 1.0f, subLabel = d(4), popupVariants = listOf(d(4))),            // 4: Feh (5)
            KeySpec(KeyCode.CHAR, "\u063A", weight = 1.0f, subLabel = d(5), popupVariants = listOf(d(5))),            // 5: Ghain (6)
            KeySpec(KeyCode.CHAR, "\u0639", weight = 1.0f, subLabel = d(6), popupVariants = listOf(d(6))),            // 6: Ain (7)
            KeySpec(KeyCode.CHAR, "\u0647", weight = 1.0f, subLabel = d(7), popupVariants = listOf(d(7), "\u0629")),  // 7: Heh (8 / Teh Marbuta)
            KeySpec(KeyCode.CHAR, "\u062E", weight = 1.0f, subLabel = d(8), popupVariants = listOf(d(8))),            // 8: Khah (9)
            KeySpec(KeyCode.CHAR, "\u062D", weight = 1.0f, subLabel = d(9), popupVariants = listOf(d(9))),            // 9: Hah (0)
            KeySpec(KeyCode.CHAR, "\u062C", weight = 1.0f)                                                            // 10: Jeem (no digit)
        )
        // Row 2 (11 equal keys, weight = 1.0f each, directly under Row 1)
        val r2 = listOf(
            KeySpec(KeyCode.CHAR, "\u0634", weight = 1.0f),                                                                                    // 0: Sheen
            KeySpec(KeyCode.CHAR, "\u0633", weight = 1.0f),                                                                                    // 1: Seen
            KeySpec(KeyCode.CHAR, "\u064A", weight = 1.0f, popupVariants = listOf("\u0649", "\u0626")),                                        // 2: Yeh
            KeySpec(KeyCode.CHAR, "\u0628", weight = 1.0f),                                                                                    // 3: Beh
            KeySpec(KeyCode.CHAR, "\u0644", weight = 1.0f, popupVariants = listOf("\u0644\u0627", "\u0644\u0623", "\u0644\u0625", "\u0644\u0622")), // 4: Lam
            KeySpec(KeyCode.CHAR, "\u0627", weight = 1.0f, popupVariants = listOf("\u0623", "\u0625", "\u0622", "\u0671")),                    // 5: Alef
            KeySpec(KeyCode.CHAR, "\u062A", weight = 1.0f),                                                                                    // 6: Teh
            KeySpec(KeyCode.CHAR, "\u0646", weight = 1.0f),                                                                                    // 7: Noon
            KeySpec(KeyCode.CHAR, "\u0645", weight = 1.0f),                                                                                    // 8: Meem
            KeySpec(KeyCode.CHAR, "\u0643", weight = 1.0f),                                                                                    // 9: Kaf
            KeySpec(KeyCode.CHAR, "\u0637", weight = 1.0f)                                                                                     // 10: Tah
        )
        // Row 3 (10 letters + Backspace, weight = 1.0f each for exact vertical column alignment under Rows 1 & 2)
        val r3 = listOf(
            KeySpec(KeyCode.CHAR, "\u0630", weight = 1.0f),                                                                                    // 0: Thal
            KeySpec(KeyCode.CHAR, "\u0621", weight = 1.0f, popupVariants = listOf("\u0626", "\u0624", "\u0623", "\u0625", "\u0622")),          // 1: Hamza
            KeySpec(KeyCode.CHAR, "\u0624", weight = 1.0f),                                                                                    // 2: Waw with Hamza
            KeySpec(KeyCode.CHAR, "\u0631", weight = 1.0f),                                                                                    // 3: Reh
            KeySpec(KeyCode.CHAR, "\u0649", weight = 1.0f, popupVariants = listOf("\u0626", "\u064A")),                                        // 4: Alef Maksura
            KeySpec(KeyCode.CHAR, "\u0629", weight = 1.0f),                                                                                    // 5: Teh Marbuta
            KeySpec(KeyCode.CHAR, "\u0648", weight = 1.0f, popupVariants = listOf("\u0624")),                                                  // 6: Waw
            KeySpec(KeyCode.CHAR, "\u0632", weight = 1.0f),                                                                                    // 7: Zain
            KeySpec(KeyCode.CHAR, "\u0638", weight = 1.0f),                                                                                    // 8: Zah
            KeySpec(KeyCode.CHAR, "\u062F", weight = 1.0f, popupVariants = listOf("\u0630")),                                                  // 9: Dal
            KeySpec(KeyCode.BACKSPACE, "⌫", weight = 1.0f, isFunction = true)                                                                  // 10: Backspace
        )
        val r4 = buildArabicBottomRow(inSymbols = false)
        return listOf(r1, r2, r3, r4)
    }

    private fun buildArabicBottomRow(inSymbols: Boolean): List<KeySpec> = listOf(
        KeySpec(
            code = KeyCode.MODE_SYMBOLS,
            label = if (inSymbols) "\u0623\u0628\u062C" else if (useArabicIndicDigits && !forceAsciiSymbols) "\u0661\u0662\u0663" else "123",
            weight = 1.35f,
            isFunction = true
        ),
        KeySpec(
            KeyCode.COMMA,
            label = "\u060C",
            value = "\u060C",
            weight = 0.90f,
            popupVariants = listOf("\u061B", "\u061F", "!", ":", "(", ")", ".")
        ),
        KeySpec(KeyCode.SPACE, "\u0627\u0644\u0639\u0631\u0628\u064A\u0629", value = " ", weight = 3.40f),
        KeySpec(
            KeyCode.CHAR,
            label = ".",
            value = ".",
            weight = 0.90f,
            popupVariants = listOf("\u060C", "\u061B", "\u061F", "!", ":", "(", ")")
        ),
        KeySpec(KeyCode.LANG_TOGGLE, "AR", weight = 1.35f, isFunction = true),
        KeySpec(KeyCode.ACTION, actionLabel, weight = 2.10f, isAction = true)
    )

    private fun buildPinyin9Rows(): List<List<KeySpec>> {
        // Left column: shows dynamic uppercase T9 syllables (BA / CA / A) while composing, or common punctuation at rest!
        fun leftSlot(rowIdx: Int): KeySpec {
            if (isComposingActive && t9Syllables.isNotEmpty()) {
                val syl = t9Syllables.getOrNull(rowIdx)
                if (syl != null) {
                    val isPinned = pinnedT9Syllable.equals(syl, ignoreCase = true)
                    return KeySpec(
                        code = KeyCode.T9_SYLLABLE,
                        label = syl.uppercase(),
                        value = syl.lowercase(),
                        weight = 0.95f,
                        isFunction = !isPinned,
                        isHighlighted = isPinned
                    )
                }
                return KeySpec(KeyCode.CLEAR_COMPOSING, "", value = "", weight = 0.95f, isFunction = true)
            }
            val punct = when (rowIdx) {
                0 -> "，"
                1 -> "。"
                else -> "？"
            }
            return KeySpec(KeyCode.CHAR, punct, punct, weight = 0.95f, isFunction = true)
        }

        val r1 = listOf(
            leftSlot(0),
            KeySpec(KeyCode.T9_PUNCT, "@ / .", value = "，", subLabel = "1", weight = 1.42f),
            KeySpec(KeyCode.T9_DIGIT, "ABC", value = "2", subLabel = "2", weight = 1.42f),
            KeySpec(KeyCode.T9_DIGIT, "DEF", value = "3", subLabel = "3", weight = 1.42f),
            KeySpec(KeyCode.BACKSPACE, "⌫", weight = 1.05f, isFunction = true)
        )
        val r2 = listOf(
            leftSlot(1),
            KeySpec(KeyCode.T9_DIGIT, "GHI", value = "4", subLabel = "4", weight = 1.42f),
            KeySpec(KeyCode.T9_DIGIT, "JKL", value = "5", subLabel = "5", weight = 1.42f),
            KeySpec(KeyCode.T9_DIGIT, "MNO", value = "6", subLabel = "6", weight = 1.42f),
            if (isComposingActive) {
                KeySpec(KeyCode.CLEAR_COMPOSING, copy.keyClear, weight = 1.05f, isFunction = true)
            } else {
                KeySpec(KeyCode.CHAR, "！", "！", weight = 1.05f, isFunction = true)
            }
        )
        val r3 = listOf(
            leftSlot(2),
            KeySpec(KeyCode.T9_DIGIT, "PQRS", value = "7", subLabel = "7", weight = 1.42f),
            KeySpec(KeyCode.T9_DIGIT, "TUV", value = "8", subLabel = "8", weight = 1.42f),
            KeySpec(KeyCode.T9_DIGIT, "WXYZ", value = "9", subLabel = "9", weight = 1.42f),
            KeySpec(KeyCode.MODE_SYMBOLS, "123", weight = 1.05f, isFunction = true)
        )
        val r4 = listOf(
            KeySpec(KeyCode.MODE_SYMBOLS, copy.keySymbols, weight = 0.95f, isFunction = true),
            KeySpec(KeyCode.COMMA, "，", weight = 0.95f),
            KeySpec(KeyCode.SPACE, copy.keySpace, value = " ", weight = 2.50f),
            KeySpec(KeyCode.LANG_TOGGLE, "中/EN", weight = 1.15f, isFunction = true),
            KeySpec(KeyCode.ACTION, actionLabel, weight = 1.35f, isAction = true)
        )
        return listOf(r1, r2, r3, r4)
    }

    private fun buildSymbolsRows(): List<List<KeySpec>> {
        if (layoutMode.isArabic && !forceAsciiSymbols) {
            if (isArabicTashkeelPage) {
                // Arabic Tashkeel & Extra Forms page inside Symbols
                val r1 = listOf(
                    KeySpec(KeyCode.CHAR, "أ"),
                    KeySpec(KeyCode.CHAR, "إ"),
                    KeySpec(KeyCode.CHAR, "آ"),
                    KeySpec(KeyCode.CHAR, "ٱ"),
                    KeySpec(KeyCode.CHAR, "ء"),
                    KeySpec(KeyCode.CHAR, "ئ"),
                    KeySpec(KeyCode.CHAR, "ؤ"),
                    KeySpec(KeyCode.CHAR, "ة"),
                    KeySpec(KeyCode.CHAR, "ى"),
                    KeySpec(KeyCode.CHAR, label = "\u0644\u0627", value = "\u0644\u0627"),
                    KeySpec(KeyCode.CHAR, label = "\u0644\u0623", value = "\u0644\u0623")
                )
                val r2 = listOf(
                    KeySpec(KeyCode.CHAR, label = "\u25CC\u064E", value = "\u064E"), // Fatha
                    KeySpec(KeyCode.CHAR, label = "\u25CC\u064B", value = "\u064B"), // Fathatan
                    KeySpec(KeyCode.CHAR, label = "\u25CC\u064F", value = "\u064F"), // Damma
                    KeySpec(KeyCode.CHAR, label = "\u25CC\u064C", value = "\u064C"), // Dammatan
                    KeySpec(KeyCode.CHAR, label = "\u25CC\u0650", value = "\u0650"), // Kasra
                    KeySpec(KeyCode.CHAR, label = "\u25CC\u064D", value = "\u064D"), // Kasratan
                    KeySpec(KeyCode.CHAR, label = "\u25CC\u0651", value = "\u0651"), // Shadda
                    KeySpec(KeyCode.CHAR, label = "\u25CC\u0652", value = "\u0652"), // Sukun
                    KeySpec(KeyCode.CHAR, label = "\u0640", value = "\u0640"),       // Tatweel
                    KeySpec(KeyCode.CHAR, label = "\u0644\u0625", value = "\u0644\u0625"),
                    KeySpec(KeyCode.CHAR, label = "\u0644\u0622", value = "\u0644\u0622")
                )
                val r3 = listOf(
                    KeySpec(
                        code = KeyCode.ARABIC_TASHKEEL_TOGGLE,
                        label = if (useArabicIndicDigits) "١٢٣" else "123",
                        weight = 1.45f,
                        isFunction = true,
                        isHighlighted = true
                    ),
                    KeySpec(KeyCode.CHAR, "؟"),
                    KeySpec(KeyCode.CHAR, "؛"),
                    KeySpec(KeyCode.CHAR, "،"),
                    KeySpec(KeyCode.CHAR, "«"),
                    KeySpec(KeyCode.CHAR, "»"),
                    KeySpec(KeyCode.CHAR, "٪"),
                    KeySpec(KeyCode.CHAR, "("),
                    KeySpec(KeyCode.CHAR, ")"),
                    KeySpec(KeyCode.BACKSPACE, "⌫", weight = 1.45f, isFunction = true)
                )
                val r4 = buildArabicBottomRow(inSymbols = true)
                return listOf(r1, r2, r3, r4)
            }

            // Default Arabic Symbols page: Western 0-9 by default, with 123 <-> ١٢٣ toggle & تشكيل layer toggle
            val digits = if (useArabicIndicDigits) "١٢٣٤٥٦٧٨٩٠" else "1234567890"
            val r1 = digits.map { KeySpec(KeyCode.CHAR, it.toString()) }
            val r2 = listOf("@", "#", "٪", "$", "&", "*", "-", "+", "(", ")").map { KeySpec(KeyCode.CHAR, it) }
            val r3 = buildList {
                add(
                    KeySpec(
                        code = KeyCode.ARABIC_TASHKEEL_TOGGLE,
                        label = "تشكيل",
                        weight = 1.45f,
                        isFunction = true
                    )
                )
                add(
                    KeySpec(
                        code = KeyCode.NUMERAL_TOGGLE,
                        label = if (useArabicIndicDigits) "123" else "١٢٣",
                        weight = 1.20f,
                        isFunction = true
                    )
                )
                listOf("؟", "؛", "،", "«", "»", ":", "\"", "!").forEach { add(KeySpec(KeyCode.CHAR, it)) }
                add(KeySpec(KeyCode.BACKSPACE, "⌫", weight = 1.35f, isFunction = true))
            }
            val r4 = buildArabicBottomRow(inSymbols = true)
            return listOf(r1, r2, r3, r4)
        }

        val cnMode = layoutMode.isChinese && !forceAsciiSymbols
        val r1 = "1234567890".map { KeySpec(KeyCode.CHAR, it.toString()) }
        val r2 = if (cnMode) {
            listOf("@", "#", "￥", "%", "&", "*", "-", "+", "(", ")").map { KeySpec(KeyCode.CHAR, it) }
        } else {
            listOf("@", "#", "$", "%", "&", "*", "-", "+", "(", ")").map { KeySpec(KeyCode.CHAR, it) }
        }
        val r3 = buildList {
            if (cnMode) {
                add(KeySpec(KeyCode.CHAR, "。", weight = 1.2f))
                listOf("！", "？", "：", "；", "“", "”", "、").forEach { add(KeySpec(KeyCode.CHAR, it)) }
            } else {
                add(KeySpec(KeyCode.CHAR, "!", weight = 1.2f))
                listOf("?", ":", ";", "\"", "'", "/", "~").forEach { add(KeySpec(KeyCode.CHAR, it)) }
            }
            add(KeySpec(KeyCode.BACKSPACE, "⌫", weight = 1.5f, isFunction = true))
        }
        val returnLabel = if (layoutMode.isArabic) "أبج" else copy.keyReturn
        val r4 = listOf(
            KeySpec(KeyCode.MODE_SYMBOLS, returnLabel, weight = 1.55f, isFunction = true),
            KeySpec(KeyCode.CHAR, ".", weight = 1.0f),
            KeySpec(KeyCode.SPACE, if (layoutMode.isArabic) "العربية" else "", value = " ", weight = 3.85f),
            KeySpec(KeyCode.LANG_TOGGLE, "EN/AR", weight = 1.45f, isFunction = true),
            KeySpec(KeyCode.ACTION, actionLabel, weight = 2.15f, isAction = true)
        )
        return listOf(r1, r2, r3, r4)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val desiredH = dp(if (isCompactLandscape) 168f else 224f).toInt()
        val h = resolveSize(desiredH, heightMeasureSpec)
        setMeasuredDimension(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutKeys(w, h)
    }

    private fun layoutKeys(w: Int, h: Int) {
        if (w <= 0 || h <= 0 || rows.isEmpty()) return
        val isNineGrid = (!isSymbolsMode && layoutMode == KeyboardLayoutMode.PINYIN_9)
        val isArabicGrid = (layoutMode == KeyboardLayoutMode.ARABIC && !(isSymbolsMode && forceAsciiSymbols))
        val padX = dp(
            when {
                isNineGrid -> 7f
                isArabicGrid -> 4.0f
                else -> 6f
            }
        )
        val padTop = dp(5f)
        val padBottom = dp(7f)
        val hGap = dp(
            when {
                isNineGrid -> 6.5f
                isArabicGrid -> 3.8f
                else -> 5.8f
            }
        )
        val vGap = dp(if (isNineGrid) 7.5f else 9.0f)

        val rowCount = rows.size
        val rowHeight = (h - padTop - padBottom - vGap * (rowCount - 1)) / rowCount

        for ((rowIndex, row) in rows.withIndex()) {
            val top = padTop + rowIndex * (rowHeight + vGap)
            val bottom = top + rowHeight
            val totalWeight = row.sumOf { it.spec.weight.toDouble() }.toFloat()

            // Indent row 2 (A..L) symmetrically only on 26-key Latin/Pinyin QWERTY
            val sideExtra = if (!isSymbolsMode && !isNineGrid && !isArabicGrid && rowIndex == 1) {
                (w - padX * 2f) * 0.048f
            } else {
                0f
            }
            val availW = w - (padX + sideExtra) * 2f - hGap * (row.size - 1)
            var curX = padX + sideExtra

            for (box in row) {
                val kw = availW * (box.spec.weight / totalWeight)
                box.rect.set(curX, top, curX + kw, bottom)
                curX += kw + hGap
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val corner = dp(7.5f)
        val shadowOffset = dp(1.1f)

        for (row in rows) {
            for (box in row) {
                val spec = box.spec
                val r = box.rect
                val isPressed = activePointers.values.any { it === box }

                // Subtle bottom key lip shadow
                keyShadowPaint.color = colors.keyShadow
                canvas.drawRoundRect(
                    r.left,
                    r.top + shadowOffset,
                    r.right,
                    r.bottom + shadowOffset,
                    corner,
                    corner,
                    keyShadowPaint
                )

                // Key surface fill
                keyBgPaint.color = when {
                    spec.isAction -> if (isPressed) colors.actionKeyPressedBg else colors.actionKeyBg
                    spec.isHighlighted -> colors.firstCandidateBg
                    spec.isFunction -> if (isPressed) colors.fnKeyPressedBg else colors.fnKeyBg
                    else -> if (isPressed) colors.keyPressedBg else colors.keyBg
                }
                canvas.drawRoundRect(r, corner, corner, keyBgPaint)

                if (spec.isHighlighted) {
                    keyStrokePaint.color = colors.actionKeyBg
                    canvas.drawRoundRect(r, corner, corner, keyStrokePaint)
                }

                // Top-right quick digit hint (Row 1 Arabic) or clearly legible long-press dot indicator
                val hasCharSubDigit = (spec.code == KeyCode.CHAR && spec.subLabel.isNotEmpty())
                if (hasCharSubDigit) {
                    subTextPaint.textSize = dp(if (isCompactLandscape) 8.5f else 9.5f)
                    subTextPaint.textAlign = Paint.Align.RIGHT
                    subTextPaint.color = colors.pinyinText
                    subTextPaint.alpha = 200
                    canvas.drawText(
                        spec.subLabel,
                        r.right - dp(4.8f),
                        r.top + dp(if (isCompactLandscape) 10.2f else 11.8f),
                        subTextPaint
                    )
                    subTextPaint.textAlign = Paint.Align.CENTER
                    subTextPaint.alpha = 255
                } else if (spec.popupVariants.isNotEmpty()) {
                    subTextPaint.color = colors.pinyinText
                    subTextPaint.alpha = 200
                    canvas.drawCircle(r.right - dp(5.2f), r.top + dp(5.5f), dp(2.05f), subTextPaint)
                    subTextPaint.alpha = 255
                }

                val cx = r.centerX()
                val cy = r.centerY()

                when (spec.code) {
                    KeyCode.SHIFT -> drawShiftIcon(canvas, cx, cy)
                    KeyCode.BACKSPACE -> drawBackspaceIcon(canvas, cx, cy, r.width())
                    KeyCode.LANG_TOGGLE -> drawLangToggle(canvas, cx, cy)
                    KeyCode.SPACE -> {
                        if (spec.label.isNotEmpty()) {
                            smallTextPaint.textSize = dp(13.5f)
                            smallTextPaint.color = colors.pinyinText
                            smallTextPaint.alpha = 155
                            val fm = smallTextPaint.fontMetrics
                            canvas.drawText(spec.label, cx, cy - (fm.ascent + fm.descent) * 0.5f, smallTextPaint)
                            smallTextPaint.alpha = 255
                        }
                    }
                    KeyCode.COMMA -> {
                        keyTextPaint.textSize = dp(20f)
                        keyTextPaint.color = colors.keyText
                        val fm = keyTextPaint.fontMetrics
                        val baseOffset = if (spec.label == ",") dp(2.2f) else 0f
                        val baseline = cy - (fm.ascent + fm.descent) * 0.5f - baseOffset
                        canvas.drawText(spec.label, cx, baseline, keyTextPaint)
                    }
                    KeyCode.T9_DIGIT, KeyCode.T9_PUNCT -> {
                        // Crisp 9-Grid dual-label key: bold/clean UPPERCASE letters + subtle digit badge
                        keyTextPaint.textSize = dp(if (spec.code == KeyCode.T9_DIGIT) 17.5f else 15f)
                        keyTextPaint.color = colors.keyText
                        val fm = keyTextPaint.fontMetrics
                        val mainY = cy - (fm.ascent + fm.descent) * 0.5f + dp(3.0f)
                        canvas.drawText(spec.label, cx, mainY, keyTextPaint)

                        if (spec.subLabel.isNotEmpty()) {
                            subTextPaint.textSize = dp(10.5f)
                            subTextPaint.color = colors.pinyinText
                            subTextPaint.alpha = 160
                            canvas.drawText(spec.subLabel, cx, r.top + dp(12.5f), subTextPaint)
                            subTextPaint.alpha = 255
                        }
                    }
                    KeyCode.T9_SYLLABLE -> {
                        smallTextPaint.textSize = dp(14.5f)
                        smallTextPaint.color = if (spec.isHighlighted) colors.firstCandidateText else colors.fnKeyText
                        smallTextPaint.isFakeBoldText = spec.isHighlighted
                        val fm = smallTextPaint.fontMetrics
                        canvas.drawText(spec.label, cx, cy - (fm.ascent + fm.descent) * 0.5f, smallTextPaint)
                        smallTextPaint.isFakeBoldText = false
                    }
                    else -> {
                        val isSmallFn = (spec.code == KeyCode.ACTION ||
                            spec.code == KeyCode.MODE_SYMBOLS ||
                            spec.code == KeyCode.CLEAR_COMPOSING ||
                            spec.code == KeyCode.NUMERAL_TOGGLE ||
                            spec.code == KeyCode.ARABIC_TASHKEEL_TOGGLE)
                        val paint = if (isSmallFn) {
                            smallTextPaint.apply {
                                textSize = dp(if (spec.isAction) 15.5f else 13.5f)
                                color = when {
                                    spec.isAction -> colors.actionKeyText
                                    spec.isHighlighted -> colors.firstCandidateText
                                    else -> colors.fnKeyText
                                }
                                isFakeBoldText = spec.isHighlighted
                                val maxW = (r.width() - dp(5f)).coerceAtLeast(dp(16f))
                                while (measureText(spec.label) > maxW && textSize > dp(9.5f)) {
                                    textSize -= dp(0.5f)
                                }
                            }
                        } else {
                            keyTextPaint.apply {
                                textSize = when {
                                    layoutMode.isArabic && (!isSymbolsMode || isArabicTashkeelPage) -> when {
                                        spec.label.startsWith("\u25CC") -> dp(if (isCompactLandscape) 16.5f else 19f)
                                        spec.label.length >= 2 -> dp(if (isCompactLandscape) 15.5f else 17.5f)
                                        else -> dp(if (isCompactLandscape) 18f else 20.5f)
                                    }
                                    layoutMode == KeyboardLayoutMode.PINYIN_26 && !isSymbolsMode -> dp(19.5f)
                                    else -> dp(21f)
                                }
                                color = if (spec.isFunction) colors.fnKeyText else colors.keyText
                            }
                        }
                        if (spec.label.isNotEmpty()) {
                            val fm = paint.fontMetrics
                            val subDigitDy = if (hasCharSubDigit) dp(if (isCompactLandscape) 1.8f else 2.6f) else 0f
                            val baseline = cy - (fm.ascent + fm.descent) * 0.5f + subDigitDy
                            // Optically center full-width CJK punctuation whose glyph sits in the bottom-left quadrant
                            val opticalDx = when (spec.label) {
                                "，", "。", "、" -> dp(3.8f)
                                "？", "！", "：", "；" -> dp(2.0f)
                                else -> 0f
                            }
                            canvas.drawText(spec.label, cx + opticalDx, baseline, paint)
                        }
                        if (isSmallFn) {
                            smallTextPaint.isFakeBoldText = false
                        }
                    }
                }
            }
        }

        if (activePopupBox != null && popupVariants.isNotEmpty()) {
            drawLongPressPopup(canvas)
        }
    }

    private fun drawLongPressPopup(canvas: Canvas) {
        val corner = dp(10f)
        // Elevated shadow
        keyShadowPaint.color = colors.keyShadow
        canvas.drawRoundRect(
            popupBgRect.left,
            popupBgRect.top + dp(2f),
            popupBgRect.right,
            popupBgRect.bottom + dp(2.5f),
            corner,
            corner,
            keyShadowPaint
        )
        // Popup surface + crisp accent border
        keyBgPaint.color = colors.keyBg
        canvas.drawRoundRect(popupBgRect, corner, corner, keyBgPaint)
        keyStrokePaint.color = colors.actionKeyBg
        canvas.drawRoundRect(popupBgRect, corner, corner, keyStrokePaint)

        for (i in popupVariants.indices) {
            val itemRect = popupItemRects.getOrNull(i) ?: continue
            val isSel = (i == popupSelectedIndex)
            if (isSel) {
                keyBgPaint.color = colors.actionKeyBg
                canvas.drawRoundRect(
                    itemRect.left + dp(2f),
                    itemRect.top + dp(2f),
                    itemRect.right - dp(2f),
                    itemRect.bottom - dp(2f),
                    dp(7f),
                    dp(7f),
                    keyBgPaint
                )
            }
            val label = popupVariants[i]
            keyTextPaint.textSize = dp(if (label.length >= 2) 17f else 19.5f)
            keyTextPaint.color = if (isSel) colors.actionKeyText else colors.keyText
            val fm = keyTextPaint.fontMetrics
            canvas.drawText(label, itemRect.centerX(), itemRect.centerY() - (fm.ascent + fm.descent) * 0.5f, keyTextPaint)
        }
    }

    private fun drawShiftIcon(canvas: Canvas, cx: Float, cy: Float) {
        iconStrokePaint.color = if (isShiftOn && !isChinese()) colors.actionKeyBg else colors.fnKeyText
        iconStrokePaint.style = if (isShiftOn && !isChinese()) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
        shiftPath.reset()
        shiftPath.moveTo(cx, cy - dp(8.5f))
        shiftPath.lineTo(cx + dp(8.5f), cy + dp(0.5f))
        shiftPath.lineTo(cx + dp(3.8f), cy + dp(0.5f))
        shiftPath.lineTo(cx + dp(3.8f), cy + dp(7.5f))
        shiftPath.lineTo(cx - dp(3.8f), cy + dp(7.5f))
        shiftPath.lineTo(cx - dp(3.8f), cy + dp(0.5f))
        shiftPath.lineTo(cx - dp(8.5f), cy + dp(0.5f))
        shiftPath.close()
        canvas.drawPath(shiftPath, iconStrokePaint)
        iconStrokePaint.style = Paint.Style.STROKE
    }

    private fun drawBackspaceIcon(canvas: Canvas, cx: Float, cy: Float, keyWidth: Float) {
        iconStrokePaint.color = colors.fnKeyText
        val scale = (keyWidth / dp(32f)).coerceIn(0.76f, 1.0f)
        val w = dp(11f) * scale
        val h = dp(7.2f) * scale
        backspacePath.reset()
        backspacePath.moveTo(cx - w, cy)
        backspacePath.lineTo(cx - w * 0.42f, cy - h)
        backspacePath.lineTo(cx + w * 0.85f, cy - h)
        backspacePath.lineTo(cx + w * 0.85f, cy + h)
        backspacePath.lineTo(cx - w * 0.42f, cy + h)
        backspacePath.close()
        canvas.drawPath(backspacePath, iconStrokePaint)
        val xr = dp(3.2f) * scale
        val xcx = cx + dp(1.8f) * scale
        canvas.drawLine(xcx - xr, cy - xr, xcx + xr, cy + xr, iconStrokePaint)
        canvas.drawLine(xcx + xr, cy - xr, xcx - xr, cy + xr, iconStrokePaint)
    }

    private fun drawLangToggle(canvas: Canvas, cx: Float, cy: Float) {
        val (activeLabel, nextLabel) = when {
            layoutMode.isChinese -> "中" to "EN"
            layoutMode.isArabic -> "AR" to "中"
            else -> "EN" to "AR"
        }
        val p = smallTextPaint
        p.color = colors.fnKeyText

        val gap = dp(1.5f)
        p.textSize = dp(13f)
        val wActive = p.measureText(activeLabel)
        val fm = p.fontMetrics
        val baseY = cy - (fm.ascent + fm.descent) * 0.5f

        p.textSize = dp(10f)
        val wSlash = p.measureText("/")
        p.textSize = dp(10.5f)
        val wNext = p.measureText(nextLabel)

        val totalW = wActive + gap + wSlash + gap + wNext
        var x = cx - totalW * 0.5f

        p.textSize = dp(13f)
        p.alpha = 255
        canvas.drawText(activeLabel, x + wActive * 0.5f, baseY, p)
        x += wActive + gap

        p.textSize = dp(10f)
        p.alpha = 110
        canvas.drawText("/", x + wSlash * 0.5f, baseY, p)
        x += wSlash + gap

        p.textSize = dp(10.5f)
        p.alpha = 140
        canvas.drawText(nextLabel, x + wNext * 0.5f, baseY, p)
        p.alpha = 255
    }

    private fun openLongPressPopup() {
        val box = pendingLongPressBox ?: return
        val variants = box.spec.popupVariants
        if (variants.isEmpty()) return

        activePopupBox = box
        activePopupPointerId = pendingLongPressPointerId
        pendingLongPressBox = null
        pendingLongPressPointerId = -1
        popupVariants = variants
        popupSelectedIndex = 0

        val pad = dp(4f)
        val maxPopupW = (width - dp(12f)).coerceAtLeast(dp(60f))
        val itemW = minOf(dp(36f), (maxPopupW - pad * 2f) / variants.size)
        val popupW = itemW * variants.size + pad * 2f
        val popupH = dp(if (isCompactLandscape) 36f else 44f)

        var left = box.rect.centerX() - popupW * 0.5f
        left = left.coerceIn(dp(6f), (width - dp(6f) - popupW).coerceAtLeast(dp(6f)))

        val aboveTop = box.rect.top - popupH - dp(6f)
        val top = if (aboveTop >= dp(2f)) {
            aboveTop
        } else {
            (box.rect.bottom + dp(6f)).coerceAtMost((height - popupH - dp(2f)).coerceAtLeast(dp(2f)))
        }
        popupBgRect.set(left, top, left + popupW, top + popupH)

        val rects = ArrayList<RectF>(variants.size)
        for (i in variants.indices) {
            val l = left + pad + i * itemW
            rects.add(RectF(l, top + pad, l + itemW, top + popupH - pad))
        }
        popupItemRects = rects

        if (hapticEnabled) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
        invalidate()
    }

    private fun updatePopupSelection(touchX: Float) {
        if (popupItemRects.isEmpty()) return
        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (i in popupItemRects.indices) {
            val r = popupItemRects[i]
            if (touchX >= r.left && touchX <= r.right) {
                bestIdx = i
                break
            }
            val dist = kotlin.math.abs(touchX - r.centerX())
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = i
            }
        }
        if (popupSelectedIndex != bestIdx) {
            popupSelectedIndex = bestIdx
            invalidate()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val idx = event.actionIndex
        val pointerId = event.getPointerId(idx)

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (activePopupBox != null) return true

                // Flush any pending long-press key immediately for fast two-thumb typing
                val prevPending = pendingLongPressBox
                if (prevPending != null) {
                    clearLongPressState()
                    dispatchKey(prevPending)
                }

                val x = event.getX(idx)
                val y = event.getY(idx)
                val hit = findKey(x, y)
                if (hit != null && (hit.spec.label.isNotEmpty() ||
                        hit.spec.code == KeyCode.SPACE ||
                        hit.spec.code == KeyCode.BACKSPACE ||
                        hit.spec.code == KeyCode.SHIFT)
                ) {
                    activePointers[pointerId] = hit
                    if (hit.spec.popupVariants.isNotEmpty()) {
                        pendingLongPressPointerId = pointerId
                        pendingLongPressBox = hit
                        handler.removeCallbacks(longPressRunnable)
                        handler.postDelayed(longPressRunnable, 310L)
                    } else {
                        dispatchKey(hit)
                        if (hit.spec.code == KeyCode.BACKSPACE) {
                            repeatingBackspaceBox = hit
                            handler.removeCallbacks(backspaceRepeater)
                            handler.postDelayed(backspaceRepeater, 280L)
                        }
                    }
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (activePopupBox != null) {
                    for (i in 0 until event.pointerCount) {
                        if (event.getPointerId(i) == activePopupPointerId) {
                            updatePopupSelection(event.getX(i))
                            break
                        }
                    }
                    return true
                }

                val pending = pendingLongPressBox
                if (pending != null) {
                    val tol = dp(18f)
                    for (i in 0 until event.pointerCount) {
                        if (event.getPointerId(i) == pendingLongPressPointerId) {
                            val mx = event.getX(i)
                            val my = event.getY(i)
                            if (mx < pending.rect.left - tol || mx > pending.rect.right + tol ||
                                my < pending.rect.top - tol || my > pending.rect.bottom + tol
                            ) {
                                handler.removeCallbacks(longPressRunnable)
                            }
                            break
                        }
                    }
                }

                val bs = repeatingBackspaceBox
                if (bs != null) {
                    var stillOnBackspace = false
                    val tol = dp(12f)
                    for (i in 0 until event.pointerCount) {
                        val pid = event.getPointerId(i)
                        if (activePointers[pid] === bs) {
                            val mx = event.getX(i)
                            val my = event.getY(i)
                            if (mx >= bs.rect.left - tol && mx <= bs.rect.right + tol &&
                                my >= bs.rect.top - tol && my <= bs.rect.bottom + tol
                            ) {
                                stillOnBackspace = true
                            } else {
                                activePointers.remove(pid)
                            }
                        }
                    }
                    if (!stillOnBackspace) {
                        stopBackspaceRepeat()
                        invalidate()
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (activePopupBox != null && pointerId == activePopupPointerId) {
                    val box = activePopupBox!!
                    val chosen = popupVariants.getOrNull(popupSelectedIndex)
                    clearLongPressState()
                    activePointers.remove(pointerId)
                    if (chosen != null) {
                        dispatchSpec(
                            KeySpec(KeyCode.CHAR, chosen, chosen),
                            box.rect.centerX(),
                            box.rect.centerY()
                        )
                    }
                    invalidate()
                    return true
                }

                if (pendingLongPressBox != null && pointerId == pendingLongPressPointerId) {
                    val box = pendingLongPressBox!!
                    clearLongPressState()
                    activePointers.remove(pointerId)
                    dispatchKey(box)
                    invalidate()
                    return true
                }

                val prev = activePointers.remove(pointerId)
                if (prev != null && prev === repeatingBackspaceBox) {
                    stopBackspaceRepeat()
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelAllTouches()
                return true
            }
        }
        return true
    }

    private fun stopBackspaceRepeat() {
        repeatingBackspaceBox = null
        handler.removeCallbacks(backspaceRepeater)
    }

    private fun dispatchKey(box: KeyBox) {
        if (box.spec.code == KeyCode.CLEAR_COMPOSING && box.spec.label.isEmpty()) return
        dispatchSpec(box.spec, box.rect.centerX(), box.rect.centerY())
    }

    private fun dispatchSpec(spec: KeySpec, centerX: Float, centerY: Float) {
        if (hapticEnabled) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        val fbType = when (spec.code) {
            KeyCode.BACKSPACE, KeyCode.CLEAR_COMPOSING -> KeyFeedbackType.DELETE
            KeyCode.SPACE -> KeyFeedbackType.SPACE
            KeyCode.ACTION -> KeyFeedbackType.ACTION
            KeyCode.CHAR, KeyCode.T9_DIGIT, KeyCode.T9_PUNCT, KeyCode.T9_SYLLABLE, KeyCode.COMMA -> KeyFeedbackType.LETTER
            else -> KeyFeedbackType.OTHER
        }
        listener?.onKeyTriggered(spec, centerX, centerY, fbType)
    }

    private fun findKey(x: Float, y: Float): KeyBox? {
        for (row in rows) {
            for (box in row) {
                if (box.rect.contains(x, y)) return box
            }
        }
        var best: KeyBox? = null
        var bestDist = Float.MAX_VALUE
        for (row in rows) {
            for (box in row) {
                val dx = x - box.rect.centerX()
                val dy = y - box.rect.centerY()
                val d = dx * dx + dy * dy
                if (d < bestDist) {
                    bestDist = d
                    best = box
                }
            }
        }
        return best
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            cancelAllTouches()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelAllTouches()
    }
}

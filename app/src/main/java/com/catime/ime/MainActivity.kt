package com.catime.ime

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowInsetsControllerCompat
import com.catime.cat.CatExpression
import com.catime.cat.CatSkin
import com.catime.cat.CatSkinStore
import com.catime.cat.CatVectorDrawer

/**
 * Interactive minimalist cat mascot perched on the onboarding header.
 */
private class HeroCatView(context: Context) : View(context) {
    private val drawer = CatVectorDrawer(resources.displayMetrics.density)

    var skin: CatSkin = CatSkin.BLACK
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private var blinking = false
    private var happySquint = false
    private val handler = Handler(Looper.getMainLooper())

    private val blinkTask = object : Runnable {
        override fun run() {
            if (!happySquint) {
                blinking = true
                invalidate()
                handler.postDelayed({
                    blinking = false
                    invalidate()
                }, 130L)
            }
            handler.postDelayed(this, 3200L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        handler.postDelayed(blinkTask, 1800L)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacksAndMessages(null)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            happySquint = true
            invalidate()
            handler.postDelayed({
                happySquint = false
                invalidate()
            }, 500L)
            return true
        }
        return super.onTouchEvent(event)
    }

    init {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        drawer.drawCatBodyAndFace(
            canvas = canvas,
            skin = skin,
            cx = width * 0.5f,
            cy = height * 0.50f,
            scale = 1.48f,
            sitScale = 1f,
            expression = if (blinking) CatExpression.BLINK else CatExpression.NORMAL,
            gazeX = 0f,
            gazeY = 0f,
            isDarkMode = false,
            isHappyTap = happySquint
        )
    }
}

/**
 * Trilingual (EN / ZH / AR) minimalist onboarding, 4-Cat skin studio & live typing playground.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var rootScroll: ScrollView
    private lateinit var heroCat: HeroCatView
    private lateinit var langPill: TextView
    private lateinit var titleText: TextView
    private lateinit var subtitleText: TextView
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var statusPill: LinearLayout
    private lateinit var chooseCatTitle: TextView
    private lateinit var chooseCatHint: TextView
    private lateinit var step1Row: LinearLayout
    private lateinit var step1Circle: TextView
    private lateinit var step1Title: TextView
    private lateinit var step1Desc: TextView
    private lateinit var step1Action: TextView
    private lateinit var step2Row: LinearLayout
    private lateinit var step2Circle: TextView
    private lateinit var step2Title: TextView
    private lateinit var step2Desc: TextView
    private lateinit var step2Action: TextView
    private lateinit var playgroundTitle: TextView
    private lateinit var normalInput: EditText
    private lateinit var pwdInput: EditText

    private val skinCardMap = LinkedHashMap<CatSkin, Pair<LinearLayout, TextView>>()
    private var prefListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private val d: Float get() = resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * d).toInt()
    private fun dpF(v: Float): Float = v * d

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val currentSkin = CatSkinStore.getSkin(this)
        val pageBg = Color.parseColor("#F6F7FA")
        rootScroll = ScrollView(this).apply {
            setBackgroundColor(pageBg)
            isVerticalScrollBarEnabled = false
        }
        val scroll = rootScroll

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20f), dp(14f), dp(20f), dp(30f))
        }

        // ---- 0. Top-end instant Language Switcher Pill (Auto / EN / 中文 / العربية) ----
        val topBar = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        heroCat = HeroCatView(this).apply {
            skin = currentSkin
            layoutParams = FrameLayout.LayoutParams(dp(110f), dp(84f), Gravity.CENTER_HORIZONTAL).apply {
                topMargin = dp(4f)
            }
        }
        langPill = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(Color.parseColor("#4B5160"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dpF(14f)
                setStroke(dp(1f), Color.parseColor("#E5E8F0"))
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.TOP
            )
            setOnClickListener {
                val next = CatSkinStore.getUiLanguage(this@MainActivity).next()
                CatSkinStore.setUiLanguage(this@MainActivity, next)
                applyLocalization()
            }
        }
        topBar.addView(heroCat)
        topBar.addView(langPill)
        root.addView(topBar)

        // ---- 1. Hero Title & Author Badge ----
        titleText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(Color.parseColor("#16181D"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(2f), 0, 0)
        }
        val authorChip = TextView(this).apply {
            text = "X: @maobao_ai"
            textDirection = View.TEXT_DIRECTION_LTR
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(Color.parseColor("#4B5160"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(10f), dp(3f), dp(10f), dp(3f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#ECEFF5"))
                cornerRadius = dpF(12f)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(5f)
                bottomMargin = dp(4f)
            }
        }
        subtitleText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#7A8191"))
            gravity = Gravity.CENTER
            setPadding(0, dp(2f), 0, dp(9f))
        }

        statusPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(12f), dp(5f), dp(14f), dp(5f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14f) }
        }
        statusDot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(7f), dp(7f)).apply {
                marginEnd = dp(7f)
            }
        }
        statusText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        statusPill.addView(statusDot)
        statusPill.addView(statusText)

        root.addView(titleText)
        root.addView(authorChip)
        root.addView(subtitleText)
        root.addView(statusPill)

        // ---- 2. 4-Cat Breed Selector Card ----
        val skinCard = makeCard().apply {
            setPadding(dp(14f), dp(12f), dp(14f), dp(14f))
        }
        val skinHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2f), 0, dp(2f), dp(10f))
        }
        chooseCatTitle = TextView(this).apply {
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Color.parseColor("#16181D"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8f)
            }
        }
        chooseCatHint = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(Color.parseColor("#9097A6"))
        }
        skinHeader.addView(chooseCatTitle)
        skinHeader.addView(chooseCatHint)
        skinCard.addView(skinHeader)

        val skinRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        CatSkin.values().forEachIndexed { idx, catSkin ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4f), dp(8f), dp(4f), dp(8f))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = if (idx < CatSkin.values().size - 1) dp(7f) else 0
                }
                setOnClickListener {
                    CatSkinStore.setSkin(this@MainActivity, catSkin)
                    applySelectedSkinUI(catSkin)
                }
            }
            val preview = MiniCatPreviewView(this, catSkin, previewScale = 0.78f).apply {
                layoutParams = LinearLayout.LayoutParams(dp(48f), dp(50f))
            }
            val label = TextView(this).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(0, dp(3f), 0, 0)
            }
            tile.addView(preview)
            tile.addView(label)
            skinRow.addView(tile)
            skinCardMap[catSkin] = tile to label
        }
        skinCard.addView(skinRow)
        root.addView(skinCard)

        // ---- 3. 2-Step Onboarding Card ----
        val setupCard = makeCard()
        val s1 = makeStepRow("1", true) {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        step1Row = s1.row
        step1Circle = s1.circle
        step1Title = s1.title
        step1Desc = s1.desc
        step1Action = s1.cta

        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#F0F2F6"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1f)).apply {
                marginStart = dp(52f)
                marginEnd = dp(16f)
            }
        }

        val s2 = makeStepRow("2", false) {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            val isEnabledNow = runCatching {
                imm.enabledInputMethodList.any { it.packageName == packageName }
            }.getOrDefault(false)
            if (isEnabledNow) {
                imm.showInputMethodPicker()
            }
        }
        step2Row = s2.row
        step2Circle = s2.circle
        step2Title = s2.title
        step2Desc = s2.desc
        step2Action = s2.cta

        setupCard.addView(s1.row)
        setupCard.addView(divider)
        setupCard.addView(s2.row)
        root.addView(setupCard)

        // ---- 4. Live Typing Playground Card ----
        val playCard = makeCard().apply {
            setPadding(dp(16f), dp(14f), dp(16f), dp(16f))
        }
        playgroundTitle = TextView(this).apply {
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Color.parseColor("#16181D"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPaddingRelative(dp(2f), 0, 0, dp(10f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        normalInput = EditText(this).apply {
            imeOptions = EditorInfo.IME_ACTION_SEND
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(Color.parseColor("#16181D"))
            setHintTextColor(Color.parseColor("#9BA2B0"))
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5F6FA"))
                cornerRadius = dpF(12f)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10f) }
        }

        pwdInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Color.parseColor("#16181D"))
            setHintTextColor(Color.parseColor("#9BA2B0"))
            setPadding(dp(14f), dp(11f), dp(14f), dp(11f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5F6FA"))
                cornerRadius = dpF(12f)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        fun ensureInputVisibleAboveIme(target: View) {
            target.post {
                val rect = android.graphics.Rect(0, 0, target.width, target.height + dp(28f))
                target.requestRectangleOnScreen(rect, false)
            }
        }

        normalInput.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) ensureInputVisibleAboveIme(v)
        }
        normalInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (normalInput.hasFocus()) ensureInputVisibleAboveIme(normalInput)
            }
        })
        pwdInput.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) ensureInputVisibleAboveIme(v)
        }
        rootScroll.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, oldBottom ->
            if (bottom < oldBottom) {
                val focused = currentFocus
                if (focused === normalInput || focused === pwdInput) {
                    ensureInputVisibleAboveIme(focused)
                }
            }
        }

        playCard.addView(playgroundTitle)
        playCard.addView(normalInput)
        playCard.addView(pwdInput)
        root.addView(playCard)

        // ---- 5. Static Creator Signature Pill ----
        val authorPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#ECEFF5"))
                cornerRadius = dpF(20f)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4f)
                bottomMargin = dp(18f)
            }
        }
        authorPill.addView(TextView(this).apply {
            text = "Crafted by  X: @maobao_ai"
            textDirection = View.TEXT_DIRECTION_LTR
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#4B5160"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        })
        root.addView(authorPill)

        scroll.addView(root)
        setContentView(scroll)

        applyLocalization()
        applySelectedSkinUI(currentSkin)

        prefListener = CatSkinStore.registerListener(
            context = this,
            onSkinChanged = { newSkin -> runOnUiThread { applySelectedSkinUI(newSkin) } },
            onLanguageChanged = { runOnUiThread { applyLocalization() } }
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        prefListener?.let { CatSkinStore.unregisterListener(this, it) }
    }

    private fun applyLocalization() {
        val pref = CatSkinStore.getUiLanguage(this)
        val copy = AppStrings.current(this)
        val targetDir = if (copy.lang == UiLanguage.AR) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        if (rootScroll.layoutDirection != targetDir) {
            rootScroll.layoutDirection = targetDir
        }
        langPill.text = "🌐 ${pref.badgeLabel}"
        titleText.text = copy.appTitle
        subtitleText.text = copy.appSubtitle
        chooseCatTitle.text = copy.chooseCatTitle
        chooseCatHint.text = copy.chooseCatHint
        step1Title.text = copy.step1Title
        step1Desc.text = copy.step1Desc
        step2Title.text = copy.step2Title
        step2Desc.text = copy.step2Desc
        playgroundTitle.text = copy.playgroundTitle
        normalInput.hint = copy.playgroundNormalHint
        pwdInput.hint = copy.playgroundPwdHint
        for ((skin, pair) in skinCardMap) {
            pair.second.text = AppStrings.catName(skin, copy.lang)
        }
        refreshStatus()
    }

    private fun applySelectedSkinUI(selected: CatSkin) {
        heroCat.skin = selected
        for ((skin, pair) in skinCardMap) {
            val (tile, label) = pair
            val isSel = (skin == selected)
            tile.background = GradientDrawable().apply {
                setColor(Color.parseColor(if (isSel) "#FFF2F6" else "#F7F8FB"))
                cornerRadius = dpF(12f)
                if (isSel) {
                    setStroke(dp(1.8f), Color.parseColor("#E5587B"))
                } else {
                    setStroke(dp(1f), Color.parseColor("#ECEFF5"))
                }
            }
            label.setTextColor(Color.parseColor(if (isSel) "#D94469" else "#4C5260"))
            label.typeface = Typeface.create(Typeface.SANS_SERIF, if (isSel) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun makeCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dpF(18f)
                setStroke(dp(1f), Color.parseColor("#EBEEF4"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12f) }
        }
    }

    private data class StepRowViews(
        val row: LinearLayout,
        val circle: TextView,
        val title: TextView,
        val desc: TextView,
        val cta: TextView
    )

    private fun makeStepRow(
        number: String,
        ctaPrimary: Boolean,
        onClick: () -> Unit
    ): StepRowViews {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(13f), dp(16f), dp(13f))
            setOnClickListener { onClick() }
        }

        val circle = TextView(this).apply {
            text = number
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#16181D"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#F0F2F6"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(26f), dp(26f)).apply {
                marginEnd = dp(12f)
            }
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8f)
            }
        }
        val tvTitle = TextView(this).apply {
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(Color.parseColor("#16181D"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tvDesc = TextView(this).apply {
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#868D9C"))
            setPadding(0, dp(2f), 0, 0)
        }
        textCol.addView(tvTitle)
        textCol.addView(tvDesc)

        val cta = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
            setTextColor(if (ctaPrimary) Color.WHITE else Color.parseColor("#16181D"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (ctaPrimary) "#E5587B" else "#F1F3F7"))
                cornerRadius = dpF(16f)
            }
        }

        row.addView(circle)
        row.addView(textCol)
        row.addView(cta)
        return StepRowViews(row, circle, tvTitle, tvDesc, cta)
    }

    override fun onResume() {
        super.onResume()
        applyLocalization()
        applySelectedSkinUI(CatSkinStore.getSkin(this))
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            refreshStatus()
            window.decorView.postDelayed({
                if (!isFinishing && !isDestroyed) refreshStatus()
            }, 250L)
        }
    }

    private fun refreshStatus() {
        val copy = AppStrings.current(this)
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = runCatching {
            imm.enabledInputMethodList.any { it.packageName == packageName }
        }.getOrDefault(false)
        val defaultIme = runCatching {
            Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        }.getOrNull() ?: ""
        val selected = enabled && defaultIme.contains(packageName)

        if (enabled) {
            step1Circle.text = "✓"
            step1Circle.setTextColor(Color.WHITE)
            step1Circle.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#1E9E63"))
            }
            step1Action.text = copy.step1CtaDone
            step1Action.setTextColor(Color.parseColor("#1E9E63"))
            step1Action.background = GradientDrawable().apply {
                setColor(Color.parseColor("#E8F7EF"))
                cornerRadius = dpF(16f)
            }
        } else {
            step1Circle.text = "1"
            step1Circle.setTextColor(Color.parseColor("#D94469"))
            step1Circle.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FCEBF0"))
            }
            step1Action.text = copy.step1CtaTodo
            step1Action.setTextColor(Color.WHITE)
            step1Action.background = GradientDrawable().apply {
                setColor(Color.parseColor("#E5587B"))
                cornerRadius = dpF(16f)
            }
        }

        if (!enabled) {
            // Disabled & grayed out until Step 1 is enabled
            step2Row.isEnabled = false
            step2Row.isClickable = false
            step2Row.alpha = 0.55f
            step2Circle.text = "2"
            step2Circle.setTextColor(Color.parseColor("#A6AEBC"))
            step2Circle.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#F1F3F7"))
            }
            step2Action.text = copy.step2CtaTodo
            step2Action.setTextColor(Color.parseColor("#A0A7B5"))
            step2Action.background = GradientDrawable().apply {
                setColor(Color.parseColor("#ECEFF4"))
                cornerRadius = dpF(16f)
            }
        } else if (selected) {
            step2Row.isEnabled = true
            step2Row.isClickable = true
            step2Row.alpha = 1.0f
            step2Circle.text = "✓"
            step2Circle.setTextColor(Color.WHITE)
            step2Circle.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#1E9E63"))
            }
            step2Action.text = copy.step2CtaDone
            step2Action.setTextColor(Color.parseColor("#1E9E63"))
            step2Action.background = GradientDrawable().apply {
                setColor(Color.parseColor("#E8F7EF"))
                cornerRadius = dpF(16f)
            }
        } else {
            // Step 1 enabled -> unlock Step 2 and highlight in primary red
            step2Row.isEnabled = true
            step2Row.isClickable = true
            step2Row.alpha = 1.0f
            step2Circle.text = "2"
            step2Circle.setTextColor(Color.parseColor("#D94469"))
            step2Circle.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FCEBF0"))
            }
            step2Action.text = copy.step2CtaTodo
            step2Action.setTextColor(Color.WHITE)
            step2Action.background = GradientDrawable().apply {
                setColor(Color.parseColor("#E5587B"))
                cornerRadius = dpF(16f)
            }
        }

        val (dotHex, pillBgHex, textHex, label) = when {
            selected -> arrayOf("#1E9E63", "#E8F7EF", "#157A4B", copy.statusReady)
            enabled -> arrayOf("#E68A00", "#FFF5E5", "#A66300", copy.statusEnabled)
            else -> arrayOf("#E5587B", "#FCEBF0", "#C43B5E", copy.statusDisabled)
        }
        statusDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor(dotHex))
        }
        statusPill.background = GradientDrawable().apply {
            setColor(Color.parseColor(pillBgHex))
            cornerRadius = dpF(20f)
        }
        statusText.setTextColor(Color.parseColor(textHex))
        statusText.text = label
    }
}

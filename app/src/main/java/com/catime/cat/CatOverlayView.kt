package com.catime.cat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * High-framerate procedural Cat overlay rendered on top of the IME keyboard.
 *
 * Features matched 1:1 to reference video + audit upgrades:
 * - Dual-paw strike scheduler (left/right zone + concurrent dual-strike on rapid typing)
 * - Straight high-speed strike + soft quadratic Bezier whip retraction curve
 * - Real-time pupil gaze tracking toward struck keys
 * - 4 expressions: Normal big-eye, Blink (angled sleepy lids), Angry Delete (half-moon squinted eyes),
 *   and Password Shy mode (paws covering eyes, zero paw prints for anti-shoulder-surfing)
 * - Dynamic sitting <-> hanging paws posture transition
 * - High-speed typing blue sweat drops
 * - Object-pooled gravity paw-print particles (zero GC allocations)
 * - Cumulative keystroke combo popups (x30, x50, x100, ...)
 * - Idle Choreographer auto-stop (0% CPU when idle)
 */
class CatOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    // Anchor center of the cat (inside top header bar, right side above i/o keys)
    private var catCenterX: Float = 0f
    private var catCenterY: Float = 0f
    private var headerHeightPx: Float = dp(56f)
    private var catScale: Float = 1f

    // Cat geometry metrics calibrated 1:1 to close-up reference crops
    private val headRadiusX = dp(18.5f)
    private val headRadiusY = dp(14.5f)
    private val pawStrokeWidth = dp(6.8f)
    private val shoulderOffsetX = dp(8.8f)
    private val shoulderOffsetY = dp(11.5f)
    private val hangPawLength = dp(27.5f)

    // Posture, skin & expression state
    private var skin: CatSkin = CatSkin.BLACK
    private var posture: CatPosture = CatPosture.IDLE_SIT
    private var postureBlend: Float = 0f // 0 = IDLE_SIT, 1 = ACTIVE_HANG
    private var expression: CatExpression = CatExpression.NORMAL
    private var isPasswordMode: Boolean = false
    private var isDarkMode: Boolean = false

    private val catDrawer = CatVectorDrawer(density)

    // Timing trackers
    private var lastKeyDownTimeMs: Long = 0L
    private var lastDeleteTimeMs: Long = 0L
    private var blinkEndTimeMs: Long = 0L
    private var nextBlinkTimeMs: Long = 0L

    // Rolling keystroke window for sweat drops & combo counter
    private val recentTapTimes = ArrayDeque<Long>(32)
    private var comboCount: Int = 0
    private var lastComboTapMs: Long = 0L
    private var lastSweatSpawnMs: Long = 0L
    private var sweatSideToggle: Int = -1

    // Real-time pupil gaze vector (normalized -1..1)
    private var gazeTargetX: Float = 0f
    private var gazeTargetY: Float = 0f
    private var gazeCurrentX: Float = 0f
    private var gazeCurrentY: Float = 0f

    // Dual paws
    private val leftPaw = PawState(isRight = false)
    private val rightPaw = PawState(isRight = true)

    // Zero-GC object pools
    private val pawParticles = Array(40) { PawPrintParticle() }
    private val sweatDrops = Array(6) { SweatDrop() }
    private val comboPopup = ComboPopup()

    // Reusable Paints & Paths (zero allocations in onDraw)
    private val catBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#141518")
        style = Paint.Style.FILL
    }
    private val catDarkOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3D424F")
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
    }
    private val pawPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#141518")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = pawStrokeWidth
    }
    private val eyeWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val pupilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#141518")
        style = Paint.Style.FILL
    }
    private val blinkLidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D8DCE3")
        style = Paint.Style.STROKE
        strokeWidth = dp(1.4f)
        strokeCap = Paint.Cap.ROUND
    }
    private val whiskerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B5B9C2")
        style = Paint.Style.STROKE
        strokeWidth = dp(1.05f)
        strokeCap = Paint.Cap.ROUND
    }
    private val pawPrintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#191A1F")
        style = Paint.Style.FILL
    }
    private val sweatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7BC8FF")
        style = Paint.Style.FILL
    }
    private val comboTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF9B38")
        textSize = dp(14.5f)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.RIGHT
    }
    private val comboEchoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFAE52")
        textSize = dp(17.5f)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.RIGHT
    }

    private val tempPath = Path()
    private val tempRect = RectF()

    // Choreographer animation loop (stops automatically at idle for 0% CPU)
    private var isLoopRunning = false
    private var lastFrameNanos = 0L
    private val mainHandler = Handler(Looper.getMainLooper())

    private val idleBlinkRunnable = Runnable {
        if (!isPasswordMode && posture == CatPosture.IDLE_SIT && expression == CatExpression.NORMAL) {
            val now = SystemClock.uptimeMillis()
            blinkEndTimeMs = now + 135L
            expression = CatExpression.BLINK
            startLoopIfNeeded()
        }
        scheduleNextIdleBlink()
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isLoopRunning) return
            val dtMs = if (lastFrameNanos == 0L) {
                16.6f
            } else {
                ((frameTimeNanos - lastFrameNanos) / 1_000_000f).coerceIn(1f, 40f)
            }
            lastFrameNanos = frameTimeNanos

            val needsMoreFrames = stepSimulation(dtMs)
            invalidate()

            if (needsMoreFrames) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                isLoopRunning = false
                lastFrameNanos = 0L
            }
        }
    }

    init {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        isClickable = false
        isFocusable = false
        isFocusableInTouchMode = false
        setWillNotDraw(false)
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean = false

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (windowVisibility == View.VISIBLE) {
            scheduleNextIdleBlink()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopLoop()
        mainHandler.removeCallbacks(idleBlinkRunnable)
    }

    /**
     * Crucial battery fix: Android IME windows stay attached while hidden (GONE/INVISIBLE).
     * Pause Choreographer and idle blink wakeups completely whenever keyboard is not visible!
     */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE) {
            scheduleNextIdleBlink()
        } else {
            stopLoop()
            mainHandler.removeCallbacks(idleBlinkRunnable)
            leftPaw.reset()
            rightPaw.reset()
            posture = CatPosture.IDLE_SIT
            postureBlend = 0f
            if (!isPasswordMode) expression = CatExpression.NORMAL
        }
    }

    fun setCatScale(scale: Float) {
        if (abs(catScale - scale) > 0.01f) {
            catScale = scale
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Center dead-on inside the dedicated toolbar catSlot (81.2% across width, above i/o keys)
        catCenterX = w * 0.812f
        catCenterY = headerHeightPx * 0.54f
        resetPawRestPositions()
    }

    fun setHeaderHeight(px: Float) {
        if (abs(headerHeightPx - px) > 1f) {
            headerHeightPx = px
            catCenterY = headerHeightPx * 0.54f
            resetPawRestPositions()
            invalidate()
        }
    }

    fun setSkin(newSkin: CatSkin) {
        if (skin != newSkin) {
            skin = newSkin
            invalidate()
        }
    }

    fun getSkin(): CatSkin = skin

    fun setDarkMode(dark: Boolean) {
        if (isDarkMode != dark) {
            isDarkMode = dark
            invalidate()
        }
    }

    /**
     * Enables anti-shoulder-surfing password mode: cat covers eyes with both paws
     * and suppresses paw strikes / lingering paw prints.
     */
    fun setPasswordMode(enabled: Boolean) {
        if (isPasswordMode == enabled) return
        isPasswordMode = enabled
        if (enabled) {
            expression = CatExpression.PASSWORD_SHY
            leftPaw.reset()
            rightPaw.reset()
            for (p in pawParticles) p.active = false
            for (s in sweatDrops) s.active = false
            comboPopup.active = false
            comboCount = 0
            stopLoop()
        } else {
            expression = CatExpression.NORMAL
        }
        invalidate()
    }

    /**
     * Public hook called on ACTION_DOWN of any key.
     * Coordinates (keyX, keyY) are in this CatOverlayView's local coordinate space.
     */
    fun onKeyStrike(keyX: Float, keyY: Float, type: KeyFeedbackType) {
        if (width == 0 || height == 0) return
        if (isPasswordMode) {
            // Subtle head wiggle could be added, but never reveal key location
            return
        }

        val now = SystemClock.uptimeMillis()
        lastKeyDownTimeMs = now
        posture = CatPosture.ACTIVE_HANG

        // Update rolling tap rate window (1.4s)
        recentTapTimes.addLast(now)
        while (recentTapTimes.isNotEmpty() && now - recentTapTimes.first() > 1400L) {
            recentTapTimes.removeFirst()
        }

        // Update cumulative combo counter (resets after 2.4s pause)
        if (now - lastComboTapMs > 2400L) {
            comboCount = 1
        } else {
            comboCount++
        }
        lastComboTapMs = now

        // Trigger combo milestone popups (matches x30 / x100 burst in video)
        if (comboCount == 30 || comboCount == 50 || comboCount == 100 || (comboCount > 100 && comboCount % 50 == 0)) {
            triggerComboPopup(comboCount)
        }

        // Expression logic
        if (type == KeyFeedbackType.DELETE) {
            lastDeleteTimeMs = now
            expression = CatExpression.ANGRY_DELETE
        } else if (now - lastDeleteTimeMs > 220L) {
            expression = CatExpression.NORMAL
        }

        // Update pupil gaze target toward struck key
        val dx = keyX - catCenterX
        val dy = keyY - catCenterY
        val dist = max(1f, hypot(dx, dy))
        gazeTargetX = (dx / dist).coerceIn(-1f, 1f)
        gazeTargetY = (dy / dist).coerceIn(-0.4f, 1f)

        // Dual-paw strike scheduler:
        // Right zone / Delete / Action prefers right paw; left/center prefers left paw.
        // If preferred paw is busy, dispatch the other paw for simultaneous dual-paw flurry!
        val preferRight = (type == KeyFeedbackType.DELETE || type == KeyFeedbackType.ACTION || keyX > catCenterX - dp(12f))
        val chosenPaw = when {
            preferRight && !rightPaw.isBusy() -> rightPaw
            !preferRight && !leftPaw.isBusy() -> leftPaw
            preferRight && !leftPaw.isBusy() -> leftPaw
            !preferRight && !rightPaw.isBusy() -> rightPaw
            else -> if (preferRight) rightPaw else leftPaw
        }
        val anchorX = catCenterX + if (chosenPaw.isRight) shoulderOffsetX else -shoulderOffsetX
        chosenPaw.strike(keyX, keyY, anchorX)

        // Spawn paw print particles on letter/space strikes (matches video: no paw prints on delete)
        if (type == KeyFeedbackType.LETTER || type == KeyFeedbackType.SPACE) {
            spawnPawPrints(keyX, keyY)
        }

        // Spawn light-blue sweat drops during rapid typing (>5 taps in 1.4s, non-delete)
        if (type != KeyFeedbackType.DELETE && recentTapTimes.size >= 5 && now - lastSweatSpawnMs > 220L) {
            spawnSweatDrop()
            lastSweatSpawnMs = now
        }

        startLoopIfNeeded()
    }

    private fun triggerComboPopup(count: Int) {
        comboPopup.active = true
        comboPopup.text = "×$count"
        comboPopup.echoText = if (count == 30) "×100" else "×$count"
        comboPopup.ageMs = 0f
    }

    private fun spawnPawPrints(cx: Float, cy: Float) {
        val count = if (Random.nextFloat() < 0.55f) 2 else 1
        var spawned = 0
        for (p in pawParticles) {
            if (!p.active) {
                p.active = true
                p.x = cx + dp(Random.nextFloat() * 24f - 12f)
                p.y = cy - dp(Random.nextFloat() * 10f + 4f)
                p.vx = dp(Random.nextFloat() * 110f - 55f)   // Wider airy horizontal scatter
                p.vy = -dp(Random.nextFloat() * 82f + 55f)   // Crisp upward pop
                p.gravity = dp(330f)
                p.ageMs = 0f
                p.lifeMs = 560f + Random.nextFloat() * 180f
                p.baseScale = 0.56f + Random.nextFloat() * 0.30f // 25% smaller, dainty & varied like video
                p.rotationDeg = Random.nextFloat() * 44f - 22f
                p.angularVel = Random.nextFloat() * 70f - 35f
                p.alpha = 1f
                spawned++
                if (spawned >= count) break
            }
        }
    }

    private fun spawnSweatDrop() {
        for (s in sweatDrops) {
            if (!s.active) {
                sweatSideToggle = -sweatSideToggle
                s.active = true
                s.side = sweatSideToggle
                s.offsetX = sweatSideToggle * (headRadiusX + dp(4f))
                s.offsetY = -dp(6f) + Random.nextFloat() * dp(6f)
                s.vx = sweatSideToggle * dp(16f + Random.nextFloat() * 10f)
                s.vy = -dp(14f)
                s.ageMs = 0f
                s.lifeMs = 480f + Random.nextFloat() * 140f
                s.scale = 0.85f + Random.nextFloat() * 0.3f
                break
            }
        }
    }

    private fun resetPawRestPositions() {
        leftPaw.tipX = catCenterX - shoulderOffsetX
        leftPaw.tipY = catCenterY + shoulderOffsetY + hangPawLength
        rightPaw.tipX = catCenterX + shoulderOffsetX
        rightPaw.tipY = catCenterY + shoulderOffsetY + hangPawLength
    }

    private fun startLoopIfNeeded() {
        if (!isLoopRunning && isAttachedToWindow) {
            isLoopRunning = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    private fun stopLoop() {
        if (isLoopRunning) {
            isLoopRunning = false
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
    }

    private fun scheduleNextIdleBlink() {
        mainHandler.removeCallbacks(idleBlinkRunnable)
        val delayMs = Random.nextLong(2400L, 4600L)
        mainHandler.postDelayed(idleBlinkRunnable, delayMs)
    }

    private fun stepSimulation(dtMs: Float): Boolean {
        val now = SystemClock.uptimeMillis()
        val dtSec = dtMs / 1000f
        var keepRunning = false

        // 1. Posture transition: return to IDLE_SIT 580ms after last keystroke
        if (posture == CatPosture.ACTIVE_HANG && now - lastKeyDownTimeMs > 580L && !leftPaw.isAnimating() && !rightPaw.isAnimating()) {
            posture = CatPosture.IDLE_SIT
            gazeTargetX = 0f
            gazeTargetY = 0f
        }
        val targetBlend = if (posture == CatPosture.ACTIVE_HANG) 1f else 0f
        if (abs(postureBlend - targetBlend) > 0.005f) {
            val step = dtMs / 140f
            postureBlend = if (postureBlend < targetBlend) {
                min(1f, postureBlend + step)
            } else {
                max(0f, postureBlend - step)
            }
            keepRunning = true
        } else {
            postureBlend = targetBlend
        }

        // 2. Expression timeouts
        if (!isPasswordMode) {
            when (expression) {
                CatExpression.BLINK -> {
                    if (now >= blinkEndTimeMs) {
                        expression = CatExpression.NORMAL
                    } else {
                        keepRunning = true
                    }
                }
                CatExpression.ANGRY_DELETE -> {
                    if (now - lastDeleteTimeMs > 230L) {
                        expression = CatExpression.NORMAL
                    } else {
                        keepRunning = true
                    }
                }
                else -> {}
            }
        }

        // 3. Smooth pupil gaze interpolation
        val gazeLerp = (dtMs / 55f).coerceIn(0f, 1f)
        gazeCurrentX += (gazeTargetX - gazeCurrentX) * gazeLerp
        gazeCurrentY += (gazeTargetY - gazeCurrentY) * gazeLerp
        if (abs(gazeTargetX - gazeCurrentX) > 0.01f || abs(gazeTargetY - gazeCurrentY) > 0.01f) {
            keepRunning = true
        }

        // 4. Update left & right paws
        if (updatePaw(leftPaw, dtMs)) keepRunning = true
        if (updatePaw(rightPaw, dtMs)) keepRunning = true

        // 5. Update paw print particles
        for (p in pawParticles) {
            if (!p.active) continue
            p.ageMs += dtMs
            if (p.ageMs >= p.lifeMs) {
                p.active = false
                continue
            }
            p.vy += p.gravity * dtSec
            p.x += p.vx * dtSec
            p.y += p.vy * dtSec
            p.rotationDeg += p.angularVel * dtSec
            val t = p.ageMs / p.lifeMs
            p.alpha = (1f - t * t).coerceIn(0f, 1f)
            keepRunning = true
        }

        // 6. Update sweat drops
        for (s in sweatDrops) {
            if (!s.active) continue
            s.ageMs += dtMs
            if (s.ageMs >= s.lifeMs) {
                s.active = false
                continue
            }
            s.vy += dp(145f) * dtSec
            s.offsetX += s.vx * dtSec
            s.offsetY += s.vy * dtSec
            keepRunning = true
        }

        // 7. Update combo popup
        if (comboPopup.active) {
            comboPopup.ageMs += dtMs
            if (comboPopup.ageMs >= comboPopup.lifeMs) {
                comboPopup.active = false
            } else {
                keepRunning = true
            }
        }

        // Keep running briefly while in ACTIVE_HANG waiting for idle sit timeout
        if (posture == CatPosture.ACTIVE_HANG) {
            keepRunning = true
        }

        return keepRunning
    }

    private fun updatePaw(paw: PawState, dtMs: Float): Boolean {
        val anchorX = catCenterX + if (paw.isRight) shoulderOffsetX else -shoulderOffsetX
        val anchorY = catCenterY + shoulderOffsetY
        val restX = anchorX
        val restY = anchorY + hangPawLength

        if (paw.phase == PawPhase.REST) {
            paw.tipX = restX
            paw.tipY = restY
            return false
        }

        paw.elapsedMs += dtMs
        when (paw.phase) {
            PawPhase.EXTENDING -> {
                val dur = 38f
                val t = (paw.elapsedMs / dur).coerceIn(0f, 1f)
                val eased = 1f - (1f - t) * (1f - t) // Fast snap out
                paw.tipX = restX + (paw.targetX - restX) * eased
                paw.tipY = restY + (paw.targetY - restY) * eased
                if (t >= 1f) {
                    paw.phase = PawPhase.HOLDING
                    paw.elapsedMs = 0f
                }
            }
            PawPhase.HOLDING -> {
                paw.tipX = paw.targetX
                paw.tipY = paw.targetY
                if (paw.elapsedMs >= 26f) {
                    paw.phase = PawPhase.RETRACTING
                    paw.elapsedMs = 0f
                }
            }
            PawPhase.RETRACTING -> {
                val dur = 120f
                val t = (paw.elapsedMs / dur).coerceIn(0f, 1f)
                // Smooth ease-in-out retraction
                val eased = t * t * (3f - 2f * t)
                paw.tipX = paw.targetX + (restX - paw.targetX) * eased
                paw.tipY = paw.targetY + (restY - paw.targetY) * eased
                if (t >= 1f) {
                    paw.phase = PawPhase.REST
                    paw.elapsedMs = 0f
                    paw.tipX = restX
                    paw.tipY = restY
                }
            }
            PawPhase.REST -> {}
        }
        return paw.isAnimating()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return

        // Layer 1: Paw-print gravity particles across keyboard
        drawPawPrintParticles(canvas)

        // Layer 2: Combo popup (orange x30 / x100 to upper-left of cat)
        drawComboPopup(canvas)

        // Layer 3: Cat body, dangling/striking paws, head, ears, eyes
        drawCatCharacter(canvas)

        // Layer 4: Fast-typing blue sweat drops
        drawSweatDrops(canvas)
    }

    private fun drawCatCharacter(canvas: Canvas) {
        val cx = catCenterX
        val cy = catCenterY

        // 1. Draw hanging/striking elastic breed-colored arms BEHIND the flat cape edge
        if (!isPasswordMode) {
            if (postureBlend > 0.05f || leftPaw.isAnimating() || rightPaw.isAnimating()) {
                drawElasticPaw(canvas, leftPaw)
                drawElasticPaw(canvas, rightPaw)
            }
        }

        // 2. Draw unified cat silhouette, breed markings, bean-feet, eyes, whiskers & password paws
        val sitScale = if (isPasswordMode) 1f else (1f - postureBlend)
        catDrawer.drawCatBodyAndFace(
            canvas = canvas,
            skin = skin,
            cx = cx,
            cy = cy,
            scale = catScale,
            sitScale = sitScale,
            expression = expression,
            gazeX = gazeCurrentX,
            gazeY = gazeCurrentY,
            isDarkMode = isDarkMode
        )
    }

    private fun drawElasticPaw(canvas: Canvas, paw: PawState) {
        val anchorX = catCenterX + if (paw.isRight) shoulderOffsetX else -shoulderOffsetX
        val anchorY = catCenterY + shoulderOffsetY

        // Blend resting hang length with postureBlend
        val tipX = paw.tipX
        val tipY = if (paw.phase == PawPhase.REST) {
            anchorY + hangPawLength * postureBlend
        } else {
            paw.tipY
        }

        // Soft whip curve during retraction (matches exact curved black noodle seen in 00:02.75 & 00:04.00)
        tempPath.reset()
        tempPath.moveTo(anchorX, anchorY)

        if (paw.phase == PawPhase.RETRACTING) {
            val t = (paw.elapsedMs / 120f).coerceIn(0f, 1f)
            val bendEnvelope = sin(t * PI).toFloat() // Peaks mid-retraction
            val dx = tipX - anchorX
            val dy = tipY - anchorY
            val len = max(1f, hypot(dx, dy))
            val nx = -dy / len
            val ny = dx / len
            val bendPx = min(dp(26f), len * 0.22f) * bendEnvelope * paw.whipSign
            val ctrlX = (anchorX + tipX) * 0.5f + nx * bendPx
            val ctrlY = (anchorY + tipY) * 0.5f + ny * bendPx
            tempPath.quadTo(ctrlX, ctrlY, tipX, tipY)
        } else if (paw.phase == PawPhase.REST) {
            // Exact gentle curved dangling cat arms with cute rounded paw tip (matches close-up crop #1!)
            val curveDir = if (paw.isRight) 1f else 0.7f
            val ctrlX = anchorX + curveDir * dp(1.8f)
            val ctrlY = (anchorY + tipY) * 0.52f
            tempPath.quadTo(ctrlX, ctrlY, tipX + (if (paw.isRight) dp(0.6f) else dp(1.2f)), tipY)
        } else {
            tempPath.lineTo(tipX, tipY)
        }

        if (skin.needsLightOutline || isDarkMode) {
            catDarkOutlinePaint.color = if (skin == CatSkin.BLACK) Color.parseColor("#3D424F") else skin.outlineColor
            catDarkOutlinePaint.strokeWidth = pawStrokeWidth + dp(2.0f)
            catDarkOutlinePaint.strokeCap = Paint.Cap.ROUND
            canvas.drawPath(tempPath, catDarkOutlinePaint)
            catDarkOutlinePaint.strokeWidth = dp(1.2f)
        }
        pawPaint.color = if (paw.isRight) skin.rightPawColor else skin.leftPawColor
        canvas.drawPath(tempPath, pawPaint)
    }

    private fun drawPawPrintParticles(canvas: Canvas) {
        for ((index, p) in pawParticles.withIndex()) {
            if (!p.active || p.alpha <= 0.01f) continue
            val baseColor = when {
                isDarkMode && skin == CatSkin.BLACK -> Color.parseColor("#E8ECF4")
                index % 2 == 0 -> skin.pawPrintColorPrimary
                else -> skin.pawPrintColorSecondary
            }
            pawPrintPaint.color = baseColor
            pawPrintPaint.alpha = (p.alpha * 225f).toInt().coerceIn(0, 255)

            canvas.save()
            canvas.translate(p.x, p.y)
            canvas.rotate(p.rotationDeg)
            val s = p.baseScale * (0.85f + 0.15f * p.alpha)
            canvas.scale(s, s)

            // Main central paw pad (cute plump bean)
            tempRect.set(-dp(4.6f), -dp(1.2f), dp(4.6f), dp(5.4f))
            canvas.drawOval(tempRect, pawPrintPaint)

            // 4 fanned toe beans above main pad
            canvas.drawCircle(-dp(5.8f), -dp(2.2f), dp(1.85f), pawPrintPaint)
            canvas.drawCircle(-dp(2.2f), -dp(5.2f), dp(1.95f), pawPrintPaint)
            canvas.drawCircle(dp(2.2f), -dp(5.2f), dp(1.95f), pawPrintPaint)
            canvas.drawCircle(dp(5.8f), -dp(2.2f), dp(1.85f), pawPrintPaint)

            canvas.restore()
        }
    }

    private fun drawSweatDrops(canvas: Canvas) {
        for (s in sweatDrops) {
            if (!s.active) continue
            val t = (s.ageMs / s.lifeMs).coerceIn(0f, 1f)
            val alpha = (sin(t * PI).toFloat() * 235f).toInt().coerceIn(0, 255)
            sweatPaint.alpha = alpha

            val sx = catCenterX + s.offsetX
            val sy = catCenterY + s.offsetY
            val angleDeg = (atan2(s.vy.toDouble(), s.vx.toDouble()) * 180.0 / PI).toFloat() - 90f

            canvas.save()
            canvas.translate(sx, sy)
            canvas.rotate(angleDeg * 0.25f)
            canvas.scale(s.scale, s.scale)

            // Teardrop silhouette
            tempPath.reset()
            tempPath.moveTo(0f, -dp(4.2f))
            tempPath.quadTo(dp(3.0f), dp(0.6f), 0f, dp(3.0f))
            tempPath.quadTo(-dp(3.0f), dp(0.6f), 0f, -dp(4.2f))
            tempPath.close()
            canvas.drawPath(tempPath, sweatPaint)

            canvas.restore()
        }
    }

    private fun drawComboPopup(canvas: Canvas) {
        if (!comboPopup.active) return
        val t = (comboPopup.ageMs / comboPopup.lifeMs).coerceIn(0f, 1f)
        val baseX = catCenterX - headRadiusX - dp(8f)
        val baseY = catCenterY - dp(6f) - dp(12f) * t

        // Elastic overshoot pop scale on entry
        val popScale = if (t < 0.18f) {
            val k = t / 0.18f
            0.65f + 0.50f * sin(k * PI * 0.65).toFloat()
        } else {
            1.0f
        }
        val mainAlpha = if (t > 0.55f) ((1f - (t - 0.55f) / 0.45f) * 255f).toInt().coerceIn(0, 255) else 255

        // Brief expanding orange echo (seen in frame 00:07.000)
        if (t < 0.35f) {
            val echoT = t / 0.35f
            comboEchoPaint.alpha = ((1f - echoT) * 185f).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(baseX + dp(4f), baseY - dp(2f) - dp(6f) * echoT)
            val es = 1.0f + 0.25f * echoT
            canvas.scale(es, es)
            canvas.drawText(comboPopup.echoText, 0f, 0f, comboEchoPaint)
            canvas.restore()
        }

        comboTextPaint.alpha = mainAlpha
        canvas.save()
        canvas.translate(baseX, baseY)
        canvas.scale(popScale, popScale)
        canvas.drawText(comboPopup.text, 0f, 0f, comboTextPaint)
        canvas.restore()
    }
}

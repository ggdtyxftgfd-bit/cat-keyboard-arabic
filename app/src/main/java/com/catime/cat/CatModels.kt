package com.catime.cat

enum class KeyFeedbackType {
    LETTER,
    DELETE,
    SPACE,
    ACTION,
    OTHER
}

enum class CatExpression {
    NORMAL,
    BLINK,
    ANGRY_DELETE,
    PASSWORD_SHY
}

enum class CatPosture {
    IDLE_SIT,
    ACTIVE_HANG
}

enum class PawPhase {
    REST,
    EXTENDING,
    HOLDING,
    RETRACTING
}

internal class PawState(val isRight: Boolean) {
    var phase: PawPhase = PawPhase.REST
    var elapsedMs: Float = 0f

    var targetX: Float = 0f
    var targetY: Float = 0f

    // Current rendered tip position
    var tipX: Float = 0f
    var tipY: Float = 0f

    // Soft whip curvature during retraction
    var whipSign: Float = 1f
    var whipStrength: Float = 0f

    fun isBusy(): Boolean = phase == PawPhase.EXTENDING || phase == PawPhase.HOLDING
    fun isAnimating(): Boolean = phase != PawPhase.REST

    fun strike(tx: Float, ty: Float, anchorX: Float) {
        targetX = tx
        targetY = ty
        phase = PawPhase.EXTENDING
        elapsedMs = 0f
        // Curve outward slightly opposite to strike direction for organic whip retraction
        whipSign = if (tx < anchorX) -1f else 1f
        whipStrength = 1f
    }

    fun reset() {
        phase = PawPhase.REST
        elapsedMs = 0f
    }
}

internal class PawPrintParticle {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var gravity: Float = 0f
    var ageMs: Float = 0f
    var lifeMs: Float = 620f
    var baseScale: Float = 1f
    var rotationDeg: Float = 0f
    var angularVel: Float = 0f
    var alpha: Float = 1f
}

internal class SweatDrop {
    var active: Boolean = false
    var side: Int = -1 // -1 left, +1 right
    var offsetX: Float = 0f
    var offsetY: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var ageMs: Float = 0f
    var lifeMs: Float = 520f
    var scale: Float = 1f
}

internal class ComboPopup {
    var active: Boolean = false
    var text: String = ""
    var echoText: String = ""
    var ageMs: Float = 0f
    var lifeMs: Float = 900f
}

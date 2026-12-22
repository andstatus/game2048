package org.andstatus.game2048.view

const val MIN_ANIMATION_SPEED: Int = 8
const val DEFAULT_ANIMATION_SPEED: Int = 10
const val MAX_ANIMATION_SPEED: Int = 12

class AnimationSpeed private constructor(
    private val relativeSpeed: Int
) {
    val scale: Double = when (relativeSpeed) {
        MIN_ANIMATION_SPEED -> 0.3
        9 -> 0.6
        DEFAULT_ANIMATION_SPEED -> 1.0
        11 -> 1.5
        MAX_ANIMATION_SPEED -> 2.0
        else -> 1.0
    }

    fun save(): Int = relativeSpeed

    val up: AnimationSpeed get() = if (relativeSpeed < MAX_ANIMATION_SPEED) {
        AnimationSpeed(relativeSpeed + 1)
    } else {
        this
    }

    val down: AnimationSpeed get() = if (relativeSpeed > MIN_ANIMATION_SPEED) {
        AnimationSpeed(relativeSpeed - 1)
    } else {
        this
    }

    /** circle all speeds */
    val change: AnimationSpeed get() = up.let {
        if (it == this) {
            AnimationSpeed(MIN_ANIMATION_SPEED)
        } else {
            it
        }
    }

    override fun toString(): String = relativeSpeed.toString()

    companion object {
        fun load(relativeSpeedIn: Int?): AnimationSpeed {
            val relativeSpeedFixed: Int = relativeSpeedIn
                ?.takeIf { it >= MIN_ANIMATION_SPEED && it <= MAX_ANIMATION_SPEED }
                ?: DEFAULT_ANIMATION_SPEED
            return AnimationSpeed(relativeSpeedFixed)
        }
    }
}

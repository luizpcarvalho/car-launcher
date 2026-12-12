package app.carlauncher.core.common.map

/** Pure transition policy for the Organic Maps location-follow modes. */
@Suppress("ComplexCondition", "ReturnCount")
class LocationModeMachine(
    private val followMode: Int,
    private val rotateMode: Int,
    private val maxSteps: Int,
) {
    enum class Decision { WAIT, ADVANCE, REACHED, GIVE_UP }

    var desiredMode: Int? = null
        private set
    var advancing: Boolean = false
        private set
    var steps: Int = 0
        private set
    var cooldownUntilMs: Long = 0L
        private set
    private var reachedLogged = false

    fun request(target: Int) {
        desiredMode = target
        advancing = true
        steps = 0
        cooldownUntilMs = 0L
        reachedLogged = false
    }

    fun decide(
        currentMode: Int?,
        engineReady: Boolean,
        nowMs: Long,
    ): Decision {
        val target = desiredMode ?: return Decision.WAIT
        if (!engineReady || nowMs < cooldownUntilMs) {
            advancing = false
            return Decision.WAIT
        }
        if (currentMode == null) return Decision.WAIT
        if (currentMode == target) return Decision.REACHED
        steps++
        return if (steps > maxSteps) Decision.GIVE_UP else Decision.ADVANCE
    }

    fun onModeChanged(mode: Int): Boolean {
        val target = desiredMode ?: return false
        if (mode == target) {
            advancing = false
            return false
        }
        if (advancing) return true
        if (mode == followMode && target == rotateMode) {
            advancing = true
            return true
        }
        return false
    }

    fun giveUp(
        nowMs: Long,
        retryAfterMs: Long,
    ) {
        advancing = false
        cooldownUntilMs = nowMs + retryAfterMs
    }

    fun stopAdvancingForManualPan() {
        advancing = false
    }

    fun retryIfFollow(
        target: Int,
        mode: Int?,
        engineReady: Boolean,
        nowMs: Long,
    ): Boolean {
        if (desiredMode != target ||
            advancing ||
            !engineReady ||
            mode != followMode ||
            nowMs < cooldownUntilMs
        ) {
            return false
        }
        advancing = true
        steps = 0
        cooldownUntilMs = 0L
        reachedLogged = false
        return true
    }

    fun markReached(): Pair<Int, Boolean> {
        advancing = false
        val shouldLog = steps > 0 && !reachedLogged
        reachedLogged = true
        return steps to shouldLog
    }
}

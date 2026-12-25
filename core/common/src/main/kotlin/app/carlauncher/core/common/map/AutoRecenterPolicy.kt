package app.carlauncher.core.common.map

/**
 * Pure decision policy for the map auto-recenter feature.
 *
 * The Organic Maps core drops the position mode to NOT_FOLLOW when the
 * user drags the map — and nothing ever brings it back on its own (the
 * official app behaves the same). On a car head unit the de-centered
 * map is almost always a leftover glance, not an intent: every car nav
 * system recenters after a few idle seconds. This policy decides WHEN
 * the launcher may fire one recenter.
 *
 * Fire condition (all at the same poll tick):
 * - the mode is de-centered (NOT_FOLLOW — computed by the caller, who
 *   owns the SDK constants);
 * - the user has not touched the map for at least [timeoutMs]. The
 *   countdown is anchored on the LAST INTERACTION, not on the moment
 *   the map became de-centered: recentering mid-exploration would
 *   fight an active gesture. `lastInteractionMs == 0` (no touch ever
 *   observed this process) counts as idle since forever — a
 *   programmatically de-centered map is just as eligible;
 * - the caller is not suppressing (route review open, feature toggle
 *   off — the wiring owns the reasons).
 *
 * Single fire per episode: an episode is the contiguous de-centered
 * period. The fire token is consumed even if the recenter attempt
 * fails downstream — the mode machine has its own retry budget and
 * re-arming here could reset its step counter mid-flight; a new pan
 * starts a new episode anyway. Suppression never consumes the token:
 * the fire waits for the suppression to lift.
 */
class AutoRecenterPolicy(
    private val timeoutMs: Long,
) {
    private var firedForEpisode = false

    /**
     * Evaluate one poll tick. Returns true exactly once per de-centered
     * episode, when the idle timeout has elapsed and nothing suppresses.
     */
    fun evaluate(
        decentered: Boolean,
        lastInteractionMs: Long,
        suppressed: Boolean,
        nowMs: Long,
    ): Boolean {
        if (!decentered) {
            firedForEpisode = false
            return false
        }
        val idleMs =
            if (lastInteractionMs <= 0L) {
                Long.MAX_VALUE
            } else {
                nowMs - lastInteractionMs
            }
        val shouldFire = !firedForEpisode && !suppressed && idleMs >= timeoutMs
        if (shouldFire) firedForEpisode = true
        return shouldFire
    }
}

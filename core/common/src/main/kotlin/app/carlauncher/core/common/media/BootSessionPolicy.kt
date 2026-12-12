package app.carlauncher.core.common.media

/** Identifies whether persisted AVRCP playback state belongs to this Android boot. */
object BootSessionPolicy {
    const val UNKNOWN_BOOT_COUNT = -1

    fun isSameBoot(
        savedBootCount: Int,
        currentBootCount: Int,
        savedBootEpochMs: Long,
        currentBootEpochMs: Long,
        toleranceMs: Long,
    ): Boolean =
        if (savedBootCount != UNKNOWN_BOOT_COUNT && currentBootCount != UNKNOWN_BOOT_COUNT) {
            savedBootCount == currentBootCount
        } else {
            savedBootEpochMs > 0L && kotlin.math.abs(savedBootEpochMs - currentBootEpochMs) <= toleranceMs
        }
}

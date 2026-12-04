package app.carlauncher.core.common.media

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackPositionTest {
    private fun snapshot(
        positionMs: Long = 10_000,
        lastUpdateElapsedMs: Long = 1_000,
        playbackSpeed: Float = 1f,
        isPlaying: Boolean = false,
        durationMs: Long = 200_000,
    ) = PlaybackPosition(
        positionMs = positionMs,
        lastUpdateElapsedMs = lastUpdateElapsedMs,
        playbackSpeed = playbackSpeed,
        isPlaying = isPlaying,
        durationMs = durationMs,
    )

    @Test
    fun `paused position does not advance`() {
        val pos = playbackPositionMs(snapshot(isPlaying = false), nowElapsedMs = 60_000)
        assertEquals(10_000L, pos)
    }

    @Test
    fun `playing position advances by elapsed time`() {
        val pos = playbackPositionMs(snapshot(isPlaying = true), nowElapsedMs = 4_000)
        assertEquals(13_000L, pos)
    }

    @Test
    fun `playback speed scales advancement`() {
        val pos =
            playbackPositionMs(
                snapshot(
                    positionMs = 0,
                    lastUpdateElapsedMs = 0,
                    playbackSpeed = 2f,
                    isPlaying = true,
                    durationMs = 0,
                ),
                nowElapsedMs = 5_000,
            )
        assertEquals(10_000L, pos)
    }

    @Test
    fun `never exceeds duration`() {
        val pos =
            playbackPositionMs(
                snapshot(
                    positionMs = 90_000,
                    lastUpdateElapsedMs = 0,
                    isPlaying = true,
                    durationMs = 100_000,
                ),
                nowElapsedMs = 60_000,
            )
        assertEquals(100_000L, pos)
    }

    @Test
    fun `never goes negative`() {
        val pos =
            playbackPositionMs(
                snapshot(
                    positionMs = 0,
                    lastUpdateElapsedMs = 10_000,
                    isPlaying = true,
                    durationMs = 0,
                ),
                nowElapsedMs = 5_000,
            )
        assertEquals(0L, pos)
    }
}

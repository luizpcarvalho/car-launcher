package app.carlauncher.core.common.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaSessionSelectorTest {
    private fun snap(
        pkg: String,
        state: MediaPlayState,
        hasMetadata: Boolean = false,
    ) = MediaSessionSnapshot(
        packageName = pkg,
        playState = state,
        hasMetadata = hasMetadata,
    )

    @Test
    fun `no sessions returns null`() {
        assertNull(MediaSessionSelector.selectActive(emptyList(), null))
        assertNull(MediaSessionSelector.selectActive(emptyList(), "a.b"))
    }

    @Test
    fun `prefers the session that is playing`() {
        val sessions =
            listOf(
                snap("paused.app", MediaPlayState.Paused),
                snap("playing.app", MediaPlayState.Playing),
            )
        assertEquals("playing.app", MediaSessionSelector.selectActive(sessions, null))
    }

    @Test
    fun `buffering counts as playing`() {
        val sessions = listOf(snap("a.b", MediaPlayState.Buffering))
        assertEquals("a.b", MediaSessionSelector.selectActive(sessions, null))
    }

    @Test
    fun `keeps last active when more than one is playing`() {
        val sessions =
            listOf(
                snap("first.app", MediaPlayState.Playing),
                snap("second.app", MediaPlayState.Playing),
            )
        assertEquals(
            "second.app",
            MediaSessionSelector.selectActive(sessions, "second.app"),
        )
    }

    @Test
    fun `falls back to last active when nothing is playing`() {
        val sessions =
            listOf(
                snap("paused.app", MediaPlayState.Paused),
                snap("stopped.app", MediaPlayState.Stopped),
            )
        assertEquals(
            "paused.app",
            MediaSessionSelector.selectActive(sessions, "paused.app"),
        )
    }

    @Test
    fun `last active stopped does not resurrect`() {
        val sessions = listOf(snap("a.b", MediaPlayState.Stopped))
        assertNull(MediaSessionSelector.selectActive(sessions, "a.b"))
    }

    @Test
    fun `last active in error does not resurrect`() {
        val sessions = listOf(snap("a.b", MediaPlayState.Error))
        assertNull(MediaSessionSelector.selectActive(sessions, "a.b"))
    }

    @Test
    fun `paused session without history is empty`() {
        val sessions = listOf(snap("a.b", MediaPlayState.Paused))
        assertNull(MediaSessionSelector.selectActive(sessions, null))
        assertNull(MediaSessionSelector.selectActive(sessions, "other.pkg"))
    }

    @Test
    fun `paused session with metadata is shown without history`() {
        val sessions = listOf(snap("a.b", MediaPlayState.Paused, hasMetadata = true))
        assertEquals("a.b", MediaSessionSelector.selectActive(sessions, null))
        assertEquals("a.b", MediaSessionSelector.selectActive(sessions, "other.pkg"))
    }

    @Test
    fun `stopped session with metadata stays empty`() {
        val sessions = listOf(snap("a.b", MediaPlayState.Stopped, hasMetadata = true))
        assertNull(MediaSessionSelector.selectActive(sessions, null))
    }

    @Test
    fun `last active wins over paused with metadata`() {
        val sessions =
            listOf(
                snap("paused.meta", MediaPlayState.Paused, hasMetadata = true),
                snap("last.app", MediaPlayState.Paused),
            )
        assertEquals("last.app", MediaSessionSelector.selectActive(sessions, "last.app"))
    }

    @Test
    fun `playing session wins over paused last active`() {
        val sessions =
            listOf(
                snap("paused.app", MediaPlayState.Paused),
                snap("new.app", MediaPlayState.Playing),
            )
        assertEquals("new.app", MediaSessionSelector.selectActive(sessions, "paused.app"))
    }
}

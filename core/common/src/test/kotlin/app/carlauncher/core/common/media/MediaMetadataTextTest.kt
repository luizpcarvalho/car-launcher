package app.carlauncher.core.common.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaMetadataTextTest {
    @Test
    fun `null and blank titles are not useful`() {
        assertFalse(isUsefulMediaTitle(null))
        assertFalse(isUsefulMediaTitle(""))
        assertFalse(isUsefulMediaTitle("   "))
    }

    @Test
    fun `not provided placeholder is not useful in any casing`() {
        assertFalse(isUsefulMediaTitle("Not Provided"))
        assertFalse(isUsefulMediaTitle("not provided"))
        assertFalse(isUsefulMediaTitle("NOT PROVIDED"))
        assertFalse(isUsefulMediaTitle("  Not Provided  "))
    }

    @Test
    fun `real titles are useful`() {
        assertTrue(isUsefulMediaTitle("Lithium"))
        assertTrue(isUsefulMediaTitle("Not Provided Yet"))
        assertTrue(isUsefulMediaTitle("provided"))
    }
}

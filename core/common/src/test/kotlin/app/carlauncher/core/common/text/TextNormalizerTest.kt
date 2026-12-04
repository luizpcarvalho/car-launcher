package app.carlauncher.core.common.text

import org.junit.Assert.assertEquals
import org.junit.Test

class TextNormalizerTest {
    @Test
    fun `normalize removes accents and lowercases`() {
        assertEquals("avenida brasil", TextNormalizer.normalize("Avenida Brásil"))
    }

    @Test
    fun `normalize collapses whitespace`() {
        assertEquals("rua augusta", TextNormalizer.normalize("  Rua   Augusta  "))
    }

    @Test
    fun `normalizeForSearch expands abbreviations`() {
        assertEquals("avenida", TextNormalizer.normalizeForSearch("Av."))
        assertEquals("rodovia", TextNormalizer.normalizeForSearch("rod"))
    }

    @Test
    fun `index and query normalize identically`() {
        val indexed = TextNormalizer.normalizeForSearch("Av. Brásília")
        val query = TextNormalizer.normalizeForSearch("avenida brasilia")
        assertEquals(indexed, query)
    }
}

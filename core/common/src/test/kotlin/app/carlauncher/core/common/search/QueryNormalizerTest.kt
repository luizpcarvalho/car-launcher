package app.carlauncher.core.common.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueryNormalizerTest {
    @Test
    fun `minusculas sem acentos e abreviaturas expandidas`() {
        assertEquals("avenida paulista", QueryNormalizer.normalize("Av. Paulista"))
        assertEquals("rua augusta", QueryNormalizer.normalize("R. Augusta"))
        assertEquals("praca da se", QueryNormalizer.normalize("Pça. da Sé"))
        assertEquals("rodovia fernao dias", QueryNormalizer.normalize("Rod. Fernão Dias"))
        assertEquals("doutor paraiba", QueryNormalizer.normalize("Dr. Paraíba"))
    }

    @Test
    fun `acentos sao removidos como no indice`() {
        assertEquals("belo horizonte", QueryNormalizer.normalize("Belo Horizonte"))
        assertEquals("sao jose dos campos", QueryNormalizer.normalize("São José dos Campos"))
    }

    @Test
    fun `parse detecta numero de casa no fim`() {
        val q = QueryNormalizer.parse("Rua Augusta, 1234")
        assertEquals("rua augusta 1234", q.text)
        assertEquals("1234", q.houseNumber)
        assertNull(q.highwayRef)
    }

    @Test
    fun `parse detecta referencia de rodovia`() {
        val q = QueryNormalizer.parse("BR 050")
        assertEquals("br 050", q.text)
        assertEquals("BR-50", q.highwayRef)
        assertNull(q.houseNumber)
    }

    @Test
    fun `numero sozinho nao e casa nem rodovia`() {
        val q = QueryNormalizer.parse("contagem")
        assertNull(q.houseNumber)
        assertNull(q.highwayRef)
    }

    @Test
    fun `ftsMatch gera prefixos com AND`() {
        assertEquals("avenida* AND paulista*", QueryNormalizer.ftsMatch(listOf("avenida", "paulista")))
        assertEquals("sao*", QueryNormalizer.ftsMatch(listOf("sao")))
        assertNull(QueryNormalizer.ftsMatch(emptyList()))
    }

    @Test
    fun `abreviacoes produzem mesma query para variacoes`() {
        // Criterio de aceite: "av brasil", "avenida brasil", "Av. Brasíl"
        // devem produzir resultados equivalentes.
        val a = QueryNormalizer.parse("av brasil")
        val b = QueryNormalizer.parse("avenida brasil")
        val c = QueryNormalizer.parse("Av. Brasíl")
        assertEquals(a.text, b.text)
        assertEquals(b.text, c.text)
        assertEquals("avenida brasil", a.text)
    }
}

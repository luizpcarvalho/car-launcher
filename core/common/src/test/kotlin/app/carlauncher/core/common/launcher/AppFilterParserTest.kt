package app.carlauncher.core.common.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFilterParserTest {
    @Test
    fun `extrai itens por componente`() {
        val xml =
            """
            <?xml version="1.0"?>
            <appfilter>
                <item component="com.spotify.music/.MainActivity" drawable="ic_spotify"/>
                <item component="com.whatsapp/.Main" drawable="ic_whatsapp"/>
            </appfilter>
            """.trimIndent()
        val map = AppFilterParser.parse(xml)
        assertEquals("ic_spotify", map["com.spotify.music/.MainActivity"])
        assertEquals("ic_whatsapp", map["com.whatsapp/.Main"])
    }

    @Test
    fun `extrai itens por pacote`() {
        val xml =
            """
            <appfilter>
                <item package="com.foo.bar" drawable="ic_foo"/>
            </appfilter>
            """.trimIndent()
        val map = AppFilterParser.parse(xml)
        assertEquals("ic_foo", map["[pkg]com.foo.bar"])
    }

    @Test
    fun `resolve tambem e mapeado`() {
        val xml =
            """
            <appfilter>
                <resolve component="com.a/.B" drawable="ic_ab"/>
            </appfilter>
            """.trimIndent()
        assertEquals("ic_ab", AppFilterParser.parse(xml)["com.a/.B"])
    }

    @Test
    fun `primeira ocorrencia vence`() {
        val xml =
            """
            <appfilter>
                <item component="com.a/.B" drawable="primeiro"/>
                <item component="com.a/.B" drawable="segundo"/>
            </appfilter>
            """.trimIndent()
        assertEquals("primeiro", AppFilterParser.parse(xml)["com.a/.B"])
    }

    @Test
    fun `xml vazio ou invalido retorna mapa vazio`() {
        assertTrue(AppFilterParser.parse("").isEmpty())
        assertFalse(AppFilterParser.parse("<lixo>").containsKey("x"))
    }
}

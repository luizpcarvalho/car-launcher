package app.carlauncher.core.common.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GpxWriterTest {
    @Test
    fun `writes valid gpx with trkpt ele and time`() {
        val xml =
            GpxWriter.write(
                name = "Viagem <teste>",
                points =
                    listOf(
                        GpxTrackPoint(-19.9, -43.9, 800.0, 1_700_000_000_000),
                        GpxTrackPoint(-19.91, -43.91, null, null),
                    ),
            )
        assertTrue(xml.startsWith("""<?xml version="1.0" encoding="UTF-8"?>"""))
        assertTrue(xml.contains("""<gpx version="1.1""""))
        assertTrue(xml.contains("""<trk><name>Viagem &lt;teste&gt;</name>"""))
        assertTrue(xml.contains("""<trkpt lat="-19.9" lon="-43.9">"""))
        assertTrue(xml.contains("<ele>800.0</ele>"))
        assertTrue(xml.contains("<time>"))
        // Segundo ponto sem ele/time
        assertEquals(2, xml.lines().count { it.contains("<trkpt") })
    }
}

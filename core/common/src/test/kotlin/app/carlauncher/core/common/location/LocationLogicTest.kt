package app.carlauncher.core.common.location

import app.carlauncher.core.model.GeoFix
import app.carlauncher.core.model.LatLon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class GpxParserTest {
    private val sample =
        """
        <?xml version="1.0"?>
        <gpx version="1.1" creator="teste">
          <trk><trkseg>
            <trkpt lat="-19.9167" lon="-43.9345">
              <ele>852.3</ele>
              <time>2026-06-21T12:00:00Z</time>
            </trkpt>
            <trkpt lat="-19.9200" lon="-43.9400">
              <ele>855.0</ele>
              <time>2026-06-21T12:00:10Z</time>
            </trkpt>
          </trkseg></trk>
          <wpt lat="-20.0" lon="-44.0"><name>Fim</name></wpt>
        </gpx>
        """.trimIndent()

    @Test
    fun `parses trkpt and wpt with elevation and time`() {
        val fixes = GpxParser.parse(sample)
        assertEquals(3, fixes.size)
        assertEquals(-19.9167, fixes[0].lat, 1e-6)
        assertEquals(-43.9345, fixes[0].lon, 1e-6)
        assertEquals(852.3, fixes[0].eleM!!, 1e-6)
        assertEquals(
            Instant.parse("2026-06-21T12:00:00Z").toEpochMilli(),
            fixes[0].timeEpochMs,
        )
        assertEquals("wpt sem ele/time", null, fixes[2].eleM)
        assertNull(fixes[2].timeEpochMs)
    }

    @Test
    fun `invalid xml returns empty list or throws safely`() {
        assertTrue(GpxParser.parse("<gpx></gpx>").isEmpty())
    }
}

class TrackInterpolatorTest {
    // Retangulo simples perto de BH: ~111 m por 0.001 de latitude.
    private val square =
        listOf(
            LatLon(-19.900, -43.900),
            LatLon(-19.900, -43.899),
            LatLon(-19.899, -43.899),
            LatLon(-19.899, -43.900),
            LatLon(-19.900, -43.900),
        )

    @Test
    fun `starts at first point`() {
        val interp = TrackInterpolator(square, speedMps = 10.0)
        val pos = interp.current()
        assertEquals(-19.900, pos.lat, 1e-9)
        assertEquals(-43.900, pos.lon, 1e-9)
        assertFalse(pos.finished)
    }

    @Test
    fun `advances deterministically along the track`() {
        val interp = TrackInterpolator(square, speedMps = 10.0)
        val p1 = interp.advance(1.0)!! // 10 m
        val p2 = interp.advance(1.0)!! // 20 m
        assertTrue(p2.distanceMeters > p1.distanceMeters)
        assertTrue(p2.distanceMeters <= interp.totalLengthMeters + 1e-6)
    }

    @Test
    fun `finishes at end and clamps distance`() {
        val interp = TrackInterpolator(square, speedMps = 1000.0)
        val pos = interp.advance(3600.0)!!
        assertTrue(pos.finished)
        assertEquals(interp.totalLengthMeters, pos.distanceMeters, 1e-6)
        // Depois do fim, advance retorna a ultima posicao com finished=true.
        val after = interp.advance(1.0)!!
        assertTrue(after.finished)
    }

    @Test
    fun `bearing follows segment direction`() {
        val line =
            listOf(
                LatLon(0.0, 0.0),
                LatLon(0.0, 0.01), // leste
                LatLon(0.01, 0.01), // norte
            )
        val interp = TrackInterpolator(line, speedMps = 5.0)
        val east = interp.advance(1.0)!! // ~5.5 m, ainda no segmento leste? 1 deg lon ~111km -> 5m fica no seg 1
        assertEquals(90.0, east.bearingDeg, 5.0)
        // Avanca alem do primeiro segmento (~111 km a 5 m/s = 22200 s)
        val north = interp.advance(30_000.0)!!
        assertEquals(0.0, north.bearingDeg, 5.0)
    }
}

class GeoFixSmoothingTest {
    private fun fix(
        speed: Float? = 5f,
        bearing: Float? = 90f,
        accuracy: Float? = 5f,
    ) = GeoFix(
        lat = -19.9,
        lon = -43.9,
        speedMps = speed,
        bearingDeg = bearing,
        accuracyM = accuracy,
        altitudeM = null,
        timeMs = 0L,
    )

    @Test
    fun `speed below threshold is zeroed`() {
        val out = GeoFixSmoothing.smooth(fix(speed = 0.3f))
        assertEquals(0f, out.speedMps!!, 1e-6f)
    }

    @Test
    fun `bearing is null below 2 m s`() {
        val out = GeoFixSmoothing.smooth(fix(speed = 1.5f, bearing = 45f))
        assertNull(out.bearingDeg)
    }

    @Test
    fun `bearing kept at 2 m s or more`() {
        val out = GeoFixSmoothing.smooth(fix(speed = 2.5f, bearing = 45f))
        assertEquals(45f, out.bearingDeg!!, 1e-6f)
    }

    @Test
    fun `accuracy filter accepts null and rejects poor fixes`() {
        assertTrue(GeoFixSmoothing.isAcceptable(fix(accuracy = null)))
        assertTrue(GeoFixSmoothing.isAcceptable(fix(accuracy = 10f)))
        assertFalse(GeoFixSmoothing.isAcceptable(fix(accuracy = 60f)))
    }

    @Test
    fun `null speed stays null`() {
        val out = GeoFixSmoothing.smooth(fix(speed = null, bearing = null))
        assertNull(out.speedMps)
        assertNull(out.bearingDeg)
    }
}

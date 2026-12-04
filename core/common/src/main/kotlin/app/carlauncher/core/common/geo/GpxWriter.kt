package app.carlauncher.core.common.geo

import java.time.Instant

/** Ponto de trajeto para exportacao GPX. */
data class GpxTrackPoint(
    val lat: Double,
    val lon: Double,
    val eleM: Double?,
    val timeEpochMs: Long?,
)

/**
 * Escreve um arquivo GPX 1.1 a partir de pontos de trajeto (Etapa 5,
 * tarefa 5.4 — exportacao via SAF). JVM puro e deterministico.
 */
object GpxWriter {
    fun write(
        name: String,
        points: List<GpxTrackPoint>,
    ): String =
        buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?>""")
            append('\n')
            append("""<gpx version="1.1" creator="CarLauncher" xmlns="http://www.topografix.com/GPX/1/1">""")
            append('\n')
            append("  <trk><name>${escape(name)}</name><trkseg>\n")
            points.forEach { p ->
                append("""    <trkpt lat="${p.lat}" lon="${p.lon}">""")
                append('\n')
                p.eleM?.let { append("""      <ele>$it</ele>""").append('\n') }
                p.timeEpochMs?.let {
                    append("""      <time>${Instant.ofEpochMilli(it)}</time>""").append('\n')
                }
                append("    </trkpt>\n")
            }
            append("  </trkseg></trk>\n</gpx>\n")
        }

    private fun escape(text: String): String =
        text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
}

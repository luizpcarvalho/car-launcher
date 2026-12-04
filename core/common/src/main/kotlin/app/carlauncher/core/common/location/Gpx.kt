package app.carlauncher.core.common.location

import org.w3c.dom.Element
import org.w3c.dom.NodeList
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/** Ponto de um arquivo GPX (trkpt, rtept ou wpt). */
data class GpxFix(
    val lat: Double,
    val lon: Double,
    val eleM: Double?,
    /** epoch ms quando o GPX traz <time>; null caso contrario. */
    val timeEpochMs: Long?,
)

/**
 * Parser GPX minimo para o [ReplayLocationSource] (Etapa 4, tarefa 4.2).
 * JVM puro: seguro contra XXE (DTD/entidades externas desabilitadas).
 */
object GpxParser {
    private val POINT_TAGS = setOf("trkpt", "rtept", "wpt")

    fun parse(xml: String): List<GpxFix> {
        val factory =
            DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
                setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
            }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        return POINT_TAGS.flatMap { tag -> parsePoints(doc.getElementsByTagNameNS("*", tag)) }
    }

    private fun parsePoints(nodes: NodeList): List<GpxFix> =
        (0 until nodes.length).mapNotNull { i ->
            val el = nodes.item(i) as? Element ?: return@mapNotNull null
            val lat = el.getAttribute("lat").toDoubleOrNull() ?: return@mapNotNull null
            val lon = el.getAttribute("lon").toDoubleOrNull() ?: return@mapNotNull null
            GpxFix(
                lat = lat,
                lon = lon,
                eleM = firstChildText(el, "ele")?.toDoubleOrNull(),
                timeEpochMs = firstChildText(el, "time")?.let(::parseTime),
            )
        }

    private fun firstChildText(
        el: Element,
        localName: String,
    ): String? {
        val nodes = el.getElementsByTagNameNS("*", localName)
        return if (nodes.length > 0) nodes.item(0).textContent?.trim() else null
    }

    private fun parseTime(text: String): Long? =
        runCatching {
            java.time.Instant
                .parse(text)
                .toEpochMilli()
        }.getOrNull()
}

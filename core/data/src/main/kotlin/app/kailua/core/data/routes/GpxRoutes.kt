package app.kailua.core.data.routes

import app.kailua.core.domain.routes.RoutePoint
import app.kailua.core.domain.routes.simplified
import app.kailua.core.nmea.GeoPoint
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory
import java.io.IOException
import java.io.InputStream

internal data class GpxRoute(val name: String?, val points: List<RoutePoint>)

/** Un punto sin una posición que exista. */
internal class BadPointException : Exception()

/**
 * Las derrotas de un GPX. Si trae rutas van esas; si no, lo que haya navegado otro barco o uno mismo, con los puntos
 * que hacen falta. Vacío si solo trae puntos sueltos.
 */
@Throws(IOException::class, XmlPullParserException::class, BadPointException::class)
internal fun readGpx(input: InputStream): List<GpxRoute> {
    val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
    parser.setInput(input, null)
    val routes = mutableListOf<GpxRoute>()
    val tracks = mutableListOf<GpxRoute>()
    var isGpx = false
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
        if (parser.eventType != XmlPullParser.START_TAG) continue
        when (parser.name) {
            "gpx" -> isGpx = true
            "rte" -> routes += parser.readRoute("rte", "rtept")
            "trk" -> tracks += parser.readRoute("trk", "trkpt").let { track ->
                track.copy(points = track.points.map { it.position }.simplified(TRACK_TOLERANCE_MILES).map(::RoutePoint))
            }
        }
    }
    if (!isGpx) throw XmlPullParserException("No es un GPX")
    val usable = { route: GpxRoute -> route.points.size >= 2 }
    return routes.filter(usable).ifEmpty { tracks.filter(usable) }
}

/** Parado al abrir [tag], hasta que cierra. Un nombre es del que lo tiene adentro: de un punto o de la ruta. */
private fun XmlPullParser.readRoute(tag: String, pointTag: String): GpxRoute {
    var name: String? = null
    val points = mutableListOf<RoutePoint>()
    val depth = depth
    while (true) {
        next()
        // Cortado a la mitad: con menos puntos sería otra derrota.
        if (eventType == XmlPullParser.END_DOCUMENT) throw XmlPullParserException("El archivo está cortado")
        if (eventType == XmlPullParser.END_TAG && this.depth == depth && this.name == tag) break
        if (eventType != XmlPullParser.START_TAG) continue
        when {
            this.name == "name" && this.depth == depth + 1 -> name = text()
            this.name == pointTag -> points += RoutePoint(readPosition())
            this.name == "name" && points.isNotEmpty() && this.depth == depth + 2 -> points[points.lastIndex] = points.last().copy(name = text())
        }
    }
    return GpxRoute(name, points)
}

private fun XmlPullParser.text(): String? = nextText().trim().take(MAX_NAME).ifEmpty { null }

private fun XmlPullParser.readPosition(): GeoPoint {
    fun degrees(attribute: String, limit: Double) =
        getAttributeValue(null, attribute)?.trim()?.toDoubleOrNull()?.takeIf { it in -limit..limit } ?: throw BadPointException()
    return GeoPoint(degrees("lat", 90.0), degrees("lon", 180.0))
}

/** Unos 90 metros. */
private const val TRACK_TOLERANCE_MILES = 0.05
private const val MAX_NAME = 80

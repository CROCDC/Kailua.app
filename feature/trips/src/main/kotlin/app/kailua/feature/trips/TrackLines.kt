package app.kailua.feature.trips

import androidx.compose.ui.geometry.Offset
import app.kailua.core.domain.trips.GAP_MS
import app.kailua.core.domain.trips.TrackPoint
import app.kailua.core.nmea.GeoPoint
import kotlin.math.cos

/** Un pedazo de la traza dibujado igual. */
internal data class TrackLine(val sailing: Boolean, val points: List<GeoPoint>)

/** Un punto cada tantos segundos: en la pantalla no entran las 30.000 posiciones de un día. */
private const val MAX_POINTS = 2_000

internal fun List<TrackPoint>.toLines(): List<TrackLine> {
    val positioned = filter { it.sample.position != null }
    val step = positioned.size / MAX_POINTS + 1
    val lines = mutableListOf<TrackLine>()
    var points = mutableListOf<GeoPoint>()
    var previous: TrackPoint? = null
    fun close() {
        previous?.let { if (points.isNotEmpty()) lines += TrackLine(it.rig.isSailing, points) }
        points = mutableListOf()
    }
    positioned.forEachIndexed { index, point ->
        val before = previous
        val position = point.sample.position!!
        if (before != null && point.sample.atMs - before.sample.atMs > GAP_MS) {
            close()
        } else if (before != null && before.rig.isSailing != point.rig.isSailing) {
            points += position // sigue siendo una sola traza
            close()
        }
        if (points.isEmpty() || index % step == 0 || index == positioned.lastIndex) points += position
        previous = point
    }
    close()
    return lines
}

/** Escala pareja y el norte arriba, centrada en el rectángulo. */
internal fun List<TrackLine>.fitIn(width: Float, height: Float): (GeoPoint) -> Offset {
    val points = flatMap { it.points }
    val north = points.maxOf { it.latitude }
    val south = points.minOf { it.latitude }
    val west = points.minOf { it.longitude }
    val east = points.maxOf { it.longitude }
    // Un grado de longitud es más corto que uno de latitud.
    val shrink = cos(Math.toRadians((north + south) / 2))
    val scale = minOf(width / ((east - west) * shrink).coerceAtLeast(MIN_SPAN_DEG), height / (north - south).coerceAtLeast(MIN_SPAN_DEG))
    val left = (width - (east - west) * shrink * scale) / 2
    val top = (height - (north - south) * scale) / 2
    return { Offset((left + (it.longitude - west) * shrink * scale).toFloat(), (top + (north - it.latitude) * scale).toFloat()) }
}

/** Unos 100 metros: que amarrado no se dibuje el temblor del GPS a pantalla completa. */
private const val MIN_SPAN_DEG = 0.001

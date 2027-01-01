package app.kailua.core.data.river

import app.kailua.core.domain.river.LevelForecast
import app.kailua.core.domain.river.RiverReport
import app.kailua.core.domain.river.RiverSource
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.river.WaterLevel
import app.kailua.core.domain.river.WindReading
import app.kailua.core.domain.river.WindStation
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/**
 * Una dirección que se baja y se guarda tal cual llegó.
 *
 * @property file el nombre con que queda guardada.
 * @property address la dirección, según la hora.
 * @property addTo lee lo que llegó y lo suma a lo que ya se sabe. Falla si no es lo esperado.
 */
internal class RiverFeed(
    val source: RiverSource,
    val file: String,
    val address: (Instant) -> String,
    val addTo: (RiverReport, String) -> RiverReport,
)

/** Todas públicas y sin clave. Cada una se pide, a lo sumo, cada diez minutos y con la pantalla del río a la vista. */
internal val RIVER_FEEDS: List<RiverFeed> =
    listOf(TideStation.SAN_FERNANDO to 52, TideStation.BUENOS_AIRES to 85, TideStation.NORDEN to 3345).map { (station, series) ->
        RiverFeed(
            source = RiverSource.LEVELS,
            file = "altura-$series.json",
            address = { now -> "$INA/obs/puntual/series/$series/observaciones?timestart=${day(now, -1)}&timeend=${day(now, 1)}&format=json" },
            addTo = { report, text -> report.copy(levels = report.levels + (station to levels(JSONArray(text)))) },
        )
    } + listOf(
        // La serie 26202 es San Fernando: el único lugar para el que el INA publica un pronóstico cada hora.
        RiverFeed(
            source = RiverSource.LEVEL_FORECAST,
            file = "pronostico-altura.json",
            address = { now -> "$INA/sim/calibrados/432/corridas/last?series_id=26202&timestart=${day(now, -1)}&includeProno=true&format=json" },
            addTo = { report, text -> report.copy(levelForecast = levelForecast(JSONObject(text))) },
        ),
        RiverFeed(
            source = RiverSource.WIND,
            file = "viento.json",
            address = { "https://aviationweather.gov/api/data/metar?ids=${WindStation.entries.joinToString(",") { it.code }}&format=json&hours=3" },
            addTo = { report, text -> report.copy(wind = wind(JSONArray(text))) },
        ),
        RiverFeed(
            source = RiverSource.WIND_FORECAST,
            file = "pronostico-viento.json",
            address = {
                "https://api.open-meteo.com/v1/forecast?latitude=${TideStation.entries.joinToString(",") { it.latitude.toString() }}" +
                    "&longitude=${TideStation.entries.joinToString(",") { it.longitude.toString() }}" +
                    "&hourly=wind_speed_10m,wind_gusts_10m,wind_direction_10m&wind_speed_unit=kn&timeformat=unixtime&forecast_days=3"
            },
            addTo = { report, text -> report.copy(windForecast = windForecast(JSONArray(text))) },
        ),
    )

private const val INA = "https://alerta.ina.gob.ar/a5"

private fun day(now: Instant, days: Long) = now.plus(days, ChronoUnit.DAYS).atOffset(ZoneOffset.UTC).toLocalDate()

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)

private fun levels(json: JSONArray): List<WaterLevel> = json.objects()
    .filterNot { it.isNull("valor") }
    .map { WaterLevel(Instant.parse(it.getString("timestart")).toEpochMilli(), it.getDouble("valor")) }
    .sortedBy { it.atMs }

/** Trae también las franjas de probabilidad: acá va solo la línea principal. */
private fun levelForecast(json: JSONObject) = LevelForecast(
    issuedMs = Instant.parse(json.getString("forecast_date")).toEpochMilli(),
    levels = levels(JSONArray(json.getJSONArray("series").getJSONObject(0).getJSONArray("pronosticos").objects().filter { it.getString("qualifier") == "main" })),
)

/** Lo último de cada aeropuerto. La dirección es `VRB` si es variable, y la racha viene solo si se nota. */
private fun wind(json: JSONArray): Map<WindStation, WindReading> = json.objects()
    .filterNot { it.isNull("wspd") }
    .groupBy { it.getString("icaoId") }
    .mapNotNull { (code, reports) ->
        val station = WindStation.entries.find { it.code == code } ?: return@mapNotNull null
        val last = reports.maxBy { it.getLong("obsTime") }
        station to WindReading(
            atMs = last.getLong("obsTime") * 1000,
            knots = last.getDouble("wspd"),
            gustKnots = last.optDouble("wgst").takeUnless(Double::isNaN),
            fromDeg = last.optDouble("wdir").takeUnless(Double::isNaN),
        )
    }.toMap()

/** Una respuesta por lugar, en el orden en que se pidieron. */
private fun windForecast(json: JSONArray): Map<TideStation, List<WindReading>> = TideStation.entries.zip(json.objects()).associate { (station, place) ->
    val hourly = place.getJSONObject("hourly")
    val times = hourly.getJSONArray("time")
    val (speed, gusts, direction) = listOf("wind_speed_10m", "wind_gusts_10m", "wind_direction_10m").map(hourly::getJSONArray)
    station to (0 until times.length()).filterNot(speed::isNull).map {
        WindReading(
            atMs = times.getLong(it) * 1000,
            knots = speed.getDouble(it),
            gustKnots = gusts.optDouble(it).takeUnless(Double::isNaN),
            fromDeg = direction.optDouble(it).takeUnless(Double::isNaN),
        )
    }
}

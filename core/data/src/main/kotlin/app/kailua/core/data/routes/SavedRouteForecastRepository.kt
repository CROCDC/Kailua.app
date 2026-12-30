package app.kailua.core.data.routes

import android.database.sqlite.SQLiteException
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import app.kailua.core.data.WallClock
import app.kailua.core.data.river.Internet
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.river.WindReading
import app.kailua.core.domain.routes.ForecastWind
import app.kailua.core.domain.routes.PlaceForecast
import app.kailua.core.domain.routes.Route
import app.kailua.core.domain.routes.RouteForecast
import app.kailua.core.domain.routes.RouteForecastRepository
import app.kailua.core.domain.routes.RouteForecastState
import app.kailua.core.domain.routes.forecastPlaces
import app.kailua.core.nmea.GeoPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Lo que contestó Open-Meteo, tal cual, y los lugares que se le pidieron. Se borra con la derrota. */
@Entity(
    tableName = "route_forecasts",
    foreignKeys = [ForeignKey(RouteRow::class, ["id"], ["routeId"], onDelete = ForeignKey.CASCADE)],
)
internal data class RouteForecastRow(@PrimaryKey val routeId: Long, val downloadedMs: Long, val places: String, val answer: String)

@Singleton
internal class SavedRouteForecastRepository @Inject constructor(
    private val dao: RouteDao,
    private val internet: Internet,
    private val clock: WallClock,
    private val log: AppLog,
) : RouteForecastRepository {

    private data class Status(val refreshing: Set<Long> = emptySet(), val failed: Set<Long> = emptySet())

    private val status = MutableStateFlow(Status())

    override fun forecast(routeId: Long): Flow<RouteForecastState> {
        val saved = dao.observeForecast(routeId).distinctUntilChanged().map { it?.let(::readOrNull) }
        return combine(saved, status) { forecast, status -> RouteForecastState(forecast, routeId in status.refreshing, routeId in status.failed) }
            .distinctUntilChanged()
    }

    /** Lo guardado ya se leyó una vez; si una versión nueva no lo entendiera, se vuelve a bajar. */
    private fun readOrNull(row: RouteForecastRow): RouteForecast? = try {
        row.read()
    } catch (e: JSONException) {
        log.error("No se pudo leer el pronóstico guardado", e)
        null
    }

    override suspend fun refresh(route: Route) {
        val before = status.getAndUpdate { it.copy(refreshing = it.refreshing + route.id) }
        if (route.id in before.refreshing) return
        var done = false
        try {
            done = withContext(Dispatchers.IO) { download(route) }
        } finally {
            status.update {
                Status(it.refreshing - route.id, if (done) it.failed - route.id else it.failed + route.id)
            }
        }
    }

    /** Se guarda solo si se entiende: una respuesta rara no puede tapar la buena que había. */
    private suspend fun download(route: Route): Boolean {
        val cause = try {
            val places = route.forecastPlaces().map { it.rounded() }
            val row = RouteForecastRow(route.id, clock.instant().toEpochMilli(), JSONArray(places.flatMap { listOf(it.latitude, it.longitude) }).toString(), internet.read(address(places)))
            row.read()
            dao.save(row)
            return true
        } catch (e: IOException) {
            e
        } catch (e: JSONException) {
            e
        } catch (e: SQLiteException) {
            e // se borró la derrota mientras bajaba, o no hay lugar
        }
        log.event("No se pudo bajar el pronóstico de la derrota: $cause")
        return false
    }
}

/** A un kilómetro alcanza para un modelo de diez, y no hace falta contarle a nadie más que eso. */
private fun GeoPoint.rounded(): GeoPoint {
    fun Double.short() = "%.2f".format(Locale.US, this).toDouble()
    return GeoPoint(latitude.short(), longitude.short())
}

private val MODELS = listOf("ecmwf_ifs025", "gfs_seamless", "icon_seamless")

private fun address(places: List<GeoPoint>) = "https://api.open-meteo.com/v1/forecast" +
    "?latitude=${places.joinToString(",") { it.latitude.toString() }}" +
    "&longitude=${places.joinToString(",") { it.longitude.toString() }}" +
    "&hourly=wind_speed_10m,wind_gusts_10m,wind_direction_10m&models=${MODELS.joinToString(",")}" +
    "&wind_speed_unit=kn&timeformat=unixtime&forecast_days=3"

@Throws(JSONException::class)
private fun RouteForecastRow.read(): RouteForecast {
    val asked = JSONArray(places)
    val answers = JSONArray(answer)
    if (answers.length() * 2 != asked.length()) throw JSONException("Se pidieron ${asked.length() / 2} lugares y llegaron ${answers.length()}")
    val read = (0 until answers.length()).map {
        PlaceForecast(GeoPoint(asked.getDouble(it * 2), asked.getDouble(it * 2 + 1)), hours(answers.getJSONObject(it).getJSONObject("hourly")))
    }
    if (read.any { it.hours.isEmpty() }) throw JSONException("Un lugar vino sin viento")
    return RouteForecast(downloadedMs, read)
}

/** Con varios modelos, cada serie lleva el nombre del suyo al final. El que no tiene dato en una hora no cuenta en esa. */
private fun hours(hourly: JSONObject): List<ForecastWind> {
    val times = hourly.getJSONArray("time")
    fun series(name: String, model: String): JSONArray? = hourly.optJSONArray("${name}_$model")
    return (0 until times.length()).mapNotNull { hour ->
        val readings = MODELS.mapNotNull { model ->
            fun value(name: String) = series(name, model)?.optDouble(hour)?.takeUnless(Double::isNaN)
            value("wind_speed_10m")?.let { WindReading(times.getLong(hour) * 1000, it, value("wind_gusts_10m"), value("wind_direction_10m")) }
        }
        readings.takeIf { it.isNotEmpty() }?.let(ForecastWind::of)
    }
}

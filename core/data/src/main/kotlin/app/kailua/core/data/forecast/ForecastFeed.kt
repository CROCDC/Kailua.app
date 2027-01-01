package app.kailua.core.data.forecast

import app.kailua.core.domain.forecast.CrossingForecast
import app.kailua.core.domain.forecast.ForecastImage
import app.kailua.core.domain.forecast.ForecastNote
import app.kailua.core.domain.forecast.ForecastSource
import app.kailua.core.domain.river.WindReading
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.util.Base64

/**
 * Where the forecasts are, in Firestore. Read over its REST API and not with its SDK: on board the phone is on the gateway's
 * WiFi, which has no internet, and the SDK would not ask for mobile data. `tools/pronosticos` writes them and has the rules.
 */
data class ForecastServer(val documents: String) {

    fun list(key: String) = "$documents/barcos/$key/pronosticos?pageSize=$KEPT&orderBy=dia%20desc"

    fun image(key: String, forecastId: String, imageId: String) = "$documents/barcos/$key/pronosticos/$forecastId/capturas/$imageId"

    companion object {
        /** Ten reviews are several crossings, and some 15 MB with their screenshots. */
        private const val KEPT = 10

        fun firebase(project: String) = ForecastServer("https://firestore.googleapis.com/v1/projects/$project/databases/(default)/documents")
    }
}

/** With a key nobody uses, Firestore answers an empty object and not an error. */
internal fun forecasts(text: String, savedImage: (id: String) -> File?): List<CrossingForecast> =
    JSONObject(text).optJSONArray("documents")?.objects().orEmpty().map { document ->
        val fields = plain(JSONObject().put("mapValue", JSONObject().put("fields", document.getJSONObject("fields")))) as JSONObject
        CrossingForecast(
            id = document.getString("name").substringAfterLast('/'),
            route = fields.getString("derrota"),
            day = LocalDate.parse(fields.getString("dia")),
            reviewedMs = Instant.parse(fields.getString("revisado")).toEpochMilli(),
            sources = fields.objects("fuentes").map { ForecastSource(it.getString("nombre"), it.objects("horas").map(::wind)) },
            notes = fields.objects("notas").map { ForecastNote(it.getString("titulo"), it.getString("texto")) },
            images = fields.objects("capturas").map { ForecastImage(it.getString("id"), it.getString("titulo"), savedImage(it.getString("id"))) },
        )
    }

/** The bytes of a screenshot. Its id is the start of its hash: a cut download is not saved as good. */
internal fun image(text: String, id: String): ByteArray {
    val bytes = Base64.getDecoder().decode(JSONObject(text).getJSONObject("fields").getJSONObject("jpg").getString("bytesValue"))
    val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    if (!hash.startsWith(id)) throw IOException("la captura $id llegó mal")
    return bytes
}

private fun wind(json: JSONObject) = WindReading(
    atMs = json.getLong("ms"),
    knots = json.getDouble("nudos"),
    gustKnots = json.optDouble("racha").takeUnless(Double::isNaN),
    fromDeg = json.optDouble("desde").takeUnless(Double::isNaN),
)

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)

private fun JSONObject.objects(name: String): List<JSONObject> = optJSONArray(name)?.objects().orEmpty()

/** Firestore wraps each value with its type, `{"stringValue": "x"}`: this takes the wrapping off. */
private fun plain(value: JSONObject): Any {
    val type = value.keys().next()
    return when (type) {
        "mapValue" -> JSONObject().also { map ->
            val fields = value.getJSONObject(type).optJSONObject("fields") ?: JSONObject()
            fields.keys().forEach { map.put(it, plain(fields.getJSONObject(it))) }
        }
        "arrayValue" -> JSONArray(value.getJSONObject(type).optJSONArray("values")?.objects().orEmpty().map(::plain))
        else -> value.get(type)
    }
}

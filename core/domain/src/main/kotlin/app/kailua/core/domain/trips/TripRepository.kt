package app.kailua.core.domain.trips

import app.kailua.core.nmea.GeoPoint
import kotlinx.coroutines.flow.Flow
import java.io.IOException

/** La salida en curso, con lo que hace falta para mostrarla sin releerla entera cada segundo. */
data class CurrentTrip(
    val trip: Trip,
    val events: List<TripEvent> = emptyList(),
    val miles: Double = 0.0,
    val last: Sample? = null,
    /** Donde empezó: la amarra, casi siempre. */
    val start: GeoPoint? = null,
) {
    val rig: Rig get() = events.rig
}

data class TripRecord(val trip: Trip, val samples: List<Sample>, val events: List<TripEvent>)

enum class TripExport(val label: String) {
    GPX("Traza GPX"), SAMPLES("Muestras CSV"), POLAR("Tramos CSV")
}

/** Las salidas guardadas. A lo sumo una está en curso, aunque la app se cierre. */
interface TripRepository {
    val current: Flow<CurrentTrip?>

    /** Las terminadas, de la más nueva a la más vieja. */
    val finished: Flow<List<TripSummary>>

    /** No hace nada si ya hay una en curso. */
    suspend fun start()
    suspend fun finish()

    /** Sigue la última que se terminó, por si fue sin querer. */
    suspend fun resumeLast()

    suspend fun setSails(sails: Sails)
    suspend fun setEngine(on: Boolean)
    suspend fun addNote(text: String)

    /** Null si no existe. */
    suspend fun load(tripId: Long): TripRecord?
    suspend fun delete(tripId: Long)

    /** Prepara el archivo y da la URI con la que otra app puede leerlo. */
    @Throws(IOException::class)
    suspend fun export(tripId: Long, format: TripExport): String
}

/** Graba la salida en curso, una muestra por segundo, mientras dure la llamada. */
fun interface TripRecorder {
    suspend fun run()
}

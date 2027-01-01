package app.kailua.core.domain.trips

import app.kailua.core.nmea.GeoPoint
import kotlinx.coroutines.flow.Flow
import java.io.IOException
import java.io.OutputStream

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

/** [REPORT] es todo junto, para mirarlo. Los demás son los datos sueltos, para otros programas. */
enum class TripExport(val label: String, val mimeType: String) {
    REPORT("Todo en un PDF", "application/pdf"),
    GPX("Traza GPX", "application/gpx+xml"), SAMPLES("Muestras CSV", "text/csv"), POLAR("Tramos CSV", "text/csv")
}

/** @property uri con la que otra app puede leerlo. */
data class ExportedTrip(val name: String, val uri: String, val mimeType: String)

/** Dibuja una salida entera en un solo archivo, el de [TripExport.REPORT]. */
fun interface TripReport {
    @Throws(IOException::class)
    fun write(analysis: TripAnalysis, out: OutputStream)
}

/** Las salidas guardadas. A lo sumo una está en curso, aunque la app se cierre. */
interface TripRepository {
    val current: Flow<CurrentTrip?>

    /** Las terminadas, de la más nueva a la más vieja. */
    val finished: Flow<List<TripSummary>>

    /** Las amarras aprendidas de las salidas terminadas: ver [berths]. */
    val berths: Flow<List<GeoPoint>>

    /**
     * No hace nada si ya hay una en curso. Empieza con las velas de siempre, las de los ajustes.
     *
     * @param agoMs hace cuánto empezó de verdad. Lo navegado desde entonces entra en la salida.
     */
    suspend fun start(agoMs: Long = 0)
    suspend fun finish()

    /** Sigue la última que se terminó, por si fue sin querer. */
    suspend fun resumeLast()

    suspend fun setSails(sails: Sails)
    /** [engine] null es apagarlo. [powerPercent]: ver [EngineUse]. */
    suspend fun setEngine(engine: Engine?, powerPercent: Int? = null)
    suspend fun addNote(text: String)

    /**
     * Cambia lo marcado en una salida, si se marcó mal o no se marcó, y rehace su resumen. Lo que midieron los
     * equipos no se toca.
     *
     * @return con qué deshacerlo, o null si no cambió nada.
     */
    suspend fun correct(tripId: Long, correction: TripCorrection): TripCorrection.Undo?

    /** Null si no existe. */
    suspend fun load(tripId: Long): TripRecord?
    suspend fun delete(tripId: Long)

    /** Deja el archivo en Descargas, y listo para compartir. */
    @Throws(IOException::class)
    suspend fun export(tripId: Long, format: TripExport): ExportedTrip
}

/** Graba la salida en curso, una muestra por segundo, mientras dure la llamada. */
fun interface TripRecorder {
    suspend fun run()
}

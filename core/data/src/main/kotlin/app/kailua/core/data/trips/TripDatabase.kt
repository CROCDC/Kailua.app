package app.kailua.core.data.trips

import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import app.kailua.core.data.routes.RouteDao
import app.kailua.core.data.routes.RouteForecastRow
import app.kailua.core.data.routes.RoutePointRow
import app.kailua.core.data.routes.RouteRow
import kotlinx.coroutines.flow.Flow

/**
 * Las salidas. Se guarda lo que midieron los equipos y lo que marcó el usuario; todo lo demás se
 * calcula. Cada cambio de versión necesita su migración y su prueba: acá hay años de navegación.
 */
@Database(
    entities = [TripRow::class, SampleRow::class, EventRow::class, RouteRow::class, RoutePointRow::class, RouteForecastRow::class],
    version = 5,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), // 2: el AIS en cada muestra
        AutoMigration(from = 2, to = 3), // 3: las derrotas, y cuál siguió cada salida
        AutoMigration(from = 3, to = 4), // 4: el pronóstico de cada derrota
        AutoMigration(from = 4, to = 5), // 5: y su corriente
    ],
)
internal abstract class TripDatabase : RoomDatabase() {
    abstract fun trips(): TripDao
    abstract fun routes(): RouteDao

    companion object {
        const val NAME = "salidas.db"
    }
}

/**
 * @property summary guardado al terminar, para listar las salidas sin leer todas sus muestras.
 * @property routeId la derrota que siguió. Puede ser una que ya se borró: los números no se repiten.
 */
@Entity(tableName = "trips")
internal data class TripRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedMs: Long,
    val endedMs: Long? = null,
    val source: String,
    @Embedded val summary: SummaryColumns? = null,
    val routeId: Long? = null,
)

internal data class SummaryColumns(
    val miles: Double,
    val sailingMs: Long,
    val engineMs: Long,
    val gapMs: Long,
    val averageSogKnots: Double?,
    val maxSogKnots: Double?,
    val minTwsKnots: Double?,
    val maxTwsKnots: Double?,
    val steadyMs: Long,
)

@Entity(
    tableName = "samples",
    primaryKeys = ["tripId", "atMs"],
    foreignKeys = [ForeignKey(TripRow::class, ["id"], ["tripId"], onDelete = ForeignKey.CASCADE)],
)
internal data class SampleRow(
    val tripId: Long,
    val atMs: Long,
    val latitude: Double?,
    val longitude: Double?,
    val sogKnots: Double?,
    val cogDeg: Double?,
    val awaDeg: Double?,
    val awsKnots: Double?,
    val aisHeard: Int? = null,
    val aisSentLatitude: Double? = null,
    val aisSentLongitude: Double? = null,
)

/** Un solo tipo de fila para todos los eventos: [kind] dice qué columnas valen. */
@Entity(
    tableName = "events",
    foreignKeys = [ForeignKey(TripRow::class, ["id"], ["tripId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("tripId")],
)
internal data class EventRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val atMs: Long,
    val kind: String,
    val mainsail: String? = null,
    val headsail: String? = null,
    val engineOn: Boolean? = null,
    @ColumnInfo(name = "note") val text: String? = null,
)

@Dao
internal interface TripDao {
    @Insert suspend fun insert(trip: TripRow): Long
    @Update suspend fun update(trip: TripRow)
    @Insert suspend fun insert(sample: SampleRow)
    @Insert suspend fun insertAll(samples: List<SampleRow>)

    /** Las dos cosas o ninguna: quien mira la salida nunca la ve sin su comienzo. */
    @Transaction
    suspend fun insert(trip: TripRow, samples: List<SampleRow>, events: List<EventRow>) {
        val id = insert(trip)
        insertAll(samples.map { it.copy(tripId = id) })
        events.forEach { insert(it.copy(tripId = id)) }
    }

    @Transaction
    suspend fun replace(event: EventRow) {
        deleteEvents(event.tripId, event.kind)
        insert(event)
    }

    @Query("DELETE FROM events WHERE tripId = :tripId AND kind = :kind")
    suspend fun deleteEvents(tripId: Long, kind: String)

    @Insert suspend fun insert(event: EventRow)

    @Query("SELECT * FROM trips WHERE endedMs IS NULL ORDER BY id DESC LIMIT 1")
    fun observeCurrent(): Flow<TripRow?>

    @Query("SELECT * FROM trips WHERE endedMs IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun current(): TripRow?

    @Query("SELECT * FROM trips WHERE endedMs IS NOT NULL ORDER BY startedMs DESC, id DESC")
    fun observeFinished(): Flow<List<TripRow>>

    @Query("SELECT * FROM trips WHERE endedMs IS NOT NULL ORDER BY endedMs DESC, id DESC LIMIT 1")
    suspend fun lastFinished(): TripRow?

    @Query("SELECT * FROM trips WHERE id = :tripId")
    suspend fun trip(tripId: Long): TripRow?

    @Query("SELECT * FROM samples WHERE tripId = :tripId ORDER BY atMs")
    suspend fun samples(tripId: Long): List<SampleRow>

    @Query("SELECT * FROM samples WHERE tripId = :tripId ORDER BY atMs DESC LIMIT 1")
    suspend fun lastSample(tripId: Long): SampleRow?

    @Query("SELECT * FROM samples WHERE tripId = :tripId AND latitude IS NOT NULL ORDER BY atMs LIMIT 1")
    suspend fun firstFix(tripId: Long): SampleRow?

    @Query("SELECT * FROM samples WHERE tripId = :tripId AND latitude IS NOT NULL ORDER BY atMs DESC LIMIT 1")
    suspend fun lastFix(tripId: Long): SampleRow?

    @Query("SELECT * FROM samples WHERE tripId = :tripId ORDER BY atMs DESC LIMIT 1")
    fun observeLastSample(tripId: Long): Flow<SampleRow?>

    @Query("SELECT * FROM events WHERE tripId = :tripId ORDER BY atMs, id")
    suspend fun events(tripId: Long): List<EventRow>

    @Query("SELECT * FROM events WHERE tripId = :tripId ORDER BY atMs, id")
    fun observeEvents(tripId: Long): Flow<List<EventRow>>

    @Query("DELETE FROM trips WHERE id = :tripId")
    suspend fun delete(tripId: Long)
}

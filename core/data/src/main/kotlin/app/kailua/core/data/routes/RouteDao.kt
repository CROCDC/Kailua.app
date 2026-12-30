package app.kailua.core.data.routes

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import app.kailua.core.domain.routes.Route
import app.kailua.core.domain.routes.RoutePoint
import app.kailua.core.nmea.GeoPoint
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "routes")
internal data class RouteRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

/** @property place el orden en que se navega. */
@Entity(
    tableName = "route_points",
    primaryKeys = ["routeId", "place"],
    foreignKeys = [ForeignKey(RouteRow::class, ["id"], ["routeId"], onDelete = ForeignKey.CASCADE)],
)
internal data class RoutePointRow(val routeId: Long, val place: Int, val latitude: Double, val longitude: Double, val name: String?)

internal data class SavedRoute(
    @Embedded val row: RouteRow,
    @Relation(parentColumn = "id", entityColumn = "routeId") val points: List<RoutePointRow>,
) {
    fun toRoute() = Route(row.id, row.name, points.sortedBy { it.place }.map { RoutePoint(GeoPoint(it.latitude, it.longitude), it.name) })
}

@Dao
internal interface RouteDao {
    @Transaction
    @Query("SELECT * FROM routes ORDER BY id DESC")
    fun observeAll(): Flow<List<SavedRoute>>

    @Insert suspend fun insert(route: RouteRow): Long
    @Insert suspend fun insertPoints(points: List<RoutePointRow>)

    /** Entera o nada: una derrota a la que le falta un punto es otra derrota. */
    @Transaction
    suspend fun insert(name: String, points: List<RoutePoint>): Long {
        val id = insert(RouteRow(name = name))
        insertPoints(points.mapIndexed { place, it -> RoutePointRow(id, place, it.position.latitude, it.position.longitude, it.name) })
        return id
    }

    @Query("DELETE FROM routes WHERE id = :routeId")
    suspend fun delete(routeId: Long)

    @Query("SELECT * FROM route_forecasts WHERE routeId = :routeId")
    fun observeForecast(routeId: Long): Flow<RouteForecastRow?>

    @Query("SELECT * FROM route_forecasts WHERE routeId = :routeId")
    suspend fun forecast(routeId: Long): RouteForecastRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(forecast: RouteForecastRow)

    @Query("SELECT routeId FROM trips WHERE endedMs IS NULL ORDER BY id DESC LIMIT 1")
    fun observeFollowing(): Flow<Long?>

    /** Solo esa columna: la salida la va cambiando [app.kailua.core.data.trips.RoomTripRepository]. */
    @Query("UPDATE trips SET routeId = :routeId WHERE endedMs IS NULL")
    suspend fun follow(routeId: Long?)
}

package app.kailua.core.data

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import app.kailua.core.data.routes.RouteForecastRow
import app.kailua.core.data.trips.TripDatabase
import app.kailua.core.data.trips.toEvent
import app.kailua.core.data.trips.toSample
import app.kailua.core.data.trips.toSummary
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.routes.RoutePoint
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.nmea.GeoPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/**
 * Lo que un equipo ya tiene guardado se tiene que poder leer siempre. Se escribe con el esquema de
 * la versión 1, tal como quedó en el equipo, y se abre con la app de hoy.
 */
@RunWith(RobolectricTestRunner::class)
class TripMigrationTest {

    private val app = RuntimeEnvironment.getApplication()

    /** La base como la creó esa versión de la app, según el esquema guardado en el repositorio. */
    private fun createDatabase(version: Int): SQLiteDatabase {
        val schema = JSONObject(File("schemas/${TripDatabase::class.java.name}/$version.json").readText()).getJSONObject("database")
        fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
        return app.openOrCreateDatabase(TripDatabase.NAME, 0, null).also { db ->
            for (table in schema.getJSONArray("entities").objects()) {
                val creates = listOf(table) + table.optJSONArray("indices")?.objects().orEmpty()
                creates.forEach { db.execSQL(it.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName"))) }
            }
            schema.getJSONArray("setupQueries").let { for (i in 0 until it.length()) db.execSQL(it.getString(i)) }
            db.version = version
        }
    }

    @Test
    fun `una salida guardada con la version 1 se lee entera`() {
        createDatabase(1).use { db ->
            db.execSQL("INSERT INTO trips (id, startedMs, endedMs, source, miles, sailingMs, engineMs, gapMs, averageSogKnots, maxSogKnots, minTwsKnots, maxTwsKnots, steadyMs) VALUES (7, 1000, 9000, 'LIVE', 12.5, 5000, 2000, 1000, 5.1, 6.4, 8.0, 14.0, 3000)")
            db.execSQL("INSERT INTO trips (id, startedMs, source) VALUES (8, 20000, 'SIMULATOR')")
            db.execSQL("INSERT INTO samples VALUES (7, 2000, -34.675, -57.92, 5.2, 91.0, -42.0, 13.1)")
            db.execSQL("INSERT INTO samples (tripId, atMs) VALUES (7, 3000)")
            db.execSQL("INSERT INTO events (tripId, atMs, kind, mainsail, headsail) VALUES (7, 1500, 'velas', 'REEF_1', 'Génova 2')")
            db.execSQL("INSERT INTO events (tripId, atMs, kind, engineOn) VALUES (7, 1600, 'motor', 0)")
            db.execSQL("INSERT INTO events (tripId, atMs, kind, note) VALUES (7, 1700, 'nota', 'delfines')")
        }
        // Sin la migración que haga falta, abrirla falla: nunca se borra lo guardado.
        val database = Room.databaseBuilder(app, TripDatabase::class.java, TripDatabase.NAME)
            .allowMainThreadQueries().build()
        runBlocking {
            val dao = database.trips()
            val summary = dao.trip(7)!!.toSummary()
            assertEquals(12.5, summary.miles, 0.0)
            assertEquals(6.4, summary.maxSogKnots!!, 0.0)
            assertEquals(8_000, summary.durationMs)
            assertEquals(
                listOf(Sample(2000, GeoPoint(-34.675, -57.92), 5.2, 91.0, -42.0, 13.1), Sample(3000)),
                dao.samples(7).map { it.toSample() },
            )
            assertEquals(
                listOf(
                    TripEvent.SailsChanged(1500, Sails(Mainsail.REEF_1, "Génova 2")),
                    TripEvent.EngineChanged(1600, null),
                    TripEvent.Note(1700, "delfines"),
                ),
                dao.events(7).map { it.toEvent() },
            )
            val open = dao.current()!!
            assertEquals(8, open.id)
            assertNull(open.summary)
            assertEquals(DataSource.SIMULATOR, open.toSummary().trip.source)
        }
        database.close()
    }

    @Test
    fun `una salida de la version 2 conserva su AIS, y se le puede sumar una derrota`() {
        createDatabase(2).use { db ->
            db.execSQL("INSERT INTO trips (id, startedMs, endedMs, source, miles, sailingMs, engineMs, gapMs, steadyMs) VALUES (7, 1000, 9000, 'LIVE', 12.5, 5000, 2000, 1000, 3000)")
            db.execSQL("INSERT INTO trips (id, startedMs, source) VALUES (8, 20000, 'LIVE')")
            db.execSQL("INSERT INTO samples VALUES (8, 21000, -34.675, -57.92, 5.2, 91.0, -42.0, 13.1, 4, -34.675, -57.921)")
            db.execSQL("INSERT INTO events (tripId, atMs, kind, note) VALUES (8, 21000, 'nota', 'delfines')")
        }
        val database = Room.databaseBuilder(app, TripDatabase::class.java, TripDatabase.NAME).allowMainThreadQueries().build()
        runBlocking {
            val dao = database.trips()
            assertEquals(12.5, dao.trip(7)!!.toSummary().miles, 0.0)
            assertEquals(
                Sample(21000, GeoPoint(-34.675, -57.92), 5.2, 91.0, -42.0, 13.1, 4, GeoPoint(-34.675, -57.921)),
                dao.samples(8).single().toSample(),
            )
            assertEquals(TripEvent.Note(21000, "delfines"), dao.events(8).single().toEvent())
            assertNull(dao.current()!!.routeId)
            val id = database.routes().insert("Colonia – Riachuelo", listOf(RoutePoint(GeoPoint(-34.48, -57.86)), RoutePoint(GeoPoint(-34.5, -57.73), "Afuera")))
            database.routes().follow(id)
            assertEquals(id, dao.current()!!.routeId)
            assertNull("la terminada no se toca", dao.trip(7)!!.routeId)
        }
        database.close()
    }

    @Test
    fun `una derrota de la version 3 sigue, con lugar para su pronostico`() {
        createDatabase(3).use { db ->
            db.execSQL("INSERT INTO routes (id, name) VALUES (5, 'Colonia – Riachuelo')")
            db.execSQL("INSERT INTO route_points VALUES (5, 0, -34.48, -57.86, 'Colonia')")
            db.execSQL("INSERT INTO route_points VALUES (5, 1, -34.5, -57.73, NULL)")
            db.execSQL("INSERT INTO trips (id, startedMs, source, routeId) VALUES (8, 20000, 'LIVE', 5)")
        }
        val database = Room.databaseBuilder(app, TripDatabase::class.java, TripDatabase.NAME).allowMainThreadQueries().build()
        runBlocking {
            assertEquals(5L, database.trips().current()!!.routeId)
            val route = database.routes().observeAll().first().single().toRoute()
            assertEquals(listOf("Colonia", null), route.points.map { it.name })
            database.routes().save(RouteForecastRow(5, 1, "[]", "[]"))
            assertEquals(1L, database.routes().observeForecast(5).first()!!.downloadedMs)
        }
        database.close()
    }

    @Test
    fun `un pronostico de la version 4 sigue, sin corriente`() {
        createDatabase(4).use { db ->
            db.execSQL("INSERT INTO routes (id, name) VALUES (5, 'Colonia – Riachuelo')")
            db.execSQL("INSERT INTO route_forecasts VALUES (5, 1000, '[]', '[]')")
            db.execSQL("INSERT INTO trips (id, startedMs, source, routeId) VALUES (8, 20000, 'LIVE', 5)")
        }
        val database = Room.databaseBuilder(app, TripDatabase::class.java, TripDatabase.NAME).allowMainThreadQueries().build()
        runBlocking {
            assertEquals(RouteForecastRow(5, 1000, "[]", "[]", null), database.routes().forecast(5))
            assertEquals(8L, database.trips().current()!!.id)
        }
        database.close()
    }
}

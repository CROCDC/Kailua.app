package app.kailua.core.data

import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.Room
import app.kailua.core.data.routes.RoomRouteRepository
import app.kailua.core.data.trips.TripDatabase
import app.kailua.core.data.trips.TripRow
import app.kailua.core.domain.routes.ImportProblem
import app.kailua.core.domain.routes.ImportResult
import app.kailua.core.domain.routes.Route
import app.kailua.core.domain.routes.RoutePoint
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.testing.FakeAppLog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.fakes.RoboCursor
import java.io.IOException

/** Los GPX, sobre la base de datos de verdad. Las posiciones son de puertos públicos. */
@RunWith(RobolectricTestRunner::class)
class RouteRepositoryTest {

    private val app = RuntimeEnvironment.getApplication()
    private val database = Room.databaseBuilder(app, TripDatabase::class.java, TripDatabase.NAME).allowMainThreadQueries().build()
    private val log = FakeAppLog()
    private val repository = RoomRouteRepository(database.routes(), app.contentResolver, log)

    @After
    fun tearDown() {
        database.close()
        app.deleteDatabase(TripDatabase.NAME)
    }

    private val file = Uri.parse("content://otra.app/derrota")

    private fun load(gpx: String, name: String? = null): ImportResult {
        shadowOf(app.contentResolver).registerInputStreamSupplier(file) { gpx.byteInputStream() }
        shadowOf(app.contentResolver).setCursor(
            file,
            RoboCursor().apply {
                setColumnNames(listOf(OpenableColumns.DISPLAY_NAME))
                setResults(if (name == null) emptyArray() else arrayOf(arrayOf(name)))
            },
        )
        return runBlocking { repository.import(file.toString()) }
    }

    private fun saved(): List<Route> = runBlocking { repository.routes.first() }

    private fun problem(gpx: String) = (load(gpx) as ImportResult.Failed).problem

    private val route = """
        <?xml version="1.0" encoding="UTF-8"?>
        <gpx version="1.1" creator="otra" xmlns="http://www.topografix.com/GPX/1/1" xmlns:x="http://www.garmin.com/xmlschemas/GpxExtensions/v3">
          <metadata><name>no es la derrota</name></metadata>
          <wpt lat="-34.0" lon="-58.0"><name>suelto</name></wpt>
          <rte>
            <name> Colonia &amp; Juan Lacaze </name>
            <rtept lat="-34.48" lon="-57.86"><ele>0</ele><name>Colonia</name>
              <extensions><x:RoutePointExtension><x:rpt lat="-34.49" lon="-57.8"/><x:name>no va</x:name></x:RoutePointExtension></extensions>
            </rtept>
            <rtept lat="-34.50" lon="-57.73"/>
            <rtept lat="-34.45" lon="-57.44"><name>Juan Lacaze</name></rtept>
          </rte>
          <trk><name>traza</name><trkseg><trkpt lat="1" lon="1"/><trkpt lat="2" lon="2"/></trkseg></trk>
        </gpx>
    """.trimIndent()

    @Test
    fun `una ruta se guarda en orden, con sus nombres`() {
        val loaded = load(route) as ImportResult.Loaded
        val expected = listOf(
            RoutePoint(GeoPoint(-34.48, -57.86), "Colonia"),
            RoutePoint(GeoPoint(-34.50, -57.73)),
            RoutePoint(GeoPoint(-34.45, -57.44), "Juan Lacaze"),
        )
        assertEquals("Colonia & Juan Lacaze", loaded.added.single().name)
        assertEquals(expected, loaded.added.single().points)
        assertEquals(loaded.added, saved())

        val again = load(route) as ImportResult.Loaded
        assertEquals("no se repite", loaded.added, again.known)
        assertEquals(1, saved().size)
    }

    @Test
    fun `sin nombre adentro lleva el del archivo`() {
        val gpx = """<gpx><rte><rtept lat="-34.48" lon="-57.86"/><rtept lat="-34.5" lon="-57.73"/></rte></gpx>"""
        load(gpx, "Al Riachuelo.gpx")
        assertEquals("Al Riachuelo", saved().single().name)
        runBlocking { repository.delete(saved().single().id) }
        assertEquals(emptyList<Route>(), saved())
        load(gpx)
        assertEquals("Derrota", saved().single().name)
    }

    @Test
    fun `de una traza quedan los puntos donde dobla`() {
        val points = (0..999).map { -34.48 to -57.86 + it * 0.0001 } + (0..999).map { -34.48 + it * 0.0001 to -57.76 }
        val segments = points.chunked(700).joinToString("") { segment ->
            "<trkseg>" + segment.joinToString("") { (lat, lon) -> """<trkpt lat="$lat" lon="$lon"><time>2026-01-01T00:00:00Z</time></trkpt>""" } + "</trkseg>"
        }
        load("<gpx><trk><name>Ayer</name>$segments</trk></gpx>")
        assertEquals(3, saved().single().points.size)
        assertEquals("Ayer", saved().single().name)
    }

    @Test
    fun `un archivo con dos rutas trae las dos`() {
        fun rte(name: String, lon: Double) = """<rte><name>$name</name><rtept lat="-34.48" lon="-57.86"/><rtept lat="-34.5" lon="$lon"/></rte>"""
        val loaded = load("<gpx>${rte("Ida", -57.7)}${rte("Más lejos", -57.6)}${rte("La misma", -57.7)}<rte/></gpx>") as ImportResult.Loaded
        assertEquals(listOf("Ida", "Más lejos"), loaded.added.map { it.name })
        assertEquals(listOf("Ida"), loaded.known.map { it.name })
        assertEquals("la última, primera", listOf("Más lejos", "Ida"), saved().map { it.name })
    }

    @Test
    fun `lo que no sirve no guarda nada, y dice por que`() {
        assertEquals(ImportProblem.UNREADABLE, problem("cualquier cosa"))
        assertEquals(ImportProblem.UNREADABLE, problem(""))
        assertEquals(ImportProblem.UNREADABLE, problem("<html><rte/></html>"))
        assertEquals("cortado a la mitad", ImportProblem.UNREADABLE, problem(route.take(route.length / 2)))
        assertEquals(ImportProblem.NO_ROUTE, problem("""<gpx><wpt lat="-34" lon="-58"/><wpt lat="-35" lon="-58"/></gpx>"""))
        for (bad in listOf("lat=\"-34\"", "lat=\"-34\" lon=\"hola\"", "lat=\"-34\" lon=\"200\"", "lat=\"NaN\" lon=\"-58\"")) {
            assertEquals(bad, ImportProblem.BAD_POINT, problem("""<gpx><rte><rtept lat="-34" lon="-58"/><rtept $bad/><rtept lat="-35" lon="-58"/></rte></gpx>"""))
        }
        assertEquals(emptyList<Route>(), saved())
    }

    @Test
    fun `si la otra app ya no da el archivo, se avisa y queda anotado`() {
        shadowOf(app.contentResolver).registerInputStreamSupplier(file) { throw SecurityException("vencido") }
        assertEquals(ImportResult.Failed(ImportProblem.UNREADABLE), runBlocking { repository.import(file.toString()) })
        shadowOf(app.contentResolver).registerInputStreamSupplier(file) { object : java.io.InputStream() { override fun read(): Int = throw IOException("cortado") } }
        assertEquals(ImportResult.Failed(ImportProblem.UNREADABLE), runBlocking { repository.import(file.toString()) })
        assertTrue(log.entries.all { "GPX" in it })
        assertEquals(2, log.entries.size)
    }

    @Test
    fun `se sigue mientras dura la salida, y borrar la derrota no la toca`() = runBlocking {
        load(route)
        val id = saved().single().id
        repository.follow(id)
        assertNull("sin salida no hay qué seguir", repository.following.first())

        val trip = database.trips().insert(TripRow(startedMs = 1_000, source = "LIVE"))
        repository.follow(id)
        assertEquals(id, repository.following.first()?.id)
        repository.stopFollowing()
        assertNull(repository.following.first())

        repository.follow(id)
        repository.delete(id)
        assertNull(repository.following.first())
        assertEquals("la salida sigue", trip, database.trips().current()!!.id)
        assertTrue("sin puntos sueltos", database.query("SELECT * FROM route_points", null).use { it.count } == 0)
    }
}

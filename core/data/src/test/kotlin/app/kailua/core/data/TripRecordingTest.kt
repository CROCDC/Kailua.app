package app.kailua.core.data

import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import androidx.room.Room
import app.kailua.core.data.logs.Downloads
import app.kailua.core.data.trips.BoatTripRecorder
import app.kailua.core.data.trips.RoomTripRepository
import app.kailua.core.data.trips.SampleRow
import app.kailua.core.data.trips.TripClock
import app.kailua.core.data.trips.TripDao
import app.kailua.core.data.trips.TripDatabase
import app.kailua.core.data.trips.TripFiles
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.SourceEvent
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.EngineUse
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.RecentTrack
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.TripCorrection
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripExport
import app.kailua.core.domain.trips.TripReport
import app.kailua.core.domain.trips.milesBetween
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.nmea.NmeaParser
import app.kailua.core.nmea.NmeaWriter
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakeSettingsRepository
import app.kailua.core.testing.forgetSharedFolders
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.FileNotFoundException
import java.time.Instant
import java.time.LocalDateTime

/** Una salida entera sobre la base de datos de verdad, en tiempo virtual. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TripRecordingTest {

    private val app = RuntimeEnvironment.getApplication()
    private val boat = FakeBoatRepository()
    private val settings = FakeSettingsRepository()
    private val database = Room.databaseBuilder(app, TripDatabase::class.java, TripDatabase.NAME)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }.setTransactionExecutor { it.run() }
        .build()
    private val media = Robolectric.buildContentProvider(DownloadsTest.FakeMedia::class.java).create(MediaStore.AUTHORITY).get()
        .apply { target = File(app.cacheDir, "descargas") }
    private var fullDisk = false
    private val dao = database.trips().let { real ->
        object : TripDao by real {
            override suspend fun insert(sample: SampleRow) {
                if (fullDisk) throw SQLiteFullException("disco lleno")
                real.insert(sample)
            }
        }
    }
    private val log = FakeAppLog()

    /** El dibujo lo hace la pantalla de las salidas: acá alcanza con que llegue entero. */
    private val report = TripReport { analysis, out -> out.write("${analysis.track.size} muestras\n${analysis.stages.last().rig.label}\n".toByteArray()) }
    private var wallJumpMs = 0L

    @Before
    fun setUp() = forgetSharedFolders()

    @After
    fun tearDown() {
        database.close()
        app.deleteDatabase(TripDatabase.NAME)
    }

    /** La app desde que arranca hasta que Android la mata. */
    private inner class Process(private val test: TestScope, upMs: Long = 0) {
        private val monotonic = MonotonicClock { test.currentTime - upMs }
        private val clock = TripClock({ START.plusMillis(test.currentTime + wallJumpMs) }, monotonic)
        private val recent = RecentTrack()
        val trips = RoomTripRepository(dao, boat, settings, clock, TripFiles(app, Downloads(app.contentResolver), report), recent, test.backgroundScope)
        private val job: Job = test.backgroundScope.launch { BoatTripRecorder(boat, dao, trips, clock, monotonic, recent, log).run() }

        fun kill() = job.cancel()
    }

    /** Navega [seconds] a [sog] nudos; null es sin GPS. */
    private fun TestScope.sail(seconds: Int, sog: Double? = 6.0, awa: Int = 40, source: DataSource = DataSource.LIVE) = repeat(seconds) {
        val now = currentTime
        var session = BoatSession(source = source).tick(now, settings.settings.value.alignmentDeg)
        val lines = listOfNotNull(
            sog?.let { NmeaWriter.rmc(LocalDateTime.of(2026, 1, 1, 0, 0), GeoPoint(-34.675, -57.92), it, 90.0) },
            NmeaWriter.mwv(awa, 6.0),
        )
        for (line in lines) session = session.on(SourceEvent.Line(line), now, RawLine(Instant.EPOCH, line))
        boat.session.value = session
        advanceTimeBy(1000)
    }

    private fun TestScope.loseBoat(seconds: Int) {
        boat.session.value = BoatSession()
        advanceTimeBy(seconds * 1000L)
    }

    private suspend fun RoomTripRepository.now(): CurrentTrip? = current.first()

    @Test
    fun `sin lugar en el equipo lo anota una vez, y al haber lugar sigue grabando`() = runTest {
        val trips = Process(this).trips
        trips.start()
        sail(5)
        fullDisk = true
        sail(60)
        assertEquals(1, log.entries.size)
        assertTrue(log.entries[0], "disco lleno" in log.entries[0])
        fullDisk = false
        val before = dao.samples(1).size
        sail(5)
        assertEquals(5.0, (dao.samples(1).size - before).toDouble(), 1.0)
        assertEquals("La salida se vuelve a grabar", log.entries.last())
    }

    @Test
    fun `una hora de salida son 3600 muestras, con lo que midio cada equipo`() = runTest {
        settings.setAlignment(5.0)
        val trips = Process(this).trips
        assertNull(trips.now())
        sail(10)
        assertEquals("sin salida no se guarda nada", 0, dao.samples(1).size)
        trips.start()
        trips.start() // doble toque
        sail(3600)
        val current = trips.now()!!
        assertEquals(6.0, current.miles, 0.01)
        assertTrue(current.rig.engineOn)
        trips.finish()
        trips.finish()
        val record = trips.load(1)!!
        assertEquals(3600.0, record.samples.size.toDouble(), 1.0)
        assertTrue(record.samples.zipWithNext { a, b -> b.atMs - a.atMs }.all { it == 1000L })
        val sample = record.samples.last()
        assertEquals(6.0, sample.sogKnots!!, 0.05)
        assertEquals("crudo, sin la alineación", 40.0, sample.awaDeg!!, 0.001)
        assertEquals(6 * 3600 / 1852.0, sample.awsKnots!!, 0.05)
        val summary = trips.finished.first().single()
        assertEquals(6.0, summary.miles, 0.01)
        assertEquals(3_600_000.0, summary.durationMs.toDouble(), 1_100.0)
        assertNull("ya no hay salida en curso", trips.current.first { it == null })
    }

    @Test
    fun `las velas, el motor y las notas quedan con su hora`() = runTest {
        val trips = Process(this).trips
        trips.setEngine(null) // sin salida no hay dónde anotarlo
        trips.start()
        sail(100)
        val full = Sails(Mainsail.FULL, "Génova 1")
        trips.setSails(full)
        trips.setEngine(null)
        sail(100)
        trips.addNote("delfines")
        sail(1)
        val events = trips.now()!!.events
        assertEquals(listOf(100L, 100L, 200L), events.map { (it.atMs - START.toEpochMilli()) / 1000 })
        assertEquals(full, (events[0] as TripEvent.SailsChanged).sails)
        assertTrue(trips.now()!!.rig.isSailing)
        assertEquals("delfines", (events[2] as TripEvent.Note).text)
    }

    @Test
    fun `se guarda cual motor y cuanto se le daba, y corregir las velas no lo toca`() = runTest {
        val trips = Process(this).trips
        trips.start()
        val marked = listOf(EngineUse(Engine.OUTBOARD), EngineUse(null), EngineUse(Engine.INBOARD, 50), EngineUse(Engine.OUTBOARD, 100))
        marked.forEach {
            trips.setEngine(it.engine, it.powerPercent)
            sail(70)
        }
        assertEquals("se sigue sabiendo navegando", marked.last(), trips.now()!!.rig.engineUse)
        trips.finish()
        trips.correct(1, TripCorrection.Change(START.toEpochMilli(), sails = Sails(Mainsail.FULL)))
        assertEquals(marked, trips.load(1)!!.events.filterIsInstance<TripEvent.EngineChanged>().map { EngineUse(it.engine, it.powerPercent) })

        val (_, gpx) = trips.exported(TripExport.GPX)
        listOf("Fuera de borda encendido", "Motor apagado", "Motor al 50 %", "Fuera de borda al 100 %").forEach { mark -> assertTrue(mark, gpx.any { mark in it }) }
        val (_, rows) = trips.exported(TripExport.SAMPLES)
        val column = rows[0].split(',').indexOf("motor")
        assertEquals(setOf("fuera de borda", "no", "si"), rows.drop(1).map { it.split(',')[column] }.filter { it.isNotEmpty() }.toSet())
        val power = rows[0].split(',').indexOf("motor_potencia_por_ciento")
        assertEquals(setOf("si" to "50", "fuera de borda" to "100"), rows.drop(1).map { it.split(',') }.filter { it[power].isNotEmpty() }.map { it[column] to it[power] }.toSet())
    }

    @Test
    fun `si Android mata la app sigue la misma salida, con el hueco a la vista`() = runTest {
        val first = Process(this)
        first.trips.start()
        sail(600)
        first.kill()
        advanceTimeBy(30_000)
        val second = Process(this, upMs = currentTime)
        sail(600)
        val current = second.trips.now()!!
        assertEquals(1, current.trip.id)
        assertEquals("2 × 10 minutos, más el hueco quieto", 2.0, current.miles, 0.02)
        second.trips.finish()
        val record = second.trips.load(1)!!
        assertEquals(1200.0, record.samples.size.toDouble(), 1.0)
        assertEquals(1, record.samples.zipWithNext { a, b -> b.atMs - a.atMs }.count { it > 2_000 })
        assertEquals(30_000.0, second.trips.finished.first().single().gapMs.toDouble(), 3_500.0)
    }

    @Test
    fun `sin WiFi no se inventan muestras, y despues sigue sola`() = runTest {
        val trips = Process(this).trips
        trips.start()
        sail(60)
        loseBoat(120)
        sail(60)
        sail(10, sog = null)
        val samples = trips.load(1)!!.samples
        assertEquals(130.0, samples.size.toDouble(), 1.0)
        assertNull("sin GPS queda el viento solo", samples.last().sogKnots)
        assertTrue(samples.last().awsKnots != null)
    }

    @Test
    fun `si el equipo se atrasa la hora no se pierde ni se pisa nada`() = runTest {
        val first = Process(this)
        first.trips.start()
        sail(60)
        wallJumpMs = -3_600_000
        sail(60)
        first.kill()
        val second = Process(this, upMs = currentTime)
        sail(60)
        val samples = second.trips.load(1)!!.samples
        assertEquals(180.0, samples.size.toDouble(), 2.0)
        assertTrue(samples.zipWithNext { a, b -> b.atMs - a.atMs }.all { it in 1..2_000 })
    }

    @Test
    fun `lo simulado no entra en una salida real`() = runTest {
        val trips = Process(this).trips
        boat.session.value = BoatSession(source = DataSource.LIVE)
        trips.start()
        sail(60)
        sail(60, source = DataSource.SIMULATOR)
        assertEquals(60.0, trips.load(1)!!.samples.size.toDouble(), 1.0)
        trips.finish()
        trips.start()
        sail(60, source = DataSource.SIMULATOR)
        assertEquals(DataSource.SIMULATOR, trips.now()!!.trip.source)
        assertEquals(60.0, trips.load(2)!!.samples.size.toDouble(), 1.0)
    }

    @Test
    fun `una salida olvidada termina con su ultimo dato`() = runTest {
        val trips = Process(this).trips
        trips.start()
        sail(60)
        loseBoat(6 * 3600 - 60)
        assertEquals(1, trips.now()!!.trip.id)
        loseBoat(120)
        assertNull(trips.now())
        assertEquals(60_000.0, trips.finished.first().single().durationMs.toDouble(), 1_500.0)
    }

    @Test
    fun `terminada sin querer se puede seguir, y borrada no queda nada`() = runTest {
        val trips = Process(this).trips
        trips.resumeLast()
        assertNull(trips.now())
        trips.start()
        sail(60)
        trips.finish()
        trips.resumeLast()
        trips.resumeLast()
        assertEquals(1, trips.now()!!.trip.id)
        assertEquals(0, trips.finished.first().size)
        sail(60)
        trips.addNote("sigo")
        trips.finish()
        assertEquals(120.0, trips.load(1)!!.samples.size.toDouble(), 1.0)
        trips.delete(1)
        assertNull(trips.load(1))
        assertEquals(0, dao.samples(1).size + dao.events(1).size)
    }

    // --- las velas ---

    @Test
    fun `empieza con las velas de siempre, y con un toque ya va a vela`() = runTest {
        settings.setUsualSails(Sails(Mainsail.FULL, "Génova 2"))
        val trips = Process(this).trips
        trips.start()
        sail(60)
        assertEquals(Sails(Mainsail.FULL, "Génova 2"), trips.now()!!.rig.sails)
        assertTrue("sale a motor", trips.now()!!.rig.engineOn)
        trips.setEngine(null)
        sail(120)
        trips.setSails(Sails(Mainsail.REEF_1, "Génova 2"))
        assertEquals("cambiar en la salida no cambia las de siempre", Mainsail.FULL, settings.settings.value.usualSails.mainsail)
        sail(5)
        trips.finish()
        val summary = trips.finished.first().single()
        assertEquals(125_000.0, summary.sailingMs.toDouble(), 2_000.0)
    }

    @Test
    fun `las velas de una salida se corrigen despues, y el resumen se rehace`() = runTest {
        val trips = Process(this).trips
        trips.start()
        trips.setEngine(null)
        sail(60)
        trips.setSails(Sails(Mainsail.FULL))
        trips.addNote("delfines")
        sail(60)
        trips.finish()
        assertEquals(60_000.0, trips.finished.first().single().sailingMs.toDouble(), 2_000.0)
        val right = Sails(Mainsail.FULL, "Génova 1")
        val undo = trips.correct(1, TripCorrection.Change(START.toEpochMilli(), sails = right))!!
        val events = trips.load(1)!!.events
        assertEquals("quedan hasta que se marcaron otras", listOf(right, Sails(Mainsail.FULL)), events.filterIsInstance<TripEvent.SailsChanged>().map { it.sails })
        assertEquals("lo demás queda", 4, events.size)
        assertEquals(120_000.0, trips.finished.first().single().sailingMs.toDouble(), 2_000.0)

        assertNull("si no cambia nada, no hay qué deshacer", trips.correct(1, TripCorrection.RemoveChange(START.toEpochMilli())))
        trips.correct(1, undo)
        assertEquals(undo.previous, trips.load(1)!!.events)
        assertEquals("y el resumen también vuelve", 60_000.0, trips.finished.first().single().sailingMs.toDouble(), 2_000.0)
        assertNull("ya no está", trips.correct(99, undo))
    }

    @Test
    fun `corregir la que esta en curso no la termina`() = runTest {
        val trips = Process(this).trips
        trips.start()
        sail(60)
        val right = Sails(Mainsail.FULL, "Génova 1")
        trips.correct(1, TripCorrection.Change(START.toEpochMilli(), sails = right))
        assertEquals(right, trips.now()!!.rig.sails)
        sail(60)
        assertEquals(emptyList<Any>(), trips.finished.first())
        assertEquals(120.0, trips.load(1)!!.samples.size.toDouble(), 2.0)
    }

    /** El resumen y lo marcado cambian juntos o no cambia ninguno. */
    @Test
    fun `si no se puede guardar la correccion queda todo como estaba`() = runTest {
        val trips = Process(this).trips
        trips.start()
        trips.setEngine(null)
        sail(120)
        trips.addNote("delfines")
        trips.finish()
        val before = trips.load(1)!!.events to trips.finished.first()
        database.openHelper.writableDatabase.execSQL("CREATE TRIGGER lleno BEFORE INSERT ON events WHEN NEW.kind = 'nota' BEGIN SELECT RAISE(ABORT, 'lleno'); END")
        var failure: Throwable? = null
        try {
            trips.correct(1, TripCorrection.Change(START.toEpochMilli(), sails = Sails(Mainsail.FULL)))
        } catch (e: SQLiteException) {
            failure = e
        }
        assertTrue(failure is SQLiteException)
        assertEquals(before, trips.load(1)!!.events to trips.finished.first())
    }

    // --- la amarra ---

    @Test
    fun `lo navegado antes de empezar entra en la salida, y de ahi se aprende la amarra`() = runTest {
        val trips = Process(this).trips
        sail(60, sog = 0.0)
        sail(120)
        trips.start(agoMs = 150_000)
        sail(60)
        val first = trips.load(1)!!
        assertEquals(210.0, first.samples.size.toDouble(), 2.0)
        assertEquals(0.0, first.samples.first().sogKnots!!, 0.0)
        assertEquals("sin repetir ni desordenar", first.samples.map { it.atMs }.distinct().sorted(), first.samples.map { it.atMs })
        assertEquals("en curso todavía no enseña", 0, trips.berths.first().size)
        trips.finish()
        assertEquals(0.0, milesBetween(GeoPoint(-34.675, -57.92), trips.berths.first().single()), 0.001)

        sail(10)
        trips.start(agoMs = 3_600_000)
        assertTrue("no pisa la anterior", trips.now()!!.trip.startedMs > trips.load(1)!!.trip.endedMs!!)
        assertEquals(10.0, trips.load(2)!!.samples.size.toDouble(), 1.0)
    }

    @Test
    fun `lo simulado no entra en una salida del barco, ni deja amarras`() = runTest {
        val trips = Process(this).trips
        sail(60, sog = 0.0, source = DataSource.SIMULATOR)
        sail(5, sog = 0.0)
        trips.start(agoMs = 60_000)
        assertEquals(5.0, trips.load(1)!!.samples.size.toDouble(), 1.0)
        trips.delete(1)
        sail(5, sog = 0.0, source = DataSource.SIMULATOR)
        trips.start()
        sail(10, sog = 0.0, source = DataSource.SIMULATOR)
        trips.finish()
        assertEquals(0, trips.berths.first().size)
    }

    // --- el AIS ---

    private fun ais(type: String): String {
        val body = "AI$type,1,1,,B,177KQJ5000G?tO`K>RA1wUbN0TKH,0"
        return "!$body*%02X".format(NmeaParser.checksum(body))
    }

    /** Con la conexión abierta todo el tiempo, y una emisión propia cada 30 segundos. */
    private fun TestScope.sailWithAis(seconds: Int) {
        var session = BoatSession().on(SourceEvent.Connected, currentTime, RawLine(Instant.EPOCH, ""))
        repeat(seconds) { second ->
            val lines = listOfNotNull(
                NmeaWriter.rmc(LocalDateTime.of(2026, 1, 1, 0, 0), GeoPoint(-34.675, -57.92), 6.0, 90.0),
                ais("VDM"),
                ais("VDO").takeIf { second % 30 == 10 },
            )
            session = lines.fold(session.tick(currentTime, 0.0)) { s, line -> s.on(SourceEvent.Line(line), currentTime, RawLine(Instant.EPOCH, line)) }
            boat.session.value = session
            advanceTimeBy(1000)
        }
    }

    @Test
    fun `cada emision propia queda una vez, con su lugar y los barcos escuchados`() = runTest {
        val trips = Process(this).trips
        sailWithAis(20)
        trips.start()
        sailWithAis(120)
        loseBoat(60)
        val samples = trips.load(1)!!.samples
        assertEquals("sin conexión no se agregan muestras", 120.0, samples.size.toDouble(), 1.0)
        assertEquals("la de antes de empezar no cuenta", 4, samples.count { it.aisSent != null })
        assertTrue(samples.first { it.aisSent != null }.aisSent!!.latitude != 0.0)
        assertEquals(1, samples.last().aisHeard)

        val (_, gpx) = trips.exported(TripExport.GPX)
        assertEquals(4, gpx.count { "<k:ais_emitio>si</k:ais_emitio>" in it })
        val (_, rows) = trips.exported(TripExport.SAMPLES)
        assertEquals(rows[0].split(',').size, rows[1].split(',').size)
        val longitude = rows[0].split(',').indexOf("ais_emitio_longitud")
        assertEquals(4, rows.drop(1).count { it.split(',')[longitude].isNotEmpty() })
    }

    @Test
    fun `sin nada del AIS no dice que escucho cero`() = runTest {
        val trips = Process(this).trips
        trips.start()
        sail(5)
        assertTrue(trips.load(1)!!.samples.all { it.aisHeard == null && it.aisSent == null })
    }

    // --- exportar ---

    private suspend fun RoomTripRepository.exported(format: TripExport, id: Long = 1): Pair<String, List<String>> {
        val exported = export(id, format)
        val uri = exported.uri
        assertTrue(uri, uri.startsWith("content://${app.packageName}.registros/salidas/"))
        val file = File(app.cacheDir, "salidas/${uri.substringAfterLast('/')}")
        assertEquals(exported.name, file.name)
        assertEquals("también queda en Descargas", file.readText(), media.target.readText())
        assertEquals(exported.name, media.row!!.getAsString(MediaColumns.DISPLAY_NAME))
        assertEquals(format.mimeType, media.row!!.getAsString(MediaColumns.MIME_TYPE))
        return file.name to file.readLines()
    }

    @Test
    fun `se lleva la traza, las muestras y los tramos`() = runTest {
        val trips = Process(this).trips
        trips.start()
        trips.setSails(Sails(Mainsail.FULL, "Génova \"liviana\", 1"))
        trips.setEngine(null)
        trips.addNote("delfines <3 & sol")
        sail(200)
        loseBoat(60)
        sail(60)
        trips.finish()

        val (gpxName, gpx) = trips.exported(TripExport.GPX)
        assertTrue(gpxName, gpxName.matches(Regex("salida-2026-.*\\.gpx")))
        val xml = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(gpx.joinToString("\n").byteInputStream())
        assertEquals("el hueco parte la traza", 2, xml.getElementsByTagName("trkseg").length)
        assertEquals(trips.load(1)!!.samples.size, xml.getElementsByTagName("trkpt").length)
        val point = xml.getElementsByTagName("trkpt").item(100)
        assertEquals("extensions va al final", "extensions", point.lastChild.nodeName)
        assertTrue(gpx.toString(), "<tp:speed>3.09</tp:speed><tp:course>90.0</tp:course>" in gpx.toString())
        assertTrue("<k:aws_kn>11.7</k:aws_kn><k:awa_crudo_grados>40</k:awa_crudo_grados><k:tws_est_kn>" in gpx.toString())
        val names = xml.getElementsByTagName("wpt").let { n -> (0 until n.length).map { n.item(it).lastChild.textContent } }
        assertEquals(listOf("Mayor y Génova \"liviana\", 1", "Motor apagado", "delfines <3 & sol"), names)

        val (_, samples) = trips.exported(TripExport.SAMPLES)
        assertEquals(trips.load(1)!!.samples.size + 1, samples.size)
        assertTrue(samples[2], samples[2].endsWith("\"Mayor y Génova \"\"liviana\"\", 1\",no,,,,"))
        assertTrue(samples[2], samples[2].contains(",-34.675000,-57.920000,6.0,90.0,40,11.7,"))

        val (reportName, drawn) = trips.exported(TripExport.REPORT)
        assertTrue(reportName, reportName.matches(Regex("salida-2026-.*\\.pdf")))
        assertEquals(listOf("${samples.size - 1} muestras", "Mayor y Génova \"liviana\", 1"), drawn)

        val (polarName, polar) = trips.exported(TripExport.POLAR)
        assertTrue(polarName, polarName.startsWith("tramos-"))
        assertEquals("encabezado y un tramo", 2, polar.size)
        assertTrue(polar[1], polar[1].contains(",6.00,"))
    }

    @Test
    fun `lo simulado sale marcado, y una salida vacia o que no existe no rompe`() = runTest {
        val trips = Process(this).trips
        boat.session.value = BoatSession(source = DataSource.SIMULATOR)
        trips.start()
        trips.addNote("nada")
        trips.finish()
        val (name, gpx) = trips.exported(TripExport.GPX)
        assertTrue(name, name.endsWith("-SIMULADO.gpx"))
        assertTrue(gpx.joinToString("").contains("Kailua SIMULADO"))
        assertEquals(1, trips.exported(TripExport.SAMPLES).second.size)
        var missing: Throwable? = null
        try { trips.export(99, TripExport.GPX) } catch (e: FileNotFoundException) { missing = e }
        assertTrue(missing is FileNotFoundException)
    }

    @Test
    fun `si falla el disco se pierde ese segundo y despues sigue`() = runTest {
        val trips = Process(this).trips
        trips.start()
        sail(10)
        database.openHelper.writableDatabase.execSQL("CREATE TRIGGER lleno BEFORE INSERT ON samples BEGIN SELECT RAISE(ABORT, 'lleno'); END")
        sail(10)
        database.openHelper.writableDatabase.execSQL("DROP TRIGGER lleno")
        sail(10)
        assertEquals(20.0, trips.load(1)!!.samples.size.toDouble(), 1.0)
    }

    private companion object {
        val START: Instant = Instant.parse("2026-12-26T12:00:00Z")
    }
}

package app.kailua.core.domain.trips

import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.SourceEvent
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.nmea.NmeaWriter
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakeTripRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class TripGuideTest {

    @Test
    fun `lo que llega del barco se vuelve una sugerencia, que se acepta o no`() = runTest {
        val boat = FakeBoatRepository()
        val trips = FakeTripRepository()
        val guide = TripGuide(boat, trips, FakeAppLog())
        val running = launch { guide.run() }
        var second = 0
        fun sail(seconds: Int, sog: Double = 5.0) = repeat(seconds) {
            val now = second++ * 1000L
            val time = LocalDateTime.of(2026, 1, 1, 0, 0)
            boat.session.value = listOf(NmeaWriter.rmc(time, GeoPoint(-34.675, -57.92), sog, 90.0), NmeaWriter.mwv(40, 6.0))
                .fold(BoatSession()) { session, line -> session.on(SourceEvent.Line(line), now, RawLine(Instant.EPOCH, line)) }
            runCurrent()
        }
        sail(60)
        assertNull(guide.advice.value)
        sail(2)
        assertEquals(TripAdvice.START, guide.advice.value)
        guide.reject(TripAdvice.START)
        assertNull(guide.advice.value)
        sail(100)
        assertNull(guide.advice.value)
        sail(1, sog = 0.0)
        sail(62)
        assertEquals(TripAdvice.START, guide.advice.value)
        TripAdvice.entries.forEach { guide.accept(it) }
        guide.accept(TripAdvice.ENGINE, other = true)
        assertEquals(listOf("empezar hace 92 s", "terminar", "motor", "fuera de borda"), trips.calls)
        running.cancel()
        runCurrent()
        assertNull("sin conexión no se sugiere nada", guide.advice.value)
    }

    @Test
    fun `de la amarra conocida empieza sola, y se descarta con un toque`() = runTest {
        val boat = FakeBoatRepository()
        val trips = FakeTripRepository()
        val log = FakeAppLog()
        val guide = TripGuide(boat, trips, log)
        val berth = GeoPoint(-34.675, -57.92)
        trips.berths.value = listOf(berth)
        backgroundScope.launch { guide.run() }
        var second = 0
        fun sail(seconds: Int, sog: Double, north: Double, source: DataSource = DataSource.LIVE) = repeat(seconds) {
            val now = second++ * 1000L
            val line = NmeaWriter.rmc(LocalDateTime.of(2026, 1, 1, 0, 0), GeoPoint(berth.latitude + north, berth.longitude), sog, 0.0)
            boat.session.value = BoatSession(source = source).on(SourceEvent.Line(line), now, RawLine(Instant.EPOCH, line))
            runCurrent()
        }
        sail(10, sog = 0.0, north = 0.0, DataSource.SIMULATOR)
        sail(70, sog = 5.0, north = 0.02, DataSource.SIMULATOR)
        assertEquals("lo simulado no sale de la amarra", TripAdvice.START, guide.advice.value)

        sail(10, sog = 0.0, north = 0.0)
        trips.broken = true
        sail(65, sog = 5.0, north = 0.02)
        assertEquals("falla y se anota una vez", 1, log.entries.count { "no se pudo guardar" in it })
        trips.broken = false
        sail(1, sog = 5.0, north = 0.02)
        assertEquals(listOf("empezar hace 96 s"), trips.calls)
        trips.current.value = CurrentTrip(Trip(4, 0, null, DataSource.LIVE), start = berth)
        sail(1, sog = 5.0, north = 0.02)
        assertEquals(TripAdvice.STARTED, guide.advice.value)
        guide.accept(TripAdvice.STARTED)
        assertNull(guide.advice.value)
        guide.reject(TripAdvice.STARTED)
        assertEquals("un aviso viejo no borra nada", 1, trips.calls.size)

        sail(601, sog = 0.0, north = 0.0)
        assertEquals("terminar", trips.calls.last())
        trips.current.value = null
        sail(5, sog = 0.0, north = 0.0)
        sail(62, sog = 5.0, north = 0.02)
        trips.current.value = CurrentTrip(Trip(5, 0, null, DataSource.LIVE), start = berth)
        sail(1, sog = 5.0, north = 0.02)
        guide.reject(TripAdvice.STARTED)
        assertEquals("borrar 5", trips.calls.last())
    }
}

package app.kailua.core.domain.trips

import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.SourceEvent
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.nmea.NmeaWriter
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
        val guide = TripGuide(boat, trips)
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
        guide.reject()
        assertNull(guide.advice.value)
        sail(100)
        assertNull(guide.advice.value)
        sail(1, sog = 0.0)
        sail(62)
        assertEquals(TripAdvice.START, guide.advice.value)
        TripAdvice.entries.forEach { guide.accept(it) }
        assertEquals(listOf("empezar", "terminar", "motor"), trips.calls)
        running.cancel()
        runCurrent()
        assertNull("sin conexión no se sugiere nada", guide.advice.value)
    }
}

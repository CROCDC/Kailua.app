package app.kailua.core.data

import app.kailua.core.data.logs.LogStore
import app.kailua.core.data.source.BoatSources
import app.kailua.core.domain.CloseCause
import app.kailua.core.domain.SourceEvent
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.nmea.NmeaWriter
import app.kailua.core.testing.FakeSettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Horas de navegación en tiempo virtual: que no se pierda ni un segundo ni una frase. */
@OptIn(ExperimentalCoroutinesApi::class)
class LongPassageTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val start = Instant.parse("2026-12-26T12:00:00Z")
    private val dir by lazy { File(folder.root, "registros") }

    private fun file(start: String) = dir.listFiles()!!.single { it.name.startsWith(start) }

    /** @param late cuánto se atrasa cada espera, como en un equipo de verdad: 1.003 son 3 ms por segundo. */
    private fun TestScope.repository(sources: BoatSources, late: Double = 1.0, target: File = dir): DefaultBoatRepository {
        fun now() = (currentTime * late).toLong()
        val wall = WallClock { start.plusMillis(now()) }
        return DefaultBoatRepository(
            FakeSettingsRepository(), sources, LogStore(target, wall, ZoneOffset.UTC), ::now, wall, backgroundScope,
        )
    }

    /** Cada segundo una velocidad distinta de la anterior, para reconocer el renglón. */
    private fun sogAt(second: Int) = (second % 80) / 10.0

    private fun gps(second: Int) = NmeaWriter.rmc(
        LocalDateTime.of(2026, 12, 26, 12, 0).plusSeconds(second.toLong()), GeoPoint(-34.675, -57.92), sogAt(second), 90.0,
    )

    private fun gateway(seconds: Int, cut: IntRange = IntRange.EMPTY, sent: MutableList<String>): Flow<SourceEvent> = flow {
        emit(SourceEvent.Connected)
        for (second in 0 until seconds) {
            if (second == cut.first && !cut.isEmpty()) emit(SourceEvent.Closed(CloseCause.BROKEN, 1_000))
            if (second == cut.last + 1 && !cut.isEmpty()) emit(SourceEvent.Connected)
            if (second !in cut) {
                listOf(gps(second), NmeaWriter.mwv(second % 360, 6.0)).forEach {
                    sent += it
                    emit(SourceEvent.Line(it))
                }
            }
            delay(1_000)
        }
        kotlinx.coroutines.awaitCancellation()
    }

    @Test
    fun `ocho horas con un corte de diez minutos, sin perder un segundo`() = runTest(timeout = 2.minutes) {
        val seconds = 8.hours.inWholeSeconds.toInt()
        val cut = 10_000 until 10_600
        val sent = mutableListOf<String>()
        val repository = repository({ gateway(seconds, cut, sent) })
        repository.connect()
        testScheduler.advanceTimeBy(seconds * 1_000L - 1)

        val rows = file("datos").readLines().drop(1).map { it.split(",") }
        val times = rows.map { Duration.between(start, OffsetDateTime.parse(it[0])).toMillis() }
        // Al cortarse, el último dato vale 6 s más; después, un renglón vacío marca el hueco.
        val gapStart = times.zipWithNext().single { (a, b) -> b - a != 1_000L }
        assertEquals("el único hueco es el del corte", (cut.last + 1) * 1_000L, gapStart.second, 1_000L)
        assertTrue("$gapStart", gapStart.first in cut.first * 1_000L..(cut.first + 7) * 1_000L)
        rows.zip(times).filter { (_, ms) -> ms / 1_000 !in cut.first..cut.last + 1L }.forEach { (row, ms) ->
            val second = (ms / 1_000).toInt()
            assertTrue("segundo $second: $row", row[3].toDouble() in setOf(sogAt(second), sogAt(second - 1)))
        }

        val raw = file("nmea").readLines().map { it.substring(24) }.filterNot { it.startsWith("#") }
        assertEquals("todas las frases, en orden", sent, raw)
        assertEquals(500, repository.session.value.lines.size) // la memoria no crece con las horas
    }

    private fun assertEquals(what: String, expected: Long, actual: Long, tolerance: Long) =
        assertTrue("$what: esperaba $expected y fue $actual", actual in expected - tolerance..expected + tolerance)

    @Test
    fun `aunque el equipo se atrase en cada espera, no se saltea segundos`() = runTest(timeout = 2.minutes) {
        repository({ gateway(3_600, sent = mutableListOf()) }, late = 1.003).connect()
        testScheduler.advanceTimeBy(1.hours)
        val seconds = file("datos").readLines().drop(1).map { OffsetDateTime.parse(it.substringBefore(',')).toEpochSecond() }
        assertTrue("${seconds.size}", seconds.size >= 3_600)
        assertEquals("un renglón en cada segundo", (seconds.first()..seconds.last()).toList(), seconds)
    }

    @Test
    fun `si el equipo se durmio, el hueco queda a la vista y no se rellena`() = runTest {
        var asleepMs = 0L
        val wall = WallClock { start.plusMillis(currentTime + asleepMs) }
        DefaultBoatRepository(
            FakeSettingsRepository(), { gateway(60, sent = mutableListOf()) }, LogStore(dir, wall, ZoneOffset.UTC),
            { currentTime + asleepMs }, wall, backgroundScope,
        ).connect()
        testScheduler.advanceTimeBy(5_500)
        asleepMs = 60_000
        testScheduler.advanceTimeBy(5_000)
        val times = file("datos").readLines().drop(1).map { OffsetDateTime.parse(it.substringBefore(',')).toEpochSecond() }
        assertEquals(1, times.zipWithNext().count { (a, b) -> b - a > 1 })
        assertEquals("sin repetidos", times.distinct(), times)
    }

    @Test
    fun `si no se puede guardar, no dice que esta grabando`() = runTest {
        val repository = repository({ gateway(60, sent = mutableListOf()) }, target = folder.newFile("no-es-carpeta"))
        repository.connect()
        testScheduler.advanceTimeBy(5_000)
        assertFalse(repository.session.value.isRecording)
        assertEquals("los datos siguen", 0.4, repository.session.value.boat.sog!!.value, 0.11)
    }
}

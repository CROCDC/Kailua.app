package app.kailua.core.domain.sim

import app.kailua.core.domain.BoatComputer
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.angleBetween
import app.kailua.core.nmea.NmeaParser
import app.kailua.core.nmea.ParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import kotlin.math.abs

class BoatSimulatorTest {

    private val start = LocalDateTime.of(2026, 12, 26, 15, 0)
    private fun sail(seconds: Int) = BoatSimulator(start).let { sim -> List(seconds) { sim.next() } }

    @Test
    fun `una vuelta completa vira, trasluchea y cambia de velas`() {
        val lap = sail(900)
        assertTrue(lap.any { it.twaDeg in 30.0..60.0 } && lap.any { it.twaDeg in -60.0..-30.0 })
        assertTrue(lap.any { it.twaDeg > 130 } && lap.any { it.twaDeg < -130 })
        assertEquals(3, lap.map { it.sails }.distinct().size)
        assertTrue("nunca pasa la velocidad de casco", lap.all { it.sogKnots in 0.0..6.5 })
        assertTrue("arranca parado y acelera", lap.first().sogKnots < 1 && lap[120].sogKnots > 3)
    }

    @Test
    fun `el viento tiene rachas y borneos`() {
        val lap = sail(900)
        assertTrue(lap.maxOf { it.twsKnots } - lap.minOf { it.twsKnots } > 3)
        assertTrue(lap.maxOf { angleBetween(it.twdDeg, 150.0) } > 8)
    }

    @Test
    fun `avanza lo que dice su velocidad`() {
        val leg = sail(170)
        val miles = leg.drop(1).sumOf { it.sogKnots } / 3600
        val north = (leg.last().position.latitude - leg.first().position.latitude) * 60
        val east = (leg.last().position.longitude - leg.first().position.longitude) * 60 * 0.825
        assertEquals(miles, Math.hypot(north, east), miles * 0.05)
    }

    @Test
    fun `sus frases, leidas por la app, devuelven el viento simulado`() {
        var computer = BoatComputer(DataSource.SIMULATOR)
        val steady = sail(170)
        steady.forEachIndexed { second, sample ->
            sample.nmea().forEach { line ->
                computer = computer.accept((NmeaParser.parse(line) as ParseResult.Valid).sentence, second * 1_000L)
            }
        }
        val state = computer.stateAt(169_000)
        val recent = steady.takeLast(10)
        assertEquals(recent.map { it.twsKnots }.average(), state.tws!!.value, 0.3)
        assertTrue(angleBetween(recent.map { it.twaDeg }.average(), state.twa!!.value) < 2)
        assertTrue(angleBetween(recent.map { it.twdDeg }.average(), state.twd!!.value) < 2)
        assertTrue(abs(state.humidityPercent!!.value - 64) < 1 && state.temperatureC != null)
        assertEquals(DataSource.SIMULATOR, state.sog!!.source)
    }

    @Test
    fun `la misma semilla da la misma navegacion`() = assertEquals(sail(60), sail(60))
}

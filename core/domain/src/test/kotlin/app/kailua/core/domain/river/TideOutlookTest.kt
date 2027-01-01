package app.kailua.core.domain.river

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class TideOutlookTest {

    private val now = ms("2026-12-30T16:00:00Z")

    private fun ms(text: String) = Instant.parse(text).toEpochMilli()

    private fun moon(station: TideStation, atMs: Long) = TideConstants.STATIONS.getValue(station).at(atMs)

    /** Lo que mediría la escala si el viento empujara [surge] metros. */
    private fun measured(station: TideStation, until: Long = now, surge: (Long) -> Double) =
        (0..24).map { until - (24 - it) * HOUR_MS / 2 }.map { WaterLevel(it, moon(station, it) + surge(it)) }

    private fun forecast(issuedMs: Long = now - 10 * HOUR_MS, surge: (Long) -> Double) = LevelForecast(
        issuedMs,
        (-24L..72L).map { now + it * HOUR_MS }.map { WaterLevel(it, moon(TideStation.SAN_FERNANDO, it) + surge(it)) },
    )

    @Test
    fun `la marea de la luna es la misma que calculo el ajuste`() {
        val expected = mapOf(
            TideStation.SAN_FERNANDO to listOf(1.1493, 0.7336, 0.8714),
            TideStation.BUENOS_AIRES to listOf(1.0246, 0.7584, 0.8632),
            TideStation.NORDEN to listOf(0.9546, 1.0762, 1.0770),
            TideStation.COLONIA to listOf(0.7050, 0.7127, 0.7469),
        )
        val dates = listOf("2026-12-30T16:00:00Z", "2027-07-01T03:00:00Z", "2030-02-10T12:00:00Z")
        expected.forEach { (station, levels) ->
            dates.zip(levels).forEach { (date, level) -> assertEquals("$station $date", level, moon(station, ms(date)), 0.001) }
        }
    }

    @Test
    fun `sin nada bajado queda la luna, y dice cuanto puede errar`() {
        val tide = TideOutlook.of(TideStation.SAN_FERNANDO, RiverReport(), now)
        assertEquals(TideBasis.MOON_ONLY, tide.basis)
        assertEquals(moon(TideStation.SAN_FERNANDO, now), tide.nowMeters, 1e-9)
        assertNull(tide.measured)
        assertNull(tide.alertAtMs)
        assertTrue(tide.turns.size >= 2)
        assertTrue(tide.turns.all { it.marginMeters > 0.7 })
        assertTrue("se alternan", tide.turns.zipWithNext().all { (a, b) -> a.high != b.high && a.high == (a.meters > b.meters) })
    }

    @Test
    fun `lo medido corrige ahora, y de a poco deja de pesar`() {
        val report = RiverReport(levels = mapOf(TideStation.BUENOS_AIRES to measured(TideStation.BUENOS_AIRES) { 0.8 }))
        val tide = TideOutlook.of(TideStation.BUENOS_AIRES, report, now)
        assertEquals(TideBasis.MEASURED, tide.basis)
        assertEquals(moon(TideStation.BUENOS_AIRES, now) + 0.8, tide.nowMeters, 1e-6)
        fun surge(hours: Int) = tide.curve[hours * 10].let { it.meters - moon(TideStation.BUENOS_AIRES, it.atMs) }
        assertEquals(0.8 * 0.76, surge(6), 1e-6)
        assertEquals(0.8 * 0.15, surge(24), 1e-6)
        assertEquals(tide.nowMs, tide.measured!!.atMs)
        assertTrue(tide.turns.zipWithNext().all { (a, b) -> a.marginMeters < b.marginMeters })
    }

    @Test
    fun `si el agua viene subiendo por el viento, la sigue un rato`() {
        fun nowMeters(perHour: Double) = TideOutlook.of(
            TideStation.NORDEN,
            RiverReport(levels = mapOf(TideStation.NORDEN to measured(TideStation.NORDEN, now - HOUR_MS) { 0.5 + perHour * (it - now + HOUR_MS) / HOUR_MS })),
            now,
        ).nowMeters
        assertEquals(0.2 * 0.6, nowMeters(0.2) - nowMeters(0.0), 1e-6)
    }

    @Test
    fun `lo medido hace dos dias no corrige nada`() {
        val old = measured(TideStation.NORDEN, now - 48 * HOUR_MS) { 1.0 }
        val tide = TideOutlook.of(TideStation.NORDEN, RiverReport(levels = mapOf(TideStation.NORDEN to old)), now)
        assertEquals(TideBasis.MOON_ONLY, tide.basis)
        assertNull(tide.measured)
    }

    @Test
    fun `una crecida que el INA ve venir se anuncia, aunque ahora no se note`() {
        val peak = now + 9 * HOUR_MS
        val storm = forecast { 2.5 * (1 - kotlin.math.abs(it - peak) / (8.0 * HOUR_MS)).coerceAtLeast(0.0) }
        val report = RiverReport(levels = mapOf(TideStation.SAN_FERNANDO to measured(TideStation.SAN_FERNANDO) { 0.0 }), levelForecast = storm)
        val tide = TideOutlook.of(TideStation.SAN_FERNANDO, report, now)
        assertEquals(TideBasis.FORECAST, tide.basis)
        assertTrue(tide.alertAtMs!! in now + 5 * HOUR_MS..peak)
        assertTrue(tide.turns.first { it.high }.meters > 3.0)
        assertTrue(tide.turns.all { it.marginMeters <= 0.45 })
        val blind = TideOutlook.of(TideStation.SAN_FERNANDO, report.copy(levelForecast = null), now)
        assertNull("sin el pronóstico no se la ve", blind.alertAtMs)
    }

    @Test
    fun `la crecida entra por el Norden y llega antes que a San Fernando`() {
        val peak = now + 12 * HOUR_MS
        val report = RiverReport(levelForecast = forecast { 2.0 * (1 - kotlin.math.abs(it - peak) / (6.0 * HOUR_MS)).coerceAtLeast(0.0) })
        fun surgePeak(station: TideStation) = TideOutlook.of(station, report, now).curve.maxBy { it.meters - moon(station, it.atMs) }.atMs
        assertEquals(peak, surgePeak(TideStation.SAN_FERNANDO))
        assertEquals(peak - HOUR_MS, surgePeak(TideStation.BUENOS_AIRES))
        assertEquals(peak - 2 * HOUR_MS, surgePeak(TideStation.NORDEN))
        assertEquals(peak - 3 * HOUR_MS / 2, surgePeak(TideStation.COLONIA))
    }

    @Test
    fun `un pronostico viejo o que no alcanza no se usa`() {
        val old = RiverReport(levelForecast = forecast(issuedMs = now - 49 * HOUR_MS) { 1.0 })
        assertEquals(TideBasis.MOON_ONLY, TideOutlook.of(TideStation.NORDEN, old, now).basis)
        val short = forecast { 1.0 }.let { it.copy(levels = it.levels.filter { level -> level.atMs < now + 20 * HOUR_MS }) }
        assertEquals(TideBasis.MOON_ONLY, TideOutlook.of(TideStation.NORDEN, RiverReport(levelForecast = short), now).basis)
        assertEquals(TideBasis.MOON_ONLY, TideOutlook.of(TideStation.NORDEN, RiverReport(levelForecast = LevelForecast(now, emptyList())), now).basis)
    }

    @Test
    fun `Colonia se calcula con el Norden media hora antes`() {
        val report = RiverReport(levels = mapOf(TideStation.NORDEN to measured(TideStation.NORDEN) { 0.6 }))
        val tide = TideOutlook.of(TideStation.COLONIA, report, now)
        assertEquals(TideBasis.MEASURED, tide.basis)
        assertEquals(moon(TideStation.COLONIA, now) + 0.6, tide.nowMeters, 1e-6)
        assertNull("no hay nada medido ahí", tide.measured)
    }

    @Test
    fun `las vueltas chicas no son pleamares`() {
        fun curve(vararg meters: Double) = meters.mapIndexed { index, it -> WaterLevel(index.toLong(), it) }
        assertEquals(listOf(true to 3L, false to 5L), curve(1.0, 1.2, 1.15, 1.5, 1.2, 0.9, 1.1).turns().map { (high, it) -> high to it.atMs })
        assertEquals(listOf(false to 1L), curve(1.0, 0.95, 1.2, 1.5).turns().map { (high, it) -> high to it.atMs })
        assertEquals("amagó a subir y bajó apenas", listOf(true to 4L), curve(1.0, 1.05, 0.95, 1.3, 1.6, 1.2).turns().map { (high, it) -> high to it.atMs })
        assertEquals(emptyList<Any>(), curve(1.0, 0.8, 0.6).turns())
        assertEquals(emptyList<Any>(), curve(1.0, 1.05, 1.0).turns())
    }

    @Test
    fun `sube, baja o esta estable`() {
        fun trend(rate: Double) = TideOutlook.of(TideStation.NORDEN, RiverReport(), now).copy(ratePerHour = rate).trend
        assertEquals(TideTrend.RISING, trend(0.1))
        assertEquals(TideTrend.FALLING, trend(-0.1))
        assertEquals(TideTrend.STEADY, trend(0.01))
    }
}

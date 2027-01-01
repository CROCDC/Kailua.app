package app.kailua.core.domain.river

import app.kailua.core.testing.FakeRiverRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RiverTest {

    private val now = 1_800_000_000_000L
    private val minute = 60_000L

    @Test
    fun `el viento de ahora es el del aeropuerto mas cercano, si es de estas horas`() {
        val wind = WindReading(now - 20 * minute, 12.0, 19.0, 140.0)
        val report = RiverReport(wind = mapOf(WindStation.AEROPARQUE to wind, WindStation.COLONIA to wind.copy(knots = 4.0)))
        assertEquals(wind, report.windNow(TideStation.BUENOS_AIRES, now))
        assertEquals("el Norden no tiene aeropuerto: va el de Colonia", 4.0, report.windNow(TideStation.NORDEN, now)!!.knots, 0.0)
        assertNull("ahí nadie midió", report.windNow(TideStation.SAN_FERNANDO, now))
        assertEquals(wind, report.windNow(TideStation.BUENOS_AIRES, wind.atMs + 3 * HOUR_MS - 1))
        assertNull("el de hace tres horas ya no es el de ahora", report.windNow(TideStation.BUENOS_AIRES, wind.atMs + 3 * HOUR_MS))
    }

    @Test
    fun `se vuelve a bajar solo si lo que hay tiene diez minutos`() = runBlocking {
        val river = FakeRiverRepository()
        river.refreshIfOld(now)
        assertEquals("nunca se bajó", 1, river.refreshes)
        river.state.value = RiverState(updatedMs = now)
        river.refreshIfOld(now + 10 * minute - 1)
        assertEquals("recién bajado", 1, river.refreshes)
        river.refreshIfOld(now + 10 * minute)
        assertEquals(2, river.refreshes)
    }
}

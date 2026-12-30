package app.kailua.feature.routes

import app.kailua.core.domain.routes.Ahead
import app.kailua.core.domain.routes.Change
import app.kailua.core.domain.routes.ChangeKind
import app.kailua.core.domain.routes.ForecastWind
import app.kailua.core.domain.routes.PointOfSail
import app.kailua.core.domain.routes.RouteCurrent
import app.kailua.core.domain.routes.RouteForecast
import app.kailua.core.domain.routes.RouteForecastState
import app.kailua.core.domain.routes.RoutePlace
import app.kailua.core.domain.routes.Stream
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.ui.clockText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OutlookTextsTest {

    private val nowMs = 1_798_642_800_000L
    private val hour = 3_600_000L

    private fun change(kind: ChangeKind, twa: Double, knots: Double = 12.4, gust: Double? = 18.6, hours: Int = 2) =
        Change(kind, Ahead(nowMs + hours * hour, RoutePlace(GeoPoint(-34.5, -57.8), 90.0), ForecastWind(nowMs, knots, gust, 100.0), twa))

    @Test
    fun `cada cambio dice que pasa y que hacer`() {
        val at = "A las " + clockText(nowMs + 2 * hour, nowMs)
        assertEquals("$at se te cierra el viento", change(ChangeKind.STARTS_BEATING, 40.0).title(nowMs))
        assertEquals("Queda a 40° estribor de la derrota: hay que hacer bordos.", change(ChangeKind.STARTS_BEATING, 40.0).hint())
        assertEquals("$at se te abre el viento", change(ChangeKind.STOPS_BEATING, -60.0).title(nowMs))
        assertEquals("Queda a 60° babor de la derrota: ya no hacen falta bordos.", change(ChangeKind.STOPS_BEATING, -60.0).hint())
        assertEquals("$at el viento pasa a babor", change(ChangeKind.OTHER_SIDE, -120.0).title(nowMs))
        assertEquals("Queda a 120° babor de la derrota, de largo.", change(ChangeKind.OTHER_SIDE, -120.0).hint())
        assertEquals("$at sube a 12 kn", change(ChangeKind.STRONGER, 90.0).title(nowMs))
        assertEquals("Con rachas de 19 kn.", change(ChangeKind.STRONGER, 90.0).hint())
        assertEquals("$at baja a 12 kn", change(ChangeKind.WEAKER, 90.0).title(nowMs))
        assertEquals("Sin dato de rachas.", change(ChangeKind.WEAKER, 90.0, gust = null).hint())
        assertEquals("mañana", "Mañana", change(ChangeKind.WEAKER, 90.0, hours = 24).title(nowMs).take(6))
        assertEquals(listOf("bordos", "ceñida", "través", "largo", "popa"), PointOfSail.entries.map { it.label })
    }

    @Test
    fun `la corriente dice cuanto solo si se sabe`() {
        assertEquals("0,5 kn a favor", RouteCurrent(Stream.WITH, 0.5).text())
        assertEquals("0,3 kn en contra", RouteCurrent(Stream.AGAINST, -0.3).text())
        assertEquals("en contra", RouteCurrent(Stream.AGAINST, null).text())
        assertEquals("casi nada", RouteCurrent(Stream.SLACK, 0.1).text())
        assertEquals("cambiando a favor", RouteCurrent(Stream.TURNING_WITH, -0.2).text())
        assertEquals("cambiando en contra", RouteCurrent(Stream.TURNING_AGAINST, null).text())
        val turned = change(ChangeKind.CURRENT_WITH, 90.0).let { it.copy(ahead = it.ahead.copy(current = RouteCurrent(Stream.WITH, 0.4))) }
        assertEquals("Unos 0,4 kn. Puede adelantarse o atrasarse una hora y media.", turned.hint())
        assertEquals("Puede adelantarse o atrasarse una hora y media.", change(ChangeKind.CURRENT_AGAINST, 90.0).hint())
        assertEquals("la corriente ya va a favor", turned.title(nowMs).takeLast(26))
    }

    @Test
    fun `lo medido contra lo esperado`() {
        val forecast = ForecastWind(nowMs, 10.0, null, null)
        assertEquals("Como decía el pronóstico", comparison(11.2, forecast))
        assertEquals("4 kn más que el pronóstico", comparison(14.0, forecast))
        assertEquals("3 kn menos que el pronóstico", comparison(7.0, forecast))
    }

    @Test
    fun `solo avisa si el pronostico falta o es viejo`() {
        fun state(ageHours: Int, failed: Boolean = false) = RouteForecastState(RouteForecast(nowMs - ageHours * hour, emptyList()), failed = failed)
        assertNull(RouteForecastState().problem(nowMs))
        assertEquals("Sin pronóstico", RouteForecastState(failed = true).problem(nowMs)?.first)
        assertNull("falló, pero lo que hay es de recién", state(1, failed = true).problem(nowMs))
        assertEquals("Pronóstico de hace 6 h 00 min" to "Tocá Actualizar.", state(6).problem(nowMs))
    }
}

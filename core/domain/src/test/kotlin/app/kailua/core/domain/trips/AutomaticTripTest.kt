package app.kailua.core.domain.trips

import app.kailua.core.domain.DataSource
import app.kailua.core.nmea.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Salir y volver de un club como los de San Isidro: la amarra da a un canal angosto que corre de
 * norte a sur, cerrado al sur. El río está enseguida al este, pero hay tierra en el medio: se sale
 * por la boca, casi un kilómetro al norte. El lugar es inventado.
 */
class AutomaticTripTest {

    private val berth = GeoPoint(-35.0000, -57.0000)
    private val channelEnd = GeoPoint(-35.0058, -56.9970)
    private val mouth = GeoPoint(-34.9925, -56.9978)
    private val outside = GeoPoint(-34.9905, -56.9970)
    private val river = GeoPoint(-34.9800, -56.9500)

    private var advisor = TripAdvisor()
    private var now = Situation(0, berth, 0.0, null, null, listOf(berth))
    private var startedMs: Long? = null
    private var because: Departure? = null
    private var finishes = 0

    /** Un segundo, con la salida que empieza y termina cuando la app lo pide. */
    private fun second(position: GeoPoint, sog: Double?) {
        now = now.copy(atMs = now.atMs + 1000, position = position, sogKnots = sog)
        advisor = advisor.next(now)
        when (val action = advisor.action) {
            is TripAction.Start -> {
                startedMs = action.sinceMs
                because = action.because
                now = now.copy(trip = CurrentTrip(Trip(1, action.sinceMs, null, DataSource.LIVE), start = berth))
            }
            TripAction.Finish -> {
                finishes++
                now = now.copy(trip = null)
            }
            null -> Unit
        }
    }

    private fun stay(minutes: Int, at: GeoPoint = now.position!!, sog: Double? = 0.1) = repeat(minutes * 60) { second(at, sog) }

    private fun go(to: GeoPoint, knots: Double = 4.0) {
        val from = now.position!!
        val seconds = (milesBetween(from, to) / knots * 3600).toInt()
        for (i in 1..seconds) {
            val part = i.toDouble() / seconds
            second(GeoPoint(from.latitude + (to.latitude - from.latitude) * part, from.longitude + (to.longitude - from.longitude) * part), knots)
        }
    }

    @Test
    fun `al irse por el canal la salida empieza sola, desde la amarra`() {
        stay(30)
        val leftMs = now.atMs
        go(mouth)
        assertNull("todavía en el canal", startedMs)
        go(outside)
        assertEquals(leftMs - 30_000, startedMs)
        assertEquals(Departure.BERTH, because)
        assertEquals(TripAdvice.STARTED, advisor.advice)
        go(river)
        assertNull("el aviso no queda para siempre", advisor.advice)
    }

    @Test
    fun `moverse adentro no es salir`() {
        stay(10)
        go(channelEnd)
        stay(5)
        go(berth)
        stay(5)
        assertNull(startedMs)
        assertNull(advisor.advice)
    }

    @Test
    fun `volver y quedarse la termina sola, y la proxima vuelve a empezar`() {
        stay(5)
        go(mouth)
        go(river)
        stay(60)
        assertEquals("fondear no es volver", 0, finishes)
        go(mouth)
        go(berth)
        stay(4)
        assertEquals(TripAdvice.FINISH, advisor.advice)
        stay(7)
        assertEquals(1, finishes)
        startedMs = null
        go(mouth)
        go(outside)
        assertTrue(startedMs != null)
    }

    @Test
    fun `si contesta que no termino, no la termina`() {
        stay(5)
        go(mouth)
        go(river)
        go(berth)
        stay(4)
        advisor = advisor.answered()
        stay(60)
        assertEquals(0, finishes)
    }

    @Test
    fun `descartada no insiste, y contestada tampoco`() {
        stay(5)
        go(mouth)
        go(outside)
        assertEquals(TripAdvice.STARTED, advisor.advice)
        advisor = advisor.answered()
        second(river, 4.0) // la salida tarda un instante en borrarse
        now = now.copy(trip = null)
        startedMs = null
        stay(120, river, sog = 5.0)
        assertNull(advisor.advice)
        assertNull(startedMs)
    }

    @Test
    fun `de un lugar que no conoce tambien empieza sola, desde que se fue`() {
        now = now.copy(berths = emptyList())
        stay(5)
        val leftMs = now.atMs
        go(mouth)
        assertEquals(leftMs - 30_000, startedMs)
        assertEquals(Departure.UNDER_WAY, because)
        assertEquals("avisa, no pregunta", TripAdvice.STARTED, advisor.advice)
    }

    @Test
    fun `prendida ya navegando, empieza desde que la app lo ve`() {
        stay(3, river, sog = 5.0)
        assertEquals(1000L, startedMs)
        assertEquals(TripAdvice.STARTED, advisor.advice)
    }

    /** Lo que se ve en Navionics. Null es que hace mucho que no se la ve. */
    private fun chart(navigating: Boolean?) {
        now = now.copy(charting = navigating == true, chartClear = navigating == false)
    }

    @Test
    fun `con una ruta o un trazado en Navionics empieza en el momento, amarrado`() {
        stay(30)
        assertNull(startedMs)
        chart(true)
        second(berth, 0.1)
        assertEquals(now.atMs - 30_000, startedMs)
        assertEquals(Departure.CHART, because)
        second(berth, 0.1)
        assertEquals(TripAdvice.STARTED, advisor.advice)
        go(mouth)
        go(river)
        go(mouth)
        go(berth)
        stay(11)
        assertEquals("y termina sola como cualquiera", 1, finishes)
    }

    @Test
    fun `tambien sin conexion con el barco`() {
        now = Situation(0, null, null, null, null, charting = true)
        advisor = advisor.next(now)
        assertEquals(TripAction.Start(0, Departure.CHART), advisor.action)
    }

    @Test
    fun `con el trazado prendido ya navegando, empieza desde que solto`() {
        stay(5)
        val leftMs = now.atMs
        go(channelEnd)
        assertNull(startedMs)
        chart(true)
        second(channelEnd, 4.0)
        assertEquals(leftMs - 30_000, startedMs)
    }

    @Test
    fun `un trazado que quedo prendido no empieza otra al terminar la salida`() {
        chart(true)
        stay(5)
        go(mouth)
        go(river)
        go(mouth)
        now = now.copy(trip = null) // la terminó a mano, entrando
        startedMs = null
        go(berth)
        stay(4)
        assertNull("la misma vuelta no es otra salida", startedMs)
        stay(60)
        chart(null)
        stay(60)
        chart(true)
        stay(1)
        chart(false)
        repeat(3) { second(berth, 0.1) }
        chart(true)
        stay(1)
        assertNull("sigue siendo el mismo trazado, aunque parpadee o no se lo vea", startedMs)
        advisor = advisor.restarted()
        stay(6)
        assertNull("y aunque se reconecte", startedMs)
        go(channelEnd)
        assertEquals("quieto un rato, es otra", Departure.CHART, because)
        assertTrue(startedMs != null)
    }

    @Test
    fun `apagarlo y volver a prenderlo es otra salida`() {
        chart(true)
        stay(1)
        now = now.copy(trip = null) // descartada
        startedMs = null
        stay(1)
        assertNull(startedMs)
        chart(false)
        repeat(6) { second(berth, 0.1) }
        chart(true)
        second(berth, 0.1)
        assertTrue(startedMs != null)
    }

    @Test
    fun `lo simulado no empieza ninguna`() {
        now = now.copy(live = false, charting = true, berths = emptyList())
        stay(5)
        stay(60, river, sog = 5.0)
        assertNull(startedMs)
        assertNull(advisor.advice)
    }

    @Test
    fun `sin GPS un rato, igual se da cuenta`() {
        stay(5)
        repeat(120) { second(berth, null) }
        go(mouth)
        go(outside)
        assertTrue(startedMs != null)
    }

    @Test
    fun `las amarras son donde el barco estaba quieto, una vez cada una`() {
        fun sample(place: GeoPoint?, sog: Double?) = Sample(0, place, sog)
        val besides = GeoPoint(berth.latitude + 0.0002, berth.longitude)
        assertEquals(
            listOf(berth, river),
            listOf(sample(berth, 0.1), sample(besides, 0.2), sample(mouth, 4.0), sample(river, 0.0), sample(null, 0.0), sample(mouth, null)).berths(),
        )
    }

    @Test
    fun `lo ultimo navegado se guarda una hora, y lo simulado aparte`() {
        val recent = RecentTrack()
        for (minute in 0..90) recent.add(DataSource.LIVE, Sample(minute * 60_000L, berth))
        recent.add(DataSource.SIMULATOR, Sample(90 * 60_000L, river))
        assertEquals(61, recent.since(0, DataSource.LIVE).size)
        assertEquals(11, recent.since(80 * 60_000L, DataSource.LIVE).size)
        assertEquals(1, recent.since(0, DataSource.SIMULATOR).size)
    }
}

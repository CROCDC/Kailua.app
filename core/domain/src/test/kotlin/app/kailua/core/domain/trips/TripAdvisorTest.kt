package app.kailua.core.domain.trips

import app.kailua.core.domain.DataSource
import app.kailua.core.domain.TrueWind
import app.kailua.core.nmea.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripAdvisorTest {

    private var advisor = TripAdvisor()
    private var second = 0

    private val mooring = GeoPoint(-34.675, -57.92)
    private val river = GeoPoint(-34.70, -57.92)
    private val breeze = TrueWind(10.0, 60.0, 180.0, 2.0)
    private val underSail = listOf(TripEvent.SailsChanged(0, Sails(Mainsail.FULL)), TripEvent.EngineChanged(0, null))

    private fun trip(events: List<TripEvent> = emptyList(), id: Long = 1) = CurrentTrip(Trip(id, 0, null, DataSource.LIVE), events, start = mooring)

    private fun pass(
        seconds: Int,
        sog: Double?,
        trip: CurrentTrip? = null,
        position: GeoPoint? = mooring,
        wind: TrueWind? = breeze,
        berths: List<GeoPoint> = emptyList(),
    ): TripAdvice? {
        repeat(seconds) {
            advisor = advisor.next(Situation(second++ * 1000L, position, sog, wind, trip, berths))
        }
        return advisor.advice
    }

    /** Lo que hace sola después de un rato así. */
    private fun action(seconds: Int, sog: Double?, trip: CurrentTrip? = null): TripAction? {
        pass(seconds, sog, trip)
        return advisor.action
    }

    @Test
    fun `empieza sola cuando anda un minuto seguido, sin preguntar`() {
        assertNull(action(300, sog = 0.4))
        assertNull(action(50, sog = 3.0))
        assertNull("frenó: empieza de nuevo", action(5, sog = 1.0))
        assertNull(action(60, sog = 3.0))
        assertEquals(TripAction.Start(299_000 - 30_000, Departure.UNDER_WAY), action(1, sog = 3.0))
        assertNull("no pregunta nada", advisor.advice)
        assertNull("sin GPS no sabe", action(1, sog = null))
    }

    @Test
    fun `terminada o descartada en marcha, no empieza otra hasta quedarse quieto un rato`() {
        pass(61, sog = 3.0)
        pass(10, sog = 3.0, trip())
        assertNull("sigue andando", action(3600, sog = 3.0))
        assertNull(action(60, sog = 0.0))
        assertNull("frenó un momento, y es la misma", action(3600, sog = 3.0))
        assertNull(action(301, sog = 0.0))
        assertNull(action(60, sog = 3.0))
        assertTrue(action(1, sog = 3.0) is TripAction.Start)
    }

    @Test
    fun `sugiere terminar al volver y quedarse quieto, no antes de salir`() {
        assertNull("todavía no salió", pass(600, sog = 0.1, trip()))
        assertNull(pass(600, sog = 4.0, trip(), river))
        assertNull("fondeado lejos no es volver", pass(3600, sog = 0.1, trip(), river))
        assertNull(pass(180, sog = 0.1, trip()))
        assertEquals(TripAdvice.FINISH, pass(1, sog = 0.1, trip()))
        assertNull("se fue de nuevo", pass(1, sog = 3.0, trip(), river))
    }

    @Test
    fun `la salida siguiente no hereda la vuelta de la anterior`() {
        pass(10, sog = 4.0, trip(), river)
        assertEquals(TripAdvice.FINISH, pass(181, sog = 0.1, trip()))
        pass(1, sog = 0.1)
        assertNull(pass(600, sog = 0.1, trip(id = 2)))
    }

    @Test
    fun `pregunta por el motor cuando a vela no se podria`() {
        val sailing = trip(underSail)
        val close = TrueWind(10.0, -12.0, 180.0, 3.0)
        val calm = TrueWind(0.05, null, null, null)
        assertNull("a vela y con viento", pass(600, sog = 5.0, sailing, river))
        assertNull(pass(60, sog = 5.0, sailing, river, close))
        assertEquals(TripAdvice.ENGINE, pass(1, sog = 5.0, sailing, river, close))
        assertNull(pass(1, sog = 5.0, sailing, river))
        assertEquals(TripAdvice.ENGINE, pass(61, sog = 5.0, sailing, river, calm))
        advisor = advisor.answered()
        assertNull(pass(600, sog = 5.0, sailing, river, calm))
    }

    @Test
    fun `sin velas y andando es a motor, y ya marcado no pregunta`() {
        val drifting = trip(listOf(TripEvent.EngineChanged(0, null)))
        assertEquals(TripAdvice.ENGINE, pass(61, sog = 5.0, drifting, river, wind = null))
        assertNull(pass(600, sog = 5.0, trip(), river))
        assertNull("sin viento medido no acusa", pass(600, sog = 5.0, trip(underSail), river, wind = null))
        assertNull(pass(600, sog = null, trip(underSail), position = null, wind = null))
    }
}

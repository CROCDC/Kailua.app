package app.kailua.core.domain.trips

import app.kailua.core.domain.DataSource
import app.kailua.core.domain.TrueWind
import app.kailua.core.nmea.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TripAdvisorTest {

    private var advisor = TripAdvisor()
    private var second = 0

    private val mooring = GeoPoint(-34.675, -57.92)
    private val river = GeoPoint(-34.70, -57.92)
    private val breeze = TrueWind(10.0, 60.0, 180.0, 2.0)
    private val underSail = listOf(TripEvent.SailsChanged(0, Sails(Mainsail.FULL)), TripEvent.EngineChanged(0, false))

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

    @Test
    fun `sugiere empezar cuando anda un minuto seguido`() {
        assertNull(pass(300, sog = 0.4))
        assertNull(pass(50, sog = 3.0))
        assertNull("frenó: empieza de nuevo", pass(5, sog = 1.0))
        assertNull(pass(60, sog = 3.0))
        assertEquals(TripAdvice.START, pass(1, sog = 3.0))
        assertNull("sin GPS no sabe", pass(1, sog = null))
    }

    @Test
    fun `un no vale hasta que vuelva a frenar`() {
        pass(61, sog = 3.0)
        advisor = advisor.answered()
        assertNull(pass(3600, sog = 3.0))
        pass(1, sog = 0.0)
        assertEquals(TripAdvice.START, pass(61, sog = 3.0))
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
        val drifting = trip(listOf(TripEvent.EngineChanged(0, false)))
        assertEquals(TripAdvice.ENGINE, pass(61, sog = 5.0, drifting, river, wind = null))
        assertNull(pass(600, sog = 5.0, trip(), river))
        assertNull("sin viento medido no acusa", pass(600, sog = 5.0, trip(underSail), river, wind = null))
        assertNull(pass(600, sog = null, trip(underSail), position = null, wind = null))
    }
}

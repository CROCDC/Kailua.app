package app.kailua

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.graphics.drawable.Icon
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.CloseCause
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.SourceEvent
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.Trip
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.nmea.NmeaParser
import app.kailua.core.testing.FIX
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakeTripRepository
import app.kailua.core.testing.WIND_PORT
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class BoatNotificationTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val boat = FakeBoatRepository()
    private val trips = FakeTripRepository()

    private fun session(vararg lines: String, source: DataSource = DataSource.LIVE) =
        (listOf(SourceEvent.Connected) + lines.map(SourceEvent::Line))
            .fold(BoatSession(source = source)) { session, event -> session.on(event, 1_000, RawLine(Instant.EPOCH, "")) }

    private val sailing = CurrentTrip(
        Trip(1, 0, null, DataSource.LIVE),
        listOf(TripEvent.SailsChanged(0, Sails(Mainsail.FULL, "Génova 1")), TripEvent.EngineChanged(0, null)),
        miles = 5.34,
        last = Sample(3_720_000),
    )

    private fun own(type: String): String {
        val body = "AI$type,1,1,,B,177KQJ5000G?tO`K>RA1wUbN0TKH,0"
        return "!$body*%02X".format(NmeaParser.checksum(body))
    }

    @Test
    fun `dice velocidad, viento, salida y AIS`() {
        val notice = boatNotice(session(FIX, WIND_PORT, own("VDM"), own("VDO")), sailing)
        assertEquals("5,0 kn · viento 12,1 kn a 45° babor", notice.title)
        assertEquals("Salida: 1 h 02 min · 5,3 mn · Mayor y Génova 1", notice.text)
        listOf("Viento real est.: ", "Rumbo: 090°", notice.text, "AIS: escuchó 1 en 10 min · emitió hace 0 s")
            .forEach { assertTrue("$it en ${notice.details}", it in notice.details) }
    }

    @Test
    fun `un dato vencido no se muestra`() {
        val old = session(FIX, WIND_PORT).tick(8_000, 0.0)
        val notice = boatNotice(old, trip = null)
        assertEquals("Sin GPS · sin viento", notice.title)
        assertEquals("Sin salida en curso", notice.text)
        assertEquals("Sin salida en curso", notice.details)
    }

    @Test
    fun `sin conexion dice por que, y lo simulado va marcado`() {
        val cut = session().on(SourceEvent.Closed(CloseCause.REFUSED, 1_000), 1_000, RawLine(Instant.EPOCH, ""))
        assertEquals("Reintentando", boatNotice(cut, sailing).title)
        assertEquals("Último corte: conexión rechazada.", boatNotice(cut, sailing).text)
        assertEquals("Desconectado", boatNotice(BoatSession(), null).title)
        assertEquals("Salida: 0 s · 0,0 mn · a motor", boatNotice(BoatSession(), CurrentTrip(sailing.trip)).text)
        val assisted = sailing.copy(events = sailing.events + TripEvent.EngineChanged(1, Engine.OUTBOARD))
        assertTrue(boatNotice(BoatSession(), assisted).text, boatNotice(BoatSession(), assisted).text.endsWith("Mayor y Génova 1 + fuera de borda"))
        assertEquals("SIMULADO · 5,0 kn · viento 0,0 kn", boatNotice(session(FIX, calmLine, source = DataSource.SIMULATOR), null).title)
    }

    @Test
    fun `se ve con la pantalla bloqueada, no suena y se actualiza`() = runTest {
        val notification = BoatNotification(app, boat, trips)
        val first = notification.first()
        assertEquals(Notification.VISIBILITY_PUBLIC, first.visibility)
        assertTrue(first.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertTrue(first.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        val channel = notifications.getNotificationChannel(first.channelId)
        assertEquals("las de menos importancia se pueden esconder", NotificationManager.IMPORTANCE_DEFAULT, channel.importance)
        assertNull(channel.sound)
        val off = first.actions.single()
        assertEquals("Apagar", off.title)
        off.actionIntent.send()
        assertEquals("pregunta antes", TurnOffActivity::class.java.name, shadowOf(app).nextStartedActivity.component!!.className)
        assertFalse(channel.shouldVibrate())

        boat.session.value = session(FIX, WIND_PORT)
        backgroundScope.launch { notification.run() }
        runCurrent()
        fun shown(): Notification? = shadowOf(notifications).getNotification(BoatNotification.ID)
        assertEquals("5,0 kn · viento 12,1 kn a 45° babor", shown()!!.extras.getString(Notification.EXTRA_TITLE))
        assertTrue("Rumbo: 090°" in shown()!!.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)!!)
        assertNoAppResources(shown()!!)

        notifications.cancel(BoatNotification.ID) // corrida con el dedo
        boat.session.value = session(FIX)
        runCurrent()
        assertNull("a lo sumo una por segundo", shown())
        advanceTimeBy(1_001)
        assertEquals("vuelve", "5,0 kn · sin viento", shown()!!.extras.getString(Notification.EXTRA_TITLE))

        shadowOf(app.getSystemService(PowerManager::class.java)).turnScreenOn(false)
        advanceTimeBy(1_001)
        boat.session.value = session(WIND_PORT)
        advanceTimeBy(1_001)
        boat.session.value = session(FIX)
        advanceTimeBy(3_000)
        assertEquals("Sin GPS · viento 12,1 kn a 45° babor", shown()!!.extras.getString(Notification.EXTRA_TITLE))
        advanceTimeBy(2_100)
        assertEquals("5,0 kn · sin viento", shown()!!.extras.getString(Notification.EXTRA_TITLE))
    }

    /** Android la dibuja en otro proceso, que recién actualizada la app puede tener los recursos viejos. */
    @Suppress("DEPRECATION")
    private fun assertNoAppResources(notification: Notification) {
        assertEquals(Icon.TYPE_BITMAP, notification.smallIcon.type)
        assertEquals(listOf(null, null, null), listOf(notification.contentView, notification.bigContentView, notification.headsUpContentView))
    }

    private val calmLine = "WIMWV,45,R,0.0,M,A".let { "$$it*%02X".format(NmeaParser.checksum(it)) }
}

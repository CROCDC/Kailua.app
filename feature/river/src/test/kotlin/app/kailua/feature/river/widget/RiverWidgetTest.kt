package app.kailua.feature.river.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import app.kailua.core.domain.river.RiverReport
import app.kailua.core.domain.river.RiverState
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.river.WindReading
import app.kailua.core.domain.river.WindStation
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeRiverRepository
import app.kailua.core.testing.FakeSettingsRepository
import app.kailua.core.ui.kailuaColors
import app.kailua.feature.river.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAppWidgetManager
import org.robolectric.shadows.ShadowContextImpl
import java.time.Instant
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
class RiverWidgetTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = AppWidgetManager.getInstance(context)
    private val launcher = shadowOf(manager)
    private val provider = ComponentName(context, RiverWidgetProvider::class.java)
    private val river = FakeRiverRepository()
    private val settings = FakeSettingsRepository()
    private val log = FakeAppLog()

    /** Las 13 en Buenos Aires. */
    private val now = Instant.parse("2026-12-30T16:00:00Z").toEpochMilli()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val windy = RiverReport(
        wind = mapOf(
            WindStation.SAN_FERNANDO to WindReading(now - 5 * 60_000L, 20.0, 32.0, 200.0),
            WindStation.COLONIA to WindReading(now - 5 * 60_000L, 4.0, null, null),
        ),
    )

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Argentina/Buenos_Aires"))
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    /** @param processAgeMs lo que lleva andando la app. Por defecto, un rato: ya estaba abierta. */
    private fun widget(settings: SettingsRepository = this.settings, downloadMs: Long = 5_000, processAgeMs: Long = 60_000) =
        RiverWidget(context, river, settings, WidgetViews(context), log, { now }, scope, settleMs = 10, downloadMs = downloadMs, processAgeMs = { processAgeMs })

    /** Como si alguien lo pusiera en la pantalla de inicio. */
    private fun place(id: Int = 7) = id.also { launcher.bindAppWidgetId(it, provider) }

    private fun text(id: Int, view: Int): TextView? = launcher.getViewFor(id)?.findViewById(view)
    private fun said(id: Int, view: Int): String? = text(id, view)?.text?.toString()

    private fun await(what: String, condition: () -> Boolean) {
        val until = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < until) { "No pasó: $what" }
            Thread.sleep(10)
        }
    }

    @Test
    fun `se ofrece si el equipo deja agregarlo y todavia no hay ninguno`() {
        assertFalse("este equipo no deja", widget().canAdd.value)
        launcher.setRequestPinAppWidgetSupported(true)
        val widget = widget()
        assertTrue(widget.canAdd.value)
        place()
        widget.check()
        assertFalse("ya hay uno", widget.canAdd.value)
    }

    @Test
    fun `agregarlo se lo pide al equipo, con el dibujo de ahora`() = runBlocking {
        launcher.setRequestPinAppWidgetSupported(true)
        val widget = widget()
        widget.add()
        assertEquals("el dibujo se hace con lo guardado", 1, river.loads)
        assertEquals("y el equipo lo pone", 1, manager.getAppWidgetIds(provider).size)
        assertEquals("pedirlo no baja nada", 0, river.refreshes)
        widget.check()
        assertFalse(widget.canAdd.value)
    }

    @Test
    fun `cuando Android avisa, primero va lo guardado y despues lo nuevo`() = runBlocking {
        val id = place()
        var whileDownloading: String? = null
        river.onRefresh = {
            whileDownloading = said(id, R.id.river_widget_wind_from)
            river.state.value = RiverState(windy, updatedMs = now)
        }
        widget().update()
        assertEquals(1, river.loads)
        assertEquals("antes de bajar ya estaba dibujado", "sin medición", whileDownloading)
        assertEquals("San Fernando", said(id, R.id.river_widget_place))
        assertEquals("la hora de la cuenta", "13:00", said(id, R.id.river_widget_time))
        assertEquals("20 kn", said(id, R.id.river_widget_knots))
        assertEquals("del S, 200°", said(id, R.id.river_widget_wind_from))
        assertEquals("racha 32", said(id, R.id.river_widget_gust))
        assertEquals("Sin mediciones: es solo la luna", said(id, R.id.river_widget_notice))
    }

    @Test
    fun `lo recien bajado no se vuelve a pedir, y se dibujan todos los que haya`() = runBlocking {
        val ids = listOf(place(7), place(8))
        river.state.value = RiverState(windy, updatedMs = now - 9 * 60_000L)
        widget().update()
        assertEquals(0, river.refreshes)
        assertEquals(listOf("20 kn", "20 kn"), ids.map { said(it, R.id.river_widget_knots) })
    }

    @Test
    fun `sin ninguno puesto no lee ni baja nada`() = runBlocking {
        val widget = widget()
        widget.update()
        withTimeoutOrNull(200) { widget.run() }
        assertEquals(0, river.loads)
        assertEquals(0, river.refreshes)
    }

    @Test
    fun `una descarga lenta no hace esperar a Android, y se dibuja cuando llega`() = runBlocking {
        val id = place()
        val arrives = CompletableDeferred<Unit>()
        river.onRefresh = {
            arrives.await()
            river.state.value = RiverState(windy, updatedMs = now)
        }
        val widget = widget(downloadMs = 50)
        widget.start()
        val told = CompletableDeferred<Unit>()
        widget.tick { told.complete(Unit) }
        withTimeout(5_000) { told.await() }
        assertEquals("con lo guardado", "sin medición", said(id, R.id.river_widget_wind_from))
        arrives.complete(Unit)
        await("lo que llegó tarde") { said(id, R.id.river_widget_wind_from) == "del S, 200°" }
    }

    @Test
    fun `mientras la app vive, lo que cambia en Rio se ve en el widget`() {
        val id = place()
        river.state.value = RiverState(windy, updatedMs = now)
        widget().start()
        await("el primer dibujo") { said(id, R.id.river_widget_knots) == "20 kn" }

        runBlocking { settings.setTideStation(TideStation.COLONIA) }
        await("el lugar elegido") { said(id, R.id.river_widget_place) == "Colonia" }
        await("y su viento") { said(id, R.id.river_widget_wind_from) == "variable" }

        runBlocking { settings.setNight(true) }
        val red = kailuaColors(night = true).onSurface.toArgb()
        await("el tema de noche") { text(id, R.id.river_widget_level)?.currentTextColor == red }

        river.state.value = RiverState(RiverReport(), updatedMs = now)
        await("lo que se baja") { said(id, R.id.river_widget_wind_from) == "sin medición" }
        assertEquals("nada de eso pide internet", 0, river.refreshes)
    }

    @Test
    fun `si algo falla se anota, y a Android se le avisa igual`() = runBlocking {
        place()
        val broken = object : SettingsRepository by settings {
            override val settings: Flow<Settings> = flow { throw IllegalStateException("ajustes rotos") }
        }
        val widget = widget(settings = broken)
        val told = CompletableDeferred<Unit>()
        widget.tick { told.complete(Unit) }
        withTimeout(5_000) { told.await() }
        assertEquals(listOf("ERROR Falló el widget del río: java.lang.IllegalStateException: ajustes rotos"), log.entries.toList())

        widget.add()
        assertEquals("agregarlo tampoco puede cerrar la app", 2, log.entries.size)
        widget.start()
        await("y lo que cambia en Río, tampoco") { log.entries.size >= 3 }
    }

    @Test
    fun `si la app se cierra en medio de una descarga, a Android se le avisa igual`() = runBlocking {
        place()
        val downloading = CompletableDeferred<Unit>()
        river.onRefresh = {
            downloading.complete(Unit)
            awaitCancellation()
        }
        val told = CompletableDeferred<Unit>()
        widget().tick { told.complete(Unit) }
        withTimeout(5_000) { downloading.await() }
        scope.cancel()
        withTimeout(5_000) { told.await() }
        assertEquals("cortar no es una falla", emptyList<String>(), log.entries.toList())
    }

    @Test
    fun `si Android arranco la app para dibujarlo, queda dicho en el registro`() = runBlocking {
        place()
        val told = CompletableDeferred<Unit>()
        widget(processAgeMs = 800).tick { told.complete(Unit) }
        withTimeout(5_000) { told.await() }
        assertEquals(listOf("Android la arrancó para dibujar el widget del río"), log.entries.toList())
    }

    @Test
    @Config(shadows = [LockedAppWidgetManager::class])
    fun `si el equipo no contesta por los widgets, la app arranca igual y no lo ofrece`() = runBlocking {
        val failure = "ERROR Falló el widget del río: java.lang.IllegalStateException: User 0 must be unlocked for widgets to be available"
        val widget = widget()
        assertFalse(widget.canAdd.value)
        assertEquals(listOf(failure), log.entries.toList())
        val told = CompletableDeferred<Unit>()
        widget.tick { told.complete(Unit) }
        withTimeout(5_000) { told.await() }
        assertEquals("cada vez que falla queda anotado, y nada más", setOf(failure), log.entries.toSet())
        assertEquals("y no intenta dibujar nada", 0, river.loads)
    }

    @Test
    fun `en un equipo sin widgets no se ofrece ni se rompe`() = runBlocking {
        Shadow.extract<ShadowContextImpl>(context.baseContext).removeSystemService(Context.APPWIDGET_SERVICE)
        val widget = widget()
        assertFalse(widget.canAdd.value)
        widget.add()
        widget.update()
        assertEquals(0, river.refreshes)
        assertEquals(emptyList<String>(), log.entries.toList())
    }
}

/** Android, con el equipo recién prendido y todavía bloqueado: los widgets no están, y preguntar por ellos falla. */
@Implements(AppWidgetManager::class)
class LockedAppWidgetManager : ShadowAppWidgetManager() {

    @Implementation
    override fun isRequestPinAppWidgetSupported(): Boolean = true

    @Implementation
    override fun getAppWidgetIds(provider: ComponentName): IntArray = throw IllegalStateException("User 0 must be unlocked for widgets to be available")
}

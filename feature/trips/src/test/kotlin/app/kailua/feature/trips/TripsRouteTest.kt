package app.kailua.feature.trips

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.EngineUse
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Rig
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.Trip
import app.kailua.core.domain.trips.TripAdvice
import app.kailua.core.domain.trips.TripCorrection
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripGuide
import app.kailua.core.domain.trips.TripRecord
import app.kailua.core.domain.trips.TripSummary
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakeChartWatch
import app.kailua.core.testing.FakeSettingsRepository
import app.kailua.core.testing.FakeTripRepository
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h2000dp")
class TripsRouteTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val boat = FakeBoatRepository()
    private val settings = FakeSettingsRepository()
    private val trips = FakeTripRepository()
    private val guide = TripGuide(boat, trips, FakeChartWatch(), FakeAppLog())
    private val nowMs = System.currentTimeMillis()

    private fun start() {
        val viewModel = TripsViewModel(boat, settings, trips, guide)
        compose.setContent { KailuaTheme(night = false) { TripsRoute(viewModel) } }
    }

    /** Lo de la salida que va al pie de los instrumentos. */
    private fun startControls(roomy: Boolean = true) {
        val viewModel = TripsViewModel(boat, settings, trips, guide)
        compose.setContent { KailuaTheme(night = false) { Scrolling { TripControlsRoute(roomy, viewModel = viewModel) } } }
    }

    /** Como en la pantalla de los instrumentos, pero con lugar de sobra: así `tap` puede buscar. */
    @Composable
    private fun Scrolling(content: @Composable () -> Unit) = Column(Modifier.verticalScroll(rememberScrollState())) { content() }

    /** En la flecha: en el medio de la tarjeta puede haber un botón. */
    private fun open() = compose.onAllNodesWithContentDescription("Ver", useUnmergedTree = true)[0].performScrollTo().performClick()

    private fun back() = compose.onNodeWithContentDescription("Volver").performClick()

    private fun tap(text: String) = compose.onNodeWithText(text).let { node ->
        // Guardar y Cancelar están siempre a la vista, afuera de lo que se desplaza.
        if (runCatching { node.performScrollTo() }.isFailure) node.assertIsDisplayed()
        node.performClick()
    }

    /** Una opción que se llama igual en otra tira: «50 %» puede ser de la mayor, de la de proa o del motor. */
    private fun pick(description: String) = compose.onNodeWithContentDescription(description).performScrollTo().performClick()

    private fun waitForText(text: String) = compose.waitUntil(5_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun sailing(vararg events: TripEvent, lastMs: Long = nowMs, source: DataSource = DataSource.LIVE) {
        trips.current.value = CurrentTrip(Trip(1, nowMs - 3_720_000, null, source), events.toList(), 5.34, Sample(lastMs, sogKnots = 5.0))
    }

    /** Diez minutos a motor, cinco a vela, un hueco, y cinco más a vela. */
    private fun record(id: Long = 7): TripRecord {
        val sails = Sails(Mainsail.FULL, "Génova 1")
        // Siempre en el segundo 30: el momento se elige por minuto, y según el segundo de ahora el borde caía en otro.
        val startMs = (nowMs - 7_200_000).wholeMinute() + 30_000
        fun sample(second: Int) = Sample(
            startMs + second * 1000L, GeoPoint(-34.675 + second * 0.00001, -57.92), 5.0, 0.0, 40.0, 14.0,
        )
        return TripRecord(
            Trip(id, startMs, startMs + 1_500_000, DataSource.LIVE),
            ((0..900) + (1200..1500)).map(::sample),
            listOf(
                TripEvent.SailsChanged(startMs + 600_000, sails),
                TripEvent.EngineChanged(startMs + 600_000, null),
                TripEvent.Note(startMs + 700_000, "delfines"),
            ),
        )
    }

    @Test
    fun `sin salidas hay un solo boton`() {
        start()
        waitForText("Acá quedan tus salidas")
        compose.onAllNodesWithText("Seguir la que terminó recién").assertCountEquals(0)
        tap("Empezar salida")
        compose.waitForIdle()
        assertEquals(listOf("empezar"), trips.calls)
    }

    @Test
    fun `navegando tambien se empieza con un toque`() {
        startControls(roomy = false)
        waitForText("Empezar salida")
        tap("Empezar salida")
        compose.waitForIdle()
        assertEquals(listOf("empezar"), trips.calls)
    }

    @Test
    fun `navegando, cada cosa se marca con un toque`() {
        sailing(TripEvent.SailsChanged(0, Sails(Mainsail.FULL)), TripEvent.EngineChanged(0, null))
        startControls()
        waitForText("En salida · 1 h 02 min · 5,3 mn")
        compose.onNodeWithText("Mayor entera").assertIsSelected()
        compose.onNodeWithText("A vela").assertIsSelected()
        tap("Mayor entera") // ya está
        tap("A vela")
        pick("Mayor al 75 %")
        tap("Génova 2")
        tap("Sin proa")
        tap("A motor")
        tap("Fuera de borda")
        tap("Terminar")
        compose.waitForIdle()
        assertEquals(listOf("Mayor al 75 %", "Mayor y Génova 2", "motor", "fuera de borda", "terminar"), trips.calls)
        compose.onAllNodesWithText("Sin grabar", substring = true).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w1000dp-h700dp")
    fun `en la tablet acostada entra todo en una fila`() {
        sailing(TripEvent.EngineChanged(0, null))
        startControls()
        waitForText("En salida")
        tap("A motor")
        pick("Mayor al 75 %")
        tap("Spinnaker")
        tap("Anotar")
        compose.waitForIdle()
        assertEquals(listOf("motor", "Mayor al 75 %", "Spinnaker"), trips.calls)
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
    }

    @Test
    fun `cuanto va de la de proa se marca con un toque, sin tocar lo demas`() {
        sailing(TripEvent.SailsChanged(0, Sails(Mainsail.FURLED_50, "Génova 1", 75)), TripEvent.EngineChanged(0, null))
        startControls()
        waitForText("En salida")
        compose.onNodeWithContentDescription("Mayor al 50 %").assertIsSelected()
        compose.onNodeWithContentDescription("Génova 1 al 75 %").assertIsSelected()
        pick("Génova 1 al 50 %")
        pick("Génova 1 entera")
        tap("Génova 2") // otra se abre entera
        tap("Sin proa")
        compose.waitForIdle()
        assertEquals(
            listOf("Mayor al 50 % y Génova 1 al 50 %", "Mayor al 50 % y Génova 1", "Mayor al 50 % y Génova 2", "Mayor al 50 %"),
            trips.calls,
        )
    }

    @Test
    fun `sin vela de proa no hay nada que enrollar`() {
        sailing(TripEvent.SailsChanged(0, Sails(Mainsail.FULL)), TripEvent.EngineChanged(0, null))
        startControls()
        waitForText("En salida")
        compose.onAllNodesWithText("Entera").assertCountEquals(0)
    }

    @Test
    fun `cuanto iba enrollada se corrige despues`() {
        val record = openRecord()
        tap("Mayor y Génova 1")
        waitForText("Corregir el cambio")
        pick("Génova 1 al 50 %")
        tap("Guardar")
        waitForText("Mayor y Génova 1 al 50")
        assertEquals(
            TripEvent.SailsChanged(record.trip.startedMs + 600_000, Sails(Mainsail.FULL, "Génova 1", 50)),
            events().filterIsInstance<TripEvent.SailsChanged>().single(),
        )
    }

    @Test
    fun `las velas son las de los ajustes, y la que va izada no desaparece`() {
        settings.settings.value = settings.settings.value.copy(headsails = listOf("Tormentín"))
        sailing(TripEvent.SailsChanged(0, Sails(headsail = "Génova 1")))
        startControls()
        waitForText("Tormentín")
        compose.onNodeWithText("Génova 1").assertIsSelected()
        compose.onAllNodesWithText("Spinnaker").assertCountEquals(0)
        compose.onNodeWithText("A motor").assertIsSelected()
        tap("A vela")
        compose.waitForIdle()
        assertEquals(listOf("sin motor"), trips.calls)
    }

    @Test
    fun `anota, y si no llegan datos lo dice`() {
        sailing(lastMs = nowMs - 125_000, source = DataSource.SIMULATOR)
        startControls()
        waitForText("Hace 2 min que no llegan datos")
        compose.onNodeWithText("Sin grabar").assertIsDisplayed()
        compose.onNodeWithText("Salida simulada", substring = true).assertIsDisplayed()
        tap("Anotar")
        compose.onNodeWithText("Guardar").assertIsNotEnabled()
        compose.onNodeWithText("Cancelar").performClick()
        tap("Anotar")
        compose.onNode(hasSetTextAction()).performTextReplacement(" delfines ")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        assertEquals(listOf("nota delfines"), trips.calls)
        compose.onNodeWithText("Anotar").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `en el telefono el motor esta a un toque, y las velas en una hoja que se abre con otro`() {
        sailing(TripEvent.SailsChanged(0, Sails(Mainsail.FULL, "Génova 1")), TripEvent.EngineChanged(0, null), source = DataSource.SIMULATOR)
        startControls(roomy = false)
        waitForText("Mayor y Génova 1")
        compose.onNodeWithText("1 h 02 min · 5,3 mn", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("A vela").assertIsSelected()
        compose.onAllNodesWithContentDescription("Mayor al 50 %").assertCountEquals(0)
        tap("A motor")
        compose.onNodeWithContentDescription("Cambiar las velas").performClick()
        waitForText("Velas")
        compose.onNodeWithText("Salida simulada", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Mayor entera").assertIsSelected()
        pick("Mayor al 50 %")
        tap("Spinnaker")
        tap("Anotar")
        compose.onNode(hasSetTextAction()).performTextReplacement("rizo")
        compose.onNodeWithText("Guardar").performClick()
        compose.onNodeWithContentDescription("Cerrar las velas").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription("Mayor al 50 %").assertCountEquals(0)
        assertEquals(listOf("motor", "Mayor al 50 % y Génova 1", "Mayor y Spinnaker", "nota rizo"), trips.calls)

        compose.onNodeWithContentDescription("Cambiar las velas").performClick()
        waitForText("Terminar salida")
        tap("Terminar salida")
        compose.waitForIdle()
        assertEquals("terminar", trips.calls.last())
        compose.onAllNodesWithText("Terminar salida").assertCountEquals(0)
    }

    @Test
    fun `sin velas lo dice`() {
        sailing()
        startControls(roomy = false)
        waitForText("Sin velas")
        compose.onNodeWithText("A motor").assertIsSelected()
    }

    @Test
    fun `la sugerencia se contesta con un toque, este donde este`() {
        val asked = mutableListOf<Any>()
        var navigating by mutableStateOf(false)
        val actions = TripsActions(accept = asked::add, reject = { asked += "no $it" })
        compose.setContent {
            KailuaTheme(night = false) {
                if (navigating) Scrolling { TripControls(TripsState(), TripAdvice.STARTED, roomy = false, actions) } else TripsScreen(TripsState(), TripAdvice.FINISH, actions)
            }
        }
        compose.onNodeWithText("Volviste a donde empezó la salida. ¿La terminamos?").assertIsDisplayed()
        tap("Terminar")
        tap("No")
        navigating = true
        compose.onNodeWithText("Saliste: la salida empezó sola.").assertIsDisplayed()
        compose.onAllNodesWithText("Empezar salida").assertCountEquals(0)
        tap("Bien")
        tap("Descartarla")
        assertEquals(listOf(TripAdvice.FINISH, "no FINISH", TripAdvice.STARTED, "no STARTED"), asked)
    }

    @Test
    fun `si parece que va con motor, dice con cual`() {
        val asked = mutableListOf<Any>()
        val actions = TripsActions(accept = asked::add, acceptOther = { asked += "otro $it" }, reject = { asked += "no $it" })
        compose.setContent { TripControls(TripsState(), TripAdvice.ENGINE, roomy = false, actions) }
        listOf("El interno", "Fuera de borda", "No").forEach { compose.onNodeWithText(it).performClick() }
        assertEquals(listOf(TripAdvice.ENGINE, "otro ENGINE", "no ENGINE"), asked)
    }

    /** Las velas siguen marcadas, y el detalle lo cuenta aparte de la vela. */
    @Test
    @Config(qualifiers = "w420dp-h900dp")
    fun `vela y fuera de borda`() {
        sailing(TripEvent.SailsChanged(0, Sails(Mainsail.FULL)), TripEvent.EngineChanged(0, Engine.OUTBOARD))
        val startMs = trips.current.value!!.trip.startedMs
        trips.records[1] = TripRecord(
            trips.current.value!!.trip,
            List(1201) { Sample(startMs + it * 1_000L, sogKnots = 5.0) },
            listOf(TripEvent.EngineChanged(startMs, Engine.OUTBOARD), TripEvent.SailsChanged(startMs + 300_000, Sails(Mainsail.FULL))),
        )
        start()
        waitForText("Fuera de borda")
        compose.onNodeWithText("Fuera de borda").assertIsSelected()
        compose.onNodeWithText("Mayor", useUnmergedTree = true).assertExists()
        open()
        waitForText("Vela + fuera de borda")
        compose.onNode(hasText("Vela + fuera de borda") and hasText("15 min")).assertExists()
        compose.onNode(hasText("Fuera de borda") and hasText("5 min")).assertExists()
        compose.onNodeWithText("Con fuera de borda").assertExists()
        compose.onNodeWithText("Mayor + fuera de borda").assertExists()
    }

    @Test
    fun `la que termino recien se puede seguir, y una vieja no`() {
        trips.finished.value = listOf(TripSummary(Trip(2, nowMs - 600_000, nowMs - 60_000, DataSource.LIVE), miles = 1.2, sailingMs = 300_000))
        start()
        waitForText("1,2 mn")
        compose.onNode(hasText("Duración") and hasText("9 min")).assertExists()
        compose.onNode(hasText("A vela") and hasText("5 min")).assertExists()
        compose.onAllNodesWithText("SIMULADA").assertCountEquals(0)
        tap("Seguir la que terminó recién")
        compose.waitForIdle()
        assertEquals(listOf("seguir"), trips.calls)
        trips.finished.value = listOf(TripSummary(Trip(2, 0, 45_000, DataSource.SIMULATOR)))
        waitForText("SIMULADA")
        compose.onNode(hasText("Duración") and hasText("45 s")).assertExists()
        compose.onAllNodesWithText("Seguir la que terminó recién").assertCountEquals(0)
    }

    @Test
    fun `navegando tambien se puede seguir la que termino recien`() {
        trips.finished.value = listOf(TripSummary(Trip(2, nowMs - 600_000, nowMs - 60_000, DataSource.LIVE)))
        startControls()
        waitForText("Seguir la que terminó recién")
        tap("Seguir la que terminó recién")
        compose.waitForIdle()
        assertEquals(listOf("seguir"), trips.calls)
    }

    @Test
    fun `el detalle de una salida`() {
        val record = record()
        trips.records[7] = record
        trips.finished.value = listOf(TripSummary(record.trip, miles = 2.0))
        start()
        waitForText("2,0 mn")
        open()
        waitForText("Lo que pasó")
        compose.onNodeWithText("Sin datos del AIS en esta salida.").assertExists()
        compose.onNodeWithContentDescription("Traza, el norte arriba").assertIsDisplayed()
        listOf("A motor" to "10 min", "A vela" to "10 min", "Sin datos" to "5 min", "Duración" to "25 min").forEach { (label, value) ->
            compose.onNode(hasText(label) and hasText(value)).assertExists()
        }
        compose.onNodeWithText("Viento real").assertExists()
        compose.onNode(hasText("A motor") and hasText("10 min · 0,8 mn · 5,0 kn")).assertExists()
        compose.onNode(hasText("Mayor y Génova 1") and hasText("15 min", substring = true)).assertExists()
        compose.onNodeWithText("«delfines»", substring = true).assertExists()
        assertEquals(2, compose.onAllNodesWithText("a 58° estribor", substring = true).fetchSemanticsNodes().size)

        tap("PDF")
        compose.waitForIdle()
        @Suppress("DEPRECATION")
        val send = shadowOf(compose.activity).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("application/pdf", send.type)
        @Suppress("DEPRECATION")
        assertEquals("content://salidas/7.PDF", send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM).toString())
        waitForText("Guardado en Descargas: 7.PDF")
        tap("Para una IA")
        waitForText("Guardado en Descargas: 7.TEXT")
        trips.fails = true
        tap("PDF")
        waitForText("No se pudo armar el archivo")
        trips.fails = false
        tap("Para una IA")
        compose.waitForIdle()
        compose.onAllNodesWithText("No se pudo", substring = true).assertCountEquals(0)

        tap("Borrar la salida")
        compose.onNodeWithText("Cancelar").performClick()
        back()
        waitForText("Empezar salida")
        // Toda la tarjeta abre la salida, no solo la flecha.
        compose.onNodeWithText("Distancia", useUnmergedTree = true).performTouchInput { click() }
        waitForText("Borrar la salida")
        tap("Borrar la salida")
        compose.onNodeWithText("Borrarla").performClick()
        compose.waitForIdle()
        assertEquals(listOf("borrar 7"), trips.calls)
        waitForText("Empezar salida")
    }

    @Test
    fun `el detalle dice como anduvo el AIS`() {
        fun sailed(id: Long, sentAt: Set<Int>) {
            val record = record(id)
            trips.records[id] = record.copy(
                samples = List(601) {
                    Sample(record.trip.startedMs + it * 1_000L, aisHeard = 4, aisSent = GeoPoint(-34.6, -57.9).takeIf { _ -> it in sentAt })
                },
            )
            trips.finished.value = listOf(TripSummary(record.trip, miles = 2.0))
        }
        sailed(7, sentAt = setOf(60, 360))
        start()
        waitForText("2,0 mn")
        open()
        waitForText("Emisiones propias")
        compose.onNode(hasText("Barcos a la vez") and hasText("hasta 4")).assertExists()
        compose.onNode(hasText("Emisiones propias") and hasText("2")).assertExists()
        compose.onNode(hasText("Última emisión")).assertExists()
        compose.onNode(hasText("Más tiempo sin emitir") and hasText("5 min, desde las", substring = true)).assertExists()
        back()
        sailed(8, sentAt = emptySet())
        waitForText("Distancia")
        open()
        waitForText("No emitió, o el multiplexor no pasa las emisiones propias.")
        compose.onAllNodesWithText("Última emisión").assertCountEquals(0)
    }

    @Test
    fun `desde la lista se exporta y se borra cada salida, sin entrar`() {
        trips.finished.value = listOf(7L, 8L).map { TripSummary(Trip(it, nowMs - 7_200_000, nowMs - 3_600_000, DataSource.LIVE)) }
        start()
        waitForText("Distancia")
        compose.onAllNodesWithText("PDF")[1].performClick()
        waitForText("Guardado en Descargas: 8.PDF")
        assertEquals(Intent.ACTION_CHOOSER, shadowOf(compose.activity).nextStartedActivity.action)
        assertNull("una sola vez", shadowOf(compose.activity).nextStartedActivity)
        compose.onAllNodesWithText("Borrar")[0].performClick()
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(0, trips.calls.size)
        compose.onAllNodesWithText("Borrar")[0].performClick()
        compose.onNodeWithText("Borrarla").performClick()
        compose.waitForIdle()
        assertEquals(listOf("borrar 7"), trips.calls)
        compose.onAllNodesWithText("¿Borrar esta salida?").assertCountEquals(0)
    }

    @Test
    fun `la que esta en curso se termina, se mira, se exporta y se borra`() {
        sailing(lastMs = nowMs - 125_000, source = DataSource.SIMULATOR)
        trips.records[1] = record(1).let { it.copy(trip = it.trip.copy(endedMs = null)) }
        start()
        waitForText("En curso")
        compose.onNode(hasText("Duración") and hasText("1 h 02")).assertExists()
        compose.onNode(hasText("Distancia") and hasText("5,3 mn")).assertExists()
        // También desde acá se marca: con la pantalla dividida, en los instrumentos no entra.
        compose.onNodeWithText("A motor").assertIsSelected()
        tap("A vela")
        compose.onNodeWithContentDescription("Cambiar las velas").performClick()
        waitForText("Velas")
        tap("Mayor entera")
        compose.onNodeWithContentDescription("Cerrar las velas").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("SIMULADA").assertIsDisplayed()
        compose.onNodeWithText("Hace 2 min que no llegan datos", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("Empezar salida").assertCountEquals(0)
        tap("PDF")
        waitForText("Guardado en Descargas: 1.PDF")
        open()
        waitForText("Lo que pasó")
        compose.onNode(hasText("Duración") and hasText("25 min")).assertExists()
        // Todavía se marca navegando.
        compose.onAllNodesWithText("Agregar un cambio").assertCountEquals(0)
        compose.onNodeWithText("«delfines»").assertHasNoClickAction()
        back()
        waitForText("Terminar salida")
        tap("Terminar salida")
        tap("Borrar")
        compose.onNodeWithText("Borrarla").performClick()
        compose.waitForIdle()
        assertEquals(listOf("sin motor", "Mayor", "terminar", "borrar 1"), trips.calls)
    }

    // --- corregir ---

    /** Abre la de [record]: diez minutos a motor, y el resto a vela con una nota. */
    private fun openRecord(change: (TripRecord) -> TripRecord = { it }): TripRecord {
        val record = change(record())
        trips.records[7] = record
        trips.finished.value = listOf(TripSummary(record.trip))
        start()
        waitForText("Distancia")
        open()
        waitForText("Agregar un cambio")
        return record
    }

    private fun events() = trips.records[7]!!.events

    @Test
    fun `cual motor se prendio y a que potencia, con las velas que siguen puestas`() {
        val record = openRecord()
        val startMs = record.trip.startedMs
        tap("Agregar un cambio")
        waitForText("Tocá lo que cambió")
        compose.onNodeWithText("Guardar").assertIsNotEnabled()
        // Propone la mitad del rato más largo, y muestra lo que había.
        compose.onNodeWithText("Ninguno").assertIsSelected()
        compose.onNodeWithText("Mayor entera").assertIsSelected()
        compose.onNodeWithText("Génova 1").assertIsSelected()
        compose.onAllNodesWithText("Potencia").assertCountEquals(0)
        tap("Fuera de borda")
        compose.onNodeWithText("Sin marcar").assertIsSelected()
        pick("Potencia al 75 %")
        compose.onNodeWithText("El motor queda así hasta el final.").assertExists()
        tap("Guardar")
        waitForText("Mayor y Génova 1 + fuera de borda al 75")
        val added = events().filterIsInstance<TripEvent.EngineChanged>().last()
        assertEquals(EngineUse(Engine.OUTBOARD, 75), EngineUse(added.engine, added.powerPercent))
        assertEquals("en punto", 0, added.atMs % 60_000)
        assertTrue(added.atMs - startMs in 960_000..1_080_000)
        compose.onNode(hasText("Vela + fuera de borda") and hasText("min", substring = true)).assertExists()

        tap("Deshacer lo último")
        compose.waitUntil(5_000) { events() == record.events }
        waitForText("Agregar un cambio")
        compose.onAllNodesWithText("Deshacer lo último").assertCountEquals(0)
        assertEquals(listOf("corregir 7", "corregir 7"), trips.calls)
    }

    @Test
    fun `un cambio se toca y se corrige, con su hora`() {
        val record = openRecord()
        val changedMs = record.trip.startedMs + 600_000
        tap("Mayor y Génova 1")
        waitForText("Corregir el cambio")
        compose.onNodeWithText(hour(changedMs)).assertExists()
        compose.onNodeWithText("Queda así hasta el final.").assertExists()
        repeat(2) { tap("1 min antes") }
        tap("1 min después")
        compose.onNodeWithText(hour(changedMs - 60_000)).assertExists()
        pick("Mayor al 75 %")
        tap("Spinnaker")
        tap("Interno")
        pick("Potencia al 50 %")
        tap("Guardar")
        waitForText("Mayor al 75\u00A0% y Spinnaker + motor al 50")
        assertEquals(
            listOf(
                TripEvent.SailsChanged(changedMs - 60_000, Sails(Mainsail.FURLED_75, "Spinnaker")),
                TripEvent.EngineChanged(changedMs - 60_000, Engine.INBOARD, 50),
                record.events.last(),
            ),
            events(),
        )
    }

    @Test
    fun `como salio se corrige sin elegir la hora`() {
        val record = openRecord()
        tap("10 min · 0,8 mn · 5,0 kn")
        waitForText("Cómo saliste, ${hour(record.trip.startedMs)}")
        compose.onAllNodesWithText("1 min antes").assertCountEquals(0)
        compose.onAllNodesWithText("Sacar este cambio").assertCountEquals(0)
        compose.onNodeWithText("Interno").assertIsSelected()
        tap("Mayor entera")
        compose.onNodeWithText("Queda así hasta las ${hour(record.trip.startedMs + 600_000)}.").assertExists()
        tap("Guardar")
        waitForText("Mayor + motor")
        assertEquals(TripEvent.SailsChanged(record.trip.startedMs, Sails(Mainsail.FULL)), events().first())
    }

    @Test
    fun `lo que no fue se saca`() {
        openRecord()
        tap("Mayor y Génova 1")
        waitForText("Sacar este cambio")
        tap("Sacar este cambio")
        waitForText("Agregar un cambio")
        compose.waitUntil(5_000) { events().size == 1 }
        waitForText("25 min · ")
        compose.onAllNodesWithText("Mayor y Génova 1").assertCountEquals(0)
    }

    @Test
    fun `cancelar, volver y el boton de atras dejan todo como estaba`() {
        val record = openRecord()
        listOf<() -> Unit>(
            { tap("Cancelar") },
            { compose.onNodeWithContentDescription("Volver a la salida").performClick() },
            { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() } },
        ).forEach { leave ->
            tap("Agregar un cambio")
            waitForText("Tocá lo que cambió")
            tap("Spinnaker")
            leave()
            waitForText("Lo que pasó")
        }
        assertEquals(record.events, events())
        assertEquals(emptyList<String>(), trips.calls)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitForText("Empezar salida")
    }

    @Test
    fun `las notas se agregan, se corrigen y se borran`() {
        val startMs = openRecord().trip.startedMs
        tap("Agregar una nota")
        waitForText("Nota")
        compose.onNodeWithText("Guardar").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement(" toninas ")
        tap("Guardar")
        waitForText("«toninas»")
        tap("«delfines»")
        waitForText("Corregir la nota")
        compose.onNode(hasSetTextAction()).performTextReplacement("dos delfines")
        tap("1 min antes")
        tap("Guardar")
        waitForText("«dos delfines»")
        assertTrue(TripEvent.Note(startMs + 640_000, "dos delfines") in events())
        tap("«toninas»")
        waitForText("Borrar la nota")
        tap("Borrar la nota")
        compose.waitUntil(5_000) { events().filterIsInstance<TripEvent.Note>().map { it.text } == listOf("dos delfines") }
        waitForText("Deshacer lo último")
    }

    @Test
    fun `el momento se elige tocando o arrastrando sobre la velocidad`() {
        val startMs = openRecord().trip.startedMs
        tap("Agregar un cambio")
        waitForText("Tocá lo que cambió")
        val strip = compose.onNodeWithContentDescription("Velocidad en la salida", substring = true)
        fun chosen() = strip.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        strip.performTouchInput { click(percentOffset(0.2f, 0.5f)) } // de 25 minutos, el 5
        assertEquals(hour(startMs + 300_000), chosen())
        compose.onNodeWithText("Interno").assertIsSelected()
        strip.performTouchInput { swipe(percentOffset(0.2f, 0.5f), percentOffset(0.6f, 0.5f)) }
        assertEquals(hour(startMs + 900_000), chosen())
        compose.onNodeWithText("Ninguno").assertIsSelected()
        compose.onNodeWithText("5,0 kn").assertExists()
        strip.performTouchInput { click(percentOffset(0.7f, 0.5f)) }
        compose.onNodeWithText("Sin datos en ese momento").assertExists() // en el hueco
        strip.performTouchInput { click(centerRight) }
        compose.onNodeWithText("1 min después").assertIsNotEnabled()
        strip.performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        compose.onNodeWithText("1 min antes").assertIsNotEnabled()
    }

    @Test
    fun `dice hasta cuando vale lo corregido`() {
        val both = TripCorrection.Change(0, Sails(), EngineUse(null))
        fun text(sailsMs: Long?, engineMs: Long?, draft: TripCorrection.Change = both) = TripCorrection.Preview(Rig(), sailsMs, engineMs).text(draft)
        assertEquals("Queda así hasta las ${hour(nowMs)}.", text(nowMs, nowMs))
        assertEquals("El motor queda así hasta las ${hour(nowMs)}, y las velas hasta el final.", text(null, nowMs))
        assertEquals("Las velas quedan así hasta el final.", text(null, nowMs, both.copy(engine = null)))
    }

    @Test
    @Config(qualifiers = "w1100dp-h800dp")
    fun `en la tablet se corrige al lado de la lista`() {
        openRecord()
        tap("«delfines»")
        waitForText("Corregir la nota")
        compose.onNodeWithText("Empezar salida").assertIsDisplayed()
        compose.onNodeWithText("Guardar").assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitForText("Lo que pasó")
    }

    @Test
    fun `la potencia tambien se marca navegando, si hay un motor prendido`() {
        sailing(TripEvent.EngineChanged(0, Engine.OUTBOARD, 40))
        startControls()
        waitForText("Potencia")
        compose.onNodeWithText("40 %").assertIsSelected() // una que no está en la lista se ve igual
        pick("Potencia al 100 %")
        sailing(TripEvent.EngineChanged(0, null))
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Potencia").fetchSemanticsNodes().isEmpty() }
        assertEquals(listOf("fuera de borda al 100 %"), trips.calls)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `en el telefono la potencia esta en la hoja de las velas`() {
        sailing()
        startControls(roomy = false)
        waitForText("Sin velas")
        compose.onNodeWithContentDescription("Cambiar las velas").performClick()
        waitForText("Potencia del motor")
        pick("Potencia al 25 %")
        compose.waitForIdle()
        assertEquals(listOf("motor al 25 %"), trips.calls)
    }

    @Test
    fun `una salida sin datos no rompe, y atras vuelve`() {
        val empty = TripRecord(Trip(3, 0, 1000, DataSource.SIMULATOR), emptyList(), listOf(TripEvent.EngineChanged(0, Engine.INBOARD)))
        trips.records[3] = empty
        trips.finished.value = listOf(TripSummary(empty.trip))
        start()
        waitForText("SIMULADA")
        compose.onNodeWithText("SIMULADA", substring = true).performClick()
        waitForText("Sin posiciones: no hay traza.")
        compose.onNodeWithText("SIMULADA: no cuenta para tu barco.").assertExists()
        compose.onNodeWithText("Ninguno: hace falta", substring = true).assertExists()
        compose.onNode(hasText("A motor") and hasText("1 s · 0,0 mn")).assertExists()
        compose.onAllNodesWithText("Sin datos").assertCountEquals(0)
        // Y se puede corregir igual.
        tap("Agregar un cambio")
        waitForText("Sin datos en ese momento")
        tap("Ninguno")
        tap("Guardar")
        waitForText("Sin velas ni motor")
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitForText("Empezar salida")
    }

    @Test
    @Config(qualifiers = "w1100dp-h800dp")
    fun `en la tablet la lista queda a la vista y la salida se abre al lado`() {
        val record = record()
        trips.records[7] = record
        trips.finished.value = listOf(TripSummary(record.trip, miles = 2.0))
        start()
        waitForText("Tocá una salida para ver su traza y sus números.")
        open()
        waitForText("Lo que pasó")
        compose.onNodeWithText("Empezar salida").assertIsDisplayed()
        compose.onNodeWithContentDescription("Ver").assertIsSelected()
        compose.onAllNodesWithContentDescription("Volver").assertCountEquals(0) // no hay adónde: la lista sigue ahí
        compose.onNode(hasText("A motor") and hasText("10 min")).assertExists()
        tap("Borrar la salida")
        compose.onNodeWithText("Borrarla").performClick()
        compose.waitForIdle()
        assertEquals(listOf("borrar 7"), trips.calls)
        waitForText("Tocá una salida")
    }

    @Test
    fun `aceptar una sugerencia llega a la salida`() {
        val viewModel = TripsViewModel(boat, settings, trips, guide)
        viewModel.accept(TripAdvice.ENGINE)
        viewModel.acceptOther(TripAdvice.ENGINE)
        viewModel.accept(TripAdvice.FINISH)
        viewModel.reject(TripAdvice.STARTED)
        compose.waitForIdle()
        assertEquals(listOf("motor", "fuera de borda", "terminar"), trips.calls)
        assertTrue(viewModel.advice.value == null)
    }
}

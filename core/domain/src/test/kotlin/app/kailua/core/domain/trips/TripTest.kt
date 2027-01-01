package app.kailua.core.domain.trips

import app.kailua.core.domain.DataSource
import app.kailua.core.domain.normalize180
import app.kailua.core.domain.sim.BoatSimulator
import app.kailua.core.nmea.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val MAIN_AND_GENOA = Sails(Mainsail.FULL, "Génova 1")
private const val DELTA = 1e-6

class TripTest {

    private val underSail = listOf(TripEvent.SailsChanged(0, MAIN_AND_GENOA), TripEvent.EngineChanged(0, null))

    /** Una muestra por segundo, con el viento aparente ya resuelto. */
    private fun samples(seconds: Int, from: Int = 0, sog: (Int) -> Double = { 5.0 }, awa: (Int) -> Double = { 40.0 }) =
        (from until from + seconds).map { Sample(it * 1000L, SOMEWHERE, sog(it), 90.0, awa(it), 14.0) }

    private fun analysis(samples: List<Sample>, events: List<TripEvent> = underSail, alignment: Double = 0.0) =
        TripAnalysis(TripRecord(Trip(1, 0, samples.lastOrNull()?.atMs, DataSource.LIVE), samples, events), alignment)

    @Test
    fun `el angulo aparente sale con el anemometro alineado, sin pasarse de banda`() {
        val analysis = analysis(samples(2, awa = { 178.0 }) + Sample(2_000L), alignment = 5.0)
        assertEquals(-177.0, analysis.awaDeg(analysis.track.first())!!, DELTA)
        assertNull(analysis.awaDeg(analysis.track.last()))
    }

    // --- velas y motor ---

    @Test
    fun `el aparejo es el ultimo que se marco, y se sale a motor`() {
        assertEquals(Rig(Sails(), engine = Engine.INBOARD), emptyList<TripEvent>().rig)
        val rig = (underSail + TripEvent.Note(5, "delfines")).rig
        assertEquals(Rig(MAIN_AND_GENOA, engine = null), rig)
        assertTrue(rig.isSailing)
        assertFalse("con el motor prendido no es a vela", (rig + TripEvent.EngineChanged(9, Engine.INBOARD)).isSailing)
        assertFalse("con el fuera de borda tampoco", (rig + TripEvent.EngineChanged(9, Engine.OUTBOARD)).isSailing)
    }

    @Test
    fun `el aparejo en palabras dice cual motor, y si va con velas`() {
        assertEquals("Mayor y Génova 1", Rig(MAIN_AND_GENOA, engine = null).label)
        assertEquals("a motor", Rig().label)
        assertEquals("con fuera de borda", Rig(engine = Engine.OUTBOARD).label)
        assertEquals("Mayor y Génova 1 + motor", Rig(MAIN_AND_GENOA).label)
        assertEquals("Mayor y Génova 1 + fuera de borda", Rig(MAIN_AND_GENOA, Engine.OUTBOARD).label)
        assertEquals("a motor al 50 %", Rig(powerPercent = 50).label)
        assertEquals("Mayor y Génova 1 + fuera de borda al 75 %", Rig(MAIN_AND_GENOA, Engine.OUTBOARD, 75).label)
    }

    @Test
    fun `las velas en palabras`() {
        assertEquals("Mayor y Génova 1", MAIN_AND_GENOA.label)
        assertEquals("2 rizos", Sails(Mainsail.REEF_2).label)
        assertEquals("Spinnaker", Sails(headsail = "Spinnaker").label)
        assertEquals("Sin velas", Sails().label)
        assertEquals("Mayor al 75 % y Génova 1 al 50 %", Sails(Mainsail.FURLED_75, "Génova 1", 50).label)
        assertEquals("Génova 1 al 50 %", Sails(headsail = "Génova 1", headsailPercent = 50).label)
    }

    @Test
    fun `otra vela de proa se abre entera`() {
        val furled = Sails(Mainsail.FURLED_50, "Génova 1", 25)
        assertEquals(Sails(Mainsail.FURLED_50, "Génova 2"), furled.withHeadsail("Génova 2"))
        assertEquals(Sails(Mainsail.FURLED_50), furled.withHeadsail(null))
    }

    @Test
    fun `enrollar un poco parte el tramo, y cada uno dice cuanto iba`() {
        val half = MAIN_AND_GENOA.copy(headsailPercent = 50)
        val legs = analysis(samples(601), underSail + TripEvent.SailsChanged(300_000, half)).legs
        assertEquals(listOf(MAIN_AND_GENOA, half), legs.map { it.sails })
        assertEquals("y espera un minuto a que se acomode", 360_000, legs.last().fromMs)
    }

    // --- distancia ---

    @Test
    fun `un minuto de latitud es una milla`() {
        assertEquals(1.0, milesBetween(GeoPoint(-34.0, -58.0), GeoPoint(-34.0 - 1 / 60.0, -58.0)), 0.001)
        assertEquals(0.829, milesBetween(GeoPoint(-34.0, -58.0), GeoPoint(-34.0, -58.0 - 1 / 60.0)), 0.001)
        assertEquals(0.0, milesBetween(SOMEWHERE, SOMEWHERE), 0.0)
    }

    @Test
    fun `una hora a 5 nudos son 5 millas, y amarrado no suma`() {
        assertEquals(5.0, analysis(samples(3601)).summary.miles, 0.001)
        assertEquals(0.0, analysis(samples(3601, sog = { 0.2 })).summary.miles, 0.0)
    }

    @Test
    fun `en un hueco cuenta la linea recta`() {
        val before = Sample(0, GeoPoint(-34.0, -58.0), 5.0)
        val after = Sample(600_000, GeoPoint(-34.0 - 1 / 60.0, -58.0), 5.0)
        assertEquals(1.0, milesBetween(before, after), 0.001)
        assertEquals("sin posición no se inventa", 0.0, milesBetween(before, after.copy(position = null)), 0.0)
        assertEquals(0.0, milesBetween(before.copy(position = null), after), 0.0)
        assertEquals("un segundo sin SOG usa la posición", 1.0, milesBetween(before.copy(sogKnots = null), after.copy(atMs = 1000, sogKnots = null)), 0.001)
    }

    // --- resumen ---

    @Test
    fun `separa vela, motor y huecos`() {
        val events = listOf(TripEvent.SailsChanged(600_000, MAIN_AND_GENOA), TripEvent.EngineChanged(600_000, null))
        val summary = analysis(samples(1200) + samples(601, from = 1800), events).summary
        assertEquals(600_000, summary.engineMs)
        assertEquals(1_199_000, summary.sailingMs)
        assertEquals(601_000, summary.gapMs)
        assertEquals(2_400_000, summary.durationMs)
        assertEquals("vela, motor y hueco dan el total", summary.durationMs, summary.engineMs + summary.sailingMs + summary.gapMs)
    }

    @Test
    fun `el fuera de borda se cuenta aparte, y mas todavia si va con velas`() {
        val events = listOf(
            TripEvent.EngineChanged(100_000, Engine.OUTBOARD),
            TripEvent.SailsChanged(300_000, MAIN_AND_GENOA),
            TripEvent.EngineChanged(700_000, null),
        )
        val analysis = analysis(samples(800) + samples(101, from = 900), events)
        assertEquals(200_000, analysis.outboardMs)
        assertEquals(400_000, analysis.sailingWithOutboardMs)
        assertEquals("los dos son parte del motor", 700_000, analysis.summary.engineMs)
        assertEquals(199_000, analysis.summary.sailingMs)
        assertEquals(0, analysis(samples(300)).outboardMs)
    }

    @Test
    fun `un salto del GPS no es un record, y el viento deja afuera las puntas`() {
        val summary = analysis(samples(600, sog = { if (it == 300) 30.0 else 5.0 })).summary
        assertEquals(7.5, summary.maxSogKnots!!, 0.001)
        assertEquals(5.04, summary.averageSogKnots!!, 0.01)
        assertTrue(summary.minTwsKnots!! in 10.0..summary.maxTwsKnots!!)
    }

    @Test
    fun `una salida sin nada no inventa nada`() {
        val summary = analysis(emptyList()).summary
        assertEquals(TripSummary(Trip(1, 0, null, DataSource.LIVE)), summary)
        assertEquals(0, summary.durationMs)
        val onlyGps = analysis(samples(120).map { it.copy(awaDeg = null, awsKnots = null) }).summary
        assertNull(onlyGps.maxTwsKnots)
        assertEquals(5.0, onlyGps.maxSogKnots!!, DELTA)
        assertEquals(0, analysis(samples(120).map { it.copy(sogKnots = null) }).legs.size)
    }

    // --- tramos estables ---

    @Test
    fun `navegando parejo hay un tramo, pasado el minuto de acomodarse`() {
        val leg = analysis(samples(300)).legs.single()
        assertEquals(60_000, leg.fromMs)
        assertEquals(299_000, leg.toMs)
        assertEquals(239, leg.seconds)
        assertEquals(MAIN_AND_GENOA, leg.sails)
        assertEquals(5.0, leg.sogKnots, DELTA)
        // 14 kn aparentes a 40° andando a 5 kn.
        assertEquals(10.67, leg.twsKnots, 0.01)
        assertEquals(57.54, leg.twaDeg, 0.01)
        assertEquals(5.0 * cos(Math.toRadians(57.54)), leg.vmgKnots, 0.01)
        assertEquals(leg.toMs - leg.fromMs, analysis(samples(300)).summary.steadyMs)
    }

    @Test
    fun `la alineacion se aplica despues, sobre lo crudo`() {
        assertTrue(analysis(samples(300), alignment = 10.0).legs.single().twaDeg > 65)
    }

    @Test
    fun `sesenta segundos justos alcanzan y uno menos no`() {
        assertEquals(1, analysis(samples(121)).legs.size)
        assertEquals(0, analysis(samples(120)).legs.size)
    }

    @Test
    fun `a motor o sin velas no hay tramos`() {
        assertEquals(0, analysis(samples(300), listOf(TripEvent.SailsChanged(0, MAIN_AND_GENOA))).legs.size)
        assertEquals(0, analysis(samples(300), listOf(TripEvent.EngineChanged(0, null))).legs.size)
        val assisted = listOf(TripEvent.SailsChanged(0, MAIN_AND_GENOA), TripEvent.EngineChanged(0, Engine.OUTBOARD))
        assertEquals("vela y fuera de borda no es lo que rinde el barco", 0, analysis(samples(300), assisted).legs.size)
    }

    @Test
    fun `una virada parte el tramo y pide otro minuto`() {
        val legs = analysis(samples(600, awa = { if (it < 300) 40.0 else -40.0 })).legs
        assertEquals(2, legs.size)
        assertTrue(legs[0].twaDeg > 0 && legs[1].twaDeg < 0)
        // El promedio de 10 s demora unos segundos en cruzar.
        assertTrue("${legs[1].fromMs}", legs[1].fromMs in 360_000..370_000)
        assertTrue(legs[0].toMs < 310_000)
    }

    @Test
    fun `un cambio de velas y una apagada del motor tambien`() {
        val change = TripEvent.SailsChanged(300_000, Sails(Mainsail.REEF_1, "Génova 2"))
        assertEquals(listOf(60_000L, 360_000L), analysis(samples(600), underSail + change).legs.map { it.fromMs })
        val engine = listOf(TripEvent.EngineChanged(200_000, Engine.INBOARD), TripEvent.EngineChanged(300_000, null))
        assertEquals(listOf(60_000L, 360_000L), analysis(samples(600), underSail + engine).legs.map { it.fromMs })
    }

    @Test
    fun `despues de un hueco no se sabe que paso, y se vuelve a esperar`() {
        val legs = analysis(samples(200) + samples(200, from = 260)).legs
        assertEquals(listOf(60_000L to 199_000L, 320_000L to 459_000L), legs.map { it.fromMs to it.toMs })
    }

    @Test
    fun `si la velocidad cambia de a poco, cada tramo queda dentro de medio nudo`() {
        val analysis = analysis(samples(900, sog = { 4 + it / 300.0 }))
        assertTrue(analysis.legs.size >= 4)
        assertAllEven(analysis)
    }

    @Test
    fun `si no para de cambiar no hay ninguno`() {
        assertEquals(0, analysis(samples(900, sog = { 5 + 2 * sin(it / 15.0) })).legs.size)
    }

    @Test
    fun `una navegacion simulada de 4 horas cumple todas las condiciones, y se analiza rapido`() {
        val simulator = BoatSimulator(LocalDateTime.of(2026, 1, 1, 12, 0))
        val events = mutableListOf<TripEvent>(TripEvent.EngineChanged(0, null))
        val samples = List(4 * 3600) { second ->
            val now = simulator.next()
            val sails = Sails(Mainsail.FULL, now.sails.removePrefix("Mayor y "))
            if (events.rig.sails != sails) events += TripEvent.SailsChanged(second * 1000L, sails)
            Sample(second * 1000L, now.position, now.sogKnots, now.cogDeg, now.awaDeg, now.awsKnots)
        }
        val started = System.nanoTime()
        val analysis = analysis(samples, events)
        val tookMs = (System.nanoTime() - started) / 1_000_000
        assertTrue("$tookMs ms", tookMs < 3_000)
        assertTrue("${analysis.legs.size}", analysis.legs.size > 20)
        assertAllEven(analysis)
        val straight = samples.zipWithNext { a, b -> milesBetween(a.position!!, b.position!!) }.sum()
        assertEquals(straight, analysis.summary.miles, straight * 0.01)
    }

    /** La definición, comprobada punto por punto. */
    private fun assertAllEven(analysis: TripAnalysis) {
        analysis.legs.zipWithNext { a, b -> assertTrue("no se pisan", a.toMs < b.fromMs) }
        for (leg in analysis.legs) {
            val points = analysis.track.filter { it.sample.atMs in leg.fromMs..leg.toMs }
            assertTrue(leg.toMs - leg.fromMs >= 60_000)
            assertTrue(points.maxOf { it.sogKnots!! } - points.minOf { it.sogKnots!! } < 0.5)
            val reference = points.first().trueWind!!.angleDeg!!
            val angles = points.map { normalize180(it.trueWind!!.angleDeg!! - reference) }
            assertTrue(angles.max() - angles.min() < 10)
            assertTrue(points.all { it.rig.isSailing && it.rig.sails == leg.sails })
            assertTrue(abs(leg.twaDeg) <= 180)
        }
    }

    private companion object {
        val SOMEWHERE = GeoPoint(-34.675, -57.92)
    }
}

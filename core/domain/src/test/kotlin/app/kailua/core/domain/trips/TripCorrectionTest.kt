package app.kailua.core.domain.trips

import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trueWind
import app.kailua.core.domain.trips.TripCorrection.Change
import app.kailua.core.domain.trips.TripCorrection.Note
import app.kailua.core.domain.trips.TripCorrection.RemoveChange
import app.kailua.core.domain.trips.TripCorrection.RemoveNote
import app.kailua.core.domain.trips.TripCorrection.Undo
import app.kailua.core.domain.trips.TripEvent.EngineChanged
import app.kailua.core.domain.trips.TripEvent.SailsChanged
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Las horas de estos tests van en minutos desde que salió. */
class TripCorrectionTest {

    private val full = Sails(Mainsail.FULL, "Génova 1")
    private val reefed = Sails(Mainsail.REEF_1, "Génova 1")
    private val startMs = 1_000_000_000L
    private val trip = Trip(1, startMs, at(120), DataSource.LIVE)

    private fun at(minute: Int, second: Int = 0) = startMs + minute * 60_000L + second * 1_000L
    private fun sails(minute: Int, sails: Sails, second: Int = 0) = SailsChanged(at(minute, second), sails)
    private fun engine(minute: Int, engine: Engine?, power: Int? = null, second: Int = 0) = EngineChanged(at(minute, second), engine, power)
    private fun List<TripEvent>.corrected(correction: TripCorrection) = correction.applyTo(trip, this)

    private fun analysis(events: List<TripEvent>, samples: List<Sample> = (0..7200).map { Sample(at(0, it), sogKnots = 6.0) }) =
        TripAnalysis(TripRecord(trip, samples, events), alignmentDeg = 0.0)

    /** `0-10 a motor`, `10-120 Mayor y Génova 1`. */
    private fun List<TripEvent>.told() = analysis(this).stages.map { "${(it.fromMs - startMs) / 60_000}-${(it.toMs - startMs) / 60_000} ${it.rig.label}" }

    // --- la salida, contada por lo que se marcó ---

    @Test
    fun `sin nada marcado es una sola parte, a motor`() {
        assertEquals(listOf("0-120 a motor"), emptyList<TripEvent>().told())
    }

    @Test
    fun `cada maniobra empieza una parte, y los toques seguidos son una sola`() {
        val events = listOf(
            sails(0, full, second = 5), // las de siempre
            engine(10, null),
            sails(40, Sails(Mainsail.REEF_1)), sails(40, reefed, second = 20), engine(40, Engine.OUTBOARD, second = 59),
            TripEvent.Note(at(50), "delfines"),
            engine(60, null), sails(61, Sails()),
            engine(90, Engine.INBOARD, power = 50),
        )
        assertEquals(
            listOf(
                "0-10 Mayor y Génova 1 + motor", "10-40 Mayor y Génova 1", "40-60 1 rizo y Génova 1 + fuera de borda",
                "60-61 1 rizo y Génova 1", "61-90 Sin velas", "90-120 a motor al 50 %",
            ),
            events.told(),
        )
        assertEquals(RigChange(at(10), engine = EngineUse(null)), events.rigChanges(startMs)[1])
    }

    @Test
    fun `un toque que no cambio nada no parte la salida`() {
        val events = listOf(engine(10, Engine.INBOARD), sails(20, full), engine(30, null), engine(30, Engine.INBOARD, second = 10), sails(50, full))
        assertEquals(listOf("0-20 a motor", "20-120 Mayor y Génova 1 + motor"), events.told())
    }

    @Test
    fun `cada parte dice cuanto se anduvo, y entre todas dan la salida`() {
        val samples = (0..7200).filter { it !in 3000..3300 }.map { Sample(at(0, it), sogKnots = if (it < 1800) 4.0 else 6.0) }
        val analysis = analysis(listOf(engine(30, null), sails(30, full), engine(90, Engine.OUTBOARD)), samples)
        assertEquals(listOf(4.0, 6.0, 6.0), analysis.stages.map { Math.round(it.averageSogKnots!! * 10) / 10.0 })
        assertEquals(2.0, analysis.stages[0].miles, 0.01)
        assertEquals(analysis.summary.miles, analysis.stages.sumOf { it.miles }, 1e-9)
    }

    @Test
    fun `cada parte dice el viento que hubo, y sin anemometro no lo inventa`() {
        val samples = (0..7200).map { Sample(at(0, it), sogKnots = 5.0, cogDeg = 350.0, awaDeg = 30.0, awsKnots = if (it < 1800) 12.0 else null) }
        val (motoring, sailing) = analysis(listOf(engine(30, null), sails(30, full)), samples).stages
        val wind = trueWind(awaDeg = 30.0, awsKnots = 12.0, sogKnots = 5.0, cogDeg = 350.0)
        assertEquals(wind.speedKnots, motoring.averageTwsKnots!!, 1e-6)
        assertEquals(wind.directionDeg!!, motoring.windDirectionDeg!!, 1e-6)
        assertNull(sailing.averageTwsKnots)
        assertNull(sailing.windDirectionDeg)
    }

    @Test
    fun `sin muestras, o marcado despues del ultimo dato, no rompe`() {
        val late = TripRecord(trip.copy(endedMs = at(20)), emptyList(), listOf(engine(30, null)))
        val stages = TripAnalysis(late, 0.0).stages
        assertEquals(listOf(at(30), at(30)), stages.map { it.toMs })
        assertTrue(stages.all { it.miles == 0.0 && it.averageSogKnots == null })
        val empty = TripAnalysis(TripRecord(trip.copy(endedMs = null), emptyList(), emptyList()), 0.0)
        assertEquals(startMs, empty.stages.single().toMs)
        assertNull(empty.at(startMs))
    }

    @Test
    fun `en cada momento se sabe como iba, menos en un hueco`() {
        val analysis = analysis(listOf(engine(30, null)), (0..7200).filter { it !in 3000..3300 }.map { Sample(at(0, it), sogKnots = 6.0) })
        assertNull("todavía no llegó nada", analysis.at(startMs - 1))
        assertEquals(startMs, analysis.at(startMs)!!.sample.atMs)
        assertEquals(at(29, 59), analysis.at(at(30) - 1)!!.sample.atMs)
        assertEquals(null, analysis.at(at(30))!!.rig.engine)
        assertEquals("unos segundos sin datos no son un hueco", at(49, 59), analysis.at(at(50, 5))!!.sample.atMs)
        assertNull(analysis.at(at(52)))
        assertEquals(at(120), analysis.at(at(120))!!.sample.atMs)
    }

    // --- corregir ---

    @Test
    fun `las velas que se olvidaron al salir quedan izadas en todo lo que sigue`() {
        val events = listOf(engine(10, null), engine(60, Engine.OUTBOARD), engine(80, null))
        assertEquals(
            listOf("0-8 a motor", "8-10 Mayor y Génova 1 + motor", "10-60 Mayor y Génova 1", "60-80 Mayor y Génova 1 + fuera de borda", "80-120 Mayor y Génova 1"),
            events.corrected(Change(at(8), sails = full)).told(),
        )
    }

    @Test
    fun `lo corregido dura hasta el proximo cambio de eso mismo`() {
        val events = listOf(sails(10, full), engine(20, null), sails(60, reefed), engine(90, Engine.INBOARD))
        assertEquals(
            listOf("0-10 a motor", "10-20 Spinnaker + motor", "20-60 Spinnaker", "60-90 1 rizo y Génova 1", "90-120 1 rizo y Génova 1 + motor"),
            events.corrected(Change(events.rigChanges(startMs)[1]).copy(sails = Sails(headsail = "Spinnaker"))).told(),
        )
    }

    @Test
    fun `marcado tarde, se corre a su hora`() {
        val events = listOf(sails(25, full), engine(25, null, second = 30), TripEvent.Note(at(26), "ahí me acordé"))
        val moved = events.corrected(Change(events.rigChanges(startMs)[1]).copy(atMs = at(12)))
        assertEquals(listOf("0-12 a motor", "12-120 Mayor y Génova 1"), moved.told())
        assertEquals("la nota no se mueve", TripEvent.Note(at(26), "ahí me acordé"), moved.last())
        // Y si en vez de correrlo se agrega el que faltaba, el de más desaparece solo.
        assertEquals(listOf("0-12 a motor", "12-120 Mayor y Génova 1"), events.corrected(Change(at(12), full, EngineUse(null))).told())
    }

    @Test
    fun `el motor equivocado y su potencia`() {
        val events = listOf(sails(0, full), engine(10, null), engine(60, Engine.INBOARD), engine(80, null))
        val right = events.corrected(Change(events.rigChanges(startMs)[2]).copy(engine = EngineUse(Engine.OUTBOARD, 75)))
        assertEquals(
            listOf("0-10 Mayor y Génova 1 + motor", "10-60 Mayor y Génova 1", "60-80 Mayor y Génova 1 + fuera de borda al 75 %", "80-120 Mayor y Génova 1"),
            right.told(),
        )
        assertEquals("60-70 Mayor y Génova 1 + fuera de borda al 75 %", right.corrected(Change(at(70), engine = EngineUse(Engine.OUTBOARD, 100))).told()[2])
    }

    @Test
    fun `como salio se corrige, y no se puede sacar`() {
        val events = listOf(sails(0, full), engine(10, null))
        val start = Change(events.rigChanges(startMs)[0])
        assertEquals(Change(startMs, full, EngineUse(Engine.INBOARD), startMs), start)
        assertEquals(listOf("0-10 1 rizo y Génova 1 + fuera de borda", "10-120 1 rizo y Génova 1"), events.corrected(start.copy(sails = reefed, engine = EngineUse(Engine.OUTBOARD))).told())
        assertEquals(listOf("0-10 a motor", "10-120 Sin velas"), events.corrected(start.copy(sails = Sails())).told())
        assertEquals("salió a vela: el apagado de después no apagó nada", listOf("0-120 Mayor y Génova 1"), events.corrected(start.copy(engine = EngineUse(null))).told())
        assertEquals(events, events.corrected(RemoveChange(startMs)))
    }

    @Test
    fun `lo que no fue se saca, con todos sus toques y sin tocar las notas`() {
        val events = listOf(sails(0, full), sails(10, reefed), engine(10, null, second = 40), TripEvent.Note(at(10, 20), "viró"), engine(60, Engine.OUTBOARD), engine(90, Engine.INBOARD))
        val removed = events.corrected(RemoveChange(at(10)))
        assertEquals(listOf("0-60 Mayor y Génova 1 + motor", "60-90 Mayor y Génova 1 + fuera de borda", "90-120 Mayor y Génova 1 + motor"), removed.told())
        assertTrue(TripEvent.Note(at(10, 20), "viró") in removed)
    }

    @Test
    fun `en el mismo minuto vale la correccion, y lo demas de la maniobra queda`() {
        val events = listOf(sails(10, full, second = 20), engine(10, null, second = 30))
        assertEquals(listOf(engine(10, null, second = 30), sails(11, reefed)), events.corrected(Change(at(11), sails = reefed)))
        assertEquals(listOf("0-10 a motor", "10-120 1 rizo y Génova 1"), events.corrected(Change(at(11), sails = reefed)).told())
    }

    /** Como no cambió nada, no se ve en la lista: no puede cortar lo que se corrige. */
    @Test
    fun `un toque que no cambio nada no acorta la correccion`() {
        val events = listOf(sails(20, Sails()), engine(40, null), engine(40, Engine.INBOARD, second = 10), engine(80, null))
        assertEquals(listOf("0-80 a motor", "80-120 Sin velas"), events.told())
        val corrected = events.corrected(Change(startMs, full, EngineUse(Engine.OUTBOARD), originalMs = startMs))
        assertEquals(listOf("0-80 Mayor y Génova 1 + fuera de borda", "80-120 Mayor y Génova 1"), corrected.told())
    }

    @Test
    fun `las notas se agregan, se corrigen y se borran`() {
        val events = listOf(sails(10, full), TripEvent.Note(at(20), "delfines"))
        val added = events.corrected(Note(at(15), " ballenas "))
        assertEquals(listOf(events[0], TripEvent.Note(at(15), "ballenas"), events[1]), added)
        val note = events[1] as TripEvent.Note
        assertEquals(listOf(TripEvent.Note(at(5), "toninas"), events[0]), events.corrected(Note(at(5), "toninas", original = note)))
        assertEquals(listOf(events[0]), events.corrected(RemoveNote(note)))
    }

    @Test
    fun `un cambio se corre sin pisar a los vecinos`() {
        val events = listOf(engine(10, null), sails(40, full, second = 20), engine(41, Engine.INBOARD, second = 20))
        val analysis = analysis(events)
        fun room(index: Int) = analysis.room(Change(analysis.stages[index].change))
        assertEquals("cómo salió no se mueve", startMs..startMs, room(0))
        assertEquals(at(1)..at(39, 20), room(1))
        assertEquals("si el que sigue está pegado, solo para atrás", at(11)..at(40, 20), room(2))
        assertEquals(at(41, 20)..at(119), room(3))
        assertEquals("uno nuevo, donde sea", at(1)..at(119), analysis.room(Change(at(60), sails = full)))
        assertEquals(startMs..at(120), analysis.room(Note(at(60), "")))
        val short = TripAnalysis(TripRecord(trip.copy(endedMs = at(0, 20)), emptyList(), emptyList()), 0.0)
        assertEquals("en una de segundos no se sale de la salida", at(0, 20)..at(0, 20), short.room(Change(startMs)))
    }

    @Test
    fun `antes de guardar se ve como queda, y hasta cuando`() {
        val record = TripRecord(trip, emptyList(), listOf(sails(10, full), engine(20, null), engine(60, Engine.OUTBOARD, 50), sails(90, reefed)))
        assertEquals(TripCorrection.Preview(Rig(full, null), at(90), at(60)), Change(at(30)).preview(record))
        assertEquals(
            TripCorrection.Preview(Rig(Sails(), Engine.INBOARD, 25), at(90), at(60)),
            Change(at(30), Sails(), EngineUse(Engine.INBOARD, 25)).preview(record),
        )
        assertEquals(TripCorrection.Preview(Rig(full, Engine.OUTBOARD, 100), at(90), null), Change(at(70), engine = EngineUse(Engine.OUTBOARD, 100)).preview(record))
        assertEquals(Change(at(5), sails = full), Change(at(30), sails = full).movedTo(at(5)))
        assertEquals(Note(at(5), "a"), Note(at(30), "a").movedTo(at(5)))
    }

    @Test
    fun `deshacer vuelve a lo de antes, al segundo, y no pisa lo que se marco despues`() {
        val events = listOf(sails(10, full), engine(10, null, second = 30), engine(40, null))
        val corrected = events.corrected(RemoveChange(at(10)))
        val undo = Undo(corrected, previous = events)
        assertEquals(events, corrected.corrected(undo))
        val newer = corrected + engine(100, Engine.OUTBOARD)
        assertEquals(newer, newer.corrected(undo))
    }

    /** Muchas salidas inventadas y corregidas al azar: afuera de lo corregido no se mueve nada. */
    @Test
    fun `corregir un rato no cambia los demas`() {
        val random = Random(7)
        repeat(300) {
            val events: List<TripEvent> = List(random.nextInt(12)) {
                val atMs = startMs + random.nextLong(7_200_000)
                when (random.nextInt(3)) {
                    0 -> EngineChanged(atMs, random.nextInt(3).let { Engine.entries.getOrNull(it) })
                    1 -> SailsChanged(atMs, listOf(full, reefed, Sails()).random(random))
                    else -> TripEvent.Note(atMs, "nota")
                }
            }.sortedBy { it.atMs }
            val changes = events.rigChanges(startMs)
            val index = random.nextInt(changes.size)
            val new = Sails(headsail = "Spinnaker")
            val corrected = events.corrected(Change(changes[index]).copy(sails = new))
            fun List<TripEvent>.rigAt(atMs: Long) = filter { it.atMs <= atMs }.rig
            val untilMs = changes.drop(index + 1).firstOrNull { it.sails != null }?.atMs ?: Long.MAX_VALUE
            for (minute in 0..120) {
                val atMs = at(minute)
                if (events.any { atMs - it.atMs in 0 until SAME_CHANGE_MS }) continue // en plena maniobra
                val expected = if (atMs >= changes[index].atMs && atMs < untilMs) events.rigAt(atMs).copy(sails = new) else events.rigAt(atMs)
                assertEquals("minuto $minute de $events, corregido el $index", expected, corrected.rigAt(atMs))
            }
            assertEquals(events.filterIsInstance<TripEvent.Note>(), corrected.filterIsInstance<TripEvent.Note>())
            assertEquals("corregir dos veces lo mismo es corregirlo una", corrected, corrected.corrected(Change(changes[index]).copy(sails = new)))
        }
    }
}

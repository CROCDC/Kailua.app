package app.kailua.feature.trips.report

import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripExport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.random.Random

/** Sobre el archivo de verdad, leído como lo lee cualquier programa. */
class TripPdfTest {

    /** Lo lee y comprueba lo que vale siempre: nada afuera de la hoja, ni un texto encima de otro. */
    private fun pages(analysis: TripAnalysis): List<ReadPage> {
        val pages = readPdf(ByteArrayOutputStream().also { TripReportWriter().write(analysis, TripExport.PDF, it) }.toByteArray())
        pages.forEachIndexed { index, page ->
            page.drawn.forEach { assertTrue("se sale: $it", it.x in 30f..565f && it.y in 20f..830f) }
            val texts = page.texts.filter { it.text.isNotBlank() }
            texts.forEach { assertTrue("se sale: $it", it.box.left >= 20f && it.box.right <= 560f && it.box.top >= 20f && it.box.bottom <= 830f) }
            texts.forEachIndexed { at, text ->
                texts.drop(at + 1).forEach { assertFalse("hoja ${index + 1}: $text pisa $it", text.box.deflate(0.1f).overlaps(it.box)) }
            }
            assertEquals("${index + 1} de ${pages.size}", page.words.last())
        }
        return pages
    }

    private fun List<ReadPage>.words() = flatMap { it.words }

    private fun List<String>.assertHas(vararg texts: String) = texts.forEach { assertTrue("falta «$it» en $this", it in this) }

    /** La fila de una tabla que empieza con [first]. */
    private fun List<String>.row(first: String, size: Int): List<String> = indexOf(first).let { subList(it, it + size) }

    @Test
    fun `la primera hoja trae todo dibujado con las mismas horas`() {
        val first = pages(SampleTrip.analysis()).first()
        first.words.assertHas("Sábado 26 de diciembre de 2026", "10:04 a 15:03", "28,6 mn", "3 h 41", "N")
        first.words.assertHas("Velocidad, en nudos", "Viento, en nudos", "De dónde viene el viento real est.", "135° SE")
        first.words.assertHas("Mayor", "entera", "1 rizo", "2 rizos", "Proa", "Génova 1", "Foque", "Motor", "50 %", "fuera de borda 25 %", "75 %")
        first.words.assertHas("10:30", "12:00", "14:30", "15:00")
        fun of(text: String) = first.texts.first { it.text.replace('\u00A0', ' ') == text }.box
        assertEquals("la de proa empezó 48 minutos antes que el primer rizo", of("10:30").center.x + (of("11:00").center.x - of("10:30").center.x) * 82 / 30, of("1 rizo").left, 0.5f)
        assertEquals("los cambios llevan el mismo número arriba de los gráficos y en la traza", 2, first.texts.count { it.text == "6" && it.style == Styles.number })
    }

    @Test
    fun `las barras de las velas dicen cuanto iba desenrollado`() {
        val events = listOf(
            TripEvent.SailsChanged(SampleTrip.at(0), Sails(Mainsail.FULL, "Génova 1")),
            TripEvent.SailsChanged(SampleTrip.at(100), Sails(Mainsail.FURLED_75, "Génova 1", 50)),
        )
        val pages = pages(SampleTrip.analysis(events = events))
        pages.first().words.assertHas("entera", "Génova 1", "75 %", "Génova 1 al 50 %")
        pages.drop(1).words().assertHas("Mayor al 75 % y Génova 1 al 50 % + motor")
    }

    @Test
    fun `despues va escrito cada cambio, cada nota y los instrumentos`() {
        val words = pages(SampleTrip.analysis()).drop(1).words()
        assertEquals(listOf("1", "10:04", "A motor al 50 %", "19 min", "1,5 mn", "4,8 kn", "9,8 kn de 140°"), words.row("1", 7))
        assertEquals(listOf("7", "12:57", "1 rizo y Foque + fuera de borda al 25 %", "11 min"), words.row("7", 4))
        words.assertHas("«Delfines por la aleta de babor , tres (o cuatro)»", "Los instrumentos, cada 5 min", "Tramos estables, a vela")
        assertEquals(
            listOf("11:30", "34° 41,107' S 57° 48,768' O", "5,9 kn", "188°", "20,1 kn, 25° babor", "15,1 kn de 153°, 35° babor", "Mayor y Génova 1"),
            words.row("11:30", 7),
        )
    }

    @Test
    fun `lo que no se midio se dice, y no se dibuja`() {
        val gap = pages(SampleTrip.analysis(SampleTrip.samples(missing = 80..130)))
        gap.words().assertHas("51 min", "Sin datos")
        assertEquals(listOf("11:30", "Sin datos", "11:35", "Sin datos"), gap.drop(1).words().row("11:30", 4))

        val calm = pages(SampleTrip.analysis(SampleTrip.samples(wind = false)))
        assertEquals("el viento y su dirección", 2, calm.first().words.count { it == "Sin datos" })
        calm.first().words.assertHas("--", "7,1 kn")

        val blind = pages(SampleTrip.analysis(SampleTrip.samples(positions = false)))
        blind.first().words.assertHas("Sin posiciones: no hay traza.", "0,0 mn")
        assertFalse("sin dato no lleva unidad", "-- kn" in blind.first().words)
        assertFalse("N" in blind.first().words)
    }

    @Test
    fun `una vacia, una cortisima y una en curso tambien salen`() {
        val empty = pages(SampleTrip.analysis(emptyList(), emptyList(), minutes = 0))
        empty.words().assertHas("10:04 a 10:04", "Los instrumentos", "Sin datos.")
        val short = SampleTrip.samples(listOf(Course(1, 80.0, 5.0))).take(20)
        pages(SampleTrip.analysis(short, emptyList(), minutes = null)).words().assertHas("Desde las 10:04", "prendido")
        pages(SampleTrip.analysis(short.take(1), emptyList(), minutes = null))
        pages(SampleTrip.analysis(SampleTrip.samples(listOf(Course(30, 80.0, 0.0))), emptyList(), minutes = 30))
    }

    @Test
    fun `una travesia de varios dias dice de que dia es cada hora`() {
        val long = List(9) { SampleTrip.courses }.flatten()
        val pages = pages(SampleTrip.analysis(SampleTrip.samples(long), minutes = long.sumOf { it.minutes }))
        pages.first().words.assertHas("26/12 10:04 a 28/12 06:55", "27/12", "28/12", "18:00")
        pages.words().assertHas("Los instrumentos, cada 30 min", "27/12 08:00")
        val headed = pages.drop(1).filter { "Posición" in it.words }
        assertTrue("la tabla sigue en otra hoja con su encabezado", headed.size > 1)
    }

    @Test
    fun `la simulada lo dice en todas las hojas`() {
        val pages = pages(SampleTrip.analysis(source = DataSource.SIMULATOR))
        pages.first().words.assertHas("SIMULADA")
        pages.forEach { it.words.assertHas("Kailua, SIMULADA") }
        assertFalse(pages(SampleTrip.analysis()).words().any { "SIMULADA" in it })
    }

    @Test
    fun `el viento del norte no salta de una punta a la otra`() {
        val samples = SampleTrip.samples().map { it.copy(cogDeg = 0.0, awsKnots = 15.0, awaDeg = if (it.atMs / 60_000 % 2 == 0L) 8.0 else -8.0) }
        val words = pages(SampleTrip.analysis(samples)).first().words
        words.assertHas("000° N", "345°", "015°")
        assertFalse("$words", "180° S" in words)
    }

    @Test
    fun `lo que se marco despues del ultimo dato no se sale de la hoja`() {
        val events = SampleTrip.events + TripEvent.SailsChanged(SampleTrip.at(400), Sails(Mainsail.FURLED_50))
        val pages = pages(SampleTrip.analysis(events = events, minutes = null))
        pages.drop(1).words().assertHas("Mayor al 50 % + motor al 75 %")
    }

    @Test
    fun `cualquier salida entra en la hoja`() {
        val random = Random(7)
        repeat(60) { round ->
            val courses = List(random.nextInt(1, 9)) { Course(random.nextInt(1, 90), random.nextDouble(360.0), random.nextDouble(0.0, 14.0)) }
            val minutes = courses.sumOf { it.minutes }
            val events = List(random.nextInt(0, 30)) {
                val atMs = SampleTrip.at(0) + random.nextLong(minutes * 60_000L)
                when (random.nextInt(4)) {
                    0 -> TripEvent.Note(atMs, "nota ".repeat(random.nextInt(1, 60)))
                    1 -> TripEvent.EngineChanged(atMs, (Engine.entries + null).random(random), listOf(null, 25, 50, 75, 100).random(random))
                    else -> TripEvent.SailsChanged(atMs, Sails(Mainsail.entries.random(random), listOf(null, "Génova 1", "Tormentín de capa, el naranja").random(random), listOf(25, 50, 75, 100).random(random)))
                }
            }
            val from = random.nextInt(minutes)
            val samples = SampleTrip.samples(courses, wind = round % 5 != 0, missing = (from..from + 20).takeIf { round % 3 == 0 })
            pages(SampleTrip.analysis(samples, events, minutes.takeIf { round % 4 != 0 }))
        }
    }
}

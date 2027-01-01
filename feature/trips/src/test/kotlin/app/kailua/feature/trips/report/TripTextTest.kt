package app.kailua.feature.trips.report

import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripExport
import app.kailua.core.nmea.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/** Lo que recibe una IA: que esté todo, explicado, y que las tablas sean tablas. */
class TripTextTest {

    private fun text(analysis: TripAnalysis): String {
        val text = ByteArrayOutputStream().also { TripReportWriter().write(analysis, TripExport.TEXT, it) }.toString("UTF-8")
        tables(text).forEach { (title, rows) -> assertEquals("$title: todas las filas con sus columnas", setOf(rows.first().size), rows.map { it.size }.toSet()) }
        return text
    }

    /** Cada tabla por su título, con su encabezado, leída como CSV. */
    private fun tables(text: String): Map<String, List<List<String>>> = text.split("\n## ").drop(1)
        .associate { section -> section.substringBefore('\n') to section.substringAfter('\n').trim().lines() }
        .filterValues { !it.first().startsWith("- ") }
        .mapValues { (_, lines) -> lines.map { line -> CELL.findAll(line).map { it.groupValues[1].removeSurrounding("\"").replace("\"\"", "\"") }.toList() } }

    private fun Map<String, List<List<String>>>.called(start: String) = entries.single { it.key.startsWith(start) }.value

    /** La fila que empieza con [first], con el nombre de cada columna. */
    private fun List<List<String>>.row(first: String): Map<String, String> = first().zip(single { it.first() == first }).toMap()

    @Test
    fun `explica las unidades, y que se midio y que se estimo`() {
        val text = text(SampleTrip.analysis())
        assertTrue(text, text.startsWith("# Salida del velero Kailua: sábado 26 de diciembre de 2026\n"))
        listOf("Velocidades en nudos", "negativo por babor", "ESTIMADOS", "a ojo", "Vacío es que no hay dato").forEach { assertTrue(it, it in text) }
        listOf("- Empezó: 2026-12-26 10:04", "- Terminó: 2026-12-26 15:03", "- Distancia: 28.6 mn", "- Solo a vela: 3 h 41 min", "- Velocidad máxima, sostenida 10 segundos: 7.1 kn")
            .forEach { assertTrue(it, "$it\n" in text) }
        assertFalse("SIMULADA" in text)
        assertFalse("AIS" in text)
    }

    @Test
    fun `cada cambio de velas y de motor, con su potencia y el viento que habia`() {
        val changes = tables(text(SampleTrip.analysis())).called("Velas y motor")
        assertEquals(12, changes.size)
        assertEquals(
            mapOf(
                "desde" to "2026-12-26 12:57", "hasta" to "2026-12-26 13:08", "velas" to "1 rizo y Foque", "motor" to "fuera de borda",
                "potencia_pct" to "25", "millas" to "0.6", "sog_media_kn" to "3.3", "tws_est_kn" to "14.0", "twd_est" to "140",
            ),
            changes.row("2026-12-26 12:57"),
        )
        assertEquals("apagado", changes.row("2026-12-26 10:26")["motor"])
    }

    @Test
    fun `cuanto iba desenrollada cada vela esta en los cambios, en los tramos y en el registro`() {
        val events = listOf(TripEvent.SailsChanged(SampleTrip.at(0), Sails(Mainsail.FURLED_75, "Génova 1", 50)), TripEvent.EngineChanged(SampleTrip.at(0), null))
        val text = text(SampleTrip.analysis(events = events))
        assertTrue("Sin porcentaje, iba entera" in text)
        val tables = tables(text)
        val sails = "Mayor al 75 % y Génova 1 al 50 %"
        assertEquals(sails, tables.called("Velas y motor").row("2026-12-26 10:04")["velas"])
        assertEquals(sails, tables.called("Registro").row("2026-12-26 11:30")["velas"])
        assertTrue(tables.called("Tramos estables").drop(1).let { legs -> legs.isNotEmpty() && legs.all { it[2] == sails } })
    }

    @Test
    fun `el registro trae todo junto en cada minuto`() {
        val rows = tables(text(SampleTrip.analysis())).called("Registro, cada 1 min")
        assertEquals("uno por minuto, y el encabezado", 299 + 1, rows.size)
        val row = rows.row("2026-12-26 11:30")
        assertEquals("-34.68512", row["latitud"])
        assertEquals("Mayor y Génova 1", row["velas"])
        assertEquals("apagado", row["motor"])
        assertTrue("a babor es negativo: $row", row["awa"]!!.toInt() in -35..-15 && row["twa_est"]!!.toInt() in -50..-25)
        assertTrue("$row", row["sog_kn"]!!.toDouble() <= row["sog_max_kn"]!!.toDouble() && row["tws_est_kn"]!!.toDouble() <= row["tws_est_max_kn"]!!.toDouble())
    }

    @Test
    fun `las comas y las comillas de un nombre o de una nota no rompen la tabla`() {
        val events = listOf(
            TripEvent.SailsChanged(SampleTrip.at(0), Sails(Mainsail.FULL, "Génova \"liviana\", 1")),
            TripEvent.Note(SampleTrip.at(10), "viró, \"solo\"\ny siguió 🐬"),
        )
        val tables = tables(text(SampleTrip.analysis(events = events)))
        assertEquals("viró, \"solo\" y siguió 🐬", tables.called("Notas").row("2026-12-26 10:14")["nota"])
        assertEquals("Mayor y Génova \"liviana\", 1", tables.called("Registro").row("2026-12-26 12:00")["velas"])
    }

    @Test
    fun `lo que falta queda vacio, y lo que no hubo no esta`() {
        val gap = tables(text(SampleTrip.analysis(SampleTrip.samples(wind = false, missing = 80..130), events = emptyList(), source = DataSource.SIMULATOR)))
        assertFalse(gap.keys.any { it.startsWith("Notas") || it.startsWith("Tramos") })
        val rows = gap.called("Registro")
        assertTrue("en el hueco no hay filas", rows.none { it.first() == "2026-12-26 11:30" })
        val row = rows.row("2026-12-26 11:00")
        assertEquals(listOf("", "", "", "", ""), listOf("aws_kn", "awa", "tws_est_kn", "twd_est", "twa_est").map { row[it] })
        assertTrue("SIMULADA" in text(SampleTrip.analysis(source = DataSource.SIMULATOR)))
    }

    @Test
    fun `dice como anduvo el AIS`() {
        val samples = SampleTrip.samples().mapIndexed { index, sample -> sample.copy(aisHeard = 4, aisSent = GeoPoint(-34.6, -57.9).takeIf { index in listOf(60, 360) }) }
        assertTrue("- AIS: escuchó hasta 4 barcos a la vez y emitió 2 veces\n" in text(SampleTrip.analysis(samples)))
    }

    @Test
    fun `una corta va mas fina, una larga entra igual, y una vacia no rompe`() {
        val short = text(SampleTrip.analysis(SampleTrip.samples(listOf(Course(12, 80.0, 5.0))), emptyList(), minutes = null))
        assertTrue("Todavía no terminó" in short)
        assertEquals("2026-12-26 10:04:10", tables(short).called("Registro, cada 10 s")[2].first())

        val days = List(9) { SampleTrip.courses }.flatten()
        val long = text(SampleTrip.analysis(SampleTrip.samples(days), minutes = days.sumOf { it.minutes }))
        assertTrue("${long.length}", tables(long).called("Registro, cada 10 min").size in 200..401 && long.length < 100_000)

        val empty = text(SampleTrip.analysis(emptyList(), emptyList(), minutes = 0))
        assertEquals(setOf("Velas y motor, cada vez que cambiaron"), tables(empty).keys)
    }

    private companion object {
        val CELL = Regex("""(?:^|,)("(?:[^"]|"")*"|[^,]*)""")
    }
}

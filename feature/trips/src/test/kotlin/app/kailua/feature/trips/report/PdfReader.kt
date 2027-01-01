package app.kailua.feature.trips.report

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.io.ByteArrayOutputStream

/** @property box lo que ocupa en la hoja, sin contar lo que baja del renglón. */
internal data class Written(val text: String, val style: Style, val box: Rect)

internal data class ReadPage(val content: String) {
    val texts: List<Written> = TEXT.findAll(content).map { found ->
        val (face, size, x, y, literal) = found.destructured
        val text = decode(literal)
        val style = Style(size.toFloat(), Face.valueOf(face))
        val at = Offset(x.toFloat(), SHEET.height - y.toFloat())
        Written(text, style, Rect(at.x, at.y - style.size * 0.7f, at.x + style.width(text), at.y))
    }.toList()

    val words: List<String> get() = texts.map { it.text.replace('\u00A0', ' ') }

    /** Todo lugar por donde pasa algo de lo dibujado. */
    val drawn: List<Offset> = POINT.findAll(content).map { Offset(it.groupValues[1].toFloat(), SHEET.height - it.groupValues[2].toFloat()) }.toList()

    private companion object {
        val TEXT = Regex("""BT /(\w+) ([\d.]+) Tf [\d. ]+ rg ([-\d.]+) ([-\d.]+) Td \(((?:\\.|[^\\)])*)\) Tj ET""")
        val POINT = Regex("""([-\d.]+) ([-\d.]+) [ml] """)

        fun decode(literal: String): String {
            val bytes = Regex("""\\(\d{3})|\\(.)|(.)""").findAll(literal).map { (if (it.groupValues[1].isEmpty()) (it.groupValues[2] + it.groupValues[3])[0].code else it.groupValues[1].toInt(8)).toByte() }
            return String(bytes.toList().toByteArray(), charset("windows-1252"))
        }
    }
}

/** Lo abre como un lector: del final a la tabla, de la tabla a cada objeto. Lo que no cierre, falla. */
internal fun readPdf(bytes: ByteArray): List<ReadPage> {
    val file = String(bytes, Charsets.ISO_8859_1)
    assertEquals("un byte por carácter", bytes.size, file.length)
    assertTrue(file.startsWith("%PDF-1.4\n") && file.endsWith("%%EOF\n"))
    val table = file.substringAfterLast("startxref\n").substringBefore('\n').toInt()
    val rows = file.substring(table).lines()
    assertEquals("xref", rows[0])
    val count = rows[1].substringAfter(' ').toInt()
    assertEquals("$count", Regex("/Size (\\d+)").find(file.substring(table))!!.groupValues[1])
    val objects = (1 until count).associateWith { number ->
        val row = rows[2 + number]
        assertTrue("cada renglón de la tabla mide 20", row.matches(Regex("\\d{10} 00000 n ")))
        val start = row.take(10).toInt()
        assertTrue("el objeto $number está donde dice", file.startsWith("$number 0 obj\n", start))
        file.substring(start).substringBefore("\nendobj\n")
    }
    val kids = Regex("/Kids \\[(.*?)]").find(objects.getValue(2))!!.groupValues[1].split(" 0 R").filter(String::isNotBlank).map { it.trim().toInt() }
    assertTrue("/Count ${kids.size} " in objects.getValue(2))
    return kids.map { kid ->
        val content = objects.getValue(Regex("/Contents (\\d+)").find(objects.getValue(kid))!!.groupValues[1].toInt())
        val stream = content.substringAfter("stream\n").removeSuffix("\nendstream")
        assertEquals("el largo de la hoja", Regex("/Length (\\d+)").find(content)!!.groupValues[1].toInt(), stream.length)
        ReadPage(stream)
    }
}

internal fun Pdf.read(): List<ReadPage> = readPdf(ByteArrayOutputStream().also(::write).toByteArray())

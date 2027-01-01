package app.kailua.feature.trips.report

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import java.io.OutputStream
import kotlin.math.roundToInt

/** Una hoja A4 parada, en puntos de 1/72 de pulgada. */
internal val SHEET = Size(595f, 842f)

/**
 * Un PDF con lo justo: líneas, figuras y texto, con las letras que trae cualquier lector.
 *
 * No se usa el de Android porque en los tests no existe, y así lo que se prueba es el archivo de verdad.
 */
internal class Pdf(private val title: String) {
    val pages = mutableListOf<PdfPage>()

    fun page(): PdfPage = PdfPage().also(pages::add)

    fun write(out: OutputStream) {
        val firstPage = 6
        val objects = listOf(
            "<< /Type /Catalog /Pages 2 0 R /Lang (es-AR) /ViewerPreferences << /DisplayDocTitle true >> >>",
            "<< /Type /Pages /Count ${pages.size} /Kids [${pages.indices.joinToString(" ") { "${firstPage + 2 * it} 0 R" }}] " +
                "/MediaBox [0 0 ${SHEET.width.text()} ${SHEET.height.text()}] /Resources << /Font << ${Face.entries.joinToString(" ") { "/${it.name} ${3 + it.ordinal} 0 R" }} >> >> >>",
        ) + Face.entries.map { "<< /Type /Font /Subtype /Type1 /BaseFont /${it.font} /Encoding /WinAnsiEncoding >>" } +
            "<< /Title ${title.literal()} /Creator (Kailua) >>" +
            pages.flatMapIndexed { index, page ->
                listOf(
                    "<< /Type /Page /Parent 2 0 R /Contents ${firstPage + 2 * index + 1} 0 R >>",
                    "<< /Length ${page.content.length} >>\nstream\n${page.content}\nendstream",
                )
            }
        // Un solo carácter por byte: así el largo del texto es la posición en el archivo.
        val file = StringBuilder("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")
        val starts = objects.mapIndexed { index, content ->
            file.length.also { file.append("${index + 1} 0 obj\n").append(content).append("\nendobj\n") }
        }
        val table = file.length
        file.append("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
        starts.forEach { file.append(it.toString().padStart(10, '0')).append(" 00000 n \n") }
        file.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R /Info 5 0 R >>\nstartxref\n$table\n%%EOF\n")
        out.write(file.toString().toByteArray(Charsets.ISO_8859_1))
    }
}

internal enum class Align(val share: Float) { LEFT(0f), CENTER(0.5f), RIGHT(1f) }

/** Lo que se dibuja en una hoja. Las medidas van desde arriba a la izquierda. */
internal class PdfPage {
    val content = StringBuilder()

    /** @param gap con cuánto lugar entre punto y punto. Null es de corrido. */
    fun line(points: List<Offset>, color: Color, width: Float, gap: Float? = null) {
        if (points.isEmpty()) return
        // De largo cero y con las puntas redondas, un punto solo también se ve.
        path(if (points.size == 1) points + points else points)
        content.insertStyle("${color.rgb()} RG ${width.text()} w 1 J 1 j [${gap?.let { "0 ${it.text()}" }.orEmpty()}] 0 d")
        content.append("S\n")
    }

    fun line(from: Offset, to: Offset, color: Color, width: Float) = line(listOf(from, to), color, width)

    fun area(points: List<Offset>, color: Color) {
        path(points)
        content.insertStyle("${color.rgb()} rg")
        content.append("h f\n")
    }

    fun rect(rect: Rect, color: Color) = area(listOf(rect.topLeft, rect.topRight, rect.bottomRight, rect.bottomLeft), color)

    /** Lleno, o con borde si lleva [border]. */
    fun circle(center: Offset, radius: Float, color: Color, border: Color? = null, width: Float = 1f) {
        val pull = radius * CIRCLE_PULL
        fun at(x: Float, y: Float) = (center + Offset(x, y)).text()
        content.append("${color.rgb()} rg ${(border ?: color).rgb()} RG ${width.text()} w [] 0 d ${at(radius, 0f)} m ")
        content.append("${at(radius, pull)} ${at(pull, radius)} ${at(0f, radius)} c ")
        content.append("${at(-pull, radius)} ${at(-radius, pull)} ${at(-radius, 0f)} c ")
        content.append("${at(-radius, -pull)} ${at(-pull, -radius)} ${at(0f, -radius)} c ")
        content.append("${at(pull, -radius)} ${at(radius, -pull)} ${at(radius, 0f)} c ")
        content.append(if (border == null) "h f\n" else "h B\n")
    }

    /** @param at el renglón sobre el que se apoya. */
    fun text(text: String, at: Offset, style: Style, color: Color, align: Align = Align.LEFT) {
        val start = Offset(at.x - style.width(text) * align.share, at.y)
        content.append("BT /${style.face.name} ${style.size.text()} Tf ${color.rgb()} rg ${start.text()} Td ${text.literal()} Tj ET\n")
    }

    private var pathStart = 0

    private fun path(points: List<Offset>) {
        pathStart = content.length
        points.forEachIndexed { index, point -> content.append(point.text()).append(if (index == 0) " m " else " l ") }
    }

    /** El estilo va antes que el dibujo, que es como lo pide el formato. */
    private fun StringBuilder.insertStyle(style: String) = insert(pathStart, "$style ")
}

/** Cuánto tiran las curvas para que cuatro hagan un círculo. */
private const val CIRCLE_PULL = 0.5523f

/** El formato cuenta desde abajo. */
private fun Offset.text() = "${x.text()} ${(SHEET.height - y).text()}"

private fun Color.rgb() = "${red.text()} ${green.text()} ${blue.text()}"

private fun Float.text(): String = ((this * 100).roundToInt() / 100.0).toString().removeSuffix(".0")

private fun String.literal(): String = buildString {
    append('(')
    for (code in this@literal.winAnsi()) {
        val char = code.toChar()
        when {
            char in "()\\" -> append('\\').append(char)
            code < 127 -> append(char)
            else -> append('\\').append(code.toString(8))
        }
    }
    append(')')
}

package app.kailua.feature.trips.report

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTest {

    private val small = Style(10f)

    private fun written(text: String, style: Style = small, align: Align = Align.LEFT) =
        Pdf("prueba").apply { page().text(text, Offset(300f, 100f), style, Color.Black, align) }.read().single().texts.single()

    @Test
    fun `cada hoja se encuentra, en orden, con lo suyo`() {
        val pdf = Pdf("Salida del sábado (1)")
        repeat(3) { page -> pdf.page().text("hoja ${page + 1}", Offset(10f, 10f), small, Color.Black) }
        assertEquals(listOf("hoja 1", "hoja 2", "hoja 3"), pdf.read().map { it.words.single() })
    }

    @Test
    fun `los acentos, los parentesis y las barras salen como son`() {
        val text = "Génova «1» (ñandú) \\ 35° – 2,5' €"
        assertEquals(text, written(text).text)
    }

    @Test
    fun `lo que la letra no tiene no sale ni rompe`() {
        assertEquals("delfines  tres", written("delfines 🐬\ntres").text)
        assertEquals("", written("海豚").text)
    }

    @Test
    fun `contra la derecha y al medio termina donde tiene que terminar`() {
        assertEquals(5.56f * 3, small.width("123"), 0.001f)
        assertTrue("la negrita ocupa más", Style(10f, Face.BOLD).width("velas") > small.width("velas"))
        assertEquals(300f, written("123", align = Align.RIGHT).box.right, 0.02f)
        assertEquals(300f, written("123", align = Align.CENTER).box.center.x, 0.02f)
        assertEquals(300f, written("123").box.left, 0.02f)
    }

    @Test
    fun `un texto largo se parte en renglones que entran, sin perder nada`() {
        val text = "Mayor y Génova 1 + fuera de borda al 50 %"
        val lines = small.wrap(text, 80f)
        assertEquals(text, lines.joinToString(" "))
        assertTrue(lines.size > 1 && lines.all { small.width(it) <= 80f })
        val endless = small.wrap("corto " + "x".repeat(60), 80f)
        assertEquals("corto" + "x".repeat(60), endless.joinToString(""))
        assertTrue(endless.all { small.width(it) <= 80f })
        assertEquals(listOf(""), small.wrap("", 80f))
    }

    @Test
    fun `las figuras, desde arriba a la izquierda`() {
        val page = PdfPage()
        page.rect(Rect(10f, 20f, 110f, 70f), Color.Red)
        assertEquals("1 0 0 rg 10 822 m 110 822 l 110 772 l 10 772 l h f\n", page.content.toString())
        page.content.clear()
        page.line(listOf(Offset(1.234f, 842f)), Color.Black, 2f, gap = 5f)
        assertEquals("un punto solo también se ve", "0 0 0 RG 2 w 1 J 1 j [0 5] 0 d 1.23 0 m 1.23 0 l S\n", page.content.toString())
        page.content.clear()
        page.line(emptyList(), Color.Black, 2f)
        assertEquals("", page.content.toString())
        page.circle(Offset(50f, 42f), 10f, Color.White, border = Color.Black)
        assertTrue(page.content.toString(), page.content.startsWith("1 1 1 rg 0 0 0 RG 1 w [] 0 d 60 800 m ") && page.content.endsWith("60 800 c h B\n"))
    }
}

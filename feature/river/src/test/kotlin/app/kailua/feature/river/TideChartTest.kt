package app.kailua.feature.river

import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import app.kailua.core.domain.river.RiverReport
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.river.WaterLevel
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TideChartTest {

    @get:Rule
    val compose = createComposeRule()

    private val now = Instant.parse("2026-12-30T16:00:00Z").toEpochMilli()

    /** Cuántas columnas de antes de ahora tienen tinta entre las marcas de arriba y las horas. El punto de ahora no cuenta. */
    private fun inkBeforeNow(history: List<WaterLevel>): Int {
        compose.setContent {
            KailuaTheme(night = false) { TideChart(TideOutlook.of(TideStation.SAN_FERNANDO, RiverReport(mapOf(TideStation.SAN_FERNANDO to history)), now)) }
        }
        val pixels = compose.onNodeWithContentDescription("La altura del agua", substring = true).captureToImage().toPixelMap()
        fun isInk(x: Int, y: Int) = pixels[x, y].run { red < 0.2f && green < 0.2f && blue < 0.2f }
        assertTrue("lo que viene", (pixels.width / 2 until pixels.width).count { x -> (0 until pixels.height).any { y -> isInk(x, y) } } > 20)
        assertTrue("el punto de ahora", (pixels.width / 5 until pixels.width / 4).count { x -> (0 until pixels.height).any { y -> isInk(x, y) } } > 10)
        return (0 until pixels.width / 6).count { x -> (pixels.height / 8 until pixels.height * 3 / 4).any { y -> isInk(x, y) } }
    }

    @Test
    fun `lo medido va de una sola linea hasta ahora`() {
        assertTrue(inkBeforeNow((-24L..0L).map { WaterLevel(now + it * 1_800_000, 1.5 + it * 0.02) }) > 30)
    }

    @Test
    fun `sin mediciones, antes de ahora no hay nada`() = assertEquals(0, inkBeforeNow(emptyList()))
}

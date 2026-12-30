package app.kailua.core.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.Measurement
import app.kailua.core.domain.Quality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Mira los píxeles: que la flecha esté del lado del que viene el viento. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h400dp-mdpi")
class WindRoseTest {

    @get:Rule
    val compose = createComposeRule()

    private var boat by mutableStateOf(BoatState())
    private var night by mutableStateOf(false)

    @Before
    fun setUp() = compose.setContent {
        KailuaTheme(night) {
            WindRose(boat, Modifier.size(400.dp).background(MaterialTheme.colorScheme.background))
        }
    }

    private fun wind(awa: Double?, twa: Double? = null, atMs: Long = 0) = BoatState(
        nowMs = 4_000,
        awa = awa?.let { Measurement(it, 4_000 - atMs, DataSource.LIVE) },
        twa = twa?.let { Measurement(it, 4_000 - atMs, DataSource.LIVE, Quality.ESTIMATED) },
    )

    private fun shot(): Bitmap = compose.onRoot().captureToImage().asAndroidBitmap()

    /** El color a tantos radios del centro, en ese ángulo desde la proa. */
    private fun Bitmap.at(angle: Double, distance: Double): Color {
        val rad = Math.toRadians(angle)
        return Color(getPixel((200 + 200 * distance * sin(rad)).roundToInt(), (200 - 200 * distance * cos(rad)).roundToInt()))
    }

    @Test
    fun `la flecha entra desde donde sopla`() {
        listOf(45.0, -45.0, 175.0).forEach { angle ->
            boat = wind(angle)
            val image = shot()
            assertEquals("$angle", Color.Black, image.at(angle, 0.6))
            assertEquals("del otro lado no hay nada", Color.White, image.at(-angle, 0.5))
        }
        compose.onNodeWithContentDescription("Viento aparente a 175° estribor").assertExists()
    }

    @Test
    fun `la del viento real es hueca, y sin angulo no hay ninguna`() {
        boat = wind(awa = null, twa = 45.0)
        assertEquals(Color.White, shot().at(45.0, 0.95))
        compose.onNodeWithContentDescription("real estimado a 45° estribor").assertExists()
        boat = wind(null)
        assertEquals(Color.White, shot().at(45.0, 0.6))
        compose.onNodeWithContentDescription("Sin dirección del viento").assertExists()
    }

    @Test
    fun `un dato viejo se atenua`() {
        boat = wind(45.0, twa = 90.0, atMs = 3_500)
        val color = shot().at(45.0, 0.6)
        assertNotEquals(Color.Black, color)
        assertNotEquals(Color.White, color)
    }

    @Test
    fun `babor rojo y estribor verde, y de noche sin verde`() {
        val day = shot()
        assertEquals(Color(0xFFC62828), day.at(-95.0, 0.965))
        assertEquals(Color(0xFF1B7A2B), day.at(95.0, 0.965))
        night = true
        val image = shot()
        assertEquals(Color(0xFFFF4A36), image.at(-95.0, 0.965))
        val greens = (5..175).count { image.at(it.toDouble(), 0.965).run { green > red } }
        assertEquals(0, greens)
    }
}

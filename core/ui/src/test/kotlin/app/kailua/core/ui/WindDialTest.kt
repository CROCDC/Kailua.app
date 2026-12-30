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
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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

/** Mira los píxeles: que el aro se llene y la flecha esté del lado del que viene el viento. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h400dp-mdpi")
class WindDialTest {

    @get:Rule
    val compose = createComposeRule()

    private var boat by mutableStateOf(BoatState())
    private var night by mutableStateOf(false)
    private var scale by mutableStateOf(true)

    @Before
    fun setUp() = compose.setContent {
        KailuaTheme(night) {
            WindDial(boat, Modifier.size(400.dp).background(MaterialTheme.colorScheme.background), withScale = scale)
        }
    }

    private fun wind(awa: Double?, twa: Double? = null, atMs: Long = 0, aws: Double? = 12.1) = BoatState(
        nowMs = 4_000,
        awa = awa?.let { Measurement(it, 4_000 - atMs, DataSource.LIVE) },
        aws = aws?.let { Measurement(it, 4_000 - atMs, DataSource.LIVE) },
        twa = twa?.let { Measurement(it, 4_000 - atMs, DataSource.LIVE, Quality.ESTIMATED) },
    )

    private fun shot(): Bitmap = compose.onRoot().captureToImage().asAndroidBitmap()

    /** El color a tantas unidades del centro, de las 200 del radio, en ese ángulo desde la proa. */
    private fun Bitmap.at(angle: Double, distance: Int): Color {
        val rad = Math.toRadians(angle)
        return Color(getPixel((200 + distance * sin(rad)).roundToInt(), (200 - distance * cos(rad)).roundToInt()))
    }

    private companion object {
        val INK = Color(0xFF08131C)
        val TRACK = Color(0xFFD9E0E6)
        val PORT = Color(0xFFC4161C)
        val STARBOARD = Color(0xFF00742E)

        /** Por el medio del aro, lejos de las rayas. */
        const val RING = 172

        /** Por donde pasa la flecha del aparente, y por donde la marca del real. */
        const val ARROW = 165
        const val MARK = 139
    }

    @Test
    fun `el aro se llena desde la proa hasta el viento, con el color de la banda`() {
        boat = wind(60.0)
        shot().run {
            assertEquals(STARBOARD, at(25.0, RING))
            assertEquals("más allá del viento, vacío", TRACK, at(95.0, RING))
            assertEquals("y del otro lado también", TRACK, at(-25.0, RING))
        }
        boat = wind(-120.0)
        shot().run {
            assertEquals(PORT, at(-25.0, RING))
            assertEquals(PORT, at(-95.0, RING))
            assertEquals(TRACK, at(-150.0, RING))
            assertEquals(TRACK, at(25.0, RING))
        }
    }

    @Test
    fun `la flecha entra desde donde sopla`() {
        listOf(45.0, -45.0, 175.0).forEach { angle ->
            boat = wind(angle)
            val image = shot()
            assertEquals("$angle", INK, image.at(angle, ARROW))
            assertEquals("del otro lado no hay nada", TRACK, image.at(-angle, ARROW))
        }
        compose.onNodeWithContentDescription("Viento aparente a 175° estribor").assertExists()
    }

    @Test
    fun `la del viento real es hueca y va por dentro, y sin angulo no hay ninguna`() {
        boat = wind(awa = null, twa = 45.0)
        shot().run {
            assertEquals("hueca", Color.White, at(45.0, MARK))
            assertEquals("con su borde", INK, at(45.0, 121))
            assertEquals("y el aro, vacío", TRACK, at(45.0, ARROW))
        }
        compose.onNodeWithContentDescription("real estimado a 45° estribor").assertExists()
        boat = wind(null)
        assertEquals(TRACK, shot().at(45.0, ARROW))
        compose.onNodeWithContentDescription("Sin dirección del viento").assertExists()
    }

    @Test
    fun `las dos nunca se pisan, aunque soplen del mismo lado`() {
        boat = wind(30.0, twa = 30.0)
        shot().run {
            assertEquals(INK, at(30.0, ARROW))
            assertEquals(Color.White, at(30.0, MARK))
        }
    }

    @Test
    fun `un dato viejo se atenua`() {
        boat = wind(45.0, twa = 90.0, atMs = 3_500)
        val image = shot()
        listOf(image.at(45.0, ARROW), image.at(20.0, RING)).forEach {
            assertNotEquals(INK, it)
            assertNotEquals(STARBOARD, it)
            assertNotEquals(TRACK, it)
        }
    }

    @Test
    fun `babor rojo y estribor verde, y de noche sin verde`() {
        night = true
        listOf(120.0, -120.0).forEach { angle ->
            boat = wind(angle, twa = angle / 2)
            val image = shot()
            assertEquals(Color(0xFFFF4B38), image.at(angle / 4, RING))
            val greens = (-180..180).count { image.at(it.toDouble(), RING).run { green > red } }
            assertEquals(0, greens)
        }
    }

    @Test
    fun `en el centro, la velocidad y el angulo del aparente`() {
        boat = wind(-45.4, twa = -60.0)
        compose.onNodeWithText("Viento aparente").assertExists()
        compose.onNodeWithText("12,1 kn").assertExists()
        compose.onNodeWithText("45° babor").assertExists()
        boat = wind(0.3)
        compose.onNodeWithText("0°").assertExists()
        boat = wind(null, aws = null)
        compose.onNodeWithText("--").assertExists()
        compose.onNodeWithText("sin dato").assertExists()
        compose.onAllNodesWithText("kn", substring = true).assertCountEquals(0)
    }

    /** Si hay algo dibujado sobre el fondo alrededor de ese punto. */
    private fun Bitmap.hasInkNear(angle: Double, distance: Int): Boolean {
        val rad = Math.toRadians(angle)
        val x = (200 + distance * sin(rad)).roundToInt()
        val y = (200 - distance * cos(rad)).roundToInt()
        return (-8..8).any { dx -> (-8..8).any { dy -> Color(getPixel(x + dx, y + dy)) != Color.White } }
    }

    @Test
    fun `los grados van por dentro del aro, y se pueden sacar`() {
        boat = wind(10.0, twa = -60.0)
        assertEquals("el 90 está", true, shot().hasInkNear(90.0, 143))
        scale = false
        assertEquals("sin escala no hay ninguno", false, shot().hasInkNear(90.0, 143))
    }
}

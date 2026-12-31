package app.kailua.feature.river.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import app.kailua.core.domain.river.TideTrend
import app.kailua.core.ui.alert
import app.kailua.core.ui.kailuaColors
import app.kailua.core.ui.onAlert
import app.kailua.feature.river.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
class WidgetViewsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val views = WidgetViews(context)
    private val content = WidgetContent(
        place = "Colonia",
        time = "21:05",
        notice = null,
        level = "0,7",
        trend = TideTrend.RISING,
        turn = "Pleamar 1,4 m",
        turnWhen = "mañana 02:10",
        knots = "8",
        windFromDeg = 90.0,
        windFrom = "del E, 090°",
        gust = "racha 14",
    )
    private val texts = listOf(
        R.id.river_widget_place, R.id.river_widget_time, R.id.river_widget_notice, R.id.river_widget_level, R.id.river_widget_turn,
        R.id.river_widget_turn_when, R.id.river_widget_knots, R.id.river_widget_wind_from, R.id.river_widget_gust,
    )

    /** Como lo dibuja la pantalla de inicio. */
    private fun show(content: WidgetContent = this.content, night: Boolean = false, size: WidgetSize = WidgetSize(0, 0)): View =
        views.build(content, night, size).apply(context, FrameLayout(context))

    private fun View.text(id: Int) = findViewById<TextView>(id)
    private fun View.said(id: Int) = text(id).text.toString()
    private fun View.image(id: Int) = findViewById<ImageView>(id)

    @Test
    fun `cada cosa va en su lugar`() {
        val shown = show()
        assertEquals(
            listOf("Colonia", "21:05", "", "0,7 m", "Pleamar 1,4 m", "mañana 02:10", "8 kn", "del E, 090°", "racha 14"),
            texts.map { shown.said(it) },
        )
        assertEquals(View.GONE, shown.text(R.id.river_widget_notice).visibility)
        assertEquals(View.VISIBLE, shown.image(R.id.river_widget_wind_arrow).visibility)
        assertTrue(shown.image(R.id.river_widget_level_arrow).drawable is BitmapDrawable)
        assertTrue(shown.image(R.id.river_widget_wind_arrow).drawable is BitmapDrawable)
        assertEquals("para quien lo escucha", content.spoken, shown.contentDescription.toString())
    }

    @Test
    fun `nada de lo de muestra queda en un widget puesto`() {
        val raw = View.inflate(context, R.layout.river_widget, null)
        val samples = texts.map { raw.said(it) }.filter { it.isNotEmpty() }
        assertEquals("los de muestra, para la lista de widgets", 8, samples.size)
        listOf(show(), show(content.copy(notice = "Crecida", turnWhen = "", knots = null, windFromDeg = null, windFrom = "sin medición", gust = ""))).forEach { shown ->
            assertEquals(emptyList<String>(), texts.map { shown.said(it) }.filter { it in samples })
            listOf(R.id.river_widget_level_arrow, R.id.river_widget_wind_arrow).forEach {
                assertTrue("las flechas de muestra tampoco", shown.image(it).drawable is BitmapDrawable)
            }
        }
    }

    @Test
    fun `de dia va con la tinta de la app y de noche con el rojo`() {
        listOf(false, true).forEach { night ->
            val colors = kailuaColors(night)
            val shown = show(night = night)
            assertEquals(colors.onSurface.toArgb(), shown.text(R.id.river_widget_level).currentTextColor)
            assertEquals(colors.onSurface.toArgb(), shown.text(R.id.river_widget_place).currentTextColor)
            assertEquals(colors.onSurfaceVariant.toArgb(), shown.text(R.id.river_widget_time).currentTextColor)
            assertEquals(colors.onSurfaceVariant.toArgb(), shown.text(R.id.river_widget_gust).currentTextColor)
            assertEquals(if (night) R.drawable.river_widget_night else R.drawable.river_widget_day, shadowOf(shown.background).createdFromResId)
        }
    }

    @Test
    fun `los fondos llevan los colores del tema`() {
        fun color(id: Int) = context.getColor(id)
        val day = kailuaColors(night = false)
        assertEquals(day.surface.toArgb(), color(R.color.river_widget_surface_day))
        assertEquals(day.outlineVariant.toArgb(), color(R.color.river_widget_outline_day))
        assertEquals(day.alert.toArgb(), color(R.color.river_widget_alert_day))
        assertEquals(day.onSurface.toArgb(), color(R.color.river_widget_ink_day))
        assertEquals(day.onSurfaceVariant.toArgb(), color(R.color.river_widget_soft_day))
        val night = kailuaColors(night = true)
        assertEquals(night.surface.toArgb(), color(R.color.river_widget_surface_night))
        assertEquals(night.outlineVariant.toArgb(), color(R.color.river_widget_outline_night))
        assertEquals(night.alert.toArgb(), color(R.color.river_widget_alert_night))
    }

    @Test
    fun `un aviso ocupa su renglon, con el color de los avisos`() {
        listOf(false, true).forEach { night ->
            val notice = show(content.copy(notice = "Crecida: 3,0 m a las 22:10"), night).text(R.id.river_widget_notice)
            assertEquals(View.VISIBLE, notice.visibility)
            assertEquals("Crecida: 3,0 m a las 22:10", notice.text.toString())
            assertEquals(kailuaColors(night).onAlert.toArgb(), notice.currentTextColor)
            assertEquals(if (night) R.drawable.river_widget_notice_night else R.drawable.river_widget_notice_day, shadowOf(notice.background).createdFromResId)
        }
    }

    @Test
    fun `sin viento medido van dos rayas, y sin direccion no hay flecha`() {
        val none = show(content.copy(knots = null, windFromDeg = null, windFrom = "sin medición", gust = ""))
        assertEquals("--", none.said(R.id.river_widget_knots))
        assertEquals("sin medición", none.said(R.id.river_widget_wind_from))
        assertEquals(View.GONE, none.image(R.id.river_widget_wind_arrow).visibility)
        assertNull("ni la de muestra", (none.image(R.id.river_widget_wind_arrow).drawable as BitmapDrawable).bitmap)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `las flechas apuntan hacia donde va el agua y hacia donde sopla el viento`() {
        /** Dónde cae la tinta: -1 si está más arriba o a la izquierda del centro, 1 si más abajo o a la derecha. */
        fun lean(image: ImageView): Pair<Int, Int> {
            val bitmap = (image.drawable as BitmapDrawable).bitmap
            val inked = (0 until bitmap.width).flatMap { x -> (0 until bitmap.height).map { y -> x to y } }.filter { (x, y) -> bitmap.getPixel(x, y) ushr 24 > 128 }
            fun side(values: List<Int>, size: Int) = (values.average() - (size - 1) / 2.0).let { if (it > 0.5) 1 else if (it < -0.5) -1 else 0 }
            return side(inked.map { it.first }, bitmap.width) to side(inked.map { it.second }, bitmap.height)
        }
        fun trend(trend: TideTrend) = lean(show(content.copy(trend = trend)).image(R.id.river_widget_level_arrow))
        fun wind(from: Double) = lean(show(content.copy(windFromDeg = from)).image(R.id.river_widget_wind_arrow))

        // La punta pesa más que la cola: la tinta se carga hacia donde apunta.
        assertEquals("sube", 0 to -1, trend(TideTrend.RISING))
        assertEquals("baja", 0 to 1, trend(TideTrend.FALLING))
        assertEquals("ni sube ni baja: una raya", 0 to 0, trend(TideTrend.STEADY))
        assertEquals("del norte, sopla hacia abajo", 0 to 1, wind(0.0))
        assertEquals("del este, hacia la izquierda", -1 to 0, wind(90.0))
        assertEquals("del sudeste, hacia arriba y a la izquierda", -1 to -1, wind(135.0))
    }

    @Test
    fun `la letra crece con el lugar que le dan`() {
        assertEquals("si el equipo no dice cuánto hay, como en el dibujo", 1f, WidgetSize(0, 0).scale(notice = false))
        assertEquals(1f, WidgetSize(256, 126).scale(notice = false))
        assertEquals(2f, WidgetSize(512, 252).scale(notice = false))
        assertEquals("lo que entre de alto", 1f, WidgetSize(512, 126).scale(notice = false))
        assertEquals("y de ancho", 1f, WidgetSize(256, 400).scale(notice = false))
        assertEquals("con un aviso hay un renglón más", 1f, WidgetSize(256, 152).scale(notice = true))
        assertTrue(WidgetSize(256, 126).scale(notice = true) < 0.85f)
        assertEquals("ni ilegible", 0.7f, WidgetSize(100, 50).scale(notice = false))
        assertEquals("ni enorme", 3f, WidgetSize(4000, 4000).scale(notice = false))

        val density = context.resources.displayMetrics.density
        val small = show(size = WidgetSize(256, 126))
        val big = show(size = WidgetSize(512, 252))
        assertEquals(38f * density, small.text(R.id.river_widget_level).textSize, 0.01f)
        assertEquals(76f * density, big.text(R.id.river_widget_level).textSize, 0.01f)
        assertEquals(30f * density, big.text(R.id.river_widget_turn).textSize, 0.01f)
        val arrows = listOf(small, big).map { (it.image(R.id.river_widget_wind_arrow).drawable as BitmapDrawable).bitmap.width }
        assertEquals("y las flechas con ella", arrows[0] * 2, arrows[1])
    }

    @Test
    fun `parada y acostada mide distinto, y lleva un dibujo para cada una`() {
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 256)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 252)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 512)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 126)
        }
        fun level(options: Bundle) = views.build(content, false, options).apply(context, FrameLayout(context)).text(R.id.river_widget_level).textSize
        val density = context.resources.displayMetrics.density
        assertEquals("parada: 256 de ancho", 38f * density, level(options), 0.01f)
        RuntimeEnvironment.setQualifiers("+land")
        assertEquals("acostada: 126 de alto", 38f * density, level(options), 0.01f)
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 252)
        assertEquals("acostada y más alta", 76f * density, level(options), 0.01f)
        assertEquals("sin medidas, uno solo", 38f * density, level(Bundle.EMPTY), 0.01f)
    }

    @Test
    fun `tocarlo abre la app en Rio`() {
        assertFalse("la app de los tests no tiene pantalla que abrir", show().hasOnClickListeners())

        val main = ComponentName(context, "app.kailua.Principal")
        shadowOf(context.packageManager).apply {
            addActivityIfNotPresent(main)
            addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        val shown = show()
        assertTrue(shown.hasOnClickListeners())
        shown.performClick()
        val started = shadowOf(context as android.app.Application).nextStartedActivity
        assertNotNull("tocarlo abre la app", started)
        assertEquals(main, started.component)
        assertTrue(started.getBooleanExtra(RiverWidget.OPEN_RIVER, false))
    }

    @Test
    fun `todos los textos entran en un renglon`() {
        fun all(view: View): List<View> = listOf(view) + ((view as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { all(group.getChildAt(it)) } } ?: emptyList())
        val lines = all(show()).filterIsInstance<TextView>()
        assertEquals(texts.size, lines.size)
        assertTrue(lines.all { it.maxLines == 1 })
        assertNotEquals(0, lines.size)
    }
}

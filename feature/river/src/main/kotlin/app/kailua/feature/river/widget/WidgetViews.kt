package app.kailua.feature.river.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import app.kailua.core.domain.river.TideTrend
import app.kailua.core.ui.NO_DATA
import app.kailua.core.ui.alert
import app.kailua.core.ui.kailuaColors
import app.kailua.core.ui.onAlert
import app.kailua.feature.river.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * El lugar que el equipo le da al widget, en dp. Cero si no lo dice.
 */
internal data class WidgetSize(val widthDp: Int, val heightDp: Int) {

    /**
     * Cuánto agrandar todo para llenar ese lugar: los números, tan grandes como entren.
     *
     * @param notice si hay un aviso, que ocupa un renglón más.
     */
    fun scale(notice: Boolean): Float {
        if (widthDp <= 0 || heightDp <= 0) return 1f
        return min(widthDp / BASE_WIDTH, heightDp / (BASE_HEIGHT + if (notice) NOTICE_HEIGHT else 0f)).coerceIn(MIN_SCALE, MAX_SCALE)
    }

    private companion object {
        /** Lo que mide el dibujo con los tamaños de `river_widget.xml`. */
        const val BASE_WIDTH = 256f
        const val BASE_HEIGHT = 126f
        const val NOTICE_HEIGHT = 26f
        /** Con esto entra, aviso incluido, en el lugar más chico que se le puede dar. */
        const val MIN_SCALE = 0.7f
        const val MAX_SCALE = 3f
    }
}

/**
 * Dibuja el widget. Los colores son los de la app, de día y de noche. No lleva la letra de la app: Android no deja usar una
 * propia en la pantalla de inicio.
 */
internal class WidgetViews @Inject constructor(@param:ApplicationContext private val context: Context) {

    /**
     * @param options lo que el equipo dice del lugar que le dio: no mide lo mismo con la pantalla parada que acostada, así que
     *   van los dos dibujos y el equipo elige.
     */
    fun build(content: WidgetContent, night: Boolean, options: Bundle): RemoteViews {
        val portrait = WidgetSize(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
        val landscape = WidgetSize(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH), options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT))
        return if (portrait == landscape) build(content, night, portrait) else RemoteViews(build(content, night, landscape), build(content, night, portrait))
    }

    fun build(content: WidgetContent, night: Boolean, size: WidgetSize): RemoteViews = RemoteViews(context.packageName, R.layout.river_widget).apply {
        val colors = kailuaColors(night)
        val ink = colors.onSurface.toArgb()
        val soft = colors.onSurfaceVariant.toArgb()
        val scale = size.scale(notice = content.notice != null)
        val arrowPx = (ARROW_DP * scale * context.resources.displayMetrics.density).roundToInt()

        setInt(android.R.id.background, "setBackgroundResource", if (night) R.drawable.river_widget_night else R.drawable.river_widget_day)
        setContentDescription(android.R.id.background, content.spoken)
        open()?.let { setOnClickPendingIntent(android.R.id.background, it) }

        text(R.id.river_widget_place, content.place, ink, SMALL_DP * scale)
        text(R.id.river_widget_time, content.time, soft, SMALL_DP * scale)

        text(R.id.river_widget_notice, content.notice.orEmpty(), colors.onAlert.toArgb(), NOTICE_DP * scale)
        setInt(R.id.river_widget_notice, "setBackgroundResource", if (night) R.drawable.river_widget_notice_night else R.drawable.river_widget_notice_day)
        setViewVisibility(R.id.river_widget_notice, if (content.notice == null) View.GONE else View.VISIBLE)

        text(R.id.river_widget_level, withUnit(content.level, "m", soft), ink, NUMBER_DP * scale)
        val trend = when (content.trend) {
            TideTrend.RISING -> arrow(arrowPx, ink, 0f)
            TideTrend.FALLING -> arrow(arrowPx, ink, 180f)
            TideTrend.STEADY -> dash(arrowPx, ink)
        }
        setImageViewBitmap(R.id.river_widget_level_arrow, trend)
        text(R.id.river_widget_turn, content.turn, ink, LINE_DP * scale)
        text(R.id.river_widget_turn_when, content.turnWhen, soft, LINE_DP * scale)

        text(R.id.river_widget_knots, content.knots?.let { withUnit(it, "kn", soft) } ?: NO_DATA, ink, NUMBER_DP * scale)
        // Apunta hacia donde sopla, con el norte arriba, como en la pantalla. Sin dirección no hay flecha.
        setImageViewBitmap(R.id.river_widget_wind_arrow, content.windFromDeg?.let { arrow(arrowPx, ink, it.toFloat() + 180f) })
        setViewVisibility(R.id.river_widget_wind_arrow, if (content.windFromDeg == null) View.GONE else View.VISIBLE)
        text(R.id.river_widget_wind_from, content.windFrom, ink, LINE_DP * scale)
        text(R.id.river_widget_gust, content.gust, soft, LINE_DP * scale)
    }

    private fun RemoteViews.text(id: Int, text: CharSequence, color: Int, sizeDp: Float) {
        setTextViewText(id, text)
        setTextColor(id, color)
        setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, sizeDp)
    }

    /** La unidad va más chica y más clara, pegada al número: no compite con él. */
    private fun withUnit(value: String, unit: String, unitColor: Int): CharSequence = SpannableStringBuilder(value).apply {
        append(" $unit")
        setSpan(RelativeSizeSpan(UNIT_SIZE), value.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        setSpan(ForegroundColorSpan(unitColor), value.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    /** Tocarlo abre la app en Río. Null si la app no tiene una pantalla que abrir, que no pasa fuera de los tests. */
    private fun open(): PendingIntent? = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
        PendingIntent.getActivity(context, OPEN_REQUEST, it.putExtra(RiverWidget.OPEN_RIVER, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** La flecha de la app (la de Lucide), para arriba y girada [degrees] en el sentido del reloj. */
    private fun arrow(sizePx: Int, color: Int, degrees: Float): Bitmap = draw(sizePx, color) {
        rotate(degrees, ICON / 2, ICON / 2)
        drawPath(
            Path().apply {
                moveTo(5f, 12f)
                lineTo(12f, 5f)
                lineTo(19f, 12f)
                moveTo(12f, 19f)
                lineTo(12f, 5f)
            },
            it,
        )
    }

    /** Ni sube ni baja. */
    private fun dash(sizePx: Int, color: Int): Bitmap = draw(sizePx, color) { drawLine(5f, 12f, 19f, 12f, it) }

    /** Un dibujo de trazo grueso, hecho en una grilla de [ICON] de lado, como los íconos de la app. */
    private fun draw(sizePx: Int, color: Int, shape: Canvas.(Paint) -> Unit): Bitmap {
        val side = sizePx.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.color = color
        }
        Canvas(bitmap).apply { scale(side / ICON, side / ICON) }.shape(paint)
        return bitmap
    }

    private companion object {
        /** Los tamaños de base, los mismos de `river_widget.xml`. */
        const val SMALL_DP = 15f
        const val NOTICE_DP = 14f
        const val NUMBER_DP = 38f
        const val LINE_DP = 15f
        const val ARROW_DP = 26f
        const val UNIT_SIZE = 0.5f
        const val ICON = 24f
        const val STROKE = 2.6f

        /** Distinto del de los avisos, que abren la misma pantalla sin pedirle que vaya a Río. */
        const val OPEN_REQUEST = 4
    }
}

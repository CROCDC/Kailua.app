package app.kailua.feature.panel

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Convierte el arrastre en desplazamientos de la ventana. Mide en coordenadas de pantalla:
 * las locales cambian junto con la ventana y harían temblar el panel.
 */
@SuppressLint("ViewConstructor")
internal class DragFrame(context: Context, private val listener: Listener) : FrameLayout(context) {

    interface Listener {
        fun onDrag(dx: Int, dy: Int)
        fun onDragEnd()
        fun onRotated()
    }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var lastX = 0f
    private var lastY = 0f

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
            anchor(event)
            false
        }
        MotionEvent.ACTION_MOVE -> {
            val dragging = abs(event.rawX - lastX) > slop || abs(event.rawY - lastY) > slop
            if (dragging) anchor(event)
            dragging
        }
        else -> false
    }

    @SuppressLint("ClickableViewAccessibility") // los clics los atienden los botones de adentro
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                listener.onDrag((event.rawX - lastX).roundToInt(), (event.rawY - lastY).roundToInt())
                anchor(event)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> listener.onDragEnd()
        }
        return true
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        listener.onRotated()
    }

    private fun anchor(event: MotionEvent) {
        lastX = event.rawX
        lastY = event.rawY
    }
}

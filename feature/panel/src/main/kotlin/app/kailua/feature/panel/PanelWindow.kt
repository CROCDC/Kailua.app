package app.kailua.feature.panel

import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.kailua.core.domain.panel.PanelPlace

/**
 * Una ventana sobre las demás apps, que se arrastra.
 *
 * Mide lo que mide su contenido y no toma el foco: todo toque fuera de ella le llega directo a
 * la app de abajo, sin atravesarla. Por eso no la alcanza el bloqueo de toques no confiables de
 * Android 12.
 */
internal class PanelWindow(
    private val context: Context,
    private val placeFor: (landscape: Boolean) -> PanelPlace,
    private val onMoved: (place: PanelPlace, landscape: Boolean) -> Unit,
    private val content: @Composable () -> Unit,
) : DragFrame.Listener {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val owner = PanelOwner()
    private val root = DragFrame(context, this)
    private val params = LayoutParams(
        LayoutParams.WRAP_CONTENT,
        LayoutParams.WRAP_CONTENT,
        LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_KEEP_SCREEN_ON,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private val landscape get() = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    fun show() {
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        root.addView(ComposeView(context).apply { setContent(content) })
        moveTo(placeFor(landscape))
        windowManager.addView(root, params)
        owner.resume()
    }

    fun hide() {
        owner.destroy()
        windowManager.removeView(root)
    }

    /** @param fullBrightness también con Navionics adelante se lee al sol. */
    fun setLook(opacity: Float, fullBrightness: Boolean) {
        params.alpha = opacity
        params.screenBrightness =
            if (fullBrightness) LayoutParams.BRIGHTNESS_OVERRIDE_FULL else LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        windowManager.updateViewLayout(root, params)
    }

    override fun onDrag(dx: Int, dy: Int) {
        moveTo(PanelPlace(params.x + dx, params.y + dy))
        windowManager.updateViewLayout(root, params)
    }

    override fun onDragEnd() = onMoved(PanelPlace(params.x, params.y), landscape)

    override fun onRotated() {
        moveTo(placeFor(landscape))
        windowManager.updateViewLayout(root, params)
    }

    /** Nunca fuera de la pantalla: de ahí no se lo podría traer de vuelta. */
    private fun moveTo(place: PanelPlace) {
        val screen = context.resources.displayMetrics
        params.x = place.x.coerceIn(0, (screen.widthPixels - root.width).coerceAtLeast(0))
        params.y = place.y.coerceIn(0, (screen.heightPixels - root.height).coerceAtLeast(0))
    }
}

/** Compose necesita un ciclo de vida, y una ventana suelta no trae ninguno. */
private class PanelOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this).apply { performRestore(null) }

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    fun resume() {
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}

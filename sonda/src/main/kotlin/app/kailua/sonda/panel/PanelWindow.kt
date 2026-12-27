package app.kailua.sonda.panel

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.kailua.sonda.MainActivity
import app.kailua.sonda.ProbeSession

/**
 * El panel sobre las demás apps.
 *
 * La ventana mide lo que mide su contenido y no toma el foco: todo toque fuera de ella le
 * llega directo a la app de abajo, sin atravesarla. Por eso no la alcanza el bloqueo de
 * toques no confiables de Android 12.
 */
class PanelWindow(private val context: Context, private val session: ProbeSession) {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val owner = PanelOwner()
    private val params = LayoutParams(
        LayoutParams.WRAP_CONTENT,
        LayoutParams.WRAP_CONTENT,
        LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_KEEP_SCREEN_ON,
        PixelFormat.OPAQUE,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = START_OFFSET_PX
        y = START_OFFSET_PX
    }

    private val root = DragFrame(context, ::moveBy)

    fun show() {
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        root.addView(
            ComposeView(context).apply {
                setContent {
                    val state by session.state.collectAsStateWithLifecycle()
                    Panel(state, onMark = session::mark, onOpenApp = ::openApp)
                }
            },
        )
        windowManager.addView(root, params)
        owner.resume()
    }

    fun hide() {
        owner.destroy()
        windowManager.removeView(root)
    }

    private fun moveBy(dx: Int, dy: Int) {
        val screen = context.resources.displayMetrics
        params.x = (params.x + dx).coerceIn(0, (screen.widthPixels - root.width).coerceAtLeast(0))
        params.y = (params.y + dy).coerceIn(0, (screen.heightPixels - root.height).coerceAtLeast(0))
        windowManager.updateViewLayout(root, params)
    }

    private fun openApp() {
        context.startActivity(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private companion object {
        const val START_OFFSET_PX = 48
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

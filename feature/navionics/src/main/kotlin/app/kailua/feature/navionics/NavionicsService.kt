package app.kailua.feature.navionics

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Mira la pantalla de Navionics cuando cambia. Android lo prende y lo apaga con el permiso de
 * accesibilidad, y no le avisa de ninguna otra app: está en `navionics_service.xml`.
 */
@AndroidEntryPoint
class NavionicsService : AccessibilityService() {

    @Inject
    lateinit var watch: NavionicsWatch

    /** En otro hilo: Navionics trabada tarda segundos en contestar, y no puede trabar a Kailua. */
    private val scope = CoroutineScope(Dispatchers.Default)

    /** La ventana que cambió. Si se junta más de una, alcanza con la última. */
    private val changed = Channel<Int>(Channel.CONFLATED)

    override fun onCreate() {
        super.onCreate()
        scope.launch { for (window in changed) look(window) }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName == NAVIONICS) changed.trySend(event.windowId)
    }

    /** Solo la ventana de Navionics, aunque haya otra app al lado o el panel encima. */
    private fun look(window: Int) {
        val root = windows.firstOrNull { it.id == window }?.root ?: return
        root.isNavigating()?.let(watch::saw)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        watch.stopped()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

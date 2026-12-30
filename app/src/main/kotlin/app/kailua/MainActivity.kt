package app.kailua

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
import android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
import android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
import android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.Connection
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.ui.KailuaTheme
import app.kailua.feature.routes.RoutesViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var boat: BoatSource

    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var connection: Connection

    /** La misma que usa la pantalla: lo que se carga desde acá aparece ahí. */
    private val routes: RoutesViewModel by viewModels()
    private var showRoutes by mutableStateOf(false)

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Sin el permiso todo corre igual; solo no se ve la notificación.
        askToRunUnrestricted()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(FLAG_KEEP_SCREEN_ON) // timoneando no hay una mano libre para volver a prenderla
        if (savedInstanceState == null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                askToRunUnrestricted()
            }
            if (!intent.getBooleanExtra(STAY_DISCONNECTED, false)) connection.start()
            openRoute(intent)
        }
        setContent {
            // Hasta leer los ajustes no se dibuja nada: de noche, un destello blanco encandila.
            val current by settings.settings.collectAsStateWithLifecycle(initialValue = null)
            current?.let { Kailua(it) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRoute(intent)
    }

    /** Un GPX que se abrió o se compartió desde otra app, como Navionics. */
    private fun openRoute(intent: Intent) {
        // Volver desde las recientes repite el pedido de aquella vez.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val file = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        } ?: return
        routes.import(file.toString())
        showRoutes = true
    }

    @Composable
    private fun Kailua(settings: Settings) {
        LaunchedEffect(settings.night) { enableEdgeToEdge(systemBars(settings.night), systemBars(settings.night)) }
        LaunchedEffect(settings.forceBrightness) {
            window.attributes = window.attributes.apply {
                screenBrightness = if (settings.forceBrightness) BRIGHTNESS_OVERRIDE_FULL else BRIGHTNESS_OVERRIDE_NONE
            }
        }
        val session by boat.session.collectAsStateWithLifecycle()
        KailuaTheme(settings.night) {
            Home(
                session = session,
                night = settings.night,
                onNight = { night -> lifecycleScope.launch { this@MainActivity.settings.setNight(night) } },
                showRoutes = showRoutes,
                onRoutesShown = { showRoutes = false },
            )
        }
    }

    /** Con el ahorro de batería puesto, Android puede cortar la grabación en plena navegación. */
    @SuppressLint("BatteryLife") // es una app que graba horas en segundo plano, y no va a Google Play
    private fun askToRunUnrestricted() {
        if (getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) return
        try {
            startActivity(Intent(ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: ActivityNotFoundException) {
            // Hay equipos sin esa pantalla.
        }
    }

    private fun systemBars(night: Boolean): SystemBarStyle {
        val clear = Color.TRANSPARENT
        return if (night) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
    }

    companion object {
        /** Abrirla conecta sola, salvo que vuelva de actualizarse y estuviera desconectada. */
        const val STAY_DISCONNECTED = "seguir-desconectada"
    }
}

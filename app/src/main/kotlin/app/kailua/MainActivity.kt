package app.kailua

import android.Manifest
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.data.BoatRepository
import app.kailua.core.data.Connection
import app.kailua.core.data.settings.Settings
import app.kailua.core.data.settings.SettingsRepository
import app.kailua.core.ui.KailuaTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var repository: BoatRepository

    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var connection: Connection

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Sin el permiso todo corre igual; solo no se ve la notificación.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            connection.start()
        }
        setContent {
            // Hasta leer los ajustes no se dibuja nada: de noche, un destello blanco encandila.
            val current by settings.settings.collectAsStateWithLifecycle(initialValue = null)
            current?.let { Kailua(it) }
        }
    }

    @Composable
    private fun Kailua(settings: Settings) {
        LaunchedEffect(settings.night) { enableEdgeToEdge(systemBars(settings.night), systemBars(settings.night)) }
        val session by repository.session.collectAsStateWithLifecycle()
        KailuaTheme(settings.night) { Home(session.source) }
    }

    private fun systemBars(night: Boolean): SystemBarStyle {
        val clear = Color.TRANSPARENT
        return if (night) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
    }
}

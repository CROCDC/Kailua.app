package app.kailua.sonda

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

class MainActivity : ComponentActivity() {

    private val session get() = (application as SondaApp).session
    private var canOverlay by mutableStateOf(false)
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Sin el permiso la prueba corre igual; solo no se ve la notificación.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            val state by session.state.collectAsStateWithLifecycle()
            SondaScreen(
                state = state,
                canOverlay = canOverlay,
                onGrantOverlay = ::openOverlaySettings,
                onStart = { host, port -> SondaService.start(this, host, port) },
                onStop = { SondaService.stop(this) },
                onMark = session::mark,
                onShare = { share(state) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        canOverlay = Settings.canDrawOverlays(this)
    }

    private fun openOverlaySettings() = startActivity(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")),
    )

    private fun share(state: ProbeState) {
        val report = File(File(filesDir, "sonda").apply { mkdirs() }, "informe.txt")
        report.writeText(
            state.report(
                listOf(
                    "Sonda Kailua · build ${BuildConfig.VERSION_CODE} (${BuildConfig.GIT_SHA})",
                    "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    "Informe del ${LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS)}",
                ),
            ),
        )
        val files = listOfNotNull(report, session.rawFile?.takeIf { it.exists() })
            .map { FileProvider.getUriForFile(this, "$packageName.archivos", it) }
        val send = Intent(Intent.ACTION_SEND_MULTIPLE)
            .setType("text/plain")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, "Compartir la prueba"))
    }
}

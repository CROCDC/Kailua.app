package app.kailua.core.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.kailua.core.domain.update.Release

/**
 * Lo que hace el botón de instalar. La primera vez Android exige permitir que la app instale: se pide
 * ahí, con el usuario mirando, porque conectada al barco se instala después, en segundo plano.
 */
@Composable
fun rememberInstallAction(install: (Release) -> Unit): (Release) -> Unit {
    val context = LocalContext.current
    fun allowed() = context.packageManager.canRequestPackageInstalls()
    // Hay equipos que cierran la app al darle el permiso: al volver tiene que seguir igual.
    var asked by rememberSaveable(stateSaver = releaseSaver) { mutableStateOf<Release?>(null) }
    val ask = rememberLauncherForActivityResult(StartActivityForResult()) {
        val release = asked
        asked = null
        if (release != null && allowed()) install(release)
    }
    return { release ->
        if (allowed()) {
            install(release)
        } else {
            asked = release
            ask.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
        }
    }
}

private val releaseSaver = listSaver<Release?, Any?>(
    save = { release -> release?.let { listOf(it.build, it.url, it.sha256) }.orEmpty() },
    restore = { (build, url, sha256) -> Release(build as Int, url as String, sha256 as String?) },
)

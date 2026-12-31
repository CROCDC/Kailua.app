package app.kailua

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.RequiresApi
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.logs.AppLogRepository
import app.kailua.core.domain.update.InstalledVersion
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/** Anota lo que hace falta para entender una falla: errores, cierres, memoria y conexión. */
class AppDiagnostics @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val log: AppLog,
    private val saved: AppLogRepository,
    private val installed: InstalledVersion,
    private val boat: BoatSource,
) {
    private val activityManager = context.getSystemService(ActivityManager::class.java)

    /** Una vez, apenas arranca el proceso. */
    fun start() {
        logCrashes()
        // Lo último que alcanzó a anotar el proceso anterior: lo que terminó después es nuevo.
        val lastEntryMs = saved.list().maxOfOrNull { it.modifiedMs } ?: 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) logExitsSince(lastEntryMs)
        log.event(
            "Arranca Kailua ${installed.name}, build ${installed.build} (${installed.commit}), en " +
                "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
        )
        context.registerComponentCallbacks(memoryCallbacks)
    }

    /** Mientras haya conexión. Hasta que se cancele. */
    suspend fun run(appVisible: Flow<Boolean>): Unit = coroutineScope {
        log.event("Se enciende la conexión. ${permissions()}")
        launch { appVisible.distinctUntilChanged().collect { log.event(if (it) "La app está a la vista" else "La app queda atrás") } }
        launch { boat.session.map { it.linkText() }.distinctUntilChanged().collect(log::event) }
        while (true) {
            log.event(memory())
            delay(MEMORY_EVERY_MS)
        }
    }

    private fun logCrashes() {
        val android = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                log.error("La app se cerró por un error, en ${thread.name}. ${memory()}", error)
                copyToDownloads()
            } finally {
                android?.uncaughtException(thread, error) // que la cierre como siempre
            }
        }
    }

    /** Si la app se cae apenas abre no se llega a la pantalla del registro. Una por hora: puede caerse en bucle. */
    private fun copyToDownloads() {
        val mark = File(context.noBackupFilesDir, "error-copiado")
        if (System.currentTimeMillis() - mark.lastModified() in 0 until COPY_EVERY_MS) return
        try {
            saved.list().firstOrNull()?.let(saved::download)
            mark.writeText("")
        } catch (e: Exception) { // ya se está cerrando por otro error: ése es el que importa
            log.event("No se pudo copiar el registro a Descargas: $e")
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun logExitsSince(lastEntryMs: Long) = activityManager.getHistoricalProcessExitReasons(null, 0, 0)
        .filter { it.timestamp > lastEntryMs }
        .sortedBy { it.timestamp }
        .forEach { exit ->
            val at = TIME.format(Instant.ofEpochMilli(exit.timestamp))
            val details = listOfNotNull(exit.description, "estado ${exit.status}", "usaba ${exit.pss / 1024} MB")
            log.event("La vez anterior terminó $at: ${exit.reasonText()} (${details.joinToString()})")
            if (exit.reason == ApplicationExitInfo.REASON_ANR) exit.stacks()?.let { log.event("Qué hacía cuando se colgó:\n$it") }
        }

    /** Android solo la guarda cuando la app se cuelga. El hilo de la pantalla está al principio. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun ApplicationExitInfo.stacks(): String? = try {
        traceInputStream?.bufferedReader()?.use { it.readText().take(MAX_STACKS) }
    } catch (_: IOException) {
        null
    }

    private fun permissions(): String {
        val unrestricted = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
        return "Sin límite de batería: ${unrestricted.text()}. Panel permitido: ${Settings.canDrawOverlays(context).text()}"
    }

    private fun memory(): String {
        val device = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)
        val java = Runtime.getRuntime().run { totalMemory() - freeMemory() }
        val low = if (device.lowMemory) ", QUEDA POCA" else ""
        return "Memoria: la app usa ${Debug.getPss() / 1024} MB (${java.megabytes()} de Java); " +
            "libres ${device.availMem.megabytes()} de ${device.totalMem.megabytes()} MB$low. " +
            "Disco: ${context.filesDir.usableSpace.megabytes()} MB libres"
    }

    private val memoryCallbacks = object : ComponentCallbacks2 {
        override fun onTrimMemory(level: Int) {
            // Ese solo dice que la app dejó de verse.
            if (level != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) log.event("Android pide liberar memoria (nivel $level). ${memory()}")
        }

        @Deprecated("Android la reemplazó por onTrimMemory, pero la sigue pidiendo")
        override fun onLowMemory() = Unit

        override fun onConfigurationChanged(newConfig: Configuration) = Unit
    }

    private companion object {
        const val MEMORY_EVERY_MS = 10 * 60_000L
        const val COPY_EVERY_MS = 60 * 60_000L
        const val MAX_STACKS = 30_000
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
    }
}

private fun Boolean.text() = if (this) "sí" else "NO"

private fun Long.megabytes() = this / (1024 * 1024)

/** Los reintentos no lo cambian: con el gateway apagado llenarían el registro. */
private fun BoatSession.linkText(): String = when {
    source != DataSource.LIVE -> "Datos simulados"
    link == LinkStatus.CONNECTED && recordingEnded -> "Conectado al gateway, grabación terminada a mano"
    link == LinkStatus.CONNECTED -> "Conectado al gateway, ${if (isRecording) "grabando" else "SIN GRABAR"}"
    link == LinkStatus.WAITING_WIFI -> "Sin WiFi"
    link == LinkStatus.DISCONNECTED -> "Desconectado"
    else -> "Sin conexión al gateway" + lastDrop?.let { ": ${it.label}" }.orEmpty()
}

@RequiresApi(Build.VERSION_CODES.R)
private fun ApplicationExitInfo.reasonText(): String = when (reason) {
    ApplicationExitInfo.REASON_CRASH -> "se cerró por un error"
    ApplicationExitInfo.REASON_CRASH_NATIVE -> "se cerró por un error nativo"
    ApplicationExitInfo.REASON_ANR -> "se colgó"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "Android la cerró por falta de memoria"
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Android la cerró por gastar de más"
    ApplicationExitInfo.REASON_SIGNALED -> "el sistema la mató"
    ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> "la cerraron a mano o se actualizó"
    else -> "motivo $reason de Android"
}

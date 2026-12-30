package app.kailua.core.data.update

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.resume

internal fun interface ApkInstaller {
    /**
     * Si sale bien no vuelve: Android cierra la app.
     *
     * @param onConfirm recibe cómo volver a mostrar la confirmación de Android, cuando la pide.
     */
    @Throws(IOException::class)
    suspend fun install(apk: File, onConfirm: (show: () -> Unit) -> Unit)
}

/**
 * Desde Android 12 una app se puede actualizar a sí misma sin preguntar. Antes, o si falta el
 * permiso de instalar, Android muestra su confirmación. Que la firma sea la misma lo exige él.
 */
internal class SystemApkInstaller @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ApkInstaller {

    private val installer = context.packageManager.packageInstaller

    override suspend fun install(apk: File, onConfirm: (show: () -> Unit) -> Unit) {
        val id = withContext(Dispatchers.IO) { stage(apk) }
        val problem = commit(id, onConfirm)
        if (problem != null) throw IOException(problem)
    }

    private fun stage(apk: File): Int {
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName) // otra app no se instala por acá
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("kailua.apk", 0, apk.length()).use { output ->
                apk.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
        }
        return id
    }

    /** @return qué salió mal, o null. */
    private suspend fun commit(id: Int, onConfirm: (show: () -> Unit) -> Unit): String? = suspendCancellableCoroutine { continuation ->
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(received: Context, intent: Intent) {
                if (!intent.hasExtra(PackageInstaller.EXTRA_STATUS)) return // no es una respuesta
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    val screen = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                    val show = { context.startActivity(screen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    onConfirm(show)
                    show() // con la app atrás Android no la muestra, y no avisa
                    return // falta el resultado
                }
                context.unregisterReceiver(this)
                val problem = when (status) {
                    PackageInstaller.STATUS_SUCCESS -> null
                    PackageInstaller.STATUS_FAILURE_ABORTED -> "se canceló"
                    PackageInstaller.STATUS_FAILURE_STORAGE -> "no hay lugar en el equipo"
                    else -> intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Android la rechazó"
                }
                if (continuation.isActive) continuation.resume(problem)
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        installer.openSession(id).use { it.commit(resultIntent(id).intentSender) }
    }

    @SuppressLint("MutableImplicitPendingIntent") // va a este paquete, y Android le agrega el resultado
    private fun resultIntent(id: Int): PendingIntent {
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(context, id, Intent(ACTION).setPackage(context.packageName), mutable)
    }

    private companion object {
        const val ACTION = "app.kailua.RESULTADO_DE_INSTALAR"
    }
}

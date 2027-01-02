package app.kailua

import android.app.ActivityManager
import android.content.Context
import app.kailua.core.domain.Connection
import app.kailua.core.domain.logs.AppLog
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Apagarla del todo: suelta el gateway, saca el aviso y el panel, y la cierra. Al abrirla vuelve a conectar sola. */
@Singleton
class TurnOff @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val connection: Connection,
    private val log: AppLog,
) {
    /**
     * Android tarda un rato en darla por oculta. Si justo esperaba soltar el barco para actualizarse, sin
     * esto se abriría sola después de instalar.
     */
    @Volatile
    var isOff = false
        private set

    fun now() {
        log.event("Apagada a mano")
        isOff = true
        connection.stop()
        context.getSystemService(ActivityManager::class.java).appTasks.forEach { it.finishAndRemoveTask() }
    }

    fun opened() {
        isOff = false
    }
}

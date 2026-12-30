package app.kailua.core.data

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Looper
import app.kailua.core.data.update.SystemApkInstaller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SystemApkInstallerTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() = scope.cancel()

    private var confirm: (() -> Unit)? = null

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun install(): Deferred<Unit> {
        val apk = folder.newFile().apply { writeText("apk") }
        val result = scope.async { SystemApkInstaller(app).install(apk) { confirm = it } }
        until { shadowOf(app).registeredReceivers.any { it.intentFilter.hasAction(ACTION) } }
        return result
    }

    private fun until(condition: () -> Boolean) {
        val limit = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            check(System.nanoTime() < limit) { "No pasó" }
            Thread.sleep(5)
            idle()
        }
    }

    private fun answer(status: Int, message: String? = null, confirm: Intent? = null) {
        app.sendBroadcast(
            Intent(ACTION).setPackage(app.packageName)
                .putExtra(PackageInstaller.EXTRA_STATUS, status)
                .putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, message)
                .putExtra(Intent.EXTRA_INTENT, confirm),
        )
        idle()
    }

    private fun problemOf(result: Deferred<Unit>): String? {
        until { result.isCompleted }
        return result.getCompletionExceptionOrNull()?.message
    }

    @Test
    fun `si Android quiere confirmar, muestra su pantalla y sigue esperando`() {
        val result = install()
        val session = app.packageManager.packageInstaller.mySessions.first()
        assertEquals("solo Kailua", app.packageName, session.appPackageName)
        answer(PackageInstaller.STATUS_PENDING_USER_ACTION, confirm = Intent("confirmar"))
        assertEquals("confirmar", shadowOf(app).nextStartedActivity.action)
        assertFalse(result.isCompleted)
        checkNotNull(confirm)()
        assertEquals("se puede volver a mostrar", "confirmar", shadowOf(app).nextStartedActivity.action)
        answer(PackageInstaller.STATUS_SUCCESS)
        assertNull(problemOf(result))
    }

    @Test
    fun `cada falla dice por que`() {
        fun failure(status: Int, message: String? = null) = install().also { answer(status, message) }.let(::problemOf)
        assertEquals("se canceló", failure(PackageInstaller.STATUS_FAILURE_ABORTED))
        assertEquals("no hay lugar en el equipo", failure(PackageInstaller.STATUS_FAILURE_STORAGE))
        assertEquals("firma distinta", failure(PackageInstaller.STATUS_FAILURE_INVALID, "firma distinta"))
        assertEquals("Android la rechazó", failure(PackageInstaller.STATUS_FAILURE))
    }

    private companion object {
        const val ACTION = "app.kailua.RESULTADO_DE_INSTALAR"
    }
}

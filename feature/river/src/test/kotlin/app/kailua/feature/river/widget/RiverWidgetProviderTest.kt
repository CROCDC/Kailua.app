package app.kailua.feature.river.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.river.RiverRepository
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeRiverRepository
import app.kailua.core.testing.FakeSettingsRepository
import app.kailua.feature.river.HomeWidget
import app.kailua.feature.river.R
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import javax.inject.Inject

/** Lo que manda Android, hasta el dibujo, con el armado de verdad. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class RiverWidgetProviderTest {

    @get:Rule
    val hilt = HiltAndroidRule(this)

    private val fakeRiver = FakeRiverRepository()
    private val fakeLog = FakeAppLog()

    @BindValue
    val river: RiverRepository = fakeRiver

    @BindValue
    val settings: SettingsRepository = FakeSettingsRepository()

    @BindValue
    val log: AppLog = fakeLog

    @Inject lateinit var widget: RiverWidget
    @Inject lateinit var offered: HomeWidget

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val launcher = shadowOf(AppWidgetManager.getInstance(context))
    private val provider = ComponentName(context, RiverWidgetProvider::class.java)

    @Before
    fun setUp() {
        launcher.setRequestPinAppWidgetSupported(true)
        hilt.inject()
    }

    /** Como le avisa Android. */
    private fun tell(action: String, extras: Intent.() -> Unit = {}) {
        context.sendBroadcast(Intent(action).setComponent(provider).apply(extras))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun level(id: Int): TextView? = launcher.getViewFor(id)?.findViewById(R.id.river_widget_level)

    private fun await(what: String, condition: () -> Boolean) {
        val until = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < until) { "No pasó: $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    @Test
    fun `al agregarlo se dibuja y deja de ofrecerse, y al sacarlo se ofrece de nuevo`() {
        assertSame("la pantalla ofrece este mismo widget", widget, offered)
        assertTrue(offered.canAdd.value)

        launcher.bindAppWidgetId(7, provider)
        tell(AppWidgetManager.ACTION_APPWIDGET_UPDATE) { putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(7)) }
        await("el dibujo") { level(7)?.text?.toString()?.endsWith(" m") == true }
        assertFalse(offered.canAdd.value)
        await("y de paso se baja lo nuevo") { fakeRiver.refreshes == 1 }

        ReflectionHelpers.getField<MutableMap<Int, *>>(launcher, "widgetInfos").clear()
        tell(AppWidgetManager.ACTION_APPWIDGET_DELETED) { putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 7) }
        await("se ofrece de nuevo") { offered.canAdd.value }
        assertEquals("nada falló, y la app recién arrancaba", listOf("Android la arrancó para dibujar el widget del río"), fakeLog.entries.toList())
    }

    @Test
    fun `al cambiarle el tamano se dibuja de nuevo, con la letra que entre`() {
        launcher.bindAppWidgetId(7, provider)
        tell(AppWidgetManager.ACTION_APPWIDGET_UPDATE) { putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(7)) }
        await("el dibujo") { level(7) != null }
        val before = level(7)!!.textSize

        val bigger = Bundle().apply {
            listOf(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH).forEach { putInt(it, 512) }
            // Sin nada bajado hay un aviso, que ocupa su renglón: el dibujo mide 152 de alto.
            listOf(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).forEach { putInt(it, 304) }
        }
        AppWidgetManager.getInstance(context).updateAppWidgetOptions(7, bigger)
        tell(AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED) {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 7)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, bigger)
        }
        await("el doble de grande") { level(7)?.textSize == before * 2 }
    }
}

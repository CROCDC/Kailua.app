package app.kailua

import android.app.Application
import app.kailua.feature.river.widget.RiverWidget
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class KailuaApp : Application() {

    @Inject
    lateinit var diagnostics: AppDiagnostics

    @Inject
    lateinit var riverWidget: RiverWidget

    override fun onCreate() {
        super.onCreate()
        diagnostics.start()
        riverWidget.start()
    }
}

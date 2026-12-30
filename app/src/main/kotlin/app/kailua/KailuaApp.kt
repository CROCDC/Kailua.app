package app.kailua

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class KailuaApp : Application() {

    @Inject
    lateinit var diagnostics: AppDiagnostics

    override fun onCreate() {
        super.onCreate()
        diagnostics.start()
    }
}

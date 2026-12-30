package app.kailua.core.data

import android.content.ContentResolver
import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import app.kailua.core.data.logs.LogStore
import app.kailua.core.data.source.BoatNetwork
import app.kailua.core.data.source.wifiSockets
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.time.Instant
import javax.inject.Qualifier
import javax.inject.Singleton

/** Vive lo que vive el proceso. */
@Qualifier
annotation class AppScope

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    @AppScope
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    fun monotonicClock() = MonotonicClock(SystemClock::elapsedRealtime)

    @Provides
    fun wallClock() = WallClock(Instant::now)

    @Provides
    fun contentResolver(@ApplicationContext context: Context): ContentResolver = context.contentResolver

    @Provides
    @Singleton
    fun logStore(@ApplicationContext context: Context, clock: WallClock) =
        LogStore(File(context.filesDir, LOGS_DIR), clock)

    @Provides
    @Singleton
    fun preferences(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("ajustes") }

    /** También es la carpeta que comparte el FileProvider de la app. */
    const val LOGS_DIR = "registros"
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    fun boatNetwork(@ApplicationContext context: Context) = BoatNetwork { wifiSockets(context) }
}

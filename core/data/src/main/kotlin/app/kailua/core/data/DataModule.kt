package app.kailua.core.data

import android.content.ContentResolver
import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import app.kailua.core.data.logs.LogStore
import app.kailua.core.data.source.BoatNetwork
import app.kailua.core.data.source.BoatSources
import app.kailua.core.data.source.SourceFactory
import app.kailua.core.data.source.wifiSockets
import app.kailua.core.data.logs.FileAppLog
import app.kailua.core.data.logs.FileAppLogRepository
import app.kailua.core.data.logs.FileLogRepository
import app.kailua.core.data.panel.DataStorePanelRepository
import app.kailua.core.data.river.Internet
import app.kailua.core.data.river.PhoneInternet
import app.kailua.core.data.river.SavedRiverRepository
import app.kailua.core.data.routes.RoomRouteRepository
import app.kailua.core.data.routes.RouteDao
import app.kailua.core.data.routes.SavedRouteForecastRepository
import app.kailua.core.data.settings.DataStoreSettingsRepository
import app.kailua.core.data.trips.BoatTripRecorder
import app.kailua.core.data.trips.RoomTripRepository
import app.kailua.core.data.trips.TripDao
import app.kailua.core.data.trips.TripDatabase
import app.kailua.core.data.update.ApkInstaller
import app.kailua.core.data.update.BackgroundUpdater
import app.kailua.core.data.update.GithubReleaseRepository
import app.kailua.core.data.update.SystemApkInstaller
import app.kailua.core.domain.BoatRepository
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.logs.AppLogRepository
import app.kailua.core.domain.logs.LogRepository
import app.kailua.core.domain.panel.PanelRepository
import app.kailua.core.domain.river.RiverRepository
import app.kailua.core.domain.routes.RouteForecastRepository
import app.kailua.core.domain.routes.RouteRepository
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.domain.trips.TripRecorder
import app.kailua.core.domain.trips.TripRepository
import app.kailua.core.domain.update.ReleaseRepository
import app.kailua.core.domain.update.Updater
import dagger.Binds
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
internal annotation class AppScope

@Module
@InstallIn(SingletonComponent::class)
internal object DataModule {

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
    fun appLog(@ApplicationContext context: Context, clock: WallClock) =
        FileAppLog(File(context.filesDir, APP_LOG_DIR), clock)

    @Provides
    @Singleton
    fun preferences(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("ajustes") }

    @Provides
    @Singleton
    fun tripDatabase(@ApplicationContext context: Context): TripDatabase =
        Room.databaseBuilder(context, TripDatabase::class.java, TripDatabase.NAME).build()

    @Provides
    fun tripDao(database: TripDatabase): TripDao = database.trips()

    @Provides
    fun routeDao(database: TripDatabase): RouteDao = database.routes()

    // También están en `res/xml/registros.xml`, para compartirlas.
    private const val LOGS_DIR = "registros"
    private const val APP_LOG_DIR = "registro-app"
}

/** Qué implementación usa cada puerto del dominio. */
@Module
@InstallIn(SingletonComponent::class)
internal interface RepositoriesModule {
    @Binds fun sources(factory: SourceFactory): BoatSources
    @Binds fun boat(repository: DefaultBoatRepository): BoatRepository
    @Binds fun boatSource(repository: BoatRepository): BoatSource
    @Binds fun settings(repository: DataStoreSettingsRepository): SettingsRepository
    @Binds fun panel(repository: DataStorePanelRepository): PanelRepository
    @Binds fun logs(repository: FileLogRepository): LogRepository
    @Binds fun appLog(log: FileAppLog): AppLog
    @Binds fun appLogs(repository: FileAppLogRepository): AppLogRepository
    @Binds fun river(repository: SavedRiverRepository): RiverRepository
    @Binds fun trips(repository: RoomTripRepository): TripRepository
    @Binds fun routes(repository: RoomRouteRepository): RouteRepository
    @Binds fun routeForecasts(repository: SavedRouteForecastRepository): RouteForecastRepository
    @Binds fun tripRecorder(recorder: BoatTripRecorder): TripRecorder
    @Binds fun installer(installer: SystemApkInstaller): ApkInstaller
    @Binds fun updater(updater: BackgroundUpdater): Updater
    @Binds fun releases(repository: GithubReleaseRepository): ReleaseRepository
}

/** Aparte y pública, para que los tests de la app la reemplacen. */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    fun boatNetwork(@ApplicationContext context: Context) = BoatNetwork { wifiSockets(context) }

    @Provides
    fun internet(@ApplicationContext context: Context): Internet = PhoneInternet(context)
}

package app.kailua

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import app.kailua.core.data.update.ReleaseAddresses
import app.kailua.core.domain.Connection
import app.kailua.core.domain.update.AppVisibility
import app.kailua.core.domain.update.InstalledVersion
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    fun connection(@ApplicationContext context: Context): Connection = object : Connection {
        override fun start() = BoatService.start(context)
        override fun stop() = BoatService.stop(context)
    }

    @Provides
    fun visibility(turnOff: TurnOff) = AppVisibility {
        !turnOff.isOff && ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    }

    @Provides
    fun installedVersion() = InstalledVersion(
        name = BuildConfig.VERSION_NAME,
        build = BuildConfig.VERSION_CODE,
        commit = BuildConfig.GIT_SHA,
        downloadPage = "https://github.com/CROCDC/Kailua.app/releases/tag/ultima",
    )

    /** La publicación `ultima`, que mueve el workflow de GitHub con cada build de `main`. */
    @Provides
    fun releaseAddresses() = ReleaseAddresses(BuildConfig.RELEASE_ADDRESSES.toList())
}

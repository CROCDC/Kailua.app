package app.kailua

import android.content.Context
import app.kailua.core.data.update.ReleaseApi
import app.kailua.core.domain.Connection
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
    fun installedVersion() = InstalledVersion(
        name = BuildConfig.VERSION_NAME,
        build = BuildConfig.VERSION_CODE,
        commit = BuildConfig.GIT_SHA,
        downloadPage = "https://github.com/$REPO/releases/tag/$RELEASE_TAG",
    )

    @Provides
    fun releaseApi() = ReleaseApi("https://api.github.com/repos/$REPO/releases/tags/$RELEASE_TAG")

    private const val REPO = "CROCDC/Kailua.app"

    /** La que mueve el workflow de GitHub con cada build de `main`. */
    private const val RELEASE_TAG = "ultima"
}

package app.kailua.core.domain.update

import javax.inject.Inject

/** @property downloadPage donde bajar la última a mano. */
data class InstalledVersion(val name: String, val build: Int, val commit: String, val downloadPage: String)

/**
 * Una versión publicada y la dirección de su APK.
 *
 * @property sha256 la huella del APK, si quien lo publica la da.
 */
data class Release(val build: Int, val url: String, val sha256: String? = null)

fun interface ReleaseRepository {
    /** La más nueva, o null si no se pudo averiguar. */
    suspend fun latest(): Release?
}

sealed interface UpdateStatus {
    data class Available(val release: Release) : UpdateStatus
    data object UpToDate : UpdateStatus

    /** No se pudo averiguar, que no es lo mismo que estar al día. */
    data object Unknown : UpdateStatus
}

class CheckForUpdate @Inject constructor(
    private val installed: InstalledVersion,
    private val releases: ReleaseRepository,
) {
    suspend operator fun invoke(): UpdateStatus {
        val latest = releases.latest() ?: return UpdateStatus.Unknown
        return if (latest.build > installed.build) UpdateStatus.Available(latest) else UpdateStatus.UpToDate
    }
}

package app.kailua.feature.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.domain.update.CheckForUpdate
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.domain.update.UpdateStatus
import app.kailua.core.domain.update.Updater
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Al abrir la app baja la versión nueva, si hay, sin preguntar ni avisar. Mientras no lo logre insiste:
 * seguido al principio, porque la red puede estar levantando, y después cada tanto. Lo único que se
 * pregunta es si se instala, cuando ya está descargada y no se está en el barco.
 */
@HiltViewModel
class UpdateViewModel @Inject constructor(
    private val checkForUpdate: CheckForUpdate,
    private val updater: Updater,
) : ViewModel() {

    val progress: StateFlow<UpdateProgress> = updater.progress

    private val rejected = MutableStateFlow<Release?>(null)

    /**
     * La versión que se ofrece instalar, o null. Recién abierta la app todavía no encontró el barco:
     * sin la espera, a bordo el cartel aparecería un instante, justo cuando se va a tocar otra cosa.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val offer: StateFlow<Release?> = progress
        .map { (it as? UpdateProgress.Ready)?.release }
        .distinctUntilChanged()
        .transformLatest { release ->
            if (release != null) delay(SETTLE_MS)
            emit(release)
        }
        .combine(rejected) { release, rejected -> release.takeIf { it != rejected } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            val waits = RETRIES_MS.iterator()
            while (!download()) delay(if (waits.hasNext()) waits.next() else LATER_MS)
        }
    }

    /** @return false si hay que volver a probar. */
    private suspend fun download(): Boolean = when (val status = checkForUpdate()) {
        UpdateStatus.Unknown -> false
        UpdateStatus.UpToDate -> true
        is UpdateStatus.Available -> {
            updater.download(status.release)
            val end = progress.first { it !is UpdateProgress.Downloading }
            end !is UpdateProgress.Failed || end.accepted // ésa ya se avisó, y tiene su botón
        }
    }

    fun install(release: Release) = updater.install(release)

    fun confirm() = updater.confirm()

    fun notNow() {
        rejected.value = offer.value
    }

    companion object {
        const val SETTLE_MS = 10_000L
        const val LATER_MS = 30 * 60_000L
        private val RETRIES_MS = listOf(5_000L, 15_000L, 30_000L)
    }
}

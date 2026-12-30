package app.kailua.feature.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.domain.update.CheckForUpdate
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.domain.update.UpdateStatus
import app.kailua.core.domain.update.Updater
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Pregunta al arrancar si hay una versión nueva. Si no hay respuesta insiste, porque la red puede
 * estar levantando, pero solo el primer minuto: navegando, el diálogo taparía los instrumentos.
 */
@HiltViewModel
class UpdateViewModel @Inject constructor(
    checkForUpdate: CheckForUpdate,
    private val updater: Updater,
) : ViewModel() {

    /** La versión que se está ofreciendo, o null. */
    private val _offer = MutableStateFlow<Release?>(null)
    val offer: StateFlow<Release?> = _offer.asStateFlow()

    val progress: StateFlow<UpdateProgress> = updater.progress

    init {
        viewModelScope.launch {
            var status = checkForUpdate()
            for (waitMs in RETRIES_MS) {
                if (status != UpdateStatus.Unknown) break
                delay(waitMs)
                status = checkForUpdate()
            }
            if (status is UpdateStatus.Available && progress.value == UpdateProgress.Idle) _offer.value = status.release
        }
    }

    fun update(release: Release) {
        _offer.value = null
        updater.update(release)
    }

    fun confirm() = updater.confirm()

    fun notNow() {
        _offer.value = null
    }

    private companion object {
        val RETRIES_MS = listOf(5_000L, 15_000L, 30_000L)
    }
}

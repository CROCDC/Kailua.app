package app.kailua.feature.status

import androidx.lifecycle.ViewModel
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.Connection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class StatusViewModel @Inject constructor(
    boat: BoatSource,
    private val connection: Connection,
) : ViewModel() {
    val session: StateFlow<BoatSession> = boat.session

    fun connect() = connection.start()
    fun disconnect() = connection.stop()
}

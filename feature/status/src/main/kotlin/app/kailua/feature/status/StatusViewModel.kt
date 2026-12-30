package app.kailua.feature.status

import androidx.lifecycle.ViewModel
import app.kailua.core.data.BoatRepository
import app.kailua.core.data.BoatSession
import app.kailua.core.data.Connection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class StatusViewModel @Inject constructor(
    repository: BoatRepository,
    private val connection: Connection,
) : ViewModel() {
    val session: StateFlow<BoatSession> = repository.session

    fun connect() = connection.start()
    fun disconnect() = connection.stop()
}

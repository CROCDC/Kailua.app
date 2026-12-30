package app.kailua.feature.instruments

import androidx.lifecycle.ViewModel
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class InstrumentsViewModel @Inject constructor(boat: BoatSource) : ViewModel() {
    val session: StateFlow<BoatSession> = boat.session
}

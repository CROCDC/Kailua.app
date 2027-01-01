package app.kailua.feature.navionics

import android.os.SystemClock
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.trips.ChartWatch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Lo último que se vio en Navionics. */
@Singleton
class NavionicsWatch @Inject constructor(private val log: AppLog) : ChartWatch {
    private val _lastNavigatingMs = MutableStateFlow<Long?>(null)
    override val lastNavigatingMs: StateFlow<Long?> = _lastNavigatingMs.asStateFlow()

    /** Null hasta que se lo vea. */
    private val _navigating = MutableStateFlow<Boolean?>(null)
    val navigating: StateFlow<Boolean?> = _navigating.asStateFlow()

    fun saw(navigating: Boolean) {
        if (_navigating.value != navigating) {
            log.event(if (navigating) "Navionics: hay una ruta activa o un trazado en curso" else "Navionics: sin ruta ni trazado")
        }
        _navigating.value = navigating
        _lastNavigatingMs.value = if (navigating) SystemClock.elapsedRealtime() else null
    }

    /** Sin el permiso no se puede saber más nada. */
    fun stopped() {
        _navigating.value = null
        _lastNavigatingMs.value = null
    }
}

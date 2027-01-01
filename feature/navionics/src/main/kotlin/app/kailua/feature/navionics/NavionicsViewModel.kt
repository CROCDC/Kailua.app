package app.kailua.feature.navionics

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@HiltViewModel
class NavionicsViewModel @Inject constructor(
    private val permission: NavionicsPermission,
    watch: NavionicsWatch,
) : ViewModel() {

    /** Null hasta que se vea Navionics. */
    val navigating: StateFlow<Boolean?> = watch.navigating

    private val _granted = MutableStateFlow(permission.granted)
    val granted: StateFlow<Boolean> = _granted.asStateFlow()

    /** Android no avisa cuando lo dan: se mira al volver a la app. */
    fun checkPermission() {
        _granted.value = permission.granted
    }

    fun askPermission() = permission.ask()
    fun openAppInfo() = permission.openAppInfo()
}

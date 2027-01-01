package app.kailua.feature.river

import kotlinx.coroutines.flow.MutableStateFlow

/** Se deja agregar una vez, como el de verdad: después ya no se ofrece. */
class FakeHomeWidget(canAdd: Boolean = false) : HomeWidget {
    override val canAdd = MutableStateFlow(canAdd)

    @Volatile
    var added = 0

    override suspend fun add() {
        added++
        canAdd.value = false
    }
}

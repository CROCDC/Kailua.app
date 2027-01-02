package app.kailua.core.ui

import app.kailua.core.domain.update.UpdateProgress

/** Cómo viene la actualización, o null si no hay ninguna en curso. */
fun UpdateProgress.updateText(): String? = when (this) {
    UpdateProgress.Idle -> null
    is UpdateProgress.Downloading -> "Descargando el build ${release.build}: $percent %"
    is UpdateProgress.WaitingToLeaveBoat ->
        "Build ${release.build} descargado. ${if (accepted) "Se instala" else "Se puede instalar"} cuando te desconectes del barco."
    is UpdateProgress.Ready -> "Build ${release.build} descargado, listo para instalar."
    is UpdateProgress.Installing -> "Instalando el build ${release.build}. La app se cierra un momento."
    is UpdateProgress.WaitingForConfirmation -> "Android pide que confirmes el build ${release.build}."
    is UpdateProgress.Failed -> "No se pudo actualizar: $reason."
}

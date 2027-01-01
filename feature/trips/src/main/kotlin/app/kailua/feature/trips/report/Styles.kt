package app.kailua.feature.trips.report

import app.kailua.core.ui.kailuaColors
import app.kailua.core.ui.stale
import app.kailua.core.ui.track

/** Los colores de día de la app, que son los que se leen en papel. Azul, a vela; lo demás, tinta. */
internal object Inks {
    private val colors = kailuaColors(night = false)
    val paper = colors.surface
    val ink = colors.onSurface
    val soft = colors.onSurfaceVariant
    val faint = colors.stale
    val rule = colors.outlineVariant
    val band = colors.track
    val panel = colors.surfaceContainer
    val sail = colors.primary
    val sailLight = colors.secondaryContainer
}

internal object Styles {
    val title = Style(19f, Face.BOLD)
    val section = Style(12f, Face.BOLD)
    val figure = Style(14f, Face.BOLD)
    val body = Style(10f)
    val label = Style(8f, Face.BOLD)
    val small = Style(7.5f)
    val number = Style(7.5f, Face.BOLD)
}

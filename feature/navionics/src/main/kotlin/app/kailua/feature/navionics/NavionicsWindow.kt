package app.kailua.feature.navionics

import android.view.accessibility.AccessibilityNodeInfo

internal const val NAVIONICS = "it.navionics.singleAppMarineLakesHD"

/**
 * Si en esta ventana de Navionics hay una ruta activa o un trazado en curso. Null si no se puede
 * saber: un menú, un cartel, o el teléfono acostado, que esconde la consola de la ruta.
 *
 * Se mira por el nombre de cada vista, que no depende del idioma. Visto en la versión 24.5.1:
 * - El botón del trazado queda elegido mientras graba, y también en pausa.
 * - La consola de la ruta está solo mientras se la navega, no mientras se la planifica. El botón de
 *   la ruta, en cambio, queda elegido con cualquier ruta a la vista: solo, no alcanza.
 */
internal fun AccessibilityNodeInfo.isNavigating(): Boolean? {
    val track = view("trackButton")
    return when {
        track?.isSelected == true || view(PHONE_ROUTE) != null || view(TABLET_ROUTE) != null -> true
        track == null || view("routeButton")?.isSelected == true -> null
        else -> false
    }
}

private fun AccessibilityNodeInfo.view(name: String): AccessibilityNodeInfo? =
    findAccessibilityNodeInfosByViewId("$NAVIONICS:id/$name").firstOrNull { it.isVisibleToUser }

private const val PHONE_ROUTE = "route_navigation_console"
private const val TABLET_ROUTE = "route_navigation_hd_console"

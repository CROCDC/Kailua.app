package app.kailua.feature.navionics

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** El permiso de mirar la pantalla de Navionics. Solo se da en los ajustes de Android. */
class NavionicsPermission @Inject constructor(@param:ApplicationContext private val context: Context) {

    val granted: Boolean
        get() = context.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == context.packageName }

    fun ask() = open(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    /**
     * La lista de apps de los ajustes. Ahí se destraba lo que Android restringe por no venir de una tienda. Abrir desde acá los
     * datos de la app no sirve: hay equipos que así no muestran la opción.
     */
    fun openApps() = try {
        open(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS)
    } catch (_: ActivityNotFoundException) { // no todos los equipos la tienen
        open(Settings.ACTION_SETTINGS)
    }

    private fun open(screen: String) = context.startActivity(Intent(screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

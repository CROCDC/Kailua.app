package app.kailua.feature.navionics

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.net.Uri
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

    fun ask() = open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    /** Ahí se destraba lo que Android restringe por no venir de una tienda. */
    fun openAppInfo() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))

    private fun open(intent: Intent) = context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

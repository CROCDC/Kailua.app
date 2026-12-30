package app.kailua.feature.panel

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** El permiso de mostrarse sobre otras apps. Solo se da en los ajustes de Android. */
class PanelPermission @Inject constructor(@param:ApplicationContext private val context: Context) {

    val granted: Boolean get() = Settings.canDrawOverlays(context)

    fun ask() = context.startActivity(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

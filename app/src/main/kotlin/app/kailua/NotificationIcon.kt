package app.kailua

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap

/** Ya dibujado, y no como recurso: ver [BoatNotification]. */
fun notificationIcon(context: Context): IconCompat =
    IconCompat.createWithBitmap(ContextCompat.getDrawable(context, R.drawable.ic_notification)!!.toBitmap())

package app.kailua.feature.river.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Por acá avisa Android: cuando agregan el widget, le cambian el tamaño o lo sacan, y cada media hora. */
@AndroidEntryPoint
class RiverWidgetProvider : AppWidgetProvider() {

    @Inject
    lateinit var widget: RiverWidget

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh()

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = refresh()

    override fun onDeleted(context: Context, ids: IntArray) = widget.check()

    /** Dibujarlo lleva leer del disco y, si se puede, bajar: se le pide a Android que espere, y se le avisa al terminar. */
    private fun refresh() {
        val waiting: PendingResult? = goAsync()
        widget.tick { waiting?.finish() }
    }
}

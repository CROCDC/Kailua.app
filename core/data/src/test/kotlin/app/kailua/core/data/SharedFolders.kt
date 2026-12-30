package app.kailua.core.data

import androidx.core.content.FileProvider

/** FileProvider guarda las carpetas de la primera app que lo usó, y en cada test es otra. */
internal fun forgetSharedFolders() {
    val cache = FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
    (cache.get(null) as MutableMap<*, *>).clear()
}

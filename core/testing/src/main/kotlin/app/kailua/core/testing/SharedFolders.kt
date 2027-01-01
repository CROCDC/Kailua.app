package app.kailua.core.testing

/** FileProvider guarda las carpetas de la primera app que lo usó, y en cada test es otra. Por su nombre, porque este módulo no conoce Android. */
fun forgetSharedFolders() {
    val cache = Class.forName("androidx.core.content.FileProvider").getDeclaredField("sCache").apply { isAccessible = true }
    (cache.get(null) as MutableMap<*, *>).clear()
}

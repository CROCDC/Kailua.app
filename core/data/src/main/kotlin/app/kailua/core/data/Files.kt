package app.kailua.core.data

import android.util.AtomicFile
import java.io.File
import java.io.IOException

/** All or nothing: if it is cut halfway, what was there before stays. */
internal fun File.saveWhole(bytes: ByteArray) {
    parentFile?.mkdirs()
    val file = AtomicFile(this)
    val out = file.startWrite()
    try {
        out.write(bytes)
        file.finishWrite(out)
    } catch (e: IOException) {
        file.failWrite(out)
        throw e
    }
}

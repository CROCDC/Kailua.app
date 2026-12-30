package app.kailua.core.data.routes

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.routes.ImportProblem
import app.kailua.core.domain.routes.ImportResult
import app.kailua.core.domain.routes.Route
import app.kailua.core.domain.routes.RouteRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class RoomRouteRepository @Inject constructor(
    private val dao: RouteDao,
    private val content: ContentResolver,
    private val log: AppLog,
) : RouteRepository {

    /** El mismo archivo mandado dos veces seguidas no puede quedar repetido. */
    private val lock = Mutex()

    override val routes: Flow<List<Route>> = dao.observeAll().map { saved -> saved.map(SavedRoute::toRoute) }.distinctUntilChanged()

    // Si se borró la que se estaba siguiendo, ya no se sigue ninguna.
    override val following: Flow<Route?> =
        combine(routes, dao.observeFollowing()) { routes, id -> routes.find { it.id == id } }.distinctUntilChanged()

    override suspend fun import(uri: String): ImportResult = withContext(Dispatchers.IO) {
        val source = Uri.parse(uri)
        val read = try {
            (content.openInputStream(source) ?: throw IOException("Sin contenido")).use(::readGpx)
        } catch (_: BadPointException) {
            return@withContext ImportResult.Failed(ImportProblem.BAD_POINT)
        } catch (e: IOException) {
            return@withContext unreadable(e)
        } catch (e: XmlPullParserException) {
            return@withContext unreadable(e)
        } catch (e: SecurityException) {
            return@withContext unreadable(e) // el permiso que dio la otra app ya venció
        }
        if (read.isEmpty()) return@withContext ImportResult.Failed(ImportProblem.NO_ROUTE)
        val fallback = nameOf(source)
        lock.withLock { save(read, fallback) }
    }

    private suspend fun save(read: List<GpxRoute>, fallback: String): ImportResult.Loaded {
        val added = mutableListOf<Route>()
        val known = mutableListOf<Route>()
        for (route in read) {
            val same = (routes.first() + added).find { it.points == route.points }
            if (same != null) {
                known += same
            } else {
                val name = route.name ?: fallback
                added += Route(dao.insert(name, route.points), name, route.points)
            }
        }
        return ImportResult.Loaded(added, known)
    }

    private fun unreadable(cause: Exception): ImportResult {
        log.error("No se pudo leer el GPX", cause)
        return ImportResult.Failed(ImportProblem.UNREADABLE)
    }

    /** El del archivo, sin la extensión. Si la otra app no lo dice, uno cualquiera. */
    private fun nameOf(uri: Uri): String = try {
        content.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (_: RuntimeException) {
        null // lo contesta otra app: que falle no puede impedir cargar una derrota ya leída
    }?.substringBeforeLast('.')?.trim()?.ifEmpty { null } ?: "Derrota"

    override suspend fun follow(routeId: Long) = dao.follow(routeId)
    override suspend fun stopFollowing() = dao.follow(null)
    override suspend fun delete(routeId: Long) = dao.delete(routeId)
}

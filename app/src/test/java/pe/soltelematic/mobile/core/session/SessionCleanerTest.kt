package pe.soltelematic.mobile.core.session

import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import pe.soltelematic.mobile.domain.repository.AssetRepository
import pe.soltelematic.mobile.domain.repository.AuthRepository
import pe.soltelematic.mobile.domain.repository.EventsRepository

// Implementación que falla en cualquier método no sobrescrito: si SessionCleaner llegara a usar
// algo más que logout()/clear(), el test lo delata.
private inline fun <reified T : Any> unused(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        throw UnsupportedOperationException("${T::class.simpleName}.${method.name} no debería llamarse")
    } as T

private class FakeAuth(private val log: MutableList<String>) : AuthRepository by unused() {
    override suspend fun logout() { log += "revocar sesión" }
}

private class FakeAssets(private val log: MutableList<String>) : AssetRepository by unused() {
    override suspend fun clear() { log += "borrar flota" }
}

private class FakeEvents(private val log: MutableList<String>) : EventsRepository by unused() {
    override suspend fun clear() { log += "borrar alertas" }
}

private class FakePush(private val log: MutableList<String>) : PushSessionCleanup {
    override suspend fun removeFromServer() { log += "borrar token en el servidor" }
    override suspend fun removeFromDevice() { log += "borrar token en el teléfono" }
}

private class FakeAlerts(private val log: MutableList<String>) : AlertsCleanup {
    override fun clear() { log += "borrar notificaciones" }
}

private class FakePoller(private val name: String, private val log: MutableList<String>) : SessionPoller {
    override suspend fun stop() { log += "detener $name" }
}

/**
 * Cerrar sesión y sesión expirada deben limpiar exactamente lo mismo (pendiente de privacidad
 * anotado en el port a iOS: al expirar quedaban la flota y las alertas del usuario anterior).
 */
class SessionCleanerTest {

    private fun cleaner(log: MutableList<String>) = SessionCleaner(
        authRepository = FakeAuth(log),
        pollers = listOf(FakePoller("posiciones", log), FakePoller("no vistas", log)),
        assetRepository = FakeAssets(log),
        eventsRepository = FakeEvents(log),
        push = FakePush(log),
        alerts = FakeAlerts(log)
    )

    @Test
    fun `logout stops pollers, revokes, then clears fleet and alerts`() {
        val log = mutableListOf<String>()
        runBlocking { cleaner(log).logout() }
        assertEquals(
            listOf(
                "detener posiciones", "detener no vistas",
                "borrar token en el servidor", "revocar sesión", "borrar token en el teléfono",
                "borrar flota", "borrar alertas", "borrar notificaciones"
            ),
            log
        )
    }

    @Test
    fun `session expiry stops pollers, then clears fleet and alerts`() {
        val log = mutableListOf<String>()
        runBlocking { cleaner(log).onSessionExpired() }
        assertEquals(
            listOf("detener posiciones", "detener no vistas", "borrar token en el teléfono", "borrar flota", "borrar alertas", "borrar notificaciones"),
            log
        )
    }

    @Test
    fun `logout and expiry do the same cleanup, logout only adds the server-side steps`() {
        val logoutLog = mutableListOf<String>()
        val expiryLog = mutableListOf<String>()
        runBlocking {
            cleaner(logoutLog).logout()
            cleaner(expiryLog).onSessionExpired()
        }
        // Lo único que añade cerrar sesión es lo que necesita el Bearer: borrar el token en el
        // servidor y revocar. Sin Bearer (sesión expirada) no hay cómo.
        assertEquals(expiryLog, logoutLog - "revocar sesión" - "borrar token en el servidor")
    }

    @Test
    fun `data is cleared only after every poller has stopped`() {
        listOf<suspend SessionCleaner.() -> Unit>({ logout() }, { onSessionExpired() }).forEach { action ->
            val log = mutableListOf<String>()
            runBlocking { cleaner(log).action() }
            val lastStop = log.indexOfLast { it.startsWith("detener") }
            val firstClear = log.indexOfFirst { it.startsWith("borrar") }
            assertEquals(true, lastStop < firstClear)
        }
    }

    @Test
    fun `al iniciar sesion solo borra las notificaciones, no la flota ni las alertas guardadas`() {
        val log = mutableListOf<String>()
        cleaner(log).onSessionStarted()
        assertEquals(listOf("borrar notificaciones"), log)
    }

    @Test
    fun `logout deletes the push token on the server while the Bearer is still valid`() {
        val log = mutableListOf<String>()
        runBlocking { cleaner(log).logout() }
        assertEquals(true, log.indexOf("borrar token en el servidor") < log.indexOf("revocar sesión"))
    }
}

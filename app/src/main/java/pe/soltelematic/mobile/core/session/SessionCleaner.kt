package pe.soltelematic.mobile.core.session

import pe.soltelematic.mobile.domain.repository.AssetRepository
import pe.soltelematic.mobile.domain.repository.AuthRepository
import pe.soltelematic.mobile.domain.repository.EventsRepository

/** Trabajo en segundo plano ligado a una sesión: se detiene al cerrarla o al expirar. */
interface SessionPoller {
    /** Detiene el sondeo y espera a que termine. Un start() posterior lo vuelve a lanzar. */
    suspend fun stop()
}

/** Token del push ligado a la sesión (ver PushTokenRegistrar). */
interface PushSessionCleanup {
    /** POST user/fcm_token/delete: necesita el Bearer, así que va antes de revocar la sesión. */
    suspend fun removeFromServer()

    /** FirebaseMessaging.deleteToken(): no necesita sesión. */
    suspend fun removeFromDevice()
}

/**
 * Único punto de limpieza de los datos de la cuenta. Cerrar sesión y que la sesión expire terminan
 * aquí y hacen lo mismo, para que no vuelvan a divergir (antes, al expirar, solo se iba a Login y
 * quedaban la flota y las alertas del usuario anterior en el teléfono).
 *
 * El token del push también se borra aquí: al cerrar sesión, en el servidor (con el Bearer aún
 * válido) y en el teléfono; al expirar, solo en el teléfono, porque ya no hay Bearer con el que
 * llamar al servidor (GPSWOX borra la fila cuando Firebase le responde UNREGISTERED). Así el
 * teléfono deja de recibir las alertas de esa cuenta en los dos casos.
 *
 * Solo borra datos de la cuenta (flota y alertas guardadas). Las preferencias del usuario (tipo de
 * mapa, cola, capa de geocercas, unidad de volumen, último correo...) no se tocan.
 */
class SessionCleaner(
    private val authRepository: AuthRepository,
    private val pollers: List<SessionPoller>,
    private val assetRepository: AssetRepository,
    private val eventsRepository: EventsRepository,
    private val push: PushSessionCleanup
) {

    /** Cerrar sesión: revoca en el servidor y borra la sesión local (AuthRepository.logout), y limpia. */
    suspend fun logout() {
        // Los sondeos se detienen antes de revocar: así ninguno lanza una petición con el token
        // que se está revocando.
        stopPollers()
        push.removeFromServer()
        authRepository.logout()
        push.removeFromDevice()
        clearAccountData()
    }

    /** Sesión expirada (TokenAuthenticator ya borró los tokens): la misma limpieza que logout(). */
    suspend fun onSessionExpired() {
        stopPollers()
        push.removeFromDevice()
        clearAccountData()
    }

    private suspend fun stopPollers() {
        pollers.forEach { it.stop() }
    }

    // Después de detener los sondeos: si no, un applyLatest en curso podría volver a escribir la
    // flota en Room justo después de borrarla.
    private suspend fun clearAccountData() {
        assetRepository.clear()
        eventsRepository.clear()
    }
}

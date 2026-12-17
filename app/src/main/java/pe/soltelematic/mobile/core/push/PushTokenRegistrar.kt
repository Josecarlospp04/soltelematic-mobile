package pe.soltelematic.mobile.core.push

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import pe.soltelematic.mobile.core.network.ApiCallExecutor
import pe.soltelematic.mobile.core.result.ApiError
import pe.soltelematic.mobile.core.result.ApiResult
import pe.soltelematic.mobile.data.remote.api.PushApi

// Cerrar sesión nunca debe quedarse esperando a Firebase o al servidor.
private const val CLEANUP_TIMEOUT_MS = 5_000L

/**
 * Token FCM de este teléfono en GPSWOX.
 *
 * Registro (POST user/fcm_token con token y project_id): al iniciar sesión, al abrir la app con
 * sesión, en onNewToken, al activar el interruptor y al conceder el permiso. Solo si hay sesión, el
 * interruptor de Cuenta está activado y (Android 13+) hay permiso de notificaciones. Un solo intento
 * por llamada: si falla, el siguiente disparador natural lo vuelve a intentar, nunca un bucle.
 *
 * Sin envío doble: tras registrar se guarda la huella de "usuario + token" (no el token) y no se
 * vuelve a mandar mientras no cambie. Un Mutex evita que dos disparadores casi simultáneos (el
 * onNewToken del primer arranque y el registro al abrir) manden los dos.
 *
 * Borrado: en el servidor (POST user/fcm_token/delete, necesita el Bearer) y en el teléfono
 * (FirebaseMessaging.deleteToken). Con el token borrado en el teléfono ya no llega nada aunque el
 * borrado en el servidor haya fallado, y GPSWOX elimina la fila él solo cuando Firebase le responde
 * UNREGISTERED en el siguiente envío (FcmService::handleSendError).
 */
class PushTokenRegistrar(
    private val pushApi: PushApi,
    private val apiCallExecutor: ApiCallExecutor,
    private val settings: PushSettingsStore,
    private val hasSession: () -> Boolean,
    private val userId: () -> Int?,
    /** project_id de FirebaseApp.options; null = push desactivado (faltan claves). */
    private val projectId: () -> String?,
    /** Android 13+: permiso POST_NOTIFICATIONS concedido. Siempre true en versiones anteriores. */
    private val hasNotificationPermission: () -> Boolean,
    /** Token actual de FirebaseMessaging; null si no se pudo obtener. */
    private val currentToken: suspend () -> String?,
    /** FirebaseMessaging.deleteToken(); true si Firebase lo confirmó. */
    private val deleteDeviceToken: suspend () -> Boolean,
    /** De la app, no de una pantalla: el registro termina aunque se navegue. */
    private val scope: CoroutineScope,
    private val log: (String) -> Unit
) : PushTokenRegistration {

    sealed interface Result {
        data object Registered : Result
        data object AlreadyRegistered : Result
        data object NoSession : Result
        data object DisabledByUser : Result
        data object PushDisabled : Result
        data object NoPermission : Result
        data object NoToken : Result
        data class Failed(val error: ApiError) : Result
    }

    private val mutex = Mutex()

    fun registerInBackground(token: String? = null): Job = scope.launch { register(token) }

    suspend fun register(): Result = register(null)

    /** [token]: el que llega en onNewToken; si es null se pide el actual a Firebase. */
    override suspend fun register(token: String?): Result = mutex.withLock {
        if (!hasSession()) return Result.NoSession
        if (!settings.alertsEnabled.first()) return Result.DisabledByUser
        val project = projectId() ?: return Result.PushDisabled
        if (!hasNotificationPermission()) return Result.NoPermission
        val value = token?.takeIf { it.isNotBlank() } ?: currentToken()?.takeIf { it.isNotBlank() }
        if (value == null) {
            log("Token FCM no disponible; se reintentará en el próximo inicio")
            return Result.NoToken
        }
        val fingerprint = registrationFingerprint(userId(), value)
        if (fingerprint == settings.registeredFingerprint()) {
            log("Token FCM ya registrado (…${value.takeLast(4)}), no se reenvía")
            return Result.AlreadyRegistered
        }

        when (val result = apiCallExecutor.execute { pushApi.registerFcmToken(value, project) }) {
            is ApiResult.Success -> {
                settings.setRegisteredFingerprint(fingerprint)
                // Nunca el token entero en el log: solo sus últimos 4 caracteres.
                log("Token FCM registrado (…${value.takeLast(4)})")
                Result.Registered
            }
            is ApiResult.Error -> {
                log("El servidor rechazó el token FCM: ${result.error.describe()}")
                Result.Failed(result.error)
            }
        }
    }

    /**
     * POST user/fcm_token/delete con el token actual. Solo con sesión (necesita el Bearer). La
     * huella se olvida pase lo que pase: el próximo registro vuelve a mandar el token.
     */
    override suspend fun removeFromServer() {
        mutex.withLock {
            settings.setRegisteredFingerprint(null)
            if (!hasSession() || projectId() == null) return
            val outcome = withTimeoutOrNull(CLEANUP_TIMEOUT_MS) {
                val value = currentToken()?.takeIf { it.isNotBlank() } ?: return@withTimeoutOrNull "sin token"
                when (val result = apiCallExecutor.execute { pushApi.deleteFcmToken(value) }) {
                    is ApiResult.Success -> "borrado (…${value.takeLast(4)})"
                    is ApiResult.Error -> "falló: ${result.error.describe()}"
                }
            }
            log("Token FCM en el servidor: ${outcome ?: "timeout"}")
        }
    }

    /** FirebaseMessaging.deleteToken(): este token deja de valer; Firebase dará otro al volver a pedirlo. */
    override suspend fun removeFromDevice() {
        mutex.withLock {
            settings.setRegisteredFingerprint(null)
            if (projectId() == null) return
            val deleted = withTimeoutOrNull(CLEANUP_TIMEOUT_MS) { deleteDeviceToken() }
            log("Token FCM en el teléfono: ${if (deleted == true) "borrado" else "no se pudo borrar"}")
        }
    }

    private fun ApiError.describe(): String = when (this) {
        is ApiError.ValidationError -> "422 ${fieldErrors.keys.sorted()}"
        is ApiError.Http -> "HTTP $code${message?.let { " $it" } ?: ""}"
        ApiError.Unauthorized -> "401"
        ApiError.NoConnection -> "sin conexión"
        ApiError.Timeout -> "timeout"
        is ApiError.Unknown -> "desconocido"
    }
}

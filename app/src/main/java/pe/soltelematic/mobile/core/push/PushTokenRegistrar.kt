package pe.soltelematic.mobile.core.push

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import pe.soltelematic.mobile.core.network.ApiCallExecutor
import pe.soltelematic.mobile.core.result.ApiError
import pe.soltelematic.mobile.core.result.ApiResult
import pe.soltelematic.mobile.data.remote.api.PushApi

/**
 * Registra el token FCM de este teléfono en GPSWOX (POST user/fcm_token con token y project_id).
 *
 * Se llama al iniciar sesión, al abrir la app con sesión ya iniciada y cuando Firebase entrega un
 * token nuevo (SoltelematicMessagingService.onNewToken). Un solo intento por llamada: si el servidor
 * responde con error (p. ej. 422 porque el project_id no está configurado en el panel) solo se
 * registra en el log; el siguiente disparador natural lo vuelve a intentar, nunca un bucle.
 *
 * Etapa 1: siempre que haya sesión. El interruptor de "recibir alertas" llega en la Etapa 3.
 */
class PushTokenRegistrar(
    private val pushApi: PushApi,
    private val apiCallExecutor: ApiCallExecutor,
    private val hasSession: () -> Boolean,
    /** project_id de FirebaseApp.options; null = push desactivado (faltan claves). */
    private val projectId: () -> String?,
    /** Token actual de FirebaseMessaging; null si no se pudo obtener. */
    private val currentToken: suspend () -> String?,
    /** De la app, no de una pantalla: el registro termina aunque se navegue. */
    private val scope: CoroutineScope,
    private val log: (String) -> Unit
) {

    sealed interface Result {
        data object Registered : Result
        data object NoSession : Result
        data object PushDisabled : Result
        data object NoToken : Result
        data class Failed(val error: ApiError) : Result
    }

    fun registerInBackground(token: String? = null): Job = scope.launch { register(token) }

    /** [token]: el que llega en onNewToken; si es null se pide el actual a Firebase. */
    suspend fun register(token: String? = null): Result {
        if (!hasSession()) return Result.NoSession
        val project = projectId() ?: return Result.PushDisabled
        val value = token?.takeIf { it.isNotBlank() } ?: currentToken()?.takeIf { it.isNotBlank() }
        if (value == null) {
            log("Token FCM no disponible; se reintentará en el próximo inicio")
            return Result.NoToken
        }
        return when (val result = apiCallExecutor.execute { pushApi.registerFcmToken(value, project) }) {
            is ApiResult.Success -> {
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

    private fun ApiError.describe(): String = when (this) {
        is ApiError.ValidationError -> "422 ${fieldErrors.keys.sorted()}"
        is ApiError.Http -> "HTTP $code${message?.let { " $it" } ?: ""}"
        ApiError.Unauthorized -> "401"
        ApiError.NoConnection -> "sin conexión"
        ApiError.Timeout -> "timeout"
        is ApiError.Unknown -> "desconocido"
    }
}

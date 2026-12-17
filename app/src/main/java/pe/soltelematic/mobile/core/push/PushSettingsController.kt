package pe.soltelematic.mobile.core.push

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import pe.soltelematic.mobile.core.session.PushSessionCleanup

/** Lo que el controlador necesita del registrador (interfaz para probarlo con un falso). */
interface PushTokenRegistration : PushSessionCleanup {
    suspend fun register(token: String?): PushTokenRegistrar.Result
}

/**
 * Lógica del interruptor "Notificaciones de alertas" y del permiso, sin Android: la pantalla lee el
 * estado del teléfono (NotificationSystem.read) y ejecuta lo que esto le devuelve.
 */
class PushSettingsController(
    private val settings: PushSettingsStore,
    private val registration: PushTokenRegistration
) {

    /** Lo que la pantalla debe hacer después de activar el interruptor. */
    enum class FollowUp {
        NONE,
        /** Explicación breve y después el diálogo del sistema (Android 13+). */
        REQUEST_PERMISSION,
        /** Permiso denegado de forma permanente: solo desde la ficha de la app en Ajustes. */
        OPEN_APP_SETTINGS,
        /** Notificaciones de la app apagadas en el teléfono. */
        OPEN_NOTIFICATION_SETTINGS,
        /** Canal "Alertas de unidades" apagado en el teléfono. */
        OPEN_CHANNEL_SETTINGS
    }

    val alertsEnabled: Flow<Boolean> get() = settings.alertsEnabled

    suspend fun status(system: SystemNotificationState): PushStatus =
        resolvePushStatus(settings.alertsEnabled.first(), system, isPermanentlyDenied(system, rationale = null))

    /**
     * [shouldShowRationale]: shouldShowRequestPermissionRationale de la Activity. Con el diálogo ya
     * lanzado alguna vez, el permiso sin conceder y rationale = false, el sistema ya no lo mostrará.
     */
    suspend fun status(system: SystemNotificationState, shouldShowRationale: Boolean): PushStatus =
        resolvePushStatus(settings.alertsEnabled.first(), system, isPermanentlyDenied(system, shouldShowRationale))

    private suspend fun isPermanentlyDenied(system: SystemNotificationState, rationale: Boolean?): Boolean =
        system.permissionRequired && !system.permissionGranted && rationale == false && settings.permissionRequested()

    /** Interruptor encendido: guarda la preferencia y, si el teléfono lo permite, registra el token. */
    suspend fun enable(system: SystemNotificationState, shouldShowRationale: Boolean): FollowUp {
        settings.setAlertsEnabled(true)
        return when (status(system, shouldShowRationale)) {
            PushStatus.PERMISSION_NEEDED -> FollowUp.REQUEST_PERMISSION
            PushStatus.PERMISSION_DENIED -> FollowUp.OPEN_APP_SETTINGS
            PushStatus.BLOCKED_BY_PHONE -> FollowUp.OPEN_NOTIFICATION_SETTINGS
            PushStatus.CHANNEL_BLOCKED -> FollowUp.OPEN_CHANNEL_SETTINGS
            PushStatus.ON -> {
                registration.register(null)
                FollowUp.NONE
            }
            PushStatus.OFF_BY_USER, PushStatus.UNAVAILABLE -> FollowUp.NONE
        }
    }

    /**
     * Interruptor apagado: deja de registrarse al abrir la app, borra el token en el servidor y
     * también en el teléfono (si el borrado en el servidor falla, sin red por ejemplo, el teléfono
     * igual deja de recibir y GPSWOX limpia la fila en el siguiente envío).
     */
    suspend fun disable() {
        settings.setAlertsEnabled(false)
        registration.removeFromServer()
        registration.removeFromDevice()
    }

    /** Respuesta al diálogo del sistema (desde Cuenta o desde la primera vez tras iniciar sesión). */
    suspend fun onPermissionResult(granted: Boolean) {
        settings.markPermissionRequested()
        if (granted) registration.register(null)
    }

    /** Al volver a la app: si el usuario lo activó todo desde Ajustes, el token se registra ya. */
    suspend fun onStatusChecked(status: PushStatus) {
        if (status == PushStatus.ON) registration.register(null)
    }

    /** Android 13+, una sola vez por instalación: explicación y permiso tras iniciar sesión. */
    suspend fun shouldShowFirstPrompt(system: SystemNotificationState): Boolean =
        system.pushAvailable &&
            system.permissionRequired &&
            !system.permissionGranted &&
            settings.alertsEnabled.first() &&
            !settings.firstPromptShown()

    suspend fun markFirstPromptShown() = settings.markFirstPromptShown()
}

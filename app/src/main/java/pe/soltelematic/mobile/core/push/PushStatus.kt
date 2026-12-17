package pe.soltelematic.mobile.core.push

/** Lo que dice el teléfono sobre las notificaciones de la app (ver NotificationSystem.read). */
data class SystemNotificationState(
    /** Firebase inicializado (las cuatro claves FIREBASE_* presentes en el build). */
    val pushAvailable: Boolean,
    /** Android 13+: la app necesita POST_NOTIFICATIONS. */
    val permissionRequired: Boolean,
    val permissionGranted: Boolean,
    /** NotificationManagerCompat.areNotificationsEnabled(): el interruptor general de la app en Ajustes. */
    val appNotificationsEnabled: Boolean,
    /** El canal "Alertas de unidades" no está en "Ninguna" (o aún no existe: se crea al usarlo). */
    val channelEnabled: Boolean
)

/** Estado del interruptor de Cuenta. */
enum class PushStatus {
    /** Activadas y el teléfono las deja mostrar. El único estado con el interruptor encendido. */
    ON,
    /** El usuario las apagó en Cuenta. */
    OFF_BY_USER,
    /** Android 13+: falta el permiso y aún se puede pedir. */
    PERMISSION_NEEDED,
    /** Android 13+: el permiso se denegó de forma permanente; solo queda abrir los ajustes. */
    PERMISSION_DENIED,
    /** El usuario apagó las notificaciones de la app en los ajustes del teléfono. */
    BLOCKED_BY_PHONE,
    /** El usuario apagó el canal "Alertas de unidades" en los ajustes del teléfono. */
    CHANNEL_BLOCKED,
    /** Build sin las claves de Firebase: no hay push que activar. */
    UNAVAILABLE
}

/**
 * [permissionPermanentlyDenied]: el diálogo del sistema ya se lanzó alguna vez, el permiso sigue
 * sin concederse y shouldShowRequestPermissionRationale es false.
 *
 * Orden: lo que decide el usuario en Cuenta primero (apagado ahí, se muestra apagado aunque el
 * teléfono también lo esté), luego el permiso (sin él areNotificationsEnabled también da false y
 * el mensaje correcto es el del permiso), luego los ajustes del teléfono.
 */
fun resolvePushStatus(
    enabledByUser: Boolean,
    system: SystemNotificationState,
    permissionPermanentlyDenied: Boolean
): PushStatus = when {
    !system.pushAvailable -> PushStatus.UNAVAILABLE
    !enabledByUser -> PushStatus.OFF_BY_USER
    system.permissionRequired && !system.permissionGranted ->
        if (permissionPermanentlyDenied) PushStatus.PERMISSION_DENIED else PushStatus.PERMISSION_NEEDED
    !system.appNotificationsEnabled -> PushStatus.BLOCKED_BY_PHONE
    !system.channelEnabled -> PushStatus.CHANNEL_BLOCKED
    else -> PushStatus.ON
}

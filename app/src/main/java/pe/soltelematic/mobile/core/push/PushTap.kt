package pe.soltelematic.mobile.core.push

import android.content.Intent
import pe.soltelematic.mobile.domain.model.AlertEvent
import pe.soltelematic.mobile.domain.model.AlertEventType
import pe.soltelematic.mobile.domain.model.GeoPoint
import java.time.Instant

/** Qué abrir al tocar la notificación de una alerta. */
sealed interface PushTap {
    /** [event].deviceName es el respaldo sacado del title; quien navega prefiere el de la unidad. */
    data class OpenEvent(val event: AlertEvent) : PushTap

    /** Sin coordenadas válidas no hay nada que centrar en el mapa: la lista de alertas. */
    data object OpenAlerts : PushTap
}

/** Marca de los intents que arma AlertNotifier (app en primer plano). */
private const val EXTRA_PUSH_TAP = "pe.soltelematic.mobile.push.TAP"

/** La hora ya resuelta al mostrar la notificación (epoch millis). */
private const val EXTRA_PUSH_OCCURRED_AT = "pe.soltelematic.mobile.push.OCCURRED_AT"

// Los pone Firebase en el intent cuando la notificación la dibuja el sistema.
private const val FCM_MESSAGE_ID = "google.message_id"
private const val FCM_SENT_TIME = "google.sent_time"

private val TAP_DATA_KEYS = listOf(
    "id", "alert_id", "device_id", "type", "name", "message", "detail", "speed", "title", "content",
    "latitude", "longitude", "time", "created_at"
)

private val SPEED_IN_CONTENT = Regex("""\d+(?:[.,]\d+)?\s*(?:kph|km/h|mph)""")

/** Extras del PendingIntent propio: las mismas claves que pone el sistema, para un solo parser. */
fun pushTapExtras(alert: PushAlert): Map<String, String> = buildMap {
    TAP_DATA_KEYS.forEach { key -> alert.data[key]?.let { put(key, it) } }
    // Pueden venir solo en el bloque "notification".
    put("title", alert.title)
    put("content", alert.body)
    put(EXTRA_PUSH_OCCURRED_AT, alert.occurredAt.toEpochMilli().toString())
    put(EXTRA_PUSH_TAP, "1")
}

/** null si el intent no viene de una notificación de alerta. */
fun parsePushTap(extras: Map<String, String>, now: Instant): PushTap? {
    if (listOf(EXTRA_PUSH_TAP, FCM_MESSAGE_ID, "device_id").none { it in extras }) return null

    val position = parsePosition(extras["latitude"], extras["longitude"]) ?: return PushTap.OpenAlerts
    val sentAt = extras[FCM_SENT_TIME]?.toLongOrNull()?.let(Instant::ofEpochMilli) ?: now
    // El cuerpo de relleno solo evita el null de un push sin textos: aquí no se muestra.
    val parsed = parsePushAlert(extras, notificationTitle = null, notificationBody = "-", sentAt = sentAt)
        ?: return PushTap.OpenAlerts
    val alert = extras[EXTRA_PUSH_OCCURRED_AT]?.toLongOrNull()
        ?.let { parsed.copy(occurredAt = Instant.ofEpochMilli(it)) }
        ?: parsed

    val name = extras.text("name") ?: extras.text("message")
    return PushTap.OpenEvent(
        AlertEvent(
            id = alert.notificationId(),
            type = AlertEventType.resolve(AlertEventType.fromServerKey(alert.type.orEmpty()), name),
            alertId = extras.text("alert_id")?.toIntOrNull(),
            alertName = name,
            deviceId = alert.deviceId,
            deviceName = unitNameFromTitle(extras.text("title"), extras.text("message")),
            name = name,
            detail = extras.text("detail"),
            speedText = speedText(extras),
            position = position,
            occurredAt = alert.occurredAt,
            occurredFormatted = null
        )
    )
}

/**
 * Falso al recrear la actividad (rotación, proceso restaurado) o al volver desde recientes: ahí el
 * intent es el viejo y ya se atendió.
 */
fun isNewPushIntent(restored: Boolean, flags: Int): Boolean =
    !restored && flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0

private fun Map<String, String>.text(key: String): String? =
    this[key]?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

private fun parsePosition(latitude: String?, longitude: String?): GeoPoint? {
    val lat = latitude?.trim()?.toDoubleOrNull() ?: return null
    val lng = longitude?.trim()?.toDoubleOrNull() ?: return null
    // NaN no entra en ningún rango; (0, 0) es "sin señal", no un punto real.
    if (lat !in -90.0..90.0 || lng !in -180.0..180.0 || (lat == 0.0 && lng == 0.0)) return null
    return GeoPoint(lat, lng)
}

/** El title es "unidad mensaje". */
private fun unitNameFromTitle(title: String?, message: String?): String? {
    if (title == null || message == null) return title
    return title.removeSuffix(message).trim().takeIf { it.isNotEmpty() }
}

/** "content" ya trae la velocidad con su unidad ("Velocidad: 95 kph"). */
private fun speedText(extras: Map<String, String>): String? =
    extras.text("content")?.let { SPEED_IN_CONTENT.find(it)?.value }
        ?: extras.text("speed")?.takeIf { it.toDoubleOrNull() != null }?.let { "$it kph" }

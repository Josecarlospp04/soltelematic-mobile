package pe.soltelematic.mobile.core.push

import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Una alerta push de GPSWOX, leída del bloque "data" del mensaje.
 *
 * Lo que manda el servidor (FcmService::send + PushNotification::send, verificado en el código):
 * el Event entero pasado a cadenas (id, device_id, type, message, time, created_at, latitude,
 * longitude, speed, name, detail, additional y device como JSON...) más "title" (nombre de la unidad
 * + mensaje de la alerta) y "content" ("Velocidad: X kph" y, en geocercas, una segunda línea con la
 * geocerca). Los mismos title y content van también en el bloque "notification".
 *
 * Visto en alertas reales (16-12-2026): el Event llega SIN "id" y sin "device" (aún no guardado o sin
 * la relación cargada): claves additional, alert_id, altitude, channels, content, course, created_at,
 * detail, device_id, geofence_id, latitude, longitude, message, name, other, poi_id, position_id,
 * silent, speed, time, title, type, updated_at y user_id. Por eso eventId suele ser null y el id de
 * la notificación sale del título y la hora (ver notificationId); al abrirla no se puede contar con él (ver PushTap.kt).
 */
data class PushAlert(
    /** id del Event; null en mensajes que no son de un evento (p. ej. la prueba del panel). */
    val eventId: Int?,
    val deviceId: Int?,
    val type: String?,
    val title: String,
    val body: String,
    val occurredAt: Instant,
    /** De dónde salió occurredAt, solo para el log (nunca el contenido de la alerta). */
    val timeSource: TimeSource,
    /** El bloque "data" tal cual, para abrir la alerta al tocar la notificación (ver pushTapExtras). */
    val data: Map<String, String> = emptyMap()
) {
    enum class TimeSource { EVENT_TIME, CREATED_AT, SENT_TIME }
}

private val SERVER_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

// Margen para aceptar el "time" del evento: el GPS puede reportar con retraso (cola del equipo sin
// señal) pero nunca muy por delante del envío. Fuera de ese margen se desconfía del valor.
private val MAX_EVENT_AGE: Duration = Duration.ofHours(24)
private val MAX_EVENT_AHEAD: Duration = Duration.ofMinutes(10)

/**
 * null si el mensaje no trae nada que mostrar (ni title ni cuerpo en data ni en notification).
 *
 * [sentAt]: RemoteMessage.sentTime, hora de envío según Firebase.
 *
 * Hora del evento: el "time" del Event va crudo de la base de datos ("yyyy-MM-dd HH:mm:ss", sin
 * zona) y se toma como UTC, que es como GPSWOX guarda las horas. Por si en este servidor no lo
 * fuera, solo se acepta si cae entre 24 h antes y 10 min después del envío (una hora local de Perú
 * leída como UTC quedaría 5 h en el futuro y se descarta). Si no, created_at (Laravel lo serializa
 * en ISO 8601 con zona) y, como último recurso, la hora de envío.
 */
fun parsePushAlert(
    data: Map<String, String>,
    notificationTitle: String?,
    notificationBody: String?,
    sentAt: Instant
): PushAlert? {
    val title = data["title"].clean() ?: notificationTitle.clean()
    val body = data["content"].clean() ?: notificationBody.clean()
    if (title == null && body == null) return null

    val eventTime = data["time"].clean()?.let(::parseServerUtc)?.takeIf { it.isPlausibleFor(sentAt) }
    val createdAt = data["created_at"].clean()?.let(::parseIsoOrServerUtc)?.takeIf { it.isPlausibleFor(sentAt) }
    val (occurredAt, source) = when {
        eventTime != null -> eventTime to PushAlert.TimeSource.EVENT_TIME
        createdAt != null -> createdAt to PushAlert.TimeSource.CREATED_AT
        else -> sentAt to PushAlert.TimeSource.SENT_TIME
    }

    return PushAlert(
        eventId = data["id"].clean()?.toIntOrNull(),
        deviceId = data["device_id"].clean()?.toIntOrNull(),
        type = data["type"].clean(),
        title = title ?: body!!,
        body = if (title == null) "" else body.orEmpty(),
        occurredAt = occurredAt,
        timeSource = source,
        data = data
    )
}

private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

private fun Instant.isPlausibleFor(sentAt: Instant): Boolean =
    !isBefore(sentAt.minus(MAX_EVENT_AGE)) && !isAfter(sentAt.plus(MAX_EVENT_AHEAD))

private fun parseServerUtc(value: String): Instant? =
    runCatching { LocalDateTime.parse(value, SERVER_TIME_FORMAT).toInstant(ZoneOffset.UTC) }.getOrNull()

private fun parseIsoOrServerUtc(value: String): Instant? =
    runCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull() ?: parseServerUtc(value)

/** Rango de ids de notificación reservado a las alertas sin id de evento (no choca con ids reales pequeños). */
private const val FALLBACK_ID_BASE = 1_000_000_000

/**
 * Id de la notificación: el del evento, para que dos alertas distintas nunca se pisen y la misma
 * alerta repetida (reintento del servidor) sustituya a la anterior en vez de duplicarse. Sin id de
 * evento, uno derivado del título y la hora, en un rango aparte.
 */
fun PushAlert.notificationId(): Int =
    eventId?.takeIf { it > 0 && it < FALLBACK_ID_BASE }
        ?: (FALLBACK_ID_BASE + Math.floorMod((title + occurredAt.epochSecond).hashCode(), FALLBACK_ID_BASE))

/** Con dos o más alertas nuestras a la vista, se publica el resumen y el sistema las agrupa. */
fun shouldPostGroupSummary(activeAlertCount: Int): Boolean = activeAlertCount >= 2

private val PERU = Locale.forLanguageTag("es-PE")
private val WHEN_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", PERU)
private val WHEN_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", PERU)

/**
 * Día y hora del evento en la notificación, siempre con el día (a diferencia de la lista, que lo
 * omite hoy): "16 dic, 22:40", con el año si no es el actual ("3 dic 2025, 08:10").
 */
fun pushAlertWhenText(occurredAt: Instant, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    val date = occurredAt.atZone(zone)
    val day = WHEN_DAY.format(date).replace(".", "")
    val year = if (date.year == now.atZone(zone).year) "" else " ${date.year}"
    return "$day$year, ${WHEN_TIME.format(date)}"
}

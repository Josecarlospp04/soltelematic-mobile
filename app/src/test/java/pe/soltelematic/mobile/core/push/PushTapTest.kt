package pe.soltelematic.mobile.core.push

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.soltelematic.mobile.domain.model.AlertEventType
import pe.soltelematic.mobile.domain.model.GeoPoint
import java.time.Instant

class PushTapTest {

    private val sentAt = Instant.parse("2026-12-16T22:40:45Z")
    private val now = Instant.parse("2026-12-20T10:00:00Z") // se toca días después

    // Forma del "data" real (sin id ni device). Todos los valores son ficticios.
    private val data = mapOf(
        "device_id" to "37",
        "alert_id" to "5",
        "type" to "ignition_on",
        "name" to "Encendido",
        "message" to "Encendido",
        "title" to "ABC-123 Encendido",
        "content" to "Velocidad: 0 kph",
        "speed" to "0",
        "latitude" to "1.5",
        "longitude" to "2.5",
        "time" to "2026-12-16 22:40:41",
        "created_at" to "2026-12-16 22:40:43"
    )

    // Lo que añade el sistema al intent cuando él dibuja la notificación.
    private fun systemExtras(vararg changes: Pair<String, String?>): Map<String, String> {
        val extras = data.toMutableMap()
        extras["google.message_id"] = "0:1"
        extras["google.sent_time"] = sentAt.toEpochMilli().toString()
        changes.forEach { (key, value) -> if (value == null) extras.remove(key) else extras[key] = value }
        return extras
    }

    private fun event(extras: Map<String, String>) = (parsePushTap(extras, now) as PushTap.OpenEvent).event

    @Test
    fun `arma el evento con los datos del push`() {
        val event = event(systemExtras())

        assertEquals(37, event.deviceId)
        assertEquals(5, event.alertId)
        assertEquals(AlertEventType.IGNITION_ON, event.type)
        assertEquals("Encendido", event.name)
        assertEquals(GeoPoint(1.5, 2.5), event.position)
        assertEquals(Instant.parse("2026-12-16T22:40:41Z"), event.occurredAt)
    }

    @Test
    fun `sin id de evento usa el id de la notificacion y con id usa el suyo`() {
        assertTrue(event(systemExtras()).id > 0)
        assertEquals(900, event(systemExtras("id" to "900")).id)
    }

    @Test
    fun `un tipo custom se clasifica por el nombre, como en la lista`() {
        val event = event(systemExtras("type" to "custom", "name" to "EXCESO DE VELOCIDAD"))

        assertEquals(AlertEventType.OVERSPEED, event.type)
    }

    @Test
    fun `detalle y velocidad`() {
        val event = event(
            systemExtras("type" to "overspeed", "detail" to "80 kph", "content" to "Velocidad: 95 kph", "speed" to "95")
        )

        assertEquals("80 kph", event.detail)
        assertEquals("95 kph", event.speedText)
    }

    @Test
    fun `sin velocidad en content usa la clave speed`() {
        assertEquals("42 kph", event(systemExtras("content" to null, "speed" to "42")).speedText)
    }

    @Test
    fun `el respaldo del nombre de unidad es el title sin el mensaje`() {
        assertEquals("ABC-123", event(systemExtras()).deviceName)
        assertEquals("Otro texto", event(systemExtras("title" to "Otro texto")).deviceName)
        assertNull(event(systemExtras("title" to null)).deviceName)
    }

    @Test
    fun `sin coordenadas validas abre la lista`() {
        listOf(
            systemExtras("latitude" to null),
            systemExtras("longitude" to "abc"),
            systemExtras("latitude" to "0", "longitude" to "0"),
            systemExtras("latitude" to "91"),
            systemExtras("longitude" to "NaN")
        ).forEach { assertEquals(PushTap.OpenAlerts, parsePushTap(it, now)) }
    }

    @Test
    fun `un push sin evento abre la lista`() {
        val extras = mapOf("google.message_id" to "0:1", "title" to "Prueba", "content" to "Hola")

        assertEquals(PushTap.OpenAlerts, parsePushTap(extras, now))
    }

    @Test
    fun `un intent que no es de una alerta se ignora`() {
        assertNull(parsePushTap(emptyMap(), now))
        assertNull(parsePushTap(mapOf("android.intent.extra.REFERRER" to "x"), now))
    }

    @Test
    fun `el camino en primer plano conserva los datos y la hora de la notificacion`() {
        // Hora ilegible: la notificación usa la de envío y el toque debe mostrar esa misma.
        val foreground = data - "time" - "created_at" - "title"
        val alert = parsePushAlert(foreground, "ABC-123 Encendido", null, sentAt)!!

        val event = event(pushTapExtras(alert))

        assertEquals(alert.occurredAt, event.occurredAt)
        assertEquals("ABC-123", event.deviceName)
        assertEquals(GeoPoint(1.5, 2.5), event.position)
        assertEquals(alert.notificationId(), event.id)
    }

    @Test
    fun `solo se atiende un intent nuevo`() {
        assertTrue(isNewPushIntent(restored = false, flags = Intent.FLAG_ACTIVITY_NEW_TASK))
        assertFalse(isNewPushIntent(restored = true, flags = 0))
        assertFalse(isNewPushIntent(restored = false, flags = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
    }
}

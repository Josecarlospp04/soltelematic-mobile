package pe.soltelematic.mobile.core.push

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class PushAlertTest {

    private val sentAt = Instant.parse("2026-12-16T22:40:45Z")
    private val lima = ZoneId.of("America/Lima")

    // Forma del bloque "data" de GPSWOX (Event->toArray() pasado a cadenas + title y content).
    private fun eventData(
        time: String? = "2026-12-16 22:40:41",
        createdAt: String? = "2026-12-16T22:40:43.000000Z",
        id: String? = "48213"
    ) = buildMap {
        id?.let { put("id", it) }
        put("device_id", "37")
        put("type", "ignition_on")
        put("message", "Encendido")
        time?.let { put("time", it) }
        createdAt?.let { put("created_at", it) }
        put("speed", "0")
        put("silent", "")
        put("additional", "null")
        put("device", "{\"id\":37,\"name\":\"ABC-123\"}")
        put("title", "ABC-123 Encendido")
        put("content", "Velocidad: 0 kph")
    }

    @Test
    fun `alerta real - lee id, unidad, tipo, titulo, cuerpo y hora del evento en UTC`() {
        val alert = parsePushAlert(eventData(), "ABC-123 Encendido", "Velocidad: 0 kph", sentAt)!!
        assertEquals(48213, alert.eventId)
        assertEquals(37, alert.deviceId)
        assertEquals("ignition_on", alert.type)
        assertEquals("ABC-123 Encendido", alert.title)
        assertEquals("Velocidad: 0 kph", alert.body)
        assertEquals(Instant.parse("2026-12-16T22:40:41Z"), alert.occurredAt)
        assertEquals(PushAlert.TimeSource.EVENT_TIME, alert.timeSource)
    }

    @Test
    fun `geocerca - conserva la segunda linea del cuerpo`() {
        val data = eventData() + ("content" to "Velocidad: 42 kph\nGeocerca: Almacén")
        assertEquals("Velocidad: 42 kph\nGeocerca: Almacén", parsePushAlert(data, null, null, sentAt)!!.body)
    }

    @Test
    fun `time en hora local de Peru leido como UTC queda en el futuro y se usa created_at`() {
        val data = eventData(time = "2026-12-17 03:40:41") // 5 h por delante del envío
        val alert = parsePushAlert(data, null, null, sentAt)!!
        assertEquals(Instant.parse("2026-12-16T22:40:43Z"), alert.occurredAt)
        assertEquals(PushAlert.TimeSource.CREATED_AT, alert.timeSource)
    }

    @Test
    fun `sin horas validas usa la hora de envio`() {
        val alert = parsePushAlert(eventData(time = "basura", createdAt = null), null, null, sentAt)!!
        assertEquals(sentAt, alert.occurredAt)
        assertEquals(PushAlert.TimeSource.SENT_TIME, alert.timeSource)
    }

    @Test
    fun `evento con mas de 24 h no se cree y cae en created_at`() {
        val alert = parsePushAlert(eventData(time = "2026-12-14 10:00:00"), null, null, sentAt)!!
        assertEquals(PushAlert.TimeSource.CREATED_AT, alert.timeSource)
    }

    @Test
    fun `prueba del panel - sin data usa el bloque notification y no tiene id de evento`() {
        val alert = parsePushAlert(emptyMap(), "Test title", "Test body", sentAt)!!
        assertEquals("Test title", alert.title)
        assertEquals("Test body", alert.body)
        assertNull(alert.eventId)
        assertEquals(sentAt, alert.occurredAt)
    }

    @Test
    fun `sin titulo ni cuerpo no hay nada que mostrar`() {
        assertNull(parsePushAlert(mapOf("id" to "1"), null, "  ", sentAt))
    }

    @Test
    fun `solo cuerpo - pasa a ser el titulo`() {
        val alert = parsePushAlert(emptyMap(), null, "Solo texto", sentAt)!!
        assertEquals("Solo texto", alert.title)
        assertEquals("", alert.body)
    }

    @Test
    fun `usuario expirado - content vacio deja el cuerpo vacio`() {
        val alert = parsePushAlert(mapOf("title" to "cliente@correo.pe", "content" to ""), null, null, sentAt)!!
        assertEquals("cliente@correo.pe", alert.title)
        assertEquals("", alert.body)
    }

    @Test
    fun `id de notificacion - el del evento, distinto por evento e igual para el mismo evento`() {
        val a = parsePushAlert(eventData(id = "48213"), null, null, sentAt)!!
        val b = parsePushAlert(eventData(id = "48214"), null, null, sentAt)!!
        val aAgain = parsePushAlert(eventData(id = "48213"), null, null, sentAt.plusSeconds(30))!!
        assertEquals(48213, a.notificationId())
        assertNotEquals(a.notificationId(), b.notificationId())
        assertEquals(a.notificationId(), aAgain.notificationId())
    }

    @Test
    fun `id de notificacion sin evento - en su propio rango, nunca 0 (el resumen)`() {
        val id = parsePushAlert(emptyMap(), "Test title", "Test body", sentAt)!!.notificationId()
        assertTrue(id >= 1_000_000_000)
        assertNotEquals(0, id)
    }

    @Test
    fun `resumen del grupo solo con dos o mas alertas`() {
        assertFalse(shouldPostGroupSummary(0))
        assertFalse(shouldPostGroupSummary(1))
        assertTrue(shouldPostGroupSummary(2))
        assertTrue(shouldPostGroupSummary(7))
    }

    @Test
    fun `dia y hora - siempre con el dia, con el anio solo si no es el actual`() {
        val now = Instant.parse("2026-12-16T23:00:00Z")
        assertEquals("16 dic, 17:40", pushAlertWhenText(Instant.parse("2026-12-16T22:40:41Z"), now, lima))
        assertEquals("3 dic 2025, 08:10", pushAlertWhenText(Instant.parse("2025-12-03T13:10:00Z"), now, lima))
    }
}

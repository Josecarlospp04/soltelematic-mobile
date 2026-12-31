package pe.soltelematic.mobile.core.push

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pe.soltelematic.mobile.core.navigation.EventMapOpenRequest
import pe.soltelematic.mobile.core.navigation.EventMapRequestBus
import pe.soltelematic.mobile.core.navigation.PushTapBus
import pe.soltelematic.mobile.domain.model.AlertEvent
import pe.soltelematic.mobile.domain.model.AlertEventType

class PushAlertsCleanupTest {

    private val event = AlertEvent(
        id = 1, type = AlertEventType.CUSTOM, alertId = null, alertName = null, deviceId = 37,
        deviceName = "ABC-123", name = "Prueba", detail = null, speedText = null, position = null,
        occurredAt = null, occurredFormatted = null
    )

    @Test
    fun `borra las notificaciones y todo lo pendiente de abrir`() {
        var cancelled = 0
        val taps = PushTapBus(hasSession = { true })
        val eventMap = EventMapRequestBus()
        taps.post(PushTap.OpenEvent(event))
        eventMap.requestOpen(EventMapOpenRequest(event, hasResolvedAddress = false, resolvedAddress = null))

        PushAlertsCleanup({ cancelled++ }, taps, eventMap).clear()

        assertEquals(1, cancelled)
        assertNull(taps.pending.value)
        assertNull(eventMap.request.value)
    }

    @Test
    fun `sin sesion el toque se descarta, para que no lo abra la cuenta siguiente`() {
        val taps = PushTapBus(hasSession = { false })

        taps.post(PushTap.OpenEvent(event))

        assertNull(taps.pending.value)
    }
}

package pe.soltelematic.mobile.ui.events

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pe.soltelematic.mobile.domain.model.AlertEvent
import pe.soltelematic.mobile.domain.model.AlertEventType

private fun event(id: Int) = AlertEvent(
    id = id, type = AlertEventType.entries.first(), alertId = null, alertName = null, deviceId = 450,
    deviceName = "BYG-805", name = "evento $id", detail = null, speedText = null, position = null,
    occurredAt = null, occurredFormatted = null
)

/**
 * #10: al ver el comienzo de la bandeja queda visto todo hasta la alerta más nueva (como iOS), no
 * la fila más baja en pantalla. Con búsqueda o filtros a la vista, la lista no es la bandeja.
 */
class InboxSeenTest {

    private val inbox = listOf(event(905), event(904), event(880))

    @Test
    fun `the top of the inbox marks the newest alert as seen`() {
        assertEquals(905, EventsUiState(cachedEvents = inbox).inboxNewestId)
    }

    @Test
    fun `the newest is the highest id, whatever the order`() {
        assertEquals(905, EventsUiState(cachedEvents = inbox.reversed()).inboxNewestId)
    }

    @Test
    fun `search results or filters do not mark the inbox`() {
        assertNull(EventsUiState(cachedEvents = inbox, searchQuery = "AUF").inboxNewestId)
        assertNull(EventsUiState(cachedEvents = inbox, filter = EventsFilter(deviceId = 450)).inboxNewestId)
    }

    @Test
    fun `an empty inbox marks nothing`() {
        assertNull(EventsUiState().inboxNewestId)
    }
}

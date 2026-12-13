package pe.soltelematic.mobile.ui.events

import org.junit.Assert.assertEquals
import org.junit.Test
import pe.soltelematic.mobile.domain.model.AlertEvent
import pe.soltelematic.mobile.domain.model.AlertEventType

private fun event(id: Int, name: String = "evento $id") = AlertEvent(
    id = id,
    type = AlertEventType.entries.first(),
    alertId = null,
    alertName = null,
    deviceId = 450,
    deviceName = "BYG-805",
    name = name,
    detail = null,
    speedText = null,
    position = null,
    occurredAt = null,
    occurredFormatted = null
)

/**
 * #7: la búsqueda pagina por número de página sobre una lista ordenada por id descendente. Si entra
 * un evento nuevo entre la página 1 y la 2, todo se corre un puesto y la página 2 empieza con el
 * último de la página 1. Con ids repetidos, LazyColumn (key = event.id en EventsScreen) cierra la app.
 */
class EventPagesTest {

    @Test
    fun `a new event between two pages does not repeat the shifted one`() {
        val page1 = listOf(event(110), event(109), event(108))
        // Llegó el 111: la página 2 se corrió un puesto y repite el 108.
        val page2 = listOf(event(108), event(107), event(106))

        val merged = mergeEventPages(page1, page2)

        assertEquals(listOf(110, 109, 108, 107, 106), merged.map { it.id })
        assertEquals(merged.size, merged.map { it.id }.toSet().size)
    }

    @Test
    fun `the repeated event keeps its place and takes the newest version`() {
        val page1 = listOf(event(110), event(109, name = "antes"))
        val page2 = listOf(event(109, name = "después"), event(108))

        val merged = mergeEventPages(page1, page2)

        assertEquals(listOf(110, 109, 108), merged.map { it.id })
        assertEquals("después", merged[1].name)
    }

    @Test
    fun `repeated ids inside a single page are also removed`() {
        val merged = mergeEventPages(emptyList(), listOf(event(5), event(5), event(4)))
        assertEquals(listOf(5, 4), merged.map { it.id })
    }

    @Test
    fun `pages without overlap are simply joined`() {
        val merged = mergeEventPages(listOf(event(3), event(2)), listOf(event(1)))
        assertEquals(listOf(3, 2, 1), merged.map { it.id })
    }
}

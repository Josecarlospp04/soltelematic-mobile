package pe.soltelematic.mobile.ui.history

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pe.soltelematic.mobile.domain.model.GeoPoint

/** #28: como mucho 4 direcciones a la vez y descartar las de filas que salen de pantalla. */
class StopAddressQueueTest {

    private fun point(i: Int) = GeoPoint(-12.0 - i / 1000.0, -77.0)

    /** Cada petición queda colgada hasta que el test la responde. */
    private class FakeGeocoder {
        val requested = mutableListOf<GeoPoint>()
        private val pending = mutableMapOf<GeoPoint, CompletableDeferred<String?>>()
        suspend fun fetch(point: GeoPoint): String? {
            requested += point
            return pending.getOrPut(point) { CompletableDeferred() }.await()
        }
        fun answer(point: GeoPoint, address: String?) {
            pending.getOrPut(point) { CompletableDeferred() }.complete(address)
        }
    }

    private suspend fun settle() = repeat(5) { yield() }

    // Mismo hilo que runBlocking pero con un Job propio: las peticiones que quedan colgadas al final
    // del test no lo dejan esperando (en la app, viewModelScope las cancela al cerrar).
    private fun CoroutineScope.queue(geocoder: FakeGeocoder) =
        StopAddressQueue(CoroutineScope(coroutineContext + Job())) { geocoder.fetch(it) }

    @Test
    fun `como mucho 4 a la vez, el resto espera turno en orden`() = runBlocking {
        val geocoder = FakeGeocoder()
        val queue = queue(geocoder)
        (0 until 10).forEach { queue.onRowVisible(it, point(it)) }
        settle()
        assertEquals((0 until 4).map(::point), geocoder.requested)
        assertEquals(4, queue.runningCount)

        geocoder.answer(point(0), "Av. Uno")
        settle()
        assertEquals((0 until 5).map(::point), geocoder.requested)
        assertEquals(AddressResolution.Resolved("Av. Uno"), queue.addresses.value[0])
        assertEquals(4, queue.runningCount)

        (1 until 10).forEach { geocoder.answer(point(it), "Calle $it") }
        settle()
        assertEquals(10, geocoder.requested.size)
        assertEquals(0, queue.runningCount)
    }

    @Test
    fun `una fila que sale de pantalla antes de su turno no se pide`() = runBlocking {
        val geocoder = FakeGeocoder()
        val queue = queue(geocoder)
        (0 until 6).forEach { queue.onRowVisible(it, point(it)) }
        queue.onRowHidden(4)
        settle()
        (0 until 4).forEach { geocoder.answer(point(it), "x") }
        settle()
        // La 4 se descartó; la 5 sí se pidió.
        assertEquals(listOf(0, 1, 2, 3, 5).map(::point), geocoder.requested)
        assertNull(queue.addresses.value[4])

        // Si vuelve a aparecer, se encola otra vez.
        queue.onRowVisible(4, point(4))
        settle()
        assertEquals(point(4), geocoder.requested.last())
        geocoder.answer(point(4), "y")
        geocoder.answer(point(5), "z")
        settle()
    }

    @Test
    fun `una coordenada se pide una sola vez y queda en cache`() = runBlocking {
        val geocoder = FakeGeocoder()
        val queue = queue(geocoder)
        val shared = point(1)
        queue.onRowVisible(0, shared)
        queue.onRowVisible(1, shared)
        settle()
        geocoder.answer(shared, "Plaza")
        settle()
        assertEquals(listOf(shared), geocoder.requested)
        assertEquals(AddressResolution.Resolved("Plaza"), queue.addresses.value[0])
        assertEquals(AddressResolution.Resolved("Plaza"), queue.addresses.value[1])

        // Otro rango de fechas: los tramos se reinician, la caché por coordenada no.
        queue.reset()
        queue.onRowVisible(3, shared)
        settle()
        assertEquals(1, geocoder.requested.size)
        assertEquals(AddressResolution.Resolved("Plaza"), queue.addresses.value[3])
    }

    @Test
    fun `reset descarta las pendientes y libera los turnos`() = runBlocking {
        val geocoder = FakeGeocoder()
        val queue = queue(geocoder)
        (0 until 6).forEach { queue.onRowVisible(it, point(it)) }
        settle()
        queue.reset()
        settle()
        assertEquals(0, queue.runningCount)
        assertEquals(emptyMap<Int, AddressResolution>(), queue.addresses.value)

        // Una respuesta tardía del recorrido anterior no pinta filas del nuevo.
        geocoder.answer(point(0), "vieja")
        settle()
        assertNull(queue.addresses.value[0])

        queue.onRowVisible(0, point(10))
        settle()
        assertEquals(point(10), geocoder.requested.last())
        geocoder.answer(point(10), "nueva")
        settle()
        assertEquals(AddressResolution.Resolved("nueva"), queue.addresses.value[0])
    }
}

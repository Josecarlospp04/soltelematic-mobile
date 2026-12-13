package pe.soltelematic.mobile.ui.history

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.soltelematic.mobile.domain.model.GeoPoint

/** Como iOS (AddressResolver.maxRequests): con más a la vez, la lista daba tirones al desplazarse. */
const val MAX_ADDRESS_REQUESTS = 4

/**
 * Direcciones de las paradas visibles de la lista de Historial (#28), como el AddressResolver de iOS:
 * - como mucho [maxRequests] pedidas a la vez; el resto espera turno en orden de aparición;
 * - una fila que sale de pantalla antes de su turno se descarta (ya no hace falta), y se vuelve a
 *   encolar si reaparece; una ya en vuelo sigue hasta el final;
 * - caché por coordenada durante la visita, también entre rangos de fechas, y una sola petición por
 *   coordenada aunque varias paradas la compartan.
 *
 * [addresses] es por legIndex (lo que pinta cada fila). Todo corre en el hilo de [scope] (el
 * principal del ViewModel), sin sincronización propia.
 */
class StopAddressQueue(
    private val scope: CoroutineScope,
    private val maxRequests: Int = MAX_ADDRESS_REQUESTS,
    private val fetch: suspend (GeoPoint) -> String?
) {
    private val _addresses = MutableStateFlow<Map<Int, AddressResolution>>(emptyMap())
    val addresses: StateFlow<Map<Int, AddressResolution>> = _addresses.asStateFlow()

    private val cache = mutableMapOf<GeoPoint, String?>()
    private val waiting = ArrayDeque<Pair<Int, GeoPoint>>()
    /** Filas a la espera de cada coordenada que ya se está pidiendo. */
    private val inFlight = mutableMapOf<GeoPoint, MutableSet<Int>>()
    private var running = 0
    /** Padre de las peticiones del recorrido actual: reset() las cancela todas. */
    private var requests = SupervisorJob(scope.coroutineContext[Job])

    /** Cuántas peticiones hay en vuelo (para tests). */
    val runningCount: Int get() = running

    fun onRowVisible(legIndex: Int, point: GeoPoint) {
        if (_addresses.value.containsKey(legIndex) || waiting.any { it.first == legIndex }) return
        waiting.addLast(legIndex to point)
        drain()
    }

    fun onRowHidden(legIndex: Int) {
        waiting.removeAll { it.first == legIndex }
    }

    /** Otro recorrido: los legIndex ya no significan lo mismo. La caché por coordenada se conserva. */
    fun reset() {
        // Primero se reemplaza: cancelar puede completar las peticiones en el acto, y su
        // invokeOnCompletion ya no debe tocar el estado nuevo.
        val previous = requests
        requests = SupervisorJob(scope.coroutineContext[Job])
        waiting.clear()
        inFlight.clear()
        running = 0
        _addresses.value = emptyMap()
        previous.cancel()
    }

    private fun drain() {
        while (running < maxRequests) {
            val (legIndex, point) = waiting.removeFirstOrNull() ?: return
            if (_addresses.value.containsKey(legIndex)) continue
            if (cache.containsKey(point)) {
                resolve(setOf(legIndex), cache.getValue(point))
                continue
            }
            _addresses.update { it + (legIndex to AddressResolution.Loading) }
            val sharing = inFlight[point]
            if (sharing != null) {
                sharing.add(legIndex)
                continue
            }
            inFlight[point] = mutableSetOf(legIndex)
            running++
            val batch = requests
            scope.launch(batch) {
                val address = fetch(point)
                cache[point] = address
                inFlight.remove(point)?.let { resolve(it, address) }
            }.invokeOnCompletion {
                // Una cancelada por reset() ya no cuenta: reset() dejó running en 0.
                if (batch === requests) {
                    running--
                    drain()
                }
            }
        }
    }

    private fun resolve(legIndices: Set<Int>, address: String?) {
        _addresses.update { current -> current + legIndices.associateWith { AddressResolution.Resolved(address) } }
    }
}

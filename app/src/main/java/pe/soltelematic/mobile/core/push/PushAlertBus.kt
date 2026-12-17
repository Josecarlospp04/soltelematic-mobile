package pe.soltelematic.mobile.core.push

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * "Llegó una alerta push": la lista de alertas (EventsViewModel) se actualiza si está abierta y el
 * punto de no vistas (UnseenEventsPoller) vuelve a preguntar en seguida.
 *
 * SharedFlow a propósito, NO StateFlow como EventMapRequestBus: aquí no se traspasa nada a una
 * pantalla que aún no existe. Es un aviso en vivo; si la lista no está abierta, no hay nada que
 * actualizar y perder el aviso es lo correcto (al abrirla ya carga la página 1). Un StateFlow
 * re-entregaría la última llegada a cada pantalla nueva y la recargaría sin motivo.
 */
class PushAlertBus {
    private val _arrivals = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val arrivals: SharedFlow<Unit> = _arrivals.asSharedFlow()

    fun notifyArrival() {
        _arrivals.tryEmit(Unit)
    }
}

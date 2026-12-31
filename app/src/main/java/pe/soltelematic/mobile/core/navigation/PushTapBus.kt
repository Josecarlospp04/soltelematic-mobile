package pe.soltelematic.mobile.core.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pe.soltelematic.mobile.core.push.PushTap

/**
 * La notificación tocada, pendiente hasta que haya sesión y grafo de navegación (arranque en frío o
 * sesión restaurada). StateFlow por lo mismo que EventMapRequestBus.
 *
 * Sin sesión el toque se descarta: la notificación es de una cuenta que ya salió y no debe abrirse
 * para la que entre después.
 */
class PushTapBus(private val hasSession: () -> Boolean) {
    private val _pending = MutableStateFlow<PushTap?>(null)
    val pending: StateFlow<PushTap?> = _pending.asStateFlow()

    fun post(tap: PushTap) {
        if (hasSession()) _pending.value = tap
    }

    fun clear() {
        _pending.value = null
    }
}

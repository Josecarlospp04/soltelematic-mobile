package pe.soltelematic.mobile.core.network

import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import pe.soltelematic.mobile.core.push.PushAlertBus
import pe.soltelematic.mobile.core.result.ApiResult
import pe.soltelematic.mobile.core.session.SessionPoller
import pe.soltelematic.mobile.core.storage.SeenEventsStore
import pe.soltelematic.mobile.domain.repository.EventsRepository

private const val TAG = "UnseenEventsPoller"
private const val POLL_INTERVAL_MS = 30_000L

/**
 * Badge de no vistos en el mapa (Sprint 3A, Bloque 2). No necesita la frescura del polling de
 * posiciones (ver RealtimePoller) -- intervalo mucho más largo, es solo un contador informativo.
 * Mismo mecanismo de pausa en segundo plano que RealtimePoller (ProcessLifecycleOwner): sin esto,
 * una petición de red cada 30s indefinidamente con la app cerrada gasta batería y datos sin que
 * nadie vea el resultado.
 */
class UnseenEventsPoller(
    private val eventsRepository: EventsRepository,
    private val seenEventsStore: SeenEventsStore,
    private val pushAlertBus: PushAlertBus
) : SessionPoller {
    private val _unseenCount = MutableStateFlow(0)
    val unseenCount: StateFlow<Int> = _unseenCount.asStateFlow()

    private val isForeground = MutableStateFlow(true)

    // Idempotente, ver RealtimePoller.start: un solo bucle y un solo observer por singleton.
    private var pollJob: Job? = null
    private var lifecycleObserverRegistered = false

    fun start(scope: CoroutineScope) {
        if (!lifecycleObserverRegistered) {
            lifecycleObserverRegistered = true
            ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) { isForeground.value = true }
                override fun onStop(owner: LifecycleOwner) { isForeground.value = false }
            })
        }
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            isForeground.collectLatest { foreground -> if (foreground) pollLoop() }
        }
    }

    // Al cerrar o expirar la sesión (ver SessionCleaner). El contador vuelve a 0 para que el
    // siguiente usuario no vea el punto de no vistas del anterior.
    override suspend fun stop() {
        pollJob?.cancelAndJoin()
        pollJob = null
        _unseenCount.value = 0
    }

    // Cuando la marca de "visto" se mueve (al ver el comienzo de la bandeja, ver
    // EventsViewModel.onInboxTopShown) se vuelve a preguntar en seguida: sin esto el punto seguía
    // encendido hasta 30 s después de ver las alertas.
    // Lo mismo al llegar una alerta push: el punto se enciende en seguida, sin esperar al ciclo.
    private suspend fun pollLoop() {
        val pushArrivals = pushAlertBus.arrivals.onStart { emit(Unit) }
        combine(seenEventsStore.lastSeenEventId.distinctUntilChanged(), pushArrivals) { sinceId, _ -> sinceId }
            .collectLatest { sinceId ->
                while (true) {
                    when (val result = eventsRepository.getUnseenCount(sinceId)) {
                        is ApiResult.Success -> _unseenCount.value = result.data
                        is ApiResult.Error -> Log.w(TAG, "getUnseenCount(sinceId=$sinceId) falló: ${result.error}")
                    }
                    delay(POLL_INTERVAL_MS)
                }
            }
    }
}

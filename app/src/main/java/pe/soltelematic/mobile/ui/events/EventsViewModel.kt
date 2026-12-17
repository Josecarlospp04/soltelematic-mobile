package pe.soltelematic.mobile.ui.events

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.soltelematic.mobile.core.push.PushAlertBus
import pe.soltelematic.mobile.core.result.ApiResult
import pe.soltelematic.mobile.core.storage.SeenEventsStore
import pe.soltelematic.mobile.domain.model.GeoPoint
import pe.soltelematic.mobile.domain.repository.AssetDetailRepository
import pe.soltelematic.mobile.domain.repository.AssetRepository
import pe.soltelematic.mobile.domain.repository.EventsRepository

private const val SEARCH_DEBOUNCE_MS = 300L


/**
 * assetDetailRepository.getAddress() se reutiliza tal cual (Sprint 2A/2B): un solo endpoint de
 * geocodificación en toda la app, no se repite en EventsRepository.
 */
class EventsViewModel(
    private val eventsRepository: EventsRepository,
    private val seenEventsStore: SeenEventsStore,
    private val assetDetailRepository: AssetDetailRepository,
    private val assetRepository: AssetRepository,
    private val pushAlertBus: PushAlertBus
) : ViewModel() {

    private val _uiState = MutableStateFlow(EventsUiState())
    val uiState: StateFlow<EventsUiState> = _uiState.asStateFlow()

    // Caché de direcciones por coordenada exacta, vive mientras viva esta pantalla -- mismo
    // patrón que HistoryViewModel.addressCache.
    private val addressCache = mutableMapOf<GeoPoint, String?>()

    private var inboxPage = 1
    private var searchPage = 1
    private var searchJob: Job? = null
    private var loadMoreSearchJob: Job? = null

    init {
        viewModelScope.launch {
            eventsRepository.observeEvents().collect { events ->
                _uiState.update { it.copy(cachedEvents = events) }
            }
        }
        viewModelScope.launch {
            assetRepository.observeAssets().collect { assets ->
                val units = assets.map { EventsUiState.UnitOption(it.id, it.name ?: it.id.toString()) }.sortedBy { it.name.lowercase() }
                _uiState.update { it.copy(units = units) }
            }
        }
        viewModelScope.launch {
            // Una sola lectura, nunca más -- ver el comentario de EventsUiState.seenBaselineId.
            val baseline = seenEventsStore.lastSeenEventId.first()
            _uiState.update { it.copy(seenBaselineId = baseline) }
        }
        viewModelScope.launch {
            // Alerta push con la lista abierta: se actualiza sola, como al deslizar hacia abajo.
            pushAlertBus.arrivals.collect { onRefresh() }
        }
        loadFirstPage()
    }

    fun onRetry() = loadFirstPage()

    fun onLoadMore() {
        val state = _uiState.value
        if (state.isLoadingMore || !state.hasMorePages) return
        if (state.isFiltering) loadMoreSearch() else loadMoreInbox()
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query, loadMoreError = null) }
        restartSearch()
    }

    /** Aplica unidad y fecha de golpe: la lista se recarga desde la página 1 con los mismos parámetros. */
    fun onApplyFilter(filter: EventsFilter) {
        _uiState.update { it.copy(filter = filter, loadMoreError = null) }
        restartSearch(debounce = false)
    }

    fun onClearFilter() = onApplyFilter(EventsFilter())

    fun onRemoveDeviceFilter() = onApplyFilter(_uiState.value.filter.copy(deviceId = null, deviceName = null))

    fun onRemoveDateFilter() = onApplyFilter(
        _uiState.value.filter.copy(datePreset = null, from = null, to = null)
    )

    /** Se llama desde el LaunchedEffect por fila de EventsScreen: pide la dirección de la fila. */
    fun onEventRowVisible(eventId: Int, position: GeoPoint?) {
        if (position != null) resolveAddress(eventId, position)
    }

    /**
     * El comienzo de la bandeja está a la vista (ver EventsScreen): todo queda visto, como en iOS
     * (EventsViewModel.onInboxTopShown). Antes se guardaba la fila más baja en pantalla, y por eso
     * el punto de no vistas casi nunca se apagaba. Con búsqueda o filtros no cuenta: esa lista no es
     * la bandeja.
     */
    fun onInboxTopShown() {
        val newestId = _uiState.value.inboxNewestId ?: return
        viewModelScope.launch { seenEventsStore.markSeen(newestId) }
    }

    /** Deslizar hacia abajo para actualizar: la bandeja o la búsqueda vuelven a la página 1. */
    fun onRefresh() {
        val state = _uiState.value
        if (state.isRefreshing || state.isLoading) return
        if (state.isFiltering) {
            searchJob?.cancel()
            loadMoreSearchJob?.cancel()
            _uiState.update { it.copy(isRefreshing = true) }
            searchJob = viewModelScope.launch {
                try { runSearch() } finally { _uiState.update { it.copy(isRefreshing = false) } }
            }
        } else {
            loadFirstPage(isRefresh = true)
        }
    }

    // isRefresh: la lista ya está a la vista y la carga la indica el gesto, no el spinner central.
    private fun loadFirstPage(isRefresh: Boolean = false) {
        inboxPage = 1
        viewModelScope.launch {
            _uiState.update {
                if (isRefresh) it.copy(isRefreshing = true) else it.copy(isLoading = true, error = null, isOffline = false)
            }
            when (val result = eventsRepository.loadPage(inboxPage)) {
                is ApiResult.Success -> _uiState.update {
                    it.copy(isLoading = false, isRefreshing = false, error = null, isOffline = false, inboxHasMore = result.data)
                }
                is ApiResult.Error -> _uiState.update {
                    val hasCache = it.cachedEvents.isNotEmpty()
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = if (hasCache) null else result.error,
                        isOffline = hasCache
                    )
                }
            }
        }
    }

    private fun loadMoreInbox() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true, loadMoreError = null) }
            val nextPage = inboxPage + 1
            when (val result = eventsRepository.loadPage(nextPage)) {
                is ApiResult.Success -> {
                    inboxPage = nextPage
                    _uiState.update { it.copy(isLoadingMore = false, inboxHasMore = result.data) }
                }
                is ApiResult.Error -> _uiState.update { it.copy(isLoadingMore = false, loadMoreError = result.error) }
            }
        }
    }

    private fun restartSearch(debounce: Boolean = true) {
        searchJob?.cancel()
        loadMoreSearchJob?.cancel()
        if (!_uiState.value.isFiltering) {
            _uiState.update {
                it.copy(searchResults = emptyList(), searchError = null, isSearching = false, isLoadingMore = false)
            }
            return
        }
        // Se vacía ya: no dejar a la vista resultados del filtro anterior mientras carga el nuevo.
        _uiState.update { it.copy(searchResults = emptyList(), searchError = null, isLoadingMore = false) }
        searchJob = viewModelScope.launch {
            if (debounce) delay(SEARCH_DEBOUNCE_MS)
            runSearch()
        }
    }

    /** Reintento explícito (botón, ver EventsScreen): mismo camino que restartSearch, sin debounce. */
    fun onRetrySearch() {
        searchJob?.cancel()
        if (!_uiState.value.isFiltering) return
        searchJob = viewModelScope.launch { runSearch() }
    }

    private suspend fun runSearch() {
        searchPage = 1
        _uiState.update { it.copy(isSearching = true, searchError = null) }
        val state = _uiState.value
        when (val result = fetchSearchPage(state, searchPage)) {
            is ApiResult.Success -> _uiState.update {
                it.copy(isSearching = false, searchResults = result.data.items, searchHasMore = result.data.hasMore)
            }
            is ApiResult.Error -> _uiState.update {
                it.copy(isSearching = false, searchResults = emptyList(), searchError = result.error)
            }
        }
    }

    // Búsqueda, unidad y fechas viajan juntas en cada página: ver onApplyFilter.
    private suspend fun fetchSearchPage(state: EventsUiState, page: Int) = eventsRepository.searchEvents(
        page = page,
        deviceId = state.filter.deviceId,
        search = state.searchQuery.ifBlank { null },
        dateFrom = state.filter.dateFrom,
        dateTo = state.filter.dateTo
    )

    private fun loadMoreSearch() {
        loadMoreSearchJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true, loadMoreError = null) }
            val nextPage = searchPage + 1
            when (val result = fetchSearchPage(_uiState.value, nextPage)) {
                is ApiResult.Success -> {
                    searchPage = nextPage
                    _uiState.update {
                        it.copy(
                            isLoadingMore = false,
                            searchResults = mergeEventPages(it.searchResults, result.data.items),
                            searchHasMore = result.data.hasMore
                        )
                    }
                }
                is ApiResult.Error -> _uiState.update { it.copy(isLoadingMore = false, loadMoreError = result.error) }
            }
        }
    }

    private fun resolveAddress(eventId: Int, point: GeoPoint) {
        if (_uiState.value.addresses.containsKey(eventId)) return // ya pedida o resuelta para este id

        if (addressCache.containsKey(point)) {
            val cached = addressCache.getValue(point)
            _uiState.update { it.copy(addresses = it.addresses + (eventId to AddressResolution.Resolved(cached))) }
            return
        }

        _uiState.update { it.copy(addresses = it.addresses + (eventId to AddressResolution.Loading)) }
        viewModelScope.launch {
            val resolved = when (val result = assetDetailRepository.getAddress(point.lat, point.lng)) {
                is ApiResult.Success -> result.data
                is ApiResult.Error -> null
            }
            addressCache[point] = resolved
            _uiState.update { it.copy(addresses = it.addresses + (eventId to AddressResolution.Resolved(resolved))) }
        }
    }
}

package pe.soltelematic.mobile.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.soltelematic.mobile.core.result.ApiResult
import pe.soltelematic.mobile.core.session.SessionCleaner
import pe.soltelematic.mobile.core.storage.UserPreferencesDataStore
import pe.soltelematic.mobile.domain.model.VolumeUnit
import pe.soltelematic.mobile.domain.repository.AssetRepository
import pe.soltelematic.mobile.domain.repository.AuthRepository

class AccountViewModel(
    private val authRepository: AuthRepository,
    private val assetRepository: AssetRepository,
    private val userPreferences: UserPreferencesDataStore,
    private val sessionCleaner: SessionCleaner
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    private val _loggedOut = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val loggedOut: SharedFlow<Unit> = _loggedOut.asSharedFlow()

    init {
        viewModelScope.launch {
            // lastEmail primero: si /user falla sin red, igual se muestra algo con sentido
            // en vez de un campo vacío.
            userPreferences.lastEmail.first()?.let { email ->
                _uiState.update { it.copy(email = email) }
            }
            when (val userResult = authRepository.getCurrentUser()) {
                is ApiResult.Success -> _uiState.update { it.copy(email = userResult.data.email ?: it.email) }
                is ApiResult.Error -> Unit // se queda con lastEmail
            }
            when (val configResult = authRepository.getServerConfig()) {
                is ApiResult.Success -> _uiState.update { it.copy(serverName = configResult.data.serverName) }
                is ApiResult.Error -> Unit
            }
            // Ya cacheado en Room -- observeAssets() es el espejo local, no dispara red nueva.
            val unitCount = assetRepository.observeAssets().first().size
            _uiState.update { it.copy(unitCount = unitCount, isLoading = false) }
        }
        viewModelScope.launch {
            userPreferences.volumeUnit.collect { unit ->
                _uiState.update { it.copy(volumeUnit = unit) }
            }
        }
        viewModelScope.launch {
            userPreferences.showTail.collect { enabled ->
                _uiState.update { it.copy(showTail = enabled) }
            }
        }
    }

    fun onShowTailChanged(enabled: Boolean) {
        viewModelScope.launch {
            userPreferences.setShowTail(enabled)
        }
    }

    fun onVolumeUnitSelected(unit: VolumeUnit) {
        viewModelScope.launch {
            userPreferences.setVolumeUnit(unit)
        }
    }

    fun onLogout() {
        viewModelScope.launch {
            // Revoca, borra la sesión local, detiene los sondeos y borra flota y alertas: lo mismo
            // que cuando la sesión expira (ver SessionCleaner). Sin esto, el siguiente usuario de
            // este dispositivo vería los datos del anterior.
            sessionCleaner.logout()
            _loggedOut.emit(Unit)
        }
    }
}

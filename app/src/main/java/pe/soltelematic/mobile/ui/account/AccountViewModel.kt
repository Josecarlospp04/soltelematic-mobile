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
import pe.soltelematic.mobile.core.push.PushSettingsController
import pe.soltelematic.mobile.core.push.PushStatus
import pe.soltelematic.mobile.core.push.SystemNotificationState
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
    private val sessionCleaner: SessionCleaner,
    private val pushSettings: PushSettingsController
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    private val _loggedOut = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val loggedOut: SharedFlow<Unit> = _loggedOut.asSharedFlow()

    // Lo que la pantalla debe hacer tras activar el interruptor (pedir permiso, abrir ajustes).
    private val _pushFollowUp = MutableSharedFlow<PushSettingsController.FollowUp>(extraBufferCapacity = 1)
    val pushFollowUp: SharedFlow<PushSettingsController.FollowUp> = _pushFollowUp.asSharedFlow()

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

    /** Al mostrarse la pantalla y cada vez que se vuelve a ella (p. ej. desde los ajustes del teléfono). */
    fun onNotificationsCheck(system: SystemNotificationState, shouldShowRationale: Boolean) {
        viewModelScope.launch {
            val status = pushSettings.status(system, shouldShowRationale)
            _uiState.update { it.copy(pushStatus = status) }
            pushSettings.onStatusChecked(status)
        }
    }

    fun onNotificationsToggled(enabled: Boolean, system: SystemNotificationState, shouldShowRationale: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                val followUp = pushSettings.enable(system, shouldShowRationale)
                _uiState.update { it.copy(pushStatus = pushSettings.status(system, shouldShowRationale)) }
                if (followUp != PushSettingsController.FollowUp.NONE) _pushFollowUp.emit(followUp)
            } else {
                // El interruptor se apaga en seguida; el borrado en el servidor y en el teléfono sigue
                // detrás (con su propio límite de tiempo, ver PushTokenRegistrar).
                _uiState.update { it.copy(pushStatus = PushStatus.OFF_BY_USER) }
                pushSettings.disable()
            }
        }
    }

    fun onNotificationPermissionResult(granted: Boolean, system: SystemNotificationState, shouldShowRationale: Boolean) {
        viewModelScope.launch {
            pushSettings.onPermissionResult(granted)
            _uiState.update { it.copy(pushStatus = pushSettings.status(system, shouldShowRationale)) }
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

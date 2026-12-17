package pe.soltelematic.mobile.core.push

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** PushSettingsStore en memoria para los tests. */
class FakePushSettingsStore(
    enabled: Boolean = true,
    var fingerprint: String? = null,
    var firstPromptShown: Boolean = false,
    var permissionRequested: Boolean = false
) : PushSettingsStore {
    private val enabledFlow = MutableStateFlow(enabled)
    val enabled: Boolean get() = enabledFlow.value

    override val alertsEnabled: Flow<Boolean> = enabledFlow
    override suspend fun setAlertsEnabled(enabled: Boolean) { enabledFlow.value = enabled }
    override suspend fun registeredFingerprint(): String? = fingerprint
    override suspend fun setRegisteredFingerprint(fingerprint: String?) { this.fingerprint = fingerprint }
    override suspend fun firstPromptShown(): Boolean = firstPromptShown
    override suspend fun markFirstPromptShown() { firstPromptShown = true }
    override suspend fun permissionRequested(): Boolean = permissionRequested
    override suspend fun markPermissionRequested() { permissionRequested = true }
}

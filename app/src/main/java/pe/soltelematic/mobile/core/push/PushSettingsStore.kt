package pe.soltelematic.mobile.core.push

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

/** Ajustes del push en este teléfono. Interfaz para poder probar la lógica sin Android. */
interface PushSettingsStore {
    /** Interruptor "Notificaciones de alertas" de Cuenta. Activado por defecto. */
    val alertsEnabled: Flow<Boolean>
    suspend fun setAlertsEnabled(enabled: Boolean)

    /** Huella de "usuario + token" ya registrada en el servidor (ver registrationFingerprint); null si ninguna. */
    suspend fun registeredFingerprint(): String?
    suspend fun setRegisteredFingerprint(fingerprint: String?)

    /** Android 13+: la explicación y el permiso tras iniciar sesión se ofrecen una sola vez por instalación. */
    suspend fun firstPromptShown(): Boolean
    suspend fun markFirstPromptShown()

    /**
     * Se lanzó alguna vez el diálogo del sistema. Junto con shouldShowRequestPermissionRationale
     * distingue "aún no se pidió" de "denegado de forma permanente" (los dos dan rationale = false).
     */
    suspend fun permissionRequested(): Boolean
    suspend fun markPermissionRequested()
}

/**
 * Nunca el token: solo un SHA-256 de "usuario:token", lo justo para saber si ese token ya se mandó
 * para ese usuario y no repetir el POST (los tokens de sesión van en SecureTokenStorage; este no se
 * guarda en ningún lado).
 */
fun registrationFingerprint(userId: Int?, token: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest("${userId ?: "?"}:$token".toByteArray())
        .joinToString("") { "%02x".format(it) }

private val Context.pushSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "soltelematic_push_prefs"
)

private val KEY_ALERTS_ENABLED = booleanPreferencesKey("alerts_enabled")
private val KEY_REGISTERED_FINGERPRINT = stringPreferencesKey("registered_fingerprint")
private val KEY_FIRST_PROMPT_SHOWN = booleanPreferencesKey("first_prompt_shown")
private val KEY_PERMISSION_REQUESTED = booleanPreferencesKey("permission_requested")

class PushSettingsDataStore(private val context: Context) : PushSettingsStore {
    private val store get() = context.pushSettingsDataStore

    override val alertsEnabled: Flow<Boolean> = store.data.map { it[KEY_ALERTS_ENABLED] ?: true }

    override suspend fun setAlertsEnabled(enabled: Boolean) {
        store.edit { it[KEY_ALERTS_ENABLED] = enabled }
    }

    override suspend fun registeredFingerprint(): String? = store.data.first()[KEY_REGISTERED_FINGERPRINT]

    override suspend fun setRegisteredFingerprint(fingerprint: String?) {
        store.edit { if (fingerprint == null) it.remove(KEY_REGISTERED_FINGERPRINT) else it[KEY_REGISTERED_FINGERPRINT] = fingerprint }
    }

    override suspend fun firstPromptShown(): Boolean = store.data.first()[KEY_FIRST_PROMPT_SHOWN] ?: false

    override suspend fun markFirstPromptShown() {
        store.edit { it[KEY_FIRST_PROMPT_SHOWN] = true }
    }

    override suspend fun permissionRequested(): Boolean = store.data.first()[KEY_PERMISSION_REQUESTED] ?: false

    override suspend fun markPermissionRequested() {
        store.edit { it[KEY_PERMISSION_REQUESTED] = true }
    }
}

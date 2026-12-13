package pe.soltelematic.mobile.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.seenEventsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "soltelematic_seen_events"
)

// Clave de antes de guardarlo por usuario. No se sabe de qué cuenta era, así que no se lee: se
// ignora y se borra en la primera escritura (como mucho, el punto de no vistas se enciende una vez).
private val LEGACY_KEY_LAST_SEEN_EVENT_ID = intPreferencesKey("last_seen_event_id")

private fun lastSeenKeyFor(userId: Int) = intPreferencesKey("last_seen_event_id_$userId")

/**
 * Decisión de producto "visto, no atendido" (Sprint 3A): no hay endpoint de servidor para marcar
 * eventos como atendidos, y marcarlo solo en este dispositivo prometería una gestión compartida
 * que la plataforma no soporta. En su lugar se guarda el id del último evento visto -- la bandeja
 * ordena por id desc, así que "no visto" es simplemente id > lastSeenEventId, sin timestamps.
 *
 * Se guarda POR USUARIO (como en iOS, SeenEventsStore.swift): otra cuenta en el mismo teléfono no
 * hereda la marca de la anterior, y cada una la conserva al cerrar sesión. El usuario es el id que
 * guarda /user al iniciar sesión (AuthRepository.getCurrentUser). Sin id (falló /user), no hay
 * marca: todo cuenta como no visto y no se guarda nada.
 */
class SeenEventsStore(
    private val dataStore: DataStore<Preferences>,
    private val currentUserId: () -> Int?
) {

    constructor(context: Context, currentUserId: () -> Int?) : this(context.seenEventsDataStore, currentUserId)

    // El usuario se resuelve en cada emisión, no al crear el singleton: puede cambiar de una
    // sesión a otra sin reiniciar la app. Los dos lectores (EventsViewModel y UnseenEventsPoller)
    // toman first() cada vez, así que siempre leen con el usuario actual.
    val lastSeenEventId: Flow<Int?> = dataStore.data.map { prefs ->
        currentUserId()?.let { prefs[lastSeenKeyFor(it)] }
    }

    // max(): evita retroceder el marcador si por algún motivo se llama con un id menor al ya guardado.
    suspend fun markSeen(eventId: Int) {
        val userId = currentUserId() ?: return
        val key = lastSeenKeyFor(userId)
        dataStore.edit { prefs ->
            prefs.remove(LEGACY_KEY_LAST_SEEN_EVENT_ID)
            prefs[key] = maxOf(eventId, prefs[key] ?: 0)
        }
    }
}

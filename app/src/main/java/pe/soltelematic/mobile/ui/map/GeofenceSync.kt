package pe.soltelematic.mobile.ui.map

import pe.soltelematic.mobile.core.result.ApiError
import pe.soltelematic.mobile.core.result.ApiResult
import pe.soltelematic.mobile.domain.model.Geofence
import pe.soltelematic.mobile.domain.repository.GeofencesRepository

/**
 * Lista de geocercas del mapa, con el criterio de iOS (MapViewModel.loadGeofences / onGeofenceDeleteConfirmed):
 * - #12: se piden cada vez que se enciende la capa o se abre la hoja de borrado, no una sola vez por sesión. Así
 *   aparecen las creadas en la web, y un fallo no deja la capa vacía para siempre: la siguiente vez se reintenta.
 *   Un fallo devuelve null y quien llama conserva las que había (son contexto, no información crítica).
 * - #14: un 404 al borrar es "ya no existe" (p. ej. borrada en la web): se trata como borrada.
 * - Las borradas en esta sesión no vuelven aunque llegue tarde una respuesta pedida antes de borrarlas.
 */
class GeofenceSync(private val repository: GeofencesRepository) {

    private val deletedIds = mutableSetOf<Int>()

    suspend fun fetch(): List<Geofence>? = when (val result = repository.getGeofences()) {
        is ApiResult.Success -> result.data.distinctBy { it.id }.filterNot { it.id in deletedIds }
        is ApiResult.Error -> null
    }

    /** true = ya no está en el servidor (borrada ahora o antes); false = error, sigue ahí. */
    suspend fun delete(id: Int): Boolean {
        val gone = when (val result = repository.deleteGeofence(id)) {
            is ApiResult.Success -> true
            is ApiResult.Error -> result.error.isNotFound()
        }
        if (gone) deletedIds += id
        return gone
    }

    private fun ApiError.isNotFound() = this is ApiError.Http && code == 404
}

/** Agrega o reemplaza por id: nunca dos filas con el mismo id (la hoja de borrado usa key = id). */
fun List<Geofence>.withGeofence(geofence: Geofence): List<Geofence> = filterNot { it.id == geofence.id } + geofence

/** Campos del formulario que muestran su propio error 422 bajo el campo (como iOS: GeofenceCreationState.formFields). */
val GEOFENCE_FORM_FIELDS = setOf("name", "polygon_color", "speed_limit")

/**
 * #13, qué mostrar cuando falla crear (onGeofenceSaveFailed de iOS):
 * - 422 con errores: los de los campos del formulario van bajo cada campo; los demás (p. ej. de los puntos o del
 *   radio) se muestran con el mensaje del servidor. Si esos otros no traen texto, el aviso genérico.
 * - 422 sin errores por campo pero con mensaje: ese mensaje.
 * - Cualquier otro error: el aviso genérico.
 */
data class GeofenceSaveFailure(
    val fieldErrors: Map<String, List<String>>,
    val serverMessage: String?,
    val showGenericError: Boolean
)

fun geofenceSaveFailure(error: ApiError): GeofenceSaveFailure = when (error) {
    is ApiError.ValidationError -> {
        val (formErrors, others) = error.fieldErrors.entries.partition { it.key in GEOFENCE_FORM_FIELDS }
        val message = others.sortedBy { it.key }.flatMap { it.value }.distinct().joinToString(" ").ifBlank { null }
        GeofenceSaveFailure(
            fieldErrors = formErrors.associate { it.key to it.value },
            serverMessage = message,
            showGenericError = message == null && (others.isNotEmpty() || error.fieldErrors.isEmpty())
        )
    }
    is ApiError.Http -> {
        val message = error.message?.takeIf { error.code == 422 && it.isNotBlank() }
        GeofenceSaveFailure(emptyMap(), message, showGenericError = message == null)
    }
    else -> GeofenceSaveFailure(emptyMap(), serverMessage = null, showGenericError = true)
}

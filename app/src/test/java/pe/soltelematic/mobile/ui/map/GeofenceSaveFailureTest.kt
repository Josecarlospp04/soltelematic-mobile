package pe.soltelematic.mobile.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.soltelematic.mobile.core.result.ApiError

/** #13: qué se muestra cuando falla crear, como iOS (onGeofenceSaveFailed). */
class GeofenceSaveFailureTest {

    @Test
    fun `422 of form fields goes under each field, with no extra notice`() {
        val f = geofenceSaveFailure(ApiError.ValidationError(mapOf("name" to listOf("El nombre ya existe."))))
        assertEquals(mapOf("name" to listOf("El nombre ya existe.")), f.fieldErrors)
        assertNull(f.serverMessage)
        assertFalse(f.showGenericError)
    }

    @Test
    fun `422 of a field the form does not show gives the server message`() {
        val f = geofenceSaveFailure(
            ApiError.ValidationError(
                mapOf(
                    "polygon" to listOf("El polígono no es válido."),
                    "name" to listOf("Requerido."),
                    "center" to listOf("El polígono no es válido.", "Falta el centro.")
                )
            )
        )
        assertEquals(mapOf("name" to listOf("Requerido.")), f.fieldErrors)
        // Por clave (center, polygon), sin repetidos.
        assertEquals("El polígono no es válido. Falta el centro.", f.serverMessage)
        assertFalse(f.showGenericError)
    }

    @Test
    fun `422 with no field errors but a message shows that message`() {
        val f = geofenceSaveFailure(ApiError.Http(422, "Has alcanzado el máximo de geocercas."))
        assertEquals("Has alcanzado el máximo de geocercas.", f.serverMessage)
        assertFalse(f.showGenericError)
    }

    @Test
    fun `422 without any text falls back to the generic notice`() {
        assertTrue(geofenceSaveFailure(ApiError.Http(422, "  ")).showGenericError)
        assertTrue(geofenceSaveFailure(ApiError.Http(422, null)).showGenericError)
        assertTrue(geofenceSaveFailure(ApiError.ValidationError(emptyMap())).showGenericError)
        assertTrue(geofenceSaveFailure(ApiError.ValidationError(mapOf("polygon" to listOf(" ")))).showGenericError)
    }

    @Test
    fun `other errors keep the generic notice and never show a server text`() {
        for (error in listOf(ApiError.Http(500, "SQLSTATE..."), ApiError.NoConnection, ApiError.Timeout, ApiError.Unknown("x"))) {
            val f = geofenceSaveFailure(error)
            assertNull(f.serverMessage)
            assertTrue(f.showGenericError)
        }
    }
}

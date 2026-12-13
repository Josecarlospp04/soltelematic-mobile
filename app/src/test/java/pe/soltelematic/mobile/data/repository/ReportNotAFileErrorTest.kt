package pe.soltelematic.mobile.data.repository

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import pe.soltelematic.mobile.core.result.ApiError

/** Error a mostrar cuando un 200 no es el archivo: el mensaje del servidor si lo trae. */
class ReportNotAFileErrorTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `field errors are shown like a 422`() {
        val raw = """{"statusCode":422,"message":"Error","errors":{"devices":["Elige al menos una unidad"]}}"""
        assertEquals(
            ApiError.ValidationError(mapOf("devices" to listOf("Elige al menos una unidad"))),
            reportNotAFileError(raw, "pdf", json)
        )
    }

    @Test
    fun `message only is shown as the server message`() {
        val raw = """{"statusCode":0,"message":"No hay datos en ese periodo"}"""
        assertEquals(
            ApiError.ValidationError(mapOf("message" to listOf("No hay datos en ese periodo"))),
            reportNotAFileError(raw, "xlsx", json)
        )
    }

    @Test
    fun `unreadable body falls back to a generic error`() {
        assertEquals(ApiError.Unknown("La respuesta no es un archivo pdf"), reportNotAFileError("<html>500</html>", "pdf", json))
        assertEquals(ApiError.Unknown("La respuesta no es un archivo pdf"), reportNotAFileError("""{"message":"  "}""", "pdf", json))
    }
}

package pe.soltelematic.mobile.data.repository

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.ResponseBody
import pe.soltelematic.mobile.core.network.ApiCallExecutor
import pe.soltelematic.mobile.core.network.ErrorEnvelopeDto
import pe.soltelematic.mobile.core.result.ApiError
import pe.soltelematic.mobile.core.result.ApiResult
import pe.soltelematic.mobile.core.storage.REPORT_MAX_AGE_MS
import pe.soltelematic.mobile.core.storage.ReportFileName
import pe.soltelematic.mobile.core.storage.ReportFileStore
import pe.soltelematic.mobile.core.storage.ReportFileValidator
import pe.soltelematic.mobile.data.mapper.toDomain
import pe.soltelematic.mobile.data.mapper.toDto
import pe.soltelematic.mobile.data.remote.api.ReportsApi
import pe.soltelematic.mobile.domain.model.GeneratedReport
import pe.soltelematic.mobile.domain.model.ReportGenerateRequest
import pe.soltelematic.mobile.domain.model.ReportType
import pe.soltelematic.mobile.domain.repository.ReportsRepository
import retrofit2.HttpException
import retrofit2.Response

class ReportsRepositoryImpl(
    private val api: ReportsApi,
    private val apiCallExecutor: ApiCallExecutor,
    private val reportFileStore: ReportFileStore,
    private val json: Json
) : ReportsRepository {

    override suspend fun getReportTypes(): ApiResult<List<ReportType>> =
        when (val result = apiCallExecutor.execute { api.getTypes() }) {
            // mapNotNull, no map: un tipo sin name (no debería pasar, pero el campo es nullable
            // en el DTO) se descarta en vez de mostrar un nombre en blanco en el selector.
            is ApiResult.Success -> ApiResult.Success(result.data.data.mapNotNull { it.toDomain() })
            is ApiResult.Error -> result
        }

    /**
     * api.generate() devuelve Response<ResponseBody> crudo (ver ReportsApi) porque hace falta leer
     * los headers además del body -- eso significa que Retrofit NO lanza HttpException solo por un
     * código de error, a diferencia del resto de los endpoints de la app. Se relanza a mano dentro
     * del lambda de apiCallExecutor.execute para reusar EXACTAMENTE la misma traducción
     * 422->ApiError.ValidationError que ya usa toda la app (ver ApiCallExecutor.mapHttpException),
     * en vez de duplicar ese parseo acá.
     */
    override suspend fun generateReport(request: ReportGenerateRequest): ApiResult<GeneratedReport> =
        when (
            val result = apiCallExecutor.execute {
                val response = api.generate(request.toDto())
                if (!response.isSuccessful) throw HttpException(response)
                response
            }
        ) {
            is ApiResult.Success -> result.data.toGeneratedReport(request)
            is ApiResult.Error -> result
        }

    override suspend fun removeExpiredReports() {
        reportFileStore.removeFilesOlderThan(REPORT_MAX_AGE_MS)
    }

    private suspend fun Response<ResponseBody>.toGeneratedReport(request: ReportGenerateRequest): ApiResult<GeneratedReport> {
        val responseBody = body() ?: return ApiResult.Error(ApiError.Unknown("Respuesta de informe vacía"))
        return try {
            // Fuera de Main: mirar el comienzo y leer un posible error es leer de la red (@Streaming).
            val notAFile = withContext(Dispatchers.IO) {
                val source = responseBody.source()
                source.request(ReportFileValidator.PREFIX_BYTES.toLong())
                val prefixSize = minOf(ReportFileValidator.PREFIX_BYTES.toLong(), source.buffer.size)
                val prefix = source.buffer.copy().readByteArray(prefixSize)
                if (ReportFileValidator.isExpected(prefix, request.format, headers()["Content-Type"])) {
                    null
                } else {
                    responseBody.use {
                        source.request(MAX_ERROR_BODY_BYTES)
                        val raw = source.buffer.readUtf8(minOf(MAX_ERROR_BODY_BYTES, source.buffer.size))
                        reportNotAFileError(raw, request.format, json)
                    }
                }
            }
            if (notAFile != null) return ApiResult.Error(notAFile)

            reportFileStore.removeFilesOlderThan(REPORT_MAX_AGE_MS)
            val fileName = ReportFileName.resolve(headers()["Content-Disposition"], request)
            val file = reportFileStore.save(responseBody.byteStream(), fileName)
            // El nombre real (con el sufijo _N si hizo falta), no el pedido.
            ApiResult.Success(GeneratedReport(fileName = file.name, filePath = file.absolutePath))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            // Corte de red a mitad de la descarga o fallo de disco: error, nunca un archivo a medias.
            responseBody.close()
            ApiResult.Error(ApiError.Unknown(e.message))
        }
    }
}

// Un sobre de error ocupa poco: no se lee más que esto aunque el cuerpo equivocado sea enorme.
private const val MAX_ERROR_BODY_BYTES = 64L * 1024

/**
 * Respuesta 200 que no es el archivo pedido (mejora (d) de iOS). Si es el sobre de error JSON de
 * clientlite, se muestra el mensaje del servidor: los errores por campo como un 422, y si solo trae
 * `message`, también como ValidationError para que ReportsViewModel lo muestre tal cual (es la única
 * variante cuyo texto enseña el formulario). Sin nada legible, error genérico.
 */
internal fun reportNotAFileError(raw: String, format: String, json: Json): ApiError {
    val envelope = runCatching { json.decodeFromString(ErrorEnvelopeDto.serializer(), raw) }.getOrNull()
    val errors = envelope?.errors?.takeIf { fields -> fields.values.any { it.isNotEmpty() } }
    val message = envelope?.message?.takeIf { it.isNotBlank() }
    return when {
        errors != null -> ApiError.ValidationError(errors)
        message != null -> ApiError.ValidationError(mapOf("message" to listOf(message)))
        else -> ApiError.Unknown("La respuesta no es un archivo $format")
    }
}

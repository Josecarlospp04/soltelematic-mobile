package pe.soltelematic.mobile.data.repository

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import pe.soltelematic.mobile.core.network.ApiCallExecutor
import pe.soltelematic.mobile.core.result.ApiResult
import pe.soltelematic.mobile.data.remote.api.GeofencesApi
import pe.soltelematic.mobile.data.remote.dto.CreateGeofenceResponseDto
import pe.soltelematic.mobile.data.remote.dto.DeleteGeofenceResponseDto
import pe.soltelematic.mobile.data.remote.dto.GeofenceDto
import pe.soltelematic.mobile.data.remote.dto.GeofencePointDto
import pe.soltelematic.mobile.data.remote.dto.GeofencesPageDto
import pe.soltelematic.mobile.data.remote.dto.GeofencesPaginationDto

/** Una geocerca creada entre página y página puede venir en las dos: no se repite. */
class GeofencesRepositoryImplTest {

    private fun dto(id: Int) = GeofenceDto(
        id = id, name = "G$id", active = true, color = "#2196F3", type = "circle",
        center = GeofencePointDto(-12.0, -77.0), radius = 100.0
    )

    private val api = object : GeofencesApi {
        override suspend fun getGeofencesMap(cursor: String?) = when (cursor) {
            null -> GeofencesPageDto(listOf(dto(1), dto(2)), GeofencesPaginationDto(nextCursor = "p2"))
            else -> GeofencesPageDto(listOf(dto(2), dto(3)), GeofencesPaginationDto(nextCursor = null))
        }
        override suspend fun createGeofence(params: Map<String, String>): CreateGeofenceResponseDto = error("no se usa")
        override suspend fun deleteGeofence(id: Int): DeleteGeofenceResponseDto = error("no se usa")
    }

    @Test
    fun `repeated ids across pages are removed`() = runBlocking {
        val result = GeofencesRepositoryImpl(api, ApiCallExecutor(Json { ignoreUnknownKeys = true })).getGeofences()
        assertEquals(listOf(1, 2, 3), (result as ApiResult.Success).data.map { it.id })
    }
}

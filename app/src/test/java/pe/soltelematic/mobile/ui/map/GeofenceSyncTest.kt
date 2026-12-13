package pe.soltelematic.mobile.ui.map

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.soltelematic.mobile.core.result.ApiError
import pe.soltelematic.mobile.core.result.ApiResult
import pe.soltelematic.mobile.domain.model.GeoPoint
import pe.soltelematic.mobile.domain.model.Geofence
import pe.soltelematic.mobile.domain.model.GeofenceCreateRequest
import pe.soltelematic.mobile.domain.model.GeofenceShape
import pe.soltelematic.mobile.domain.repository.GeofencesRepository

internal fun geofence(id: Int, name: String = "Geocerca $id") = Geofence(
    id = id, name = name, colorHex = "#2196F3", active = true,
    shape = GeofenceShape.Circle(GeoPoint(-12.0, -77.0), 100.0)
)

/** Respuestas en orden: cada llamada consume la siguiente. */
private class FakeGeofencesRepository(
    val lists: ArrayDeque<ApiResult<List<Geofence>>> = ArrayDeque(),
    val deletes: ArrayDeque<ApiResult<Unit>> = ArrayDeque()
) : GeofencesRepository {
    var fetchCount = 0
    override suspend fun getGeofences(): ApiResult<List<Geofence>> { fetchCount++; return lists.removeFirst() }
    override suspend fun createGeofence(request: GeofenceCreateRequest): ApiResult<Geofence> = error("no se usa")
    override suspend fun deleteGeofence(id: Int): ApiResult<Unit> = deletes.removeFirst()
}

/** #12, #14 y los ids repetidos, con el criterio de iOS. */
class GeofenceSyncTest {

    @Test
    fun `#12 a failed load gives nothing and the next one retries`() = runBlocking {
        val repo = FakeGeofencesRepository(
            lists = ArrayDeque(listOf(ApiResult.Error(ApiError.NoConnection), ApiResult.Success(listOf(geofence(1)))))
        )
        val sync = GeofenceSync(repo)
        assertNull(sync.fetch())
        assertEquals(listOf(1), sync.fetch()!!.map { it.id })
        assertEquals(2, repo.fetchCount)
    }

    @Test
    fun `#12 every load asks again, so ones created on the web show up`() = runBlocking {
        val repo = FakeGeofencesRepository(
            lists = ArrayDeque(listOf(ApiResult.Success(listOf(geofence(1))), ApiResult.Success(listOf(geofence(1), geofence(2)))))
        )
        val sync = GeofenceSync(repo)
        assertEquals(listOf(1), sync.fetch()!!.map { it.id })
        assertEquals(listOf(1, 2), sync.fetch()!!.map { it.id })
    }

    @Test
    fun `#14 a 404 on delete counts as deleted`() = runBlocking {
        val repo = FakeGeofencesRepository(deletes = ArrayDeque(listOf(ApiResult.Error(ApiError.Http(404, "Not found")))))
        assertTrue(GeofenceSync(repo).delete(7))
    }

    @Test
    fun `#14 any other error keeps it`() = runBlocking {
        val repo = FakeGeofencesRepository(
            deletes = ArrayDeque(listOf(ApiResult.Error(ApiError.Http(500, null)), ApiResult.Error(ApiError.NoConnection))),
            lists = ArrayDeque(listOf(ApiResult.Success(listOf(geofence(7)))))
        )
        val sync = GeofenceSync(repo)
        assertFalse(sync.delete(7))
        assertFalse(sync.delete(7))
        assertEquals(listOf(7), sync.fetch()!!.map { it.id })
    }

    @Test
    fun `a deleted one does not come back in a response requested before deleting it`() = runBlocking {
        val repo = FakeGeofencesRepository(
            deletes = ArrayDeque(listOf(ApiResult.Success(Unit), ApiResult.Error(ApiError.Http(404, null)))),
            lists = ArrayDeque(listOf(ApiResult.Success(listOf(geofence(1), geofence(7), geofence(8)))))
        )
        val sync = GeofenceSync(repo)
        sync.delete(7)
        sync.delete(8)
        assertEquals(listOf(1), sync.fetch()!!.map { it.id })
    }

    @Test
    fun `repeated ids in a load are removed`() = runBlocking {
        val repo = FakeGeofencesRepository(
            lists = ArrayDeque(listOf(ApiResult.Success(listOf(geofence(1), geofence(2), geofence(1)))))
        )
        assertEquals(listOf(1, 2), GeofenceSync(repo).fetch()!!.map { it.id })
    }

    @Test
    fun `adding a created one that the list already has does not repeat its id`() {
        val list = listOf(geofence(1), geofence(2, "vieja"))
        val merged = list.withGeofence(geofence(2, "nueva"))
        assertEquals(listOf(1, 2), merged.map { it.id })
        assertEquals("nueva", merged.last().name)
        assertEquals(listOf(1, 2, 3), list.withGeofence(geofence(3)).map { it.id })
    }
}

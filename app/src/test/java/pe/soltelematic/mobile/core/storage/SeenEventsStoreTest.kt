package pe.soltelematic.mobile.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * El "último evento visto" va por usuario (como en iOS): otra cuenta en el mismo teléfono no hereda
 * la marca de la anterior. DataStore real sobre un archivo temporal, sin Android.
 */
class SeenEventsStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private var userId: Int? = null
    private lateinit var store: SeenEventsStore

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) {
            tmp.newFile("seen_events.preferences_pb").also { it.delete() }
        }
        store = SeenEventsStore(dataStore) { userId }
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun lastSeen(): Int? = runBlocking { store.lastSeenEventId.first() }
    private fun markSeen(id: Int) = runBlocking { store.markSeen(id) }

    @Test
    fun `another account on the same phone does not inherit the previous mark`() {
        userId = 1
        markSeen(500)
        assertEquals(500, lastSeen())

        userId = 2
        assertNull(lastSeen())
        markSeen(120)
        assertEquals(120, lastSeen())

        userId = 1
        assertEquals(500, lastSeen())
    }

    @Test
    fun `legacy value without user is ignored and removed on the next write`() {
        val legacyKey = intPreferencesKey("last_seen_event_id")
        runBlocking { dataStore.edit { it[legacyKey] = 900 } }

        userId = 7
        assertNull(lastSeen())

        markSeen(10)
        assertEquals(10, lastSeen())
        assertNull(runBlocking { dataStore.data.first()[legacyKey] })
    }

    @Test
    fun `without a user id nothing is read or stored`() {
        userId = null
        markSeen(300)
        assertNull(lastSeen())
        assertEquals(emptyMap<Preferences.Key<*>, Any>(), runBlocking { dataStore.data.first().asMap() })
    }

    @Test
    fun `the mark never goes back`() {
        userId = 3
        markSeen(200)
        markSeen(150)
        assertEquals(200, lastSeen())
    }
}

package pe.soltelematic.mobile.core.storage

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Guardado único y dentro de la carpeta, y limpieza por antigüedad (mejoras (b) y (c) de iOS). */
class ReportFileStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var reportsDir: File
    private lateinit var store: ReportFileStore

    @Before
    fun setUp() {
        reportsDir = File(tmp.root, "files/reports")
        store = ReportFileStore(reportsDir)
    }

    private fun save(name: String, content: String = "x"): File =
        runBlocking { store.save(content.byteInputStream(), name) }

    @Test
    fun `same name never overwrites, it gets a numeric suffix`() {
        val first = save("Paradas.pdf", "uno")
        val second = save("Paradas.pdf", "dos")
        val third = save("Paradas.pdf", "tres")
        assertEquals(listOf("Paradas.pdf", "Paradas_2.pdf", "Paradas_3.pdf"), listOf(first.name, second.name, third.name))
        assertEquals("uno", first.readText())
        assertEquals("dos", second.readText())
    }

    @Test
    fun `a manipulated name can never leave the reports folder`() {
        listOf("../secreto.pdf", "../../shared_prefs/x.xml", "sub/dir.pdf").forEach { name ->
            try {
                save(name)
                fail("Debió rechazar $name")
            } catch (e: IOException) {
                // esperado
            }
        }
        assertFalse(File(tmp.root, "files/secreto.pdf").exists())
        assertFalse(File(tmp.root, "files/shared_prefs/x.xml").exists())
    }

    @Test
    fun `reports older than 7 days are removed, recent ones and other folders are kept`() {
        val now = System.currentTimeMillis()
        val old = save("viejo.pdf").apply { setLastModified(now - REPORT_MAX_AGE_MS - 60_000) }
        val recent = save("reciente.pdf").apply { setLastModified(now - REPORT_MAX_AGE_MS + 60_000) }
        val oldSubdir = File(reportsDir, "carpeta").apply { mkdirs(); setLastModified(now - REPORT_MAX_AGE_MS * 2) }
        val outside = File(tmp.root, "files/ajeno.pdf").apply { writeText("no tocar"); setLastModified(now - REPORT_MAX_AGE_MS * 2) }

        val removed = runBlocking { store.removeFilesOlderThan(REPORT_MAX_AGE_MS, now) }

        assertEquals(1, removed)
        assertFalse(old.exists())
        assertTrue(recent.exists())
        assertTrue(oldSubdir.exists())
        assertTrue(outside.exists())
    }

    @Test
    fun `cleanup without a reports folder does nothing`() {
        assertEquals(0, runBlocking { store.removeFilesOlderThan(REPORT_MAX_AGE_MS) })
    }
}

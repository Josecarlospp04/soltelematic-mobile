package pe.soltelematic.mobile.core.storage

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val REPORTS_DIR_NAME = "reports"

/** Antigüedad máxima de un informe guardado (como iOS, mejora (c)). */
const val REPORT_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

/**
 * Guarda el archivo binario de un informe generado (ver ReportsRepositoryImpl.generateReport) en
 * el almacenamiento PRIVADO de la app (filesDir/reports/), nunca en almacenamiento externo -- así
 * no hace falta pedir ningún permiso de almacenamiento para este flujo. Se expone después con
 * FileProvider (ver reportFileUri + AndroidManifest.xml) para abrir/compartir el archivo desde
 * otra app, en vez de dar una ruta de archivo cruda que la mayoría de apps no puede resolver.
 *
 * Como en iOS: nunca pisa un informe anterior (sufijo _2, _3...), el archivo queda siempre DENTRO de
 * la carpeta de informes aunque el nombre venga manipulado, y los de más de 7 días se borran.
 */
class ReportFileStore(private val reportsDir: File) {

    constructor(context: Context) : this(File(context.filesDir, REPORTS_DIR_NAME))

    /**
     * suspend + withContext(IO): input es el byteStream del ResponseBody @Streaming de
     * ReportsApi.generate, así que copyTo hace la lectura real contra la red acá mismo. Sin este
     * withContext esa lectura ocurriría en Main -- NetworkOnMainThreadException que en debug no salta
     * (StrictMode ahí no lo bloquea igual) y solo se ve en release.
     */
    suspend fun save(input: InputStream, fileName: String): File = withContext(Dispatchers.IO) {
        reportsDir.mkdirs()
        val file = claimUniqueFile(fileName)
        try {
            input.use { source -> file.outputStream().use { output -> source.copyTo(output) } }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        file
    }

    /**
     * Borra los informes guardados hace más de maxAgeMs. Solo archivos regulares de la carpeta de
     * informes (no entra en subcarpetas). Un fallo al borrar uno no impide seguir. Devuelve cuántos borró.
     */
    suspend fun removeFilesOlderThan(maxAgeMs: Long, now: Long = System.currentTimeMillis()): Int =
        withContext(Dispatchers.IO) {
            val files = reportsDir.listFiles() ?: return@withContext 0
            files.count { file ->
                file.isFile && now - file.lastModified() > maxAgeMs && isInsideReportsDir(file) && file.delete()
            }
        }

    /**
     * `nombre.ext`, y si ya existe `nombre_2.ext`, `nombre_3.ext`... createNewFile reserva el nombre de
     * forma atómica: dos informes generados a la vez no acaban en el mismo archivo.
     */
    private fun claimUniqueFile(fileName: String): File {
        val ext = fileName.substringAfterLast('.', "")
        val base = if (ext.isEmpty()) fileName else fileName.substringBeforeLast('.')
        var index = 1
        while (true) {
            val name = when {
                index == 1 -> fileName
                ext.isEmpty() -> "${base}_$index"
                else -> "${base}_$index.$ext"
            }
            val candidate = File(reportsDir, name)
            if (!isInsideReportsDir(candidate)) {
                throw IOException("Nombre de informe fuera de la carpeta de informes: $fileName")
            }
            if (candidate.createNewFile()) return candidate
            index++
        }
    }

    // Ruta canónica (resuelve "..", "." y enlaces): el archivo debe colgar directamente de la carpeta.
    private fun isInsideReportsDir(file: File): Boolean =
        file.canonicalFile.parentFile == reportsDir.canonicalFile
}

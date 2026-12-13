package pe.soltelematic.mobile.core.storage

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import pe.soltelematic.mobile.domain.model.ReportGenerateRequest

/**
 * Nombre del archivo de un informe generado. Mismo criterio que iOS (ReportFileName en
 * ReportFileStore.swift, mejora (b)): el nombre de Content-Disposition se decodifica y se sanea; si no
 * hay, si queda vacío o es el genérico "informe.html", se usa el de respaldo. La extensión es siempre
 * la del formato pedido. La unicidad la pone ReportFileStore al guardar.
 */
object ReportFileName {

    /** Nombre genérico con el que el parche 7 del servidor enviaba todo informe HTML. */
    const val GENERIC_HTML = "informe.html"

    // Lejos del límite de 255 bytes de ext4/f2fs aun con acentos (2 bytes cada uno) y el sufijo _N.
    private const val MAX_LENGTH = 120

    // Separadores de ruta, ":" y los reservados en nombres de archivo de Windows/FAT (por si el archivo
    // se comparte a otro sistema). Los de control se quitan aparte.
    private val INVALID_CHARS = setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')

    fun resolve(contentDisposition: String?, request: ReportGenerateRequest): String {
        val clean = contentDisposition?.let(::fromContentDisposition)?.let(::sanitize)
        if (clean == null || clean.equals(GENERIC_HTML, ignoreCase = true)) return fallback(request)
        val format = request.format.lowercase()
        val named = if (clean.substringAfterLast('.', "").lowercase() == format) clean else "$clean.$format"
        return truncate(named)
    }

    /**
     * Respaldo: tipo de informe y rango pedido, con fecha y hora (toFallbackFileName de antes, más las
     * horas). Pasa por sanitize para quitar los ":" de las horas.
     */
    fun fallback(request: ReportGenerateRequest): String {
        val raw = "informe_${request.typeId}_${request.dateFrom}_${request.fromTime}_${request.dateTo}_${request.toTime}"
        return truncate("${sanitize(raw) ?: "informe_${request.typeId}"}.${request.format.lowercase()}")
    }

    /** `filename*=UTF-8''…` (RFC 5987, con %XX) tiene prioridad sobre `filename="…"` o sin comillas. */
    fun fromContentDisposition(header: String): String? {
        val parameters = header.split(';').map { it.trim() }
        fun valueOf(key: String): String? =
            parameters.firstOrNull { it.lowercase().startsWith("$key=") }?.substring(key.length + 1)

        valueOf("filename*")?.let { extended ->
            // charset'idioma'valor: solo UTF-8 (lo único que usa Laravel/Symfony).
            val parts = extended.trim('"').split('\'', limit = 3)
            if (parts.size == 3 && parts[0].equals("UTF-8", ignoreCase = true)) {
                // "+" no significa espacio en RFC 5987: se protege antes de URLDecoder.
                val decoded = runCatching {
                    URLDecoder.decode(parts[2].replace("+", "%2B"), StandardCharsets.UTF_8.name())
                }.getOrNull()
                if (decoded != null) return decoded
            }
        }
        val plain = valueOf("filename") ?: return null
        return if (plain.length >= 2 && plain.startsWith('"') && plain.endsWith('"')) plain.substring(1, plain.length - 1) else plain
    }

    /**
     * Solo el último componente (sin carpetas), sin caracteres de control ni inválidos y sin puntos al
     * inicio (".." o archivo oculto). null si no queda nada.
     */
    fun sanitize(name: String): String? {
        val lastComponent = name.split('/', '\\').lastOrNull().orEmpty()
        val filtered = lastComponent.filterNot { it.isISOControl() || it in INVALID_CHARS }
        val cleaned = filtered.trim().trimStart('.').trim()
        return cleaned.ifEmpty { null }
    }

    /** Recorta nombres absurdamente largos conservando la extensión. */
    private fun truncate(name: String): String {
        if (name.length <= MAX_LENGTH) return name
        val ext = name.substringAfterLast('.', "")
        val base = name.substringBeforeLast('.')
        return if (ext.isEmpty()) name.take(MAX_LENGTH) else base.take(MAX_LENGTH - ext.length - 1) + "." + ext
    }
}

/**
 * Mismo criterio que iOS (ReportFileValidator, mejora (d)): una respuesta 200 que no es el archivo
 * pedido (p. ej. un error en JSON) es un error, no "Informe generado". Decide el comienzo del archivo,
 * no solo el Content-Type, que varía entre servidores; aun así, un Content-Type JSON o el de OTRO
 * formato de informe se rechaza.
 */
object ReportFileValidator {

    const val PREFIX_BYTES = 512

    private val FORMAT_CONTENT_TYPES = mapOf(
        "pdf" to "application/pdf",
        "xlsx" to "spreadsheetml",
        "html" to "text/html"
    )

    fun isExpected(prefix: ByteArray, format: String, contentType: String?): Boolean {
        val requested = format.lowercase()
        val type = contentType?.lowercase()
        if (type != null) {
            if ("json" in type) return false
            val otherFormat = FORMAT_CONTENT_TYPES.any { (fmt, marker) -> fmt != requested && marker in type }
            if (otherFormat) return false
        }
        var bytes = prefix.asList()
        if (bytes.take(3) == UTF8_BOM) bytes = bytes.drop(3)
        val firstVisible = bytes.firstOrNull { it !in WHITESPACE } ?: return false // vacío o solo espacios
        return when (requested) {
            "pdf" -> bytes.take(4) == "%PDF".toByteArray().asList()
            "xlsx" -> bytes.take(2) == listOf('P'.code.toByte(), 'K'.code.toByte()) // ZIP
            // Un HTML válido llega como text/html y empieza por "<" (o texto). Lo que lo delata como
            // error es que sea JSON: "{" o "[".
            else -> firstVisible != '{'.code.toByte() && firstVisible != '['.code.toByte()
        }
    }

    private val UTF8_BOM = listOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val WHITESPACE = listOf(' ', '\t', '\n', '\r').map { it.code.toByte() }
}

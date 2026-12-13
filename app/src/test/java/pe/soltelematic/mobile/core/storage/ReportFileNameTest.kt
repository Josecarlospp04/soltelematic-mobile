package pe.soltelematic.mobile.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.soltelematic.mobile.domain.model.ReportGenerateRequest

private fun request(format: String = "pdf") = ReportGenerateRequest(
    typeId = 4,
    format = format,
    deviceIds = listOf(450),
    dateFrom = "2026-12-01",
    dateTo = "2026-12-02",
    fromTime = "08:00",
    toTime = "18:30"
)

/** Nombre del informe: mismo criterio que iOS (ReportFileName, mejora (b)). */
class ReportFileNameTest {

    @Test
    fun `filename star UTF-8 is percent-decoded and wins over filename`() {
        val header = "attachment; filename=\"fallback.pdf\"; filename*=UTF-8''Informe%20general%20%C3%B1and%C3%BA.pdf"
        assertEquals("Informe general ñandú.pdf", ReportFileName.fromContentDisposition(header))
    }

    @Test
    fun `plain filename with and without quotes`() {
        assertEquals("Hoja de viajes.xlsx", ReportFileName.fromContentDisposition("attachment; filename=\"Hoja de viajes.xlsx\""))
        assertEquals("rutas.html", ReportFileName.fromContentDisposition("attachment; filename=rutas.html"))
        assertNull(ReportFileName.fromContentDisposition("attachment"))
    }

    @Test
    fun `plus sign is kept, not turned into a space`() {
        assertEquals("a+b.pdf", ReportFileName.fromContentDisposition("attachment; filename*=UTF-8''a+b.pdf"))
    }

    @Test
    fun `malicious names lose path separators, dot-dot and control characters`() {
        assertEquals("passwd", ReportFileName.sanitize("../../etc/passwd"))
        assertEquals("evil.pdf", ReportFileName.sanitize("..\\..\\evil.pdf"))
        assertEquals("oculto.pdf", ReportFileName.sanitize("...oculto.pdf"))
        assertEquals("abc.pdf", ReportFileName.sanitize("a\u0000b\nc.pdf"))
        assertEquals("nombreraro.pdf", ReportFileName.sanitize("nombre:*?\"<>|raro.pdf"))
        assertNull(ReportFileName.sanitize(".."))
        assertNull(ReportFileName.sanitize("../"))
        assertNull(ReportFileName.sanitize("   "))
    }

    @Test
    fun `encoded traversal is decoded first and then sanitized`() {
        val name = ReportFileName.resolve("attachment; filename*=UTF-8''..%2F..%2Fshared_prefs%2Fx.pdf", request())
        assertEquals("x.pdf", name)
    }

    @Test
    fun `missing, empty or generic name falls back to type, dates and times`() {
        val expected = "informe_4_2026-12-01_0800_2026-12-02_1830.pdf"
        assertEquals(expected, ReportFileName.resolve(null, request()))
        assertEquals(expected, ReportFileName.resolve("attachment; filename=\"../\"", request()))
        assertEquals(
            "informe_4_2026-12-01_0800_2026-12-02_1830.html",
            ReportFileName.resolve("attachment; filename=informe.html", request("html"))
        )
    }

    @Test
    fun `extension is always the requested format`() {
        assertEquals("Paradas.pdf", ReportFileName.resolve("attachment; filename=Paradas", request()))
        assertEquals("Paradas.exe.pdf", ReportFileName.resolve("attachment; filename=Paradas.exe", request()))
        assertEquals("Paradas.PDF", ReportFileName.resolve("attachment; filename=Paradas.PDF", request()))
    }

    @Test
    fun `very long names are cut keeping the extension`() {
        val name = ReportFileName.resolve("attachment; filename=\"${"x".repeat(400)}.xlsx\"", request("xlsx"))
        assertTrue(name.length <= 120)
        assertTrue(name.endsWith(".xlsx"))
    }
}

/** Respuesta 200 que no es el archivo: mismo criterio que iOS (ReportFileValidator, mejora (d)). */
class ReportFileValidatorTest {

    private fun ok(body: String, format: String, contentType: String?) =
        ReportFileValidator.isExpected(body.toByteArray(), format, contentType)

    @Test
    fun `real files pass`() {
        assertTrue(ok("%PDF-1.7 ...", "pdf", "application/pdf"))
        assertTrue(ok("PK\u0003\u0004...", "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
        assertTrue(ok("﻿  <!DOCTYPE html><html>", "html", "text/html; charset=UTF-8"))
        // Sin Content-Type decide el comienzo del archivo.
        assertTrue(ok("%PDF-1.4", "pdf", null))
    }

    @Test
    fun `json error is rejected for every format`() {
        val error = """{"statusCode":0,"message":"Sin datos"}"""
        listOf("pdf", "xlsx", "html").forEach { format ->
            assertFalse(ok(error, format, "application/json"))
            assertFalse(ok(error, format, null)) // aunque el servidor no diga que es JSON
        }
    }

    @Test
    fun `wrong content type or wrong magic bytes is rejected`() {
        assertFalse(ok("<html>error</html>", "pdf", "text/html"))
        assertFalse(ok("%PDF-1.7", "xlsx", "application/pdf"))
        assertFalse(ok("<html>error</html>", "xlsx", null))
        assertFalse(ok("%PDF-1.7", "html", "application/pdf"))
        assertFalse(ok("   ", "html", "text/html"))
        assertFalse(ok("", "pdf", "application/pdf"))
    }

    @Test
    fun `a valid html report is not mistaken for an error page`() {
        assertTrue(ok("<html><head><title>Informe</title></head>", "html", "text/html"))
        assertTrue(ok("<table><tr><td>BYG-805</td></tr></table>", "html", "text/html"))
    }
}

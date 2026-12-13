package pe.soltelematic.mobile.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.soltelematic.mobile.core.time.LastSeenFreshness
import pe.soltelematic.mobile.domain.model.AssetStatusType

/** Contraste de las etiquetas de estado: mismo criterio que iOS (StatusLabelColors.swift). */
class StatusLabelColorsTest {

    private val math = StatusColorMath
    private fun surface(dark: Boolean) = if (dark) StatusPalette.surfaceDark else StatusPalette.surfaceLight
    private fun contrast(c: StatusLabelColors) = math.contrastRatio(c.text, c.background)

    // Colores que manda hoy el servidor (status.color en Room del teléfono) y el gris de respaldo.
    private val serverColors = listOf("#008000", "#FFFF00", "#FF0000", null)

    @Test
    fun `every app status label reaches 4,5 to 1 in light and dark`() {
        for (dark in listOf(false, true)) for (type in AssetStatusType.entries) {
            val c = contrast(StatusLabelColors.app(type, dark))
            assertTrue("$type dark=$dark: %.2f".format(c), c >= 4.5)
        }
    }

    @Test
    fun `every server colored label on the map sheet reaches 4,5 to 1`() {
        for (dark in listOf(false, true)) for (hex in serverColors) {
            val c = contrast(StatusLabelColors.server(hex, dark))
            assertTrue("$hex dark=$dark: %.2f".format(c), c >= 4.5)
        }
    }

    @Test
    fun `last seen date reaches 4,5 to 1 on the card`() {
        for (dark in listOf(false, true)) for (f in LastSeenFreshness.entries) {
            val c = math.contrastRatio(f.textColor(dark), surface(dark))
            assertTrue("$f dark=$dark: %.2f".format(c), c >= 4.5)
        }
    }

    @Test
    fun `yellow turns amber instead of olive when darkened`() {
        val yellowText = StatusLabelColors.server("#FFFF00", dark = false).text
        val hue = StatusColorMath.Hsl.of(yellowText).hue
        val amberHue = StatusColorMath.Hsl.of(StatusPalette.idleLight).hue
        assertEquals(amberHue, hue, 0.5)
        assertTrue("ámbar, no amarillo/oliva: hue %.1f".format(hue), hue < 45.0)
    }

    @Test
    fun `not reporting uses a 28 percent background, the rest 12 or 16`() {
        for (dark in listOf(false, true)) {
            val offlineBase = if (dark) StatusPalette.offlineDark else StatusPalette.offlineLight
            assertEquals(
                math.washOver(offlineBase, 0.28, surface(dark)).quantized(),
                StatusLabelColors.app(AssetStatusType.OFFLINE, dark).background
            )
            val movingBase = if (dark) StatusPalette.movingDark else StatusPalette.movingLight
            assertEquals(
                math.washOver(movingBase, if (dark) 0.16 else 0.12, surface(dark)).quantized(),
                StatusLabelColors.app(AssetStatusType.ONLINE, dark).background
            )
        }
    }

    @Test
    fun `a color that already contrasts is kept as is`() {
        // Rojo de servidor en oscuro, aclarado; pero un verde oscuro sobre blanco ya pasa sin tocarlo.
        val bg = StatusPalette.surfaceLight
        val darkGreen = StatusRgb.fromArgb(0x006400)
        assertEquals(darkGreen, StatusColorMath.readableText(darkGreen, bg))
        assertNotEquals(StatusPalette.idleLight, StatusColorMath.readableText(StatusPalette.idleLight, bg))
    }

    @Test
    fun `invalid server color falls back to gray`() {
        assertEquals(StatusLabelColors.server(null, false), StatusLabelColors.server("no-es-hex", false))
        assertEquals(StatusLabelColors.server(null, true), StatusLabelColors.server("#12345", true))
    }

    /** Tabla antes/después para el informe (va a la salida del test). No comprueba nada. */
    @Test
    fun `print before and after contrast table`() {
        val rows = mutableListOf("| Pantalla | Estado | Modo | Antes | Después | Texto después | Fondo después |", "|---|---|---|---|---|---|---|")
        fun row(screen: String, state: String, dark: Boolean, before: Double, after: StatusLabelColors) {
            rows += "| $screen | $state | ${if (dark) "oscuro" else "claro"} | %.2f | %.2f | ${after.text.hex()} | ${after.background.hex()} |"
                .format(before, contrast(after))
        }
        val appStates = listOf(
            "En ruta" to AssetStatusType.ONLINE, "Detenida / En ralentí" to AssetStatusType.ACK,
            "Bloqueada" to AssetStatusType.BLOCKED, "Sin reportar" to AssetStatusType.OFFLINE
        )
        for (dark in listOf(false, true)) for ((name, type) in appStates) {
            val base = when (type) {
                AssetStatusType.ONLINE -> if (dark) StatusPalette.movingDark else StatusPalette.movingLight
                AssetStatusType.ACK -> if (dark) StatusPalette.idleDark else StatusPalette.idleLight
                AssetStatusType.BLOCKED -> if (dark) StatusPalette.alertDark else StatusPalette.alertLight
                else -> if (dark) StatusPalette.offlineDark else StatusPalette.offlineLight
            }
            val beforeBg = math.washOver(base, if (dark) 0.16 else 0.12, surface(dark)).quantized()
            row("Lista y ficha", name, dark, math.contrastRatio(base, beforeBg), StatusLabelColors.app(type, dark))
        }
        val serverNames = mapOf("#008000" to "En ruta (#008000)", "#FFFF00" to "Detenida (#FFFF00)", "#FF0000" to "Sin reportar (#FF0000)", null to "Sin color (gris)")
        for (dark in listOf(false, true)) for (hex in serverColors) {
            val base = hex?.let(StatusRgb::fromHexOrNull) ?: StatusRgb.fromArgb(0x888888)
            val beforeBg = math.washOver(base, 0.15, surface(dark)).quantized()
            row("Hoja del mapa", serverNames.getValue(hex), dark, math.contrastRatio(base, beforeBg), StatusLabelColors.server(hex, dark))
        }
        val freshNames = mapOf(LastSeenFreshness.RECENT to "Reciente (verde)", LastSeenFreshness.STALE to "Atrasada (ámbar)", LastSeenFreshness.VERY_STALE to "Muy atrasada (rojo)")
        for (dark in listOf(false, true)) for (f in LastSeenFreshness.entries) {
            val base = when (f) {
                LastSeenFreshness.RECENT -> if (dark) StatusPalette.movingDark else StatusPalette.movingLight
                LastSeenFreshness.STALE -> if (dark) StatusPalette.idleDark else StatusPalette.idleLight
                LastSeenFreshness.VERY_STALE -> if (dark) StatusPalette.alertDark else StatusPalette.alertLight
            }
            val after = StatusLabelColors(f.textColor(dark), surface(dark))
            row("Últimos datos", freshNames.getValue(f), dark, math.contrastRatio(base, surface(dark)), after)
        }
        println(rows.joinToString("\n"))
    }
}

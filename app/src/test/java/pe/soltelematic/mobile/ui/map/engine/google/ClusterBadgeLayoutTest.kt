package pe.soltelematic.mobile.ui.map.engine.google

import org.junit.Assert.assertEquals
import org.junit.Test

class ClusterBadgeLayoutTest {

    @Test
    fun `las dos lineas quedan centradas como un solo bloque`() {
        val (count, caption) = clusterBadgeBaselines(center = 30f, countHeight = 16f, captionHeight = 7f, gap = 3f)

        // Bloque de 16 + 3 + 7 = 26, de y=17 a y=43.
        assertEquals(33f, count, 0.001f)
        assertEquals(43f, caption, 0.001f)
    }

    @Test
    fun `un texto que cabe conserva su tamano`() {
        // A 12 del centro, en radio 27, la cuerda mide 48,4.
        assertEquals(22f, fittedTextSize(textSize = 22f, textWidth = 40f, offset = 12f, radius = 27f), 0.001f)
    }

    @Test
    fun `un texto mas ancho que la cuerda se reduce hasta caber`() {
        // Radio 5 a 3 del centro: cuerda de 8.
        assertEquals(11f, fittedTextSize(textSize = 22f, textWidth = 16f, offset = 3f, radius = 5f), 0.001f)
    }
}

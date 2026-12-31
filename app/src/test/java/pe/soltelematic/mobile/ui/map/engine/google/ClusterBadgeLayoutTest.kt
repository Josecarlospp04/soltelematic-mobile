package pe.soltelematic.mobile.ui.map.engine.google

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class ClusterBadgeLayoutTest {

    // Círculo de 60 con borde de 2: interior 56, radio 28. Tinta medida a tamaño 100.
    private fun fit(label: String, inkWidth: Float, inkHeight: Float = 71f) =
        fitClusterLabel(label, refSize = 100f, inkWidth, inkHeight, diameter = 60f, border = 2f)

    private fun ClusterLabelFit.height(inkHeight: Float = 71f) = inkHeight * textSize / 100f
    private fun ClusterLabelFit.width(inkWidth: Float) = inkWidth * textSize / 100f * scaleX

    @Test
    fun `con dos cifras los digitos miden al menos la mitad del diametro y caben`() {
        val fit = fit("22", inkWidth = 110f)

        assertEquals(30f, fit.height(), 0.01f)
        assertTrue(hypot(fit.width(110f) / 2, fit.height() / 2) <= 28.001f)
        assertTrue(fit.width(110f) >= 0.70f * 56f)
    }

    @Test
    fun `con dos cifras anchas se estrecha el texto en vez de bajar del alto minimo`() {
        val fit = fit("00", inkWidth = 130f)

        assertEquals(30f, fit.height(), 0.01f)
        assertTrue(fit.scaleX < 1f)
        assertTrue(hypot(fit.width(130f) / 2, fit.height() / 2) <= 28.001f)
    }

    @Test
    fun `dos cifras estrechas crecen hasta el 70 por ciento del ancho`() {
        val fit = fit("11", inkWidth = 80f)

        assertEquals(0.70f * 56f, fit.width(80f), 0.01f)
        assertTrue(fit.height() >= 30f)
    }

    @Test
    fun `una sola cifra no crece mas alla del tope de alto`() {
        val fit = fit("5", inkWidth = 52f)

        assertEquals(36f, fit.height(), 0.01f)
        assertEquals(1f, fit.scaleX, 0f)
    }

    @Test
    fun `una etiqueta larga se reduce justo hasta caber`() {
        val fit = fit("999+", inkWidth = 230f)

        assertEquals(28f, hypot(fit.width(230f) / 2, fit.height() / 2), 0.01f)
        assertEquals(1f, fit.scaleX, 0f)
    }
}

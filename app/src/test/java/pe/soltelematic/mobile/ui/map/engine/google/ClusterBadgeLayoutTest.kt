package pe.soltelematic.mobile.ui.map.engine.google

import org.junit.Assert.assertEquals
import org.junit.Test

class ClusterBadgeLayoutTest {

    // En dp: alto 46. Los dígitos miden 71 de cada 100 de tamaño de fuente.
    private val textSize = clusterTextSize(height = 46f, refSize = 100f, refDigitHeight = 71f)

    @Test
    fun `los digitos miden el 36 por ciento del alto`() {
        assertEquals(0.36f * 46f, textSize * 71f / 100f, 0.001f)
    }

    @Test
    fun `con una o dos cifras es un circulo`() {
        assertEquals(46f, clusterBadgeWidth("3", textWidth = 14f, height = 46f, sidePadding = 11f), 0f)
        assertEquals(46f, clusterBadgeWidth("16", textWidth = 27f, height = 46f, sidePadding = 11f), 0f)
    }

    @Test
    fun `una etiqueta larga se alarga en pildora sin encoger la cifra`() {
        assertEquals(77f, clusterBadgeWidth("100+", textWidth = 55f, height = 46f, sidePadding = 11f), 0f)
    }

    @Test
    fun `la pildora nunca es mas angosta que el circulo`() {
        assertEquals(46f, clusterBadgeWidth("111", textWidth = 20f, height = 46f, sidePadding = 11f), 0f)
    }
}

package pe.soltelematic.mobile.ui.parameters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.soltelematic.mobile.domain.model.ParameterPoint
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** #27: arrastre vertical con zoom, día en la hora inspeccionada y línea hasta el borde, como iOS. */
class ParameterChartBehaviorTest {

    @Test
    fun `sin zoom un dedo nunca arrastra la grafica`() {
        assertFalse(oneFingerDragPansChart(isZoomed = false, dx = 40f, dy = 2f))
        assertFalse(oneFingerDragPansChart(isZoomed = false, dx = 2f, dy = 40f))
    }

    @Test
    fun `con zoom solo el arrastre horizontal mueve la grafica, el vertical desplaza la pantalla`() {
        assertTrue(oneFingerDragPansChart(isZoomed = true, dx = 40f, dy = 10f))
        assertTrue(oneFingerDragPansChart(isZoomed = true, dx = -40f, dy = 10f))
        assertFalse(oneFingerDragPansChart(isZoomed = true, dx = 10f, dy = 40f))
        assertFalse(oneFingerDragPansChart(isZoomed = true, dx = 10f, dy = -40f))
        // Diagonal exacta: la lista, como iOS (horizontal estrictamente mayor).
        assertFalse(oneFingerDragPansChart(isZoomed = true, dx = 20f, dy = 20f))
    }

    private fun points(vararg seconds: Long) = seconds.map { ParameterPoint(Instant.ofEpochSecond(it), it.toDouble()) }

    @Test
    fun `se dibuja tambien el vecino de cada lado de la ventana`() {
        val all = points(0, 10, 20, 30, 40)
        assertEquals(points(20, 30), all.visibleSlice(15, 35))
        assertEquals(points(10, 20, 30, 40), all.drawnSlice(15, 35))
    }

    @Test
    fun `entre dos muestras no hay puntos visibles pero si linea de borde a borde`() {
        val all = points(0, 10, 20)
        assertEquals(emptyList<ParameterPoint>(), all.visibleSlice(12, 18))
        assertEquals(points(10, 20), all.drawnSlice(12, 18))
    }

    @Test
    fun `en los extremos no hay vecino que agregar`() {
        val all = points(0, 10, 20)
        assertEquals(all, all.drawnSlice(0, 20))
        assertEquals(points(0, 10), all.drawnSlice(-5, 5))
        assertEquals(emptyList<ParameterPoint>(), emptyList<ParameterPoint>().drawnSlice(0, 10))
    }

    private val lima = ZoneId.of("America/Lima")
    private fun at(d: Int, h: Int, mi: Int, s: Int) = LocalDateTime.of(2026, 12, d, h, mi, s).atZone(lima).toEpochSecond()

    @Test
    fun `datos de un solo dia muestran solo la hora`() {
        assertEquals("08:10:05", inspectTimeText(at(3, 8, 10, 5), at(3, 0, 0, 0), at(3, 23, 0, 0), lima))
    }

    @Test
    fun `datos de varios dias muestran tambien el dia, sin punto`() {
        assertEquals("4 dic, 08:10:05", inspectTimeText(at(4, 8, 10, 5), at(3, 0, 0, 0), at(5, 23, 0, 0), lima))
    }

    @Test
    fun `el dia es el del telefono, no UTC`() {
        // 20:00 del 3 en Lima es 01:00 UTC del 4: siguen siendo datos de un solo día.
        assertEquals("21:00:00", inspectTimeText(at(3, 21, 0, 0), at(3, 8, 0, 0), at(3, 22, 0, 0), lima))
    }

    // Decisión de gesto (inspección junto con los demás), sin zoom y con zoom.
    private fun decide(pointers: Int = 1, ms: Long = 0, dx: Float = 0f, dy: Float = 0f, zoomed: Boolean) =
        decideChartGesture(pointers, ms, dx, dy, zoomed)

    @Test
    fun `mantener pulsado inspecciona con y sin zoom`() {
        for (zoomed in listOf(false, true)) {
            assertEquals(ChartGestureMode.INSPECT, decide(ms = LONG_PRESS_TIMEOUT_MS, zoomed = zoomed))
            // El temblor del dedo (unos píxeles netos) no la descarta.
            assertEquals(ChartGestureMode.INSPECT, decide(ms = LONG_PRESS_TIMEOUT_MS + 200, dx = 5f, dy = -4f, zoomed = zoomed))
            // Antes del plazo, aún no se sabe qué es.
            assertEquals(ChartGestureMode.UNDECIDED, decide(ms = LONG_PRESS_TIMEOUT_MS - 1, dx = 3f, zoomed = zoomed))
        }
    }

    @Test
    fun `arrastrar antes del plazo no es inspeccion`() {
        val far = TOUCH_SLOP_PX + 8f
        assertEquals(ChartGestureMode.PASSTHROUGH, decide(ms = 100, dy = far, zoomed = false))
        assertEquals(ChartGestureMode.PASSTHROUGH, decide(ms = 100, dx = far, zoomed = false))
        assertEquals(ChartGestureMode.PASSTHROUGH, decide(ms = 100, dy = far, zoomed = true))
        assertEquals(ChartGestureMode.PAN_ONE_FINGER, decide(ms = 100, dx = far, zoomed = true))
    }

    @Test
    fun `dos dedos siempre son pellizco o arrastre de la grafica`() {
        assertEquals(ChartGestureMode.ZOOM_PAN, decide(pointers = 2, zoomed = false))
        assertEquals(ChartGestureMode.ZOOM_PAN, decide(pointers = 2, ms = LONG_PRESS_TIMEOUT_MS, zoomed = true))
    }
}

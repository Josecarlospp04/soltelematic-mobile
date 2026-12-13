package pe.soltelematic.mobile.ui.parameters

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import pe.soltelematic.mobile.domain.model.ParameterKey
import pe.soltelematic.mobile.domain.model.ParameterPoint
import pe.soltelematic.mobile.domain.model.ParameterSeries

private const val T0 = 1_796_000_000L

private fun series(vararg secondsFromStart: Long) = listOf(
    ParameterSeries(
        key = ParameterKey.VOLTAGE,
        points = secondsFromStart.map { ParameterPoint(Instant.ofEpochSecond(T0 + it), 12.0) }
    )
)

/**
 * #8: con menos de 30 s de datos, coerceIn(30, rango) lanzaba IllegalArgumentException (mínimo mayor
 * que el máximo) al abrir Gráficas. Mismo criterio que iOS (ChartZoom.minSpan): el mínimo nunca supera
 * el rango total, así que con menos de 30 s la ventana mínima es el rango entero y no se puede acercar.
 */
class ParameterChartsGestureStateTest {

    @Test
    fun `less than 30 seconds of data opens with the full range and no zoom`() {
        val state = ParameterChartsGestureState(series(0, 5, 10))

        assertEquals(T0, state.fullFrom)
        assertEquals(T0 + 10, state.fullTo)
        assertEquals(10L, state.minSpanSeconds)
        assertEquals(T0, state.visibleFrom)
        assertEquals(T0 + 10, state.visibleTo)
        assertFalse(state.isZoomed)
    }

    @Test
    fun `a single point opens without crashing`() {
        val state = ParameterChartsGestureState(series(0))

        assertEquals(T0, state.fullFrom)
        assertEquals(T0 + 1, state.fullTo)
        assertEquals(1L, state.minSpanSeconds)
        assertFalse(state.isZoomed)
    }

    @Test
    fun `no points opens without crashing`() {
        val state = ParameterChartsGestureState(emptyList())

        assertEquals(1L, state.fullTo - state.fullFrom)
        assertEquals(1L, state.minSpanSeconds)
        assertFalse(state.isZoomed)
    }

    @Test
    fun `exactly 30 seconds and longer ranges keep the 30 second floor`() {
        assertEquals(30L, ParameterChartsGestureState(series(0, 15, 30)).minSpanSeconds)
        // Una muestra cada 10 s: 4 muestras = 40 s.
        assertEquals(40L, ParameterChartsGestureState(series(0, 10, 20, 30, 40, 50, 60)).minSpanSeconds)
        // Muy densa (cada 2 s): 4 muestras = 8 s, pero el piso es 30 s.
        assertEquals(30L, ParameterChartsGestureState(series(*LongArray(100) { it * 2L })).minSpanSeconds)
    }
}

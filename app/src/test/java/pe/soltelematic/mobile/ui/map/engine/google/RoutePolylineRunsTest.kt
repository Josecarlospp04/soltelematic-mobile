package pe.soltelematic.mobile.ui.map.engine.google

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.soltelematic.mobile.domain.model.GeoPoint
import pe.soltelematic.mobile.ui.map.engine.RoutePoint
import pe.soltelematic.mobile.ui.map.engine.RoutePolyline

/** #21 color de cada tramo, #20 aviso de recorte y #26 proporción del icono. */
class RoutePolylineRunsTest {

    private fun p(i: Int, color: String?) = RoutePoint(GeoPoint(-12.0, -77.0 + i / 1000.0), color)

    @Test
    fun `cada tramo se pinta con su propio color, no con el del punto compartido`() {
        val points = listOf(p(0, "#A"), p(1, "#A"), p(2, "#B"), p(3, "#B"), p(4, "#C"))
        val runs = points.groupByColor()
        assertEquals(listOf("#A", "#B", "#C"), runs.map { it.colorHex })
        // El tramo B arranca en el último punto de A (sin hueco), pero es B.
        assertEquals(listOf(p(0, "#A"), p(1, "#A")), runs[0].points)
        assertEquals(listOf(p(1, "#A"), p(2, "#B"), p(3, "#B")), runs[1].points)
        assertEquals(listOf(p(3, "#B"), p(4, "#C")), runs[2].points)
    }

    @Test
    fun `un primer punto suelto queda como extremo del tramo siguiente, con el color de este`() {
        val runs = listOf(p(0, "#A"), p(1, "#B"), p(2, "#B")).groupByColor()
        assertEquals(listOf("#B"), runs.map { it.colorHex })
        assertEquals(3, runs.single().points.size)
    }

    private val identity: (List<RoutePoint>, Double) -> List<RoutePoint> = { points, _ -> points }

    @Test
    fun `dentro del presupuesto no se recorta`() {
        val polyline = RoutePolyline(0, (0 until 10).map { p(it, "#A") })
        val result = listOf(polyline).toRenderableRuns(budget = 10, tolerances = listOf(3.0), simplify = identity)
        assertFalse(result.truncated)
        assertEquals(10, result.runs.sumOf { it.points.size })
    }

    @Test
    fun `si simplificando mas ya cabe, tampoco se recorta`() {
        val polyline = RoutePolyline(0, (0 until 10).map { p(it, "#A") })
        val halving: (List<RoutePoint>, Double) -> List<RoutePoint> = { points, tolerance ->
            if (tolerance > 3.0) points.filterIndexed { i, _ -> i % 2 == 0 } else points
        }
        val result = listOf(polyline).toRenderableRuns(budget = 6, tolerances = listOf(3.0, 25.0), simplify = halving)
        assertFalse(result.truncated)
        assertEquals(5, result.runs.sumOf { it.points.size })
    }

    @Test
    fun `si ni asi cabe se recorta el final y se avisa`() {
        val first = RoutePolyline(0, (0 until 6).map { p(it, "#A") })
        val second = RoutePolyline(2, (10 until 16).map { p(it, "#B") })
        val result = listOf(first, second).toRenderableRuns(budget = 8, tolerances = listOf(3.0, 25.0), simplify = identity)
        assertTrue(result.truncated)
        assertEquals(8, result.runs.sumOf { it.points.size })
        assertEquals(listOf("#A", "#B"), result.runs.map { it.colorHex })
        // Se conserva el principio del recorrido.
        assertEquals(first.points, result.runs[0].points)
    }

    @Test
    fun `el icono de la unidad conserva su proporcion`() {
        assertEquals(41 to 108, fitWithin(33, 87, 108))
        assertEquals(108 to 41, fitWithin(87, 33, 108))
        assertEquals(108 to 108, fitWithin(64, 64, 108))
        assertEquals(108 to 108, fitWithin(0, 0, 108))
    }
}

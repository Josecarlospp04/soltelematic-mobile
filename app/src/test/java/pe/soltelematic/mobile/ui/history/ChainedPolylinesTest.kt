package pe.soltelematic.mobile.ui.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.soltelematic.mobile.domain.model.GeoPoint
import pe.soltelematic.mobile.domain.model.HistoryDriveLeg
import pe.soltelematic.mobile.domain.model.HistoryEndpoint
import pe.soltelematic.mobile.domain.model.HistoryLeg
import pe.soltelematic.mobile.domain.model.HistoryPosition
import pe.soltelematic.mobile.domain.model.HistoryRoute
import pe.soltelematic.mobile.domain.model.HistoryStopLeg
import pe.soltelematic.mobile.ui.map.engine.JOIN_POLYLINE_LEG_INDEX
import pe.soltelematic.mobile.ui.map.engine.RoutePolyline

private const val BLUE = "#0000FF"
private const val GREEN = "#00FF00"

private fun pt(lat: Double) = GeoPoint(lat, -77.0)

private val stopStart = pt(-11.000)
private val stopEnd = pt(-11.001)
private val a1 = pt(-11.010)
private val a2 = pt(-11.020)
private val b1 = pt(-11.030)
private val b2 = pt(-11.040)

private fun stop(start: GeoPoint? = stopStart, end: GeoPoint? = stopEnd) = HistoryStopLeg(
    title = null,
    start = HistoryEndpoint(start, null),
    end = HistoryEndpoint(end, null),
    stats = emptyList()
)

private fun drive(vararg points: GeoPoint, color: String = BLUE) = HistoryDriveLeg(
    title = null,
    start = HistoryEndpoint(points.firstOrNull(), null),
    end = HistoryEndpoint(points.lastOrNull(), null),
    stats = emptyList(),
    positions = points.map { HistoryPosition(it, null, null, color) }
)

private fun polylinesOf(vararg legs: HistoryLeg) =
    HistoryRoute(emptyList(), legs.toList()).toRouteMapData().polylines

private fun List<RoutePolyline>.joins() =
    filter { it.legIndex == JOIN_POLYLINE_LEG_INDEX }.map { join -> join.points.map { it.point } }

private fun List<RoutePolyline>.trip(legIndex: Int) = single { it.legIndex == legIndex }.points.map { it.point }

class ChainedPolylinesTest {

    @Test
    fun `el viaje nace en la parada anterior y termina en la siguiente`() {
        val polylines = polylinesOf(stop(), drive(a1, a2), stop(pt(-11.025)), drive(b1, b2), stop(pt(-11.045)))

        assertEquals(listOf(stopStart, a1, a2, pt(-11.025)), polylines.trip(1))
        assertEquals(listOf(pt(-11.025), b1, b2, pt(-11.045)), polylines.trip(3))
        assertEquals(emptyList<Any>(), polylines.joins())
    }

    @Test
    fun `no agrega el end de la parada como vertice`() {
        val points = polylinesOf(stop(), drive(a1, a2), stop()).flatMap { line -> line.points.map { it.point } }

        assertTrue(stopEnd !in points)
    }

    @Test
    fun `las paradas seguidas se unen en orden cronologico`() {
        val (s1, s2, s3, s4) = listOf(pt(-11.001), pt(-11.002), pt(-11.025), pt(-11.026))
        val polylines = polylinesOf(stop(s1), stop(s2), drive(a1, a2), stop(s3), stop(s4), drive(b1, b2), stop(s1), stop(s2))

        assertEquals(listOf(listOf(s1, s2), listOf(s3, s4), listOf(s1, s2)), polylines.joins())
        assertEquals(listOf(s2, a1, a2, s3), polylines.trip(2))
        assertEquals(listOf(s4, b1, b2, s1), polylines.trip(5))
    }

    @Test
    fun `un salto de senal sin parada conserva la union aparte`() {
        val polylines = polylinesOf(drive(a1, a2), drive(b1, b2, color = GREEN))

        assertEquals(listOf(listOf(a2, b1)), polylines.joins())
        assertEquals(listOf(a1, a2), polylines.trip(0))
        assertTrue(polylines.single { it.legIndex == JOIN_POLYLINE_LEG_INDEX }.points.all { it.colorHex == GREEN })
    }

    @Test
    fun `un viaje de una sola posicion entre dos paradas tiene su linea`() {
        val polylines = polylinesOf(stop(stopStart), drive(a1), stop(a2))

        assertEquals(listOf(stopStart, a1, a2), polylines.trip(1))
    }

    @Test
    fun `una parada sin coordenada no corta el recorrido`() {
        assertEquals(listOf(listOf(a2, b1)), polylinesOf(drive(a1, a2), stop(null, null), drive(b1, b2)).joins())
    }

    @Test
    fun `un viaje sin posiciones no rompe el encadenado`() {
        val polylines = polylinesOf(drive(a1, a2), drive(), drive(b1, b2))

        assertEquals(listOf(listOf(a2, b1)), polylines.joins())
    }

    @Test
    fun `un dia sin viajes no dibuja lineas`() {
        assertEquals(emptyList<RoutePolyline>(), polylinesOf(stop(), stop(a1, a1)))
    }
}

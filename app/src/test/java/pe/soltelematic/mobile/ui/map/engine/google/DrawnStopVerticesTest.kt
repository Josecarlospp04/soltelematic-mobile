package pe.soltelematic.mobile.ui.map.engine.google

import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.PolyUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import pe.soltelematic.mobile.domain.model.GeoPoint
import pe.soltelematic.mobile.domain.model.HistoryDriveLeg
import pe.soltelematic.mobile.domain.model.HistoryEndpoint
import pe.soltelematic.mobile.domain.model.HistoryLeg
import pe.soltelematic.mobile.domain.model.HistoryPosition
import pe.soltelematic.mobile.domain.model.HistoryRoute
import pe.soltelematic.mobile.domain.model.HistoryStopLeg
import pe.soltelematic.mobile.ui.history.toRouteMapData
import pe.soltelematic.mobile.ui.map.engine.RouteMarkerRole

// A esta latitud 0.00001 grados de longitud son ~1.1 m.
private fun pt(lat: Double, eastMeters: Double = 0.0) = GeoPoint(lat, -77.0 + eastMeters / 109_000.0)

private fun stop(start: GeoPoint, end: GeoPoint = start) =
    HistoryStopLeg(null, HistoryEndpoint(start, null), HistoryEndpoint(end, null), emptyList())

private fun drive(vararg points: GeoPoint) = HistoryDriveLeg(
    null,
    HistoryEndpoint(points.first(), null),
    HistoryEndpoint(points.last(), null),
    emptyList(),
    points.map { HistoryPosition(it, null, null, "#0000FF") }
)

private fun GeoPoint.isAt(other: GeoPoint) = abs(lat - other.lat) < 1e-9 && abs(lng - other.lng) < 1e-9

/** Zigzag de 10 m: se conserva con 3 m de tolerancia y se aplana con 25 m. */
private fun zigzag(fromLat: Double) =
    drive(*Array(50) { pt(fromLat - it * 0.0002, if (it % 2 == 0) 0.0 else 10.0) })

/** La regla sobre lo que de verdad se dibuja: el tramo seleccionado entero y el resto simplificado. */
private fun assertStopsOnDrawnLine(vararg legs: HistoryLeg, budget: Int = 6_000, selected: Int? = null) {
    val data = HistoryRoute(emptyList(), legs.toList()).toRouteMapData()
    val renderable = data.polylines.filter { it.legIndex != selected }.toRenderableRuns(
        budget = budget,
        tolerances = listOf(3.0, 25.0)
    ) { points, tolerance -> PolyUtil.simplify(points.map { LatLng(it.point.lat, it.point.lng) }, tolerance) }
    val vertices = renderable.runs.flatMap { it.points }.map { GeoPoint(it.latitude, it.longitude) } +
        data.polylines.filter { it.legIndex == selected }.flatMap { line -> line.points.map { it.point } }
    val stops = data.markers.filter { legs[it.legIndex] is HistoryStopLeg }
    assertEquals(legs.count { it is HistoryStopLeg }, stops.size)
    stops.forEach { marker ->
        assertTrue("parada del tramo ${marker.legIndex} (${marker.role}) fuera de la línea", vertices.any { it.isAt(marker.position) })
    }
}

class DrawnStopVerticesTest {

    private val before = drive(pt(-11.000), pt(-11.010))
    private val after = drive(pt(-11.012), pt(-11.020))

    @Test
    fun `parada a menos de 3 m de la recta`() {
        assertStopsOnDrawnLine(before, stop(pt(-11.011, eastMeters = 2.0)), after)
    }

    @Test
    fun `parada a menos de 25 m con la tolerancia escalada`() {
        assertStopsOnDrawnLine(zigzag(-10.980), before, stop(pt(-11.011, eastMeters = 20.0)), after, budget = 30)
    }

    @Test
    fun `paradas inicial, consecutivas, en el mismo lugar y final`() {
        val same = pt(-11.011, eastMeters = 1.0)
        assertStopsOnDrawnLine(
            stop(pt(-10.999, eastMeters = 1.0)),
            before,
            stop(same),
            stop(same),
            stop(pt(-11.0115, eastMeters = 2.0)),
            after,
            stop(same),
            drive(pt(-11.012), pt(-11.000)),
            stop(pt(-10.999, eastMeters = 1.0))
        )
    }

    @Test
    fun `el recorte por presupuesto no quita las paradas`() {
        assertStopsOnDrawnLine(before, stop(pt(-11.011, 2.0)), after, stop(pt(-11.021, 2.0)), budget = 2)
    }

    @Test
    fun `con un viaje seleccionado las paradas siguen en la linea`() {
        assertStopsOnDrawnLine(before, stop(pt(-11.011, 2.0)), after, selected = 2)
    }

    @Test
    fun `los circulos de ida y vuelta tambien cumplen`() {
        val home = pt(-10.999, 1.0)
        val data = HistoryRoute(emptyList(), listOf(stop(home), before, stop(home))).toRouteMapData()
        assertEquals(setOf(RouteMarkerRole.ROUTE_START, RouteMarkerRole.ROUTE_END), data.markers.map { it.role }.toSet())
        assertStopsOnDrawnLine(stop(home), before, stop(home))
    }

    /** Datos ficticios: dos paradas a 23 m con un viaje de un punto entre ambas. */
    @Test
    fun `el viaje seleccionado va de marcador a marcador`() {
        val first = pt(-11.200)
        val second = pt(-11.200, eastMeters = -23.0)
        val last = pt(-11.250)
        val firstDrift = pt(-11.19995, eastMeters = 14.0)
        // Primer punto GPS a ~4 m del marcador de salida y último a ~40 m del de llegada.
        val departure = pt(-11.20003, eastMeters = -24.0)
        val legs = arrayOf(
            stop(first, firstDrift),
            drive(firstDrift),
            stop(second, departure),
            drive(departure, pt(-11.24965, eastMeters = -10.0)),
            stop(last)
        )
        val polylines = HistoryRoute(emptyList(), legs.toList()).toRouteMapData().polylines
        fun ends(legIndex: Int) = polylines.single { it.legIndex == legIndex }.points.let { it.first().point to it.last().point }

        assertEquals(first to second, ends(1))
        assertEquals(second to last, ends(3))
        assertStopsOnDrawnLine(*legs)
        assertStopsOnDrawnLine(*legs, selected = 3)
        assertStopsOnDrawnLine(*legs, budget = 2)
    }


    /** start/end del servidor distintos del primer y último punto GPS, donde van los marcadores A y B. */
    private fun edgeDrive(start: GeoPoint, end: GeoPoint, vararg points: GeoPoint) =
        drive(*points).copy(start = HistoryEndpoint(start, null), end = HistoryEndpoint(end, null))

    /** El marcador del rol dado es el extremo de la línea del viaje y sobrevive al dibujo. */
    private fun assertEdgeMarker(role: RouteMarkerRole, legs: List<HistoryLeg>, budget: Int = 6_000) {
        val data = HistoryRoute(emptyList(), legs).toRouteMapData()
        val marker = data.markers.single { it.role == role }
        val trip = data.polylines.single { it.legIndex == marker.legIndex }.points
        val edge = if (role == RouteMarkerRole.ROUTE_START) trip.first() else trip.last()
        assertEquals(marker.position, edge.point)
        val drawn = data.polylines.toRenderableRuns(budget, listOf(3.0, 25.0)) { points, tolerance ->
            PolyUtil.simplify(points.map { LatLng(it.point.lat, it.point.lng) }, tolerance)
        }.runs.flatMap { it.points }.map { GeoPoint(it.latitude, it.longitude) }
        assertTrue("$role fuera de la línea", drawn.any { it.isAt(marker.position) })
    }

    @Test
    fun `un dia que empieza en viaje nace en el marcador de inicio`() {
        // 2 m al lado de la recta: la simplificación lo quitaría si no estuviera protegido
        val legs = listOf(
            edgeDrive(pt(-10.999, 2.0), pt(-11.010), pt(-11.000), pt(-11.010)),
            stop(pt(-11.011)),
            after
        )
        assertEdgeMarker(RouteMarkerRole.ROUTE_START, legs)
        assertEdgeMarker(RouteMarkerRole.ROUTE_START, legs, budget = 2)
    }

    @Test
    fun `un dia que termina en viaje acaba en el marcador de fin`() {
        val legs = listOf(
            before,
            stop(pt(-11.011)),
            edgeDrive(pt(-11.012), pt(-11.021, 2.0), pt(-11.012), pt(-11.020))
        )
        assertEdgeMarker(RouteMarkerRole.ROUTE_END, legs)
        assertEdgeMarker(RouteMarkerRole.ROUTE_END, legs, budget = 2)
    }

    @Test
    fun `un dia de un solo viaje va del marcador de inicio al de fin`() {
        val legs = listOf(edgeDrive(pt(-10.999, 2.0), pt(-11.011, 2.0), pt(-11.000), pt(-11.010)))
        assertEdgeMarker(RouteMarkerRole.ROUTE_START, legs)
        assertEdgeMarker(RouteMarkerRole.ROUTE_END, legs)
    }

}

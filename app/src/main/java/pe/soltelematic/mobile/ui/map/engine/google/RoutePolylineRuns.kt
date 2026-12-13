package pe.soltelematic.mobile.ui.map.engine.google

import pe.soltelematic.mobile.ui.map.engine.RoutePoint
import pe.soltelematic.mobile.ui.map.engine.RoutePolyline

/** Puntos consecutivos de un mismo color (positions[].c), listos para un solo Polyline. */
internal data class ColorRun<T>(val colorHex: String?, val points: List<T>)

/** truncated = no cupo en el presupuesto ni simplificando más: se dejó de dibujar el final. */
internal data class RenderableRuns<T>(val runs: List<ColorRun<T>>, val truncated: Boolean)

/**
 * Agrupa puntos consecutivos del mismo color. Cada tramo nuevo (salvo el primero) arranca repitiendo
 * el último punto del anterior, para que la línea no quede con un hueco donde cambia el color; aun
 * así se pinta con SU color, el de los puntos que agrega (antes tomaba el del punto compartido, que es
 * del tramo anterior). Es el criterio de iOS: el segmento que llega a un punto lleva el color de ese
 * punto. Un tramo de menos de 2 puntos se descarta: ya quedó como extremo del vecino.
 */
internal fun List<RoutePoint>.groupByColor(): List<ColorRun<RoutePoint>> {
    if (size < 2) return emptyList()
    val runs = mutableListOf<Pair<String?, MutableList<RoutePoint>>>()
    for (point in this) {
        val previous = runs.lastOrNull()
        if (previous != null && previous.first == point.colorHex) {
            previous.second.add(point)
        } else {
            runs.add(point.colorHex to mutableListOf<RoutePoint>().apply {
                previous?.let { add(it.second.last()) }
                add(point)
            })
        }
    }
    return runs.filter { it.second.size >= 2 }.map { (color, points) -> ColorRun(color, points) }
}

/**
 * Todo el recorrido no seleccionado, con presupuesto de puntos global: prueba cada tolerancia en
 * orden y, si ni con la última cabe, recorta el final y lo marca (truncated) para avisar.
 */
internal fun <T> List<RoutePolyline>.toRenderableRuns(
    budget: Int,
    tolerances: List<Double>,
    simplify: (points: List<RoutePoint>, toleranceMeters: Double) -> List<T>
): RenderableRuns<T> {
    val grouped = flatMap { it.points.groupByColor() }
    var runs = emptyList<ColorRun<T>>()
    for (tolerance in tolerances) {
        runs = grouped.map { ColorRun(it.colorHex, simplify(it.points, tolerance)) }
        if (runs.sumOf { it.points.size } <= budget) return RenderableRuns(runs, truncated = false)
    }
    val kept = mutableListOf<ColorRun<T>>()
    var left = budget
    for (run in runs) {
        if (left < 2) break
        if (run.points.size <= left) {
            kept.add(run)
            left -= run.points.size
        } else {
            kept.add(ColorRun(run.colorHex, run.points.take(left)))
            left = 0
        }
    }
    return RenderableRuns(kept, truncated = true)
}

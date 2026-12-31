package pe.soltelematic.mobile.ui.map.engine.google

import pe.soltelematic.mobile.ui.map.engine.JOIN_POLYLINE_LEG_INDEX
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
    // Las uniones (JOIN) llevan las coordenadas de las paradas: no se les puede quitar ningún vértice.
    val grouped = flatMap { polyline ->
        val isJoin = polyline.legIndex == JOIN_POLYLINE_LEG_INDEX
        polyline.points.groupByColor().map { isJoin to it }
    }
    var runs = emptyList<Pair<Boolean, ColorRun<T>>>()
    for (tolerance in tolerances) {
        runs = grouped.map { (isJoin, run) ->
            val points = if (isJoin) {
                run.points.keepingAll { simplify(it, tolerance) }
            } else {
                simplify(run.points, tolerance)
            }
            isJoin to ColorRun(run.colorHex, points)
        }
        if (runs.sumOf { it.second.points.size } <= budget) {
            return RenderableRuns(runs.map { it.second }, truncated = false)
        }
    }
    // El recorte solo quita viajes; las uniones reservan antes su parte del presupuesto.
    val kept = mutableListOf<ColorRun<T>>()
    var left = budget - runs.filter { it.first }.sumOf { it.second.points.size }
    for ((isJoin, run) in runs) {
        when {
            isJoin -> kept.add(run)
            left < 2 -> left = 0
            run.points.size <= left -> {
                kept.add(run)
                left -= run.points.size
            }
            else -> {
                kept.add(ColorRun(run.colorHex, run.points.take(left)))
                left = 0
            }
        }
    }
    // Los marcadores que el recorte dejó fuera conservan el segmento que llega (o sale) de ellas.
    filter { it.legIndex != JOIN_POLYLINE_LEG_INDEX }.forEach { polyline ->
        val points = polyline.points
        listOf(points.take(2), points.takeLast(2))
            .filter { end -> end.size == 2 && end.any { it.isAnchor } }
            .forEach { end -> kept.add(ColorRun(end.last().colorHex, simplify(end, tolerances.last()))) }
    }
    return RenderableRuns(kept, truncated = true)
}

/** Convierte segmento a segmento: con solo dos puntos, simplificar conserva siempre ambos. */
private fun <T> List<RoutePoint>.keepingAll(simplify: (List<RoutePoint>) -> List<T>): List<T> =
    zipWithNext().flatMapIndexed { i, (from, to) -> simplify(listOf(from, to)).drop(if (i == 0) 0 else 1) }

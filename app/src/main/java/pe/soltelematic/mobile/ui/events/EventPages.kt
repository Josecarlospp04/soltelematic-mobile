package pe.soltelematic.mobile.ui.events

import pe.soltelematic.mobile.domain.model.AlertEvent

/**
 * Añade la página siguiente de la búsqueda de alertas a la que ya está en pantalla, sin ids repetidos.
 *
 * La búsqueda pagina por número de página sobre una lista ordenada por id descendente: si entra un
 * evento nuevo entre la página 1 y la 2, todo se corre un puesto y la página 2 empieza con el último
 * de la página 1. Un id repetido cierra la app (LazyColumn con key = event.id en EventsScreen) y
 * además mostraría el mismo evento dos veces.
 *
 * Cada evento conserva el sitio de su primera aparición (el orden no salta) y se queda con la versión
 * más reciente, la de la última página pedida.
 */
internal fun mergeEventPages(current: List<AlertEvent>, nextPage: List<AlertEvent>): List<AlertEvent> {
    val byId = LinkedHashMap<Int, AlertEvent>(current.size + nextPage.size)
    // put sobre una clave existente reemplaza el valor sin mover su posición en un LinkedHashMap.
    current.forEach { byId[it.id] = it }
    nextPage.forEach { byId[it.id] = it }
    return byId.values.toList()
}

package pe.soltelematic.mobile.ui.map.engine.google

import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.Marker
import com.google.maps.android.collections.MarkerManager
import pe.soltelematic.mobile.ui.map.engine.GeofenceDraftPreview

/** Tag del anillo de selección de unidad (ver GoogleMapEngine). */
internal data object SelectionRingTag

/** Tag de cada vértice del polígono en construcción. */
internal data class DraftVertexTag(val index: Int)

/** Qué es un marcador tocado, según su tag. */
internal sealed interface MainMarkerTap {
    data object SelectionRing : MainMarkerTap
    data class DraftVertex(val index: Int) : MainMarkerTap

    /** Unidades y clusters: los atiende MarkerManager/ClusterManager como siempre. */
    data object Other : MainMarkerTap
}

internal fun classifyMainMarkerTag(tag: Any?): MainMarkerTap = when (tag) {
    SelectionRingTag -> MainMarkerTap.SelectionRing
    is DraftVertexTag -> MainMarkerTap.DraftVertex(tag.index)
    else -> MainMarkerTap.Other
}

/** Tocar el vértice [index] cierra el borrador solo si es el primero y el polígono se puede cerrar. */
internal fun draftVertexTapCloses(draft: GeofenceDraftPreview?, index: Int): Boolean =
    index == 0 && (draft as? GeofenceDraftPreview.Polygon)?.closableVertex != null

/**
 * MarkerManager del ClusterManager del mapa principal, que también atiende los marcadores propios
 * (anillo de selección y vértices del borrador) reconociéndolos por su tag.
 *
 * Por qué existe: MarkerManager (android-maps-utils) es el dueño del listener de toques de marcadores
 * del mapa. Su constructor (MapObjectManager) encola en el Handler del hilo principal un
 * map.setOnMarkerClickListener(this), que corre después de cualquier googleMap.setOnMarkerClickListener
 * hecho justo tras crear el ClusterManager y lo anula sin aviso. El listener de maps-compose (el
 * onClick de cada Marker composable) tampoco sobrevive. Un marcador que no está en ninguna colección
 * del manager devuelve false y el SDK aplica su comportamiento por defecto: centrar la cámara.
 * Sobrescribir onMarkerClick de ESTE manager no depende de quién instala qué ni cuándo: él siempre es
 * el listener activo.
 *
 * Todos los marcadores propios devuelven true (consumido): nunca centran la cámara ni abren popup.
 */
internal class MainMapMarkerManager(
    map: GoogleMap,
    private val onSelectionRingClick: () -> Unit,
    private val onDraftVertexClick: (index: Int) -> Unit
) : MarkerManager(map) {

    override fun onMarkerClick(marker: Marker): Boolean =
        when (val tap = classifyMainMarkerTag(marker.tag)) {
            MainMarkerTap.SelectionRing -> {
                onSelectionRingClick()
                true
            }
            is MainMarkerTap.DraftVertex -> {
                onDraftVertexClick(tap.index)
                true
            }
            MainMarkerTap.Other -> super.onMarkerClick(marker)
        }
}

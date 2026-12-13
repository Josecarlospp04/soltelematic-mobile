package pe.soltelematic.mobile.ui.map.engine.google

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.soltelematic.mobile.domain.model.GeoPoint
import pe.soltelematic.mobile.ui.map.engine.GeofenceDraftPreview

/** Toques de marcadores del mapa principal: qué atiende MainMapMarkerManager y cuándo se cierra el polígono. */
class MainMapMarkerManagerTest {

    private val a = GeoPoint(-12.10, -77.00)
    private val b = GeoPoint(-12.10, -77.01)
    private val c = GeoPoint(-12.11, -77.01)

    @Test
    fun `los tags propios se reconocen y el resto sigue al ClusterManager`() {
        assertEquals(MainMarkerTap.SelectionRing, classifyMainMarkerTag(SelectionRingTag))
        assertEquals(MainMarkerTap.DraftVertex(0), classifyMainMarkerTag(DraftVertexTag(0)))
        assertEquals(MainMarkerTap.DraftVertex(2), classifyMainMarkerTag(DraftVertexTag(2)))
        // Unidades y clusters no llevan tag (o llevan otro): los atiende MarkerManager como siempre.
        assertEquals(MainMarkerTap.Other, classifyMainMarkerTag(null))
        assertEquals(MainMarkerTap.Other, classifyMainMarkerTag(42))
        assertEquals(MainMarkerTap.Other, classifyMainMarkerTag("cluster"))
    }

    @Test
    fun `el primer vertice cierra con 3 o mas puntos`() {
        assertTrue(draftVertexTapCloses(GeofenceDraftPreview.Polygon(listOf(a, b, c)), 0))
    }

    @Test
    fun `otro vertice nunca cierra`() {
        val draft = GeofenceDraftPreview.Polygon(listOf(a, b, c))
        assertFalse(draftVertexTapCloses(draft, 1))
        assertFalse(draftVertexTapCloses(draft, 2))
    }

    @Test
    fun `el primer vertice no cierra con menos de 3 puntos, ya cerrado, en circulo o sin borrador`() {
        assertFalse(draftVertexTapCloses(GeofenceDraftPreview.Polygon(listOf(a, b)), 0))
        assertFalse(draftVertexTapCloses(GeofenceDraftPreview.Polygon(listOf(a, b, c), closed = true), 0))
        assertFalse(draftVertexTapCloses(GeofenceDraftPreview.Circle(a, 100.0), 0))
        assertFalse(draftVertexTapCloses(null, 0))
    }
}

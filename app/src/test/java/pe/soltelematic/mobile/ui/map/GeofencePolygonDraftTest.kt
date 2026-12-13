package pe.soltelematic.mobile.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.soltelematic.mobile.data.mapper.toFormParams
import pe.soltelematic.mobile.domain.model.GeoPoint
import pe.soltelematic.mobile.domain.model.GeofenceCreateRequest
import pe.soltelematic.mobile.domain.model.GeofenceShape
import pe.soltelematic.mobile.ui.map.engine.GeofenceDraftPreview

/** #15: cierre del polígono tocando el primer punto, y el contrato del parche 4 en lo que se envía. */
class GeofencePolygonDraftTest {

    private val a = GeoPoint(-12.10, -77.00)
    private val b = GeoPoint(-12.10, -77.01)
    private val c = GeoPoint(-12.11, -77.01)

    @Test
    fun `the first point closes only an open polygon of 3 or more points`() {
        assertNull(GeofenceDraftPreview.Polygon(emptyList()).closableVertex)
        assertNull(GeofenceDraftPreview.Polygon(listOf(a, b)).closableVertex)
        assertEquals(a, GeofenceDraftPreview.Polygon(listOf(a, b, c)).closableVertex)
        assertNull(GeofenceDraftPreview.Polygon(listOf(a, b, c), closed = true).closableVertex)
    }

    @Test
    fun `closing stops adding points, and undo or clear reopen it`() {
        val drawing = GeofenceCreationState(type = GeofenceDrawType.POLYGON).addingPolygonVertex(a).addingPolygonVertex(b)
        assertEquals(drawing, drawing.closingPolygon()) // con 2 puntos no se cierra
        val closed = drawing.addingPolygonVertex(c).closingPolygon()
        assertTrue(closed.polygonClosed)
        assertEquals(closed, closed.addingPolygonVertex(GeoPoint(-12.2, -77.2)))
        assertEquals(listOf(a, b, c), closed.polygonVertices)
        assertTrue(closed.canConfirmShape)

        val undone = closed.undoingLastVertex()
        assertEquals(listOf(a, b), undone.polygonVertices)
        assertFalse(undone.polygonClosed)
        assertFalse(closed.clearingPolygon().polygonClosed)
        assertEquals(listOf(a, b, c), closed.undoingLastVertex().addingPolygonVertex(c).polygonVertices)
    }

    @Test
    fun `the form fixes the shape and a circle never closes`() {
        val withForm = GeofenceCreationState(type = GeofenceDrawType.POLYGON, polygonVertices = listOf(a, b, c), showForm = true)
        assertFalse(withForm.closingPolygon().polygonClosed)
        val circle = GeofenceCreationState(type = GeofenceDrawType.CIRCLE, polygonVertices = listOf(a, b, c))
        assertFalse(circle.closingPolygon().polygonClosed)
    }

    @Test
    fun `a closed polygon sends its points once, without repeating the first`() {
        val params = GeofenceCreateRequest(name = "Planta", shape = GeofenceShape.Polygon(listOf(a, b, c)), colorHex = "#2196F3")
            .toFormParams()
        assertEquals("polygon", params["type"])
        assertEquals(setOf("0", "1", "2"), params.keys.mapNotNull { Regex("""polygon\[(\d+)]\[lat]""").find(it)?.groupValues?.get(1) }.toSet())
        assertEquals(a.lat.toString(), params["polygon[0][lat]"])
        assertEquals(c.lng.toString(), params["polygon[2][lng]"])
        assertNull(params["polygon[3][lat]"])
        assertEquals("#2196F3", params["polygon_color"])
    }

    @Test
    fun `every palette color is polygon_color of exactly 7 characters`() {
        for (option in GeofenceColorPalette.colors) {
            assertTrue(option.hex, Regex("#[0-9A-F]{6}").matches(option.hex))
            assertEquals(7, option.hex.length)
        }
    }
}

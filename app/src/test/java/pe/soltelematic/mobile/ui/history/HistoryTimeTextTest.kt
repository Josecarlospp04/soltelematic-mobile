package pe.soltelematic.mobile.ui.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** #18: el día en tramos y reproducción con rangos de varios días, como iOS. #24: fila de cada tramo. */
class HistoryTimeTextTest {

    private val lima = ZoneId.of("America/Lima")
    private fun at(d: Int, h: Int, mi: Int) = LocalDateTime.of(2026, 12, d, h, mi).atZone(lima).toInstant()

    @Test
    fun `un solo dia muestra solo las horas`() {
        assertEquals("08:10 – 09:25", historyIntervalText(at(3, 8, 10), at(3, 9, 25), showsDay = false, zone = lima))
        assertEquals("08:10", historyPositionTimeText(at(3, 8, 10), showsDay = false, zone = lima))
    }

    @Test
    fun `varios dias antepone el dia sin punto`() {
        assertEquals("3 dic, 08:10 – 09:25", historyIntervalText(at(3, 8, 10), at(3, 9, 25), showsDay = true, zone = lima))
        assertEquals("3 dic, 08:10", historyPositionTimeText(at(3, 8, 10), showsDay = true, zone = lima))
    }

    @Test
    fun `un tramo que cruza la medianoche lleva los dos dias`() {
        assertEquals("3 dic, 22:10 – 4 dic, 06:05", historyIntervalText(at(3, 22, 10), at(4, 6, 5), showsDay = true, zone = lima))
    }

    @Test
    fun `sin hora del servidor`() {
        assertEquals("--:-- – 09:25", historyIntervalText(null, at(3, 9, 25), showsDay = false, zone = lima))
        assertEquals("--:-- – 3 dic, 09:25", historyIntervalText(null, at(3, 9, 25), showsDay = true, zone = lima))
        assertEquals("--:--", historyPositionTimeText(null, showsDay = true, zone = lima))
    }

    @Test
    fun `el dia es el del telefono, no UTC`() {
        // 20:00 en Lima del 3 es 01:00 UTC del 4.
        assertEquals("3 dic, 20:00", historyPositionTimeText(at(3, 20, 0), showsDay = true, zone = lima))
    }

    @Test
    fun `solo los rangos de un dia son de un dia`() {
        val day = LocalDate.of(2026, 12, 3)
        assertTrue(HistoryDateRange(day, day, HistoryDateRange.Preset.CUSTOM).isSingleDay)
        assertTrue(HistoryDateRange.today().isSingleDay)
        assertTrue(HistoryDateRange.yesterday().isSingleDay)
        assertFalse(HistoryDateRange.last7Days().isSingleDay)
        assertFalse(HistoryDateRange.custom(day, day.plusDays(1)).isSingleDay)
    }

    @Test
    fun `la fila de un tramo va despues del resumen y de la barra`() {
        assertEquals(1, legListItemIndex(0, hasPlaybackBar = false))
        assertEquals(2, legListItemIndex(0, hasPlaybackBar = true))
        assertEquals(7, legListItemIndex(5, hasPlaybackBar = true))
    }
}

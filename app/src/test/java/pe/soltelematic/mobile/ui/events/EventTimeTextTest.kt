package pe.soltelematic.mobile.ui.events

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Mismo formato que iOS (EventTimeText.short). */
class EventTimeTextTest {

    private val lima = ZoneId.of("America/Lima")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = LocalDateTime.of(y, mo, d, h, mi).atZone(lima).toInstant()
    private val now = at(2026, 12, 13, 13, 30)

    @Test
    fun `today shows only the time`() {
        assertEquals("08:10", eventTimeText(at(2026, 12, 13, 8, 10), now, lima))
        assertEquals("00:00", eventTimeText(at(2026, 12, 13, 0, 0), now, lima))
    }

    @Test
    fun `another day of the year shows the day without the period`() {
        assertEquals("12 dic, 23:59", eventTimeText(at(2026, 12, 12, 23, 59), now, lima))
        assertEquals("3 ene, 08:10", eventTimeText(at(2026, 1, 3, 8, 10), now, lima))
    }

    @Test
    fun `another year adds the year`() {
        assertEquals("31 dic 2025, 22:05", eventTimeText(at(2025, 12, 31, 22, 5), now, lima))
    }

    @Test
    fun `the day is the phone's day, not UTC`() {
        // 20:00 en Lima del 12 es 01:00 UTC del 13: sigue siendo "ayer" en el teléfono.
        assertEquals("12 dic, 20:00", eventTimeText(at(2026, 12, 12, 20, 0), now, lima))
    }

    @Test
    fun `missing date`() {
        assertEquals("--:--", eventTimeText(null, now, lima))
    }
}

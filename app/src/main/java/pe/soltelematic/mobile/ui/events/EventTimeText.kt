package pe.soltelematic.mobile.ui.events

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PERU = Locale.forLanguageTag("es-PE")
private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", PERU)
private val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", PERU)

/**
 * Hora de la alerta, con el día si no es de hoy, igual que iOS (EventTimeText.short):
 * "08:10" hoy, "3 dic, 08:10" otro día del año, "3 dic 2025, 08:10" de otro año. Sin fecha, "--:--".
 */
fun eventTimeText(occurredAt: Instant?, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    if (occurredAt == null) return "--:--"
    val date = occurredAt.atZone(zone)
    val today = now.atZone(zone)
    val time = TIME_FORMAT.format(date)
    if (date.toLocalDate() == today.toLocalDate()) return time
    // "dic." en es-PE: iOS quita el punto.
    val day = DAY_FORMAT.format(date).replace(".", "")
    val year = if (date.year == today.year) "" else " ${date.year}"
    return "$day$year, $time"
}

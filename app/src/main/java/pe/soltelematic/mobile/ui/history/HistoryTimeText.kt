package pe.soltelematic.mobile.ui.history

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PERU = Locale.forLanguageTag("es-PE")
private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", PERU)
private val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", PERU)

/** Un solo día (Hoy, Ayer o un rango de un día): la hora sola basta. */
val HistoryDateRange.isSingleDay: Boolean get() = from == to

/** "08:10"; "--:--" si el servidor no la manda. */
fun historyTimeText(time: Instant?, zone: ZoneId = ZoneId.systemDefault()): String =
    time?.let { TIME_FORMAT.format(it.atZone(zone)) } ?: "--:--"

/** "3 dic", sin el punto de "dic." (como iOS). */
fun historyDayText(time: Instant?, zone: ZoneId = ZoneId.systemDefault()): String? =
    time?.let { DAY_FORMAT.format(it.atZone(zone)).replace(".", "") }

/**
 * Intervalo de un tramo, con las horas del servidor, igual que iOS (HistoryLeg.intervalText):
 * "08:10 – 09:25"; con varios días, "3 dic, 08:10 – 09:25", y si cruza la medianoche,
 * "3 dic, 22:10 – 4 dic, 06:05".
 */
fun historyIntervalText(start: Instant?, end: Instant?, showsDay: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
    val from = historyTimeText(start, zone)
    val to = historyTimeText(end, zone)
    if (!showsDay) return "$from – $to"
    val startDay = historyDayText(start, zone)
    val endDay = historyDayText(end, zone)
    val startPrefix = startDay?.let { "$it, " } ?: ""
    val endPrefix = endDay?.takeIf { it != startDay }?.let { "$it, " } ?: ""
    return "$startPrefix$from – $endPrefix$to"
}

/** Hora de un punto de la reproducción: "08:10" o, con varios días, "3 dic, 08:10" (iOS HistoryTimeText.position). */
fun historyPositionTimeText(time: Instant?, showsDay: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
    val day = if (showsDay) historyDayText(time, zone) else null
    return day?.let { "$it, ${historyTimeText(time, zone)}" } ?: historyTimeText(time, zone)
}

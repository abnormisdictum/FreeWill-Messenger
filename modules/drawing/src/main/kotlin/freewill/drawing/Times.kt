package freewill.drawing

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private fun momentOf(at: Long): ZonedDateTime = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())

/** "18:30" */
internal fun timeOf(at: Long): String = momentOf(at).format(DateTimeFormatter.ofPattern("HH:mm"))

/** "Today", "Thursday" or "3 May" */
internal fun dayOf(at: Long): String {
    val (day, today) = momentOf(at).toLocalDate() to LocalDate.now()
    return when {
        day == today -> "Today"
        day == today.minusDays(1) -> "Yesterday"
        day == today.plusDays(1) -> "Tomorrow"
        day in today.minusDays(6)..today.plusDays(6) -> day.format(DateTimeFormatter.ofPattern("EEEE"))
        day.year == today.year -> day.format(DateTimeFormatter.ofPattern("d MMMM"))
        else -> day.format(DateTimeFormatter.ofPattern("d MMMM yyyy"))
    }
}

/** As short as a list needs it: "18:30" today, then "Thu", then "3 May". */
internal fun shortly(at: Long): String {
    val (day, today) = momentOf(at).toLocalDate() to LocalDate.now()
    return if (day == today) timeOf(at) else day.format(DateTimeFormatter.ofPattern(if (day > today.minusDays(7)) "EEE" else if (day.year == today.year) "d MMM" else "d MMM yy"))
}

/** The next time it is [hour] o'clock tomorrow. */
internal fun tomorrowAt(hour: Int): Long = momentAt(LocalDate.now().plusDays(1), hour, 0)

internal fun momentAt(day: LocalDate, hour: Int, minute: Int): Long = day.atTime(LocalTime.of(hour, minute)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

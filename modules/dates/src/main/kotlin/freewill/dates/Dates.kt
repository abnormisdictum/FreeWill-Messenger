package freewill.dates

import freewill.contracts.Meeting
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Finds a day and a time in what people write in English: "Dinner on Thursday, half past six?" */
class Dates(private val zone: ZoneId = ZoneId.systemDefault()) {

    /** When [text], written [at], speaks of; null unless it names both a day and a time that is still to come after [now]. */
    fun find(text: String, at: Long, now: Long): Meeting? {
        val written = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        val day = dayIn(text, written) ?: return null
        val time = timeIn(text) ?: return null
        val moment = day.atTime(time).atZone(zone).toInstant().toEpochMilli()
        return if (moment > now) Meeting(moment, "${name(day, written)} ${time.format(CLOCK)}") else null
    }

    private fun name(day: LocalDate, written: LocalDate): String = if (day < written.plusDays(7)) day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH) else day.format(DAY)

    private fun dayIn(text: String, written: LocalDate): LocalDate? =
        dateIn(text, written) ?: when {
            Regex("(?i)\\b(today|tonight|this evening)\\b") in text -> written
            Regex("(?i)\\b(tomorrow|tmrw)\\b") in text -> written.plusDays(1)
            else -> WEEKDAY.find(text)?.let { found -> next(DayOfWeek.entries.first { it.name.startsWith(found.groupValues[1].take(3).uppercase()) }, written) }
        }

    /** The next such day. On a Thursday, "Thursday" is most likely today. */
    private fun next(day: DayOfWeek, written: LocalDate) = written.plusDays(((day.value - written.dayOfWeek.value + 7) % 7).toLong())

    private fun dateIn(text: String, written: LocalDate): LocalDate? = try {
        ISO.find(text)?.let { LocalDate.parse(it.value) }
            ?: (DAY_MONTH.find(text)?.let { it.groupValues[2] to it.groupValues[1] } ?: MONTH_DAY.find(text)?.let { it.groupValues[1] to it.groupValues[2] })?.let { (month, day) ->
                val date = LocalDate.of(written.year, Month.entries.first { it.name.startsWith(month.take(3).uppercase()) }, day.toInt())
                if (date < written) date.plusYears(1) else date
            }
    } catch (_: DateTimeException) {
        null // the 31st of June
    }

    private fun timeIn(text: String): LocalTime? {
        CLOCK_TIME.find(text)?.let { found -> return time(found.groupValues[1].toInt(), found.groupValues[2].toInt(), found.groupValues[3], text) }
        HOUR_ALONE.find(text)?.let { found -> return time(found.groupValues[1].toInt(), 0, found.groupValues[2], text) }
        SPOKEN.find(text)?.let { found ->
            val (minutes, before) = when (found.groupValues[1].lowercase()) { "half past" -> 30 to false; "quarter past" -> 15 to false; "quarter to" -> 45 to true; else -> 0 to false }
            val hour = hourOf(found.groupValues[2])
            return time(if (before) (hour + 10) % 12 + 1 else hour, minutes, found.groupValues[3], text)
        }
        return if (Regex("(?i)\\bnoon\\b") in text) LocalTime.NOON else null
    }

    private fun hourOf(word: String): Int = word.toIntOrNull() ?: (HOURS.indexOf(word.lowercase()) + 1)

    /** Without am or pm, 1 to 7 is after noon, and in the evening every hour is. */
    private fun time(hour: Int, minute: Int, half: String, text: String): LocalTime? {
        val isLate = half.lowercase().startsWith("p") || half.isEmpty() && (hour in 1..7 || hour < 12 && Regex("(?i)\\b(tonight|evening|dinner)\\b") in text)
        val whole = when { hour == 12 && half.lowercase().startsWith("a") -> 0; isLate && hour < 12 -> hour + 12; else -> hour }
        return if (whole in 0..23 && minute in 0..59) LocalTime.of(whole, minute) else null
    }

    private operator fun Regex.contains(text: String) = containsMatchIn(text)

    private companion object {
        val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)
        const val MONTHS = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
        val HOURS = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")

        val WEEKDAY = Regex("(?i)\\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tues?|wed|thurs?|fri)\\b")
        val ISO = Regex("\\b20\\d\\d-\\d\\d-\\d\\d\\b")
        val DAY_MONTH = Regex("(?i)\\b(\\d{1,2})(?:st|nd|rd|th)?(?: of)? $MONTHS\\b")
        val MONTH_DAY = Regex("(?i)\\b$MONTHS (\\d{1,2})(?:st|nd|rd|th)?\\b(?!:)")
        val CLOCK_TIME = Regex("(?i)(?<![\\d:.])(\\d{1,2}):(\\d{2})(?![\\d:]) ?([ap]\\.?m)?\\b")
        val HOUR_ALONE = Regex("(?i)(?<![\\d:.])(\\d{1,2}) ?([ap]\\.?m)\\b")
        val SPOKEN = Regex("(?i)\\b(?:(half past|quarter past|quarter to) |at )(\\d{1,2}|${HOURS.joinToString("|")})\\b(?! ?(?:[:/.]\\d|min|days?|people|of))(?: ?(?:o.?clock))? ?([ap]\\.?m)?")
    }
}

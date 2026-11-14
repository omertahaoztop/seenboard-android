package tr.omertahaoztop.focusdeck.board

import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TR_MONTHS = arrayOf("Oca", "\u015eub", "Mar", "Nis", "May", "Haz", "Tem", "A\u011fu", "Eyl", "Eki", "Kas", "Ara")

fun shortDue(due: String, now: ZonedDateTime, locale: Locale): String {
    val turkish = locale.language == "tr"
    val today = if (turkish) "bug\u00fcn" else "today"
    val tomorrow = if (turkish) "yar\u0131n" else "tomorrow"

    val date: LocalDate
    var time: String? = null
    if (due.length > 10) {
        val local = OffsetDateTime.parse(due).atZoneSameInstant(now.zone)
        date = local.toLocalDate()
        time = local.format(DateTimeFormatter.ofPattern("HH:mm"))
    } else {
        date = LocalDate.parse(due)
    }

    val base = now.toLocalDate()
    return when (date) {
        base -> if (time != null) "$today $time" else today
        base.plusDays(1) -> tomorrow
        else -> if (turkish) "${date.dayOfMonth} ${TR_MONTHS[date.monthValue - 1]}"
        else date.format(DateTimeFormatter.ofPattern("MMM d", locale))
    }
}

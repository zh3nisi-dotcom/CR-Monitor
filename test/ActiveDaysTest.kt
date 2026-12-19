import kz.crmonitor.core.*
import java.time.LocalDate
fun main() {
    // weekend-only event: Sat 20.12, Sun 21.12, Sat 27.12.2026
    val r = listOf(ScheduledRound(1, "2026-12-20", "10:00"), ScheduledRound(2, "2026-12-21", "10:00"), ScheduledRound(3, "2026-12-27", "10:00"))
    var d = LocalDate.parse("2026-12-17")
    val sb = StringBuilder()
    while (d <= LocalDate.parse("2026-12-30")) {
        sb.append(d.dayOfWeek.toString().take(3)).append(' ').append(d.dayOfMonth).append(if (Cr.activeOn(r, false, d)) "=CHECK " else "=skip  ")
        d = d.plusDays(1)
    }
    println(sb)
    println("no dates -> " + Cr.activeOn(emptyList(), false, LocalDate.parse("2026-12-24")))
    println("undated round 4, after last date -> " + Cr.activeOn(r, true, LocalDate.parse("2027-01-03")))
}

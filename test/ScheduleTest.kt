import kz.crmonitor.core.*
// Markup as seen on tnr1342553 art=14 (Arad 2026), plus a weekend-only variant in dd.mm.yyyy.
fun page(rows: String, cls: String) = """<html><body><form><div class="defaultDialog"><h3>FINAL STANDING!!</h3><h2>Arad Open</h2><p class="CRsmall">Last update</p></div>
<div class="defaultDialog"><h2>Playing schedule</h2><table $cls><tr class="CRng1b"><th>Round</th><th>Date</th><th>Time</th></tr>$rows</table></div></form></body></html>"""
fun main() {
    val a = "<tr><td>1</td><td>2026/08/03</td><td>16.00</td></tr><tr><td>2</td><td>2026/08/04</td><td>9.30</td></tr><tr><td>9</td><td>2026/08/09</td><td>9.30</td></tr>"
    val b = "<tr><td>1</td><td>20.12.2026</td><td>10:00</td></tr><tr><td>2</td><td>21.12.2026</td><td>10:00</td></tr><tr><td>3</td><td>27.12.2026</td><td>10:00</td></tr><tr><td>4</td><td></td><td></td></tr>"
    for ((rows, cls) in listOf(a to "class=\"CRs1\"", b to "")) {
        val p = Cr.parsePage(page(rows, cls), "https://chess-results.com/tnr1342553.aspx?lan=1&art=14")
        println("title=" + p.title + " heading=" + p.heading + " -> " + Cr.parseSchedule(p))
    }
}

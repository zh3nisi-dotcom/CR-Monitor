import kz.crmonitor.core.*
import java.io.File

fun main(args: Array<String>) {
    val dir = File(args[0])
    for (f in dir.listFiles()!!.sortedBy { it.name }) {
        val html = f.readText()
        println("##### ${f.name}")
        if (f.name.startsWith("search")) {
            val hits = Cr.parseTournamentSearch(html)
            println("  hits=${hits.size} first=${hits.firstOrNull()}")
            if (f.name == "search_form.html") {
                val form = Cr.parseForm(html, "https://s2.chess-results.com/TurnierSuche.aspx?lan=1&SNode=S0")
                println("  action=${form.action} fields=${form.fields.keys.filter{!it.startsWith("__")}} texts=${form.textInputs.map{it.attr("name")}}")
                println("  submit=${Cr.submitButton(form, "cb_suchen", "Search")}")
            }
            continue
        }
        val p = Cr.parsePage(html, "https://chess-results.com/tnr1.aspx?lan=1")
        println("  title='${p.title}' updated='${p.updated}' heading='${p.heading}' sub='${p.subheading}' hidden=${p.detailsHidden} notFound=${p.notFound} team=${p.isTeam}")
        println("  latestRound=${p.latestPairedRound()} total=${p.totalRounds()}")
        for (g in p.nav) println("  NAV [${g.label}] " + g.links.joinToString(" | ") { (if (it.current) "*" else "") + it.text + "(art=" + it.art + ",rd=" + it.rd + ")" }.take(300))
        for (i in p.info) println("  INFO ${i.first} = ${i.second.take(80)}")
        for (kv in p.keyValues.take(5)) println("  KV ${kv.first} = ${kv.second}")
        for (t in p.tables) for (s in t.sections.take(3)) {
            println("  SECTION cap='${s.caption}' header=${s.header} rows=${s.rows.size}")
            for (r in s.rows.take(2)) println("     " + r.cells.joinToString(" | ") { c -> c.text + (if (c.color==1) "[W]" else if (c.color==2) "[B]" else "") + (if (c.fed.isNotEmpty()) "{"+c.fed+"}" else "") + (c.href?.let { h -> " ->" + h.substringAfter(".aspx").take(30) } ?: "") })
        }
    }
}

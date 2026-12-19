import kz.crmonitor.core.*
fun card(cls: String) = """<html><body><form><div class="defaultDialogMsg"><h3>Note</h3><p><input type="submit" name="cb_alleDetails" value="Show tournament details"></p></div>
<div class="defaultDialog"><h2>Jeddah Qualifiers</h2><p class="CRsmall">Last update 10.08.2026</p></div>
<div class="defaultDialog"><h2>Player info</h2><table $cls><tr><td class="CR">Name</td><td class="CR">Hesham, Abdelrahman</td></tr><tr><td>Title</td><td>GM</td></tr><tr><td>Points</td><td>7</td></tr><tr><td>Rank</td><td>1</td></tr></table><p></p>
<table $cls><tr class="CRng1b"><th>Rd.</th><th>Bo.</th><th>SNo</th><th></th><th>Name</th><th>Rtg</th><th>FED</th><th>Pts.</th><th>Res.</th></tr>
<tr class="CRng1"><td>1</td><td>1</td><td>16</td><td></td><td><a href="tnr1473782.aspx?lan=1&amp;art=9&amp;snr=16">Alhuthayfi, Essa</a></td><td>1645</td><td>KSA</td><td>3</td><td><table><tr><td><div class="FarbesT">&nbsp;</div></td><td>1</td></tr></table></td></tr>
<tr class="CRng2"><td>2</td><td>1</td><td>10</td><td></td><td><a href="tnr1473782.aspx?lan=1&amp;art=9&amp;snr=10">Magdy, Mohamed</a></td><td>1746</td><td>EGY</td><td>4,5</td><td><table><tr><td><div class="FarbewT">&nbsp;</div></td><td>½</td></tr></table></td></tr></table></div></form></body></html>"""
fun main() {
    for (cls in listOf("class=\"CRs1\"", "")) {
        val p = Cr.parsePage(card(cls), "https://chess-results.com/tnr1473782.aspx?lan=1&art=9&snr=1")
        println("cls='$cls' title=${p.title} heading=${p.heading} hidden=${p.detailsHidden} kv=${p.keyValues}")
        for (t in p.tables) for (s in t.sections) { println("  header=${s.header}"); for (r in s.rows) println("   " + r.cells.map { it.text + (if (it.color>0) "[c${it.color}]" else "") + (it.href?.let{"->"+Cr.param(it,"snr")} ?: "") }) }
        val f = Cr.parseForm(card(cls), "https://chess-results.com/tnr1473782.aspx?lan=1&art=9&snr=1")
        println("  gate button=" + Cr.submitButton(f, "details") + " action=" + f.action)
    }
}

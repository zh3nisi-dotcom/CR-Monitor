package kz.crmonitor.core

/** Colour marker of a game cell: 0 none, 1 white, 2 black. */
data class Cell(val text: String, val href: String?, val color: Int = 0, val fed: String = "")

data class Row(val cells: List<Cell>, val kind: Kind) {
    enum class Kind { HEADER, CAPTION, DATA }
    fun text(i: Int) = cells.getOrNull(i)?.text ?: ""
}

/** One CRs1/CRs2 table split into sections: each section has its own header row. */
data class Section(val caption: String?, val header: List<String>, val rows: List<Row>)

data class CrTable(val sections: List<Section>) {
    val allRows: List<Row> get() = sections.flatMap { it.rows }
}

/** A link in the tournament navigation block (or the current, unlinked item). */
data class NavLink(val text: String, val url: String?, val current: Boolean) {
    val art: Int? get() = url?.let { u -> if (Cr.tnrOf(u) == null) null else Cr.param(u, "art")?.toIntOrNull() ?: 0 }
    val rd: Int? get() = url?.let { Cr.param(it, "rd")?.toIntOrNull() }
    val tnr: Long? get() = url?.let { Cr.tnrOf(it) }
}

data class NavGroup(val label: String, val links: MutableList<NavLink>)

data class CrPage(
    val url: String,
    val tnr: Long?,
    val title: String,
    val updated: String,
    val heading: String,          // content heading, e.g. "Pairings/Results", "Player info"
    val subheading: String,       // e.g. "Round 4 on 2026/08/04 at 14:30"
    val nav: List<NavGroup>,
    val info: List<Pair<String, String>>,
    val tables: List<CrTable>,
    val keyValues: List<Pair<String, String>>,  // two-column info tables, e.g. player info
    val detailsHidden: Boolean,
    val notFound: Boolean
) {
    fun navGroup(vararg labels: String): NavGroup? =
        nav.firstOrNull { g -> labels.any { g.label.equals(it, true) } }

    /** Every link of every group whose url carries art in [arts]. */
    fun linksWithArt(vararg arts: Int): List<NavLink> = nav.flatMap { it.links }.filter { l -> l.art in arts.toSet() }

    /** The highest round that has pairings published, from the nav (links and the current item). */
    fun latestPairedRound(): Int {
        var best = 0
        for (g in nav) {
            val isPair = g.label.contains("Pairings", true)
            if (!isPair) continue
            for (l in g.links) {
                val r = l.rd ?: Cr.roundOfLabel(l.text) ?: continue
                if (r > best) best = r
            }
        }
        if (best == 0) {
            Regex("Round (\\d+)").find(subheading)?.let { best = it.groupValues[1].toInt() }
        }
        return best
    }

    /** Total rounds, from a "Rd.6/9" style label, or 0 if unknown. */
    fun totalRounds(): Int {
        for (g in nav) for (l in g.links) {
            val m = Regex("/(\\d+)").find(l.text) ?: continue
            return m.groupValues[1].toInt()
        }
        val m = Regex("after (\\d+) Rounds", RegexOption.IGNORE_CASE).find(nav.flatMap { it.links }.joinToString(" ") { it.text })
        return m?.groupValues?.get(1)?.toInt() ?: 0
    }

    val isTeam: Boolean get() = nav.any { it.label.equals("Team pairings", true) } || nav.any { g -> g.links.any { it.text.startsWith("Team-", true) } } || heading.startsWith("Team", true)
}

/** One row of the "Playing schedule" page: date as yyyy-MM-dd, time as written by the organizer. */
data class ScheduledRound(val round: Int, val date: String, val time: String)

data class TournamentHit(
    val tnr: Long, val name: String, val fed: String, val lastUpdate: String, val from: String, val to: String,
    val director: String, val organizer: String, val chiefArbiter: String, val deputyArbiter: String,
    val arbiter: String, val location: String, val timeControl: String, val rounds: String, val players: String
) {
    fun matches(q: String): Boolean {
        if (q.isBlank()) return true
        val hay = listOf(name, organizer, director, location, chiefArbiter, deputyArbiter, arbiter).joinToString(" ").lowercase()
        return q.lowercase().split(' ').filter { it.isNotBlank() }.all { hay.contains(it) }
    }
}

data class PlayerHit(
    val name: String, val playerUrl: String?, val tnr: Long?, val snr: Int?, val ident: String, val fideId: String,
    val club: String, val fed: String, val tournament: String, val endDate: String, val rank: String,
    val rounds: String, val players: String
) {
    /** Groups the same person across tournaments. */
    val personKey: String get() = if (fideId.isNotBlank() && fideId != "0") "F$fideId" else "N" + Cr.normName(name)
}

data class TournamentQuery(
    var name: String = "", var country: String = "-", var location: String = "",
    var chiefArbiter: String = "", var arbiter: String = "", var organizer: String = "",
    var director: String = "", var endFrom: String = "", var endTo: String = "",
    var type: Int = 5, var timeControl: Int = 0, var finishedOnly: Boolean = false,
    var sort: Int = 1, var maxLinesIndex: Int = 0, var tnr: String = "",
    /** Client-side filter over name/organizer/location/director (clubs, etc.). */
    var localFilter: String = ""
) {
    fun isEmpty() = listOf(name, location, chiefArbiter, arbiter, organizer, director, endFrom, endTo, tnr).all { it.isBlank() } &&
        country == "-" && timeControl == 0 && type == 5 && !finishedOnly
}

data class PlayerQuery(
    var lastName: String = "", var firstName: String = "", var club: String = "",
    var fideId: String = "", var country: String = ""
)

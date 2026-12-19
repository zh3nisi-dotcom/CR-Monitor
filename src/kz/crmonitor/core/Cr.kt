package kz.crmonitor.core

/** Parsing of chess-results.com pages. Pure functions, no network. */
object Cr {
    const val BASE = "https://chess-results.com/"

    private val TNR = Regex("tnr(\\d+)\\s*\\.aspx", RegexOption.IGNORE_CASE)

    fun tnrOf(url: String): Long? = TNR.find(url)?.groupValues?.get(1)?.toLongOrNull()

    fun param(url: String, name: String): String? {
        val q = url.substringAfter('?', "")
        for (p in q.split('&')) {
            val k = p.substringBefore('=')
            if (k.equals(name, true)) return p.substringAfter('=', "")
        }
        return null
    }

    fun absolute(href: String, base: String = BASE): String {
        val h = href.trim().replace(" ", "")
        if (h.startsWith("http://") || h.startsWith("https://")) return h
        if (h.startsWith("//")) return "https:$h"
        if (h.startsWith("javascript:", true)) return h
        val root = base.substringBefore('?').let { if (it.endsWith("/")) it else it.substringBeforeLast('/') + "/" }
        val origin = Regex("^(https?://[^/]+)").find(base)?.value ?: "https://chess-results.com"
        return when {
            h.startsWith("/") -> origin + h
            h.startsWith("./") -> root + h.substring(2)
            else -> root + h
        }
    }

    fun roundOfLabel(s: String): Int? = Regex("Rd\\.?\\s*(\\d+)", RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)?.toIntOrNull()

    fun normName(s: String): String = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        .split(' ').filter { it.isNotEmpty() }.sorted().joinToString(" ")

    /** Parse an id or link the user typed: "1452107", "tnr1452107", or a full URL. */
    fun parseTournamentRef(s: String): Long? {
        val t = s.trim()
        tnrOf(t)?.let { return it }
        return t.filter { it.isDigit() }.takeIf { it.length in 3..9 && t.all { c -> c.isDigit() || c.isWhitespace() } }?.toLongOrNull()
    }

    // ---------------------------------------------------------------- tables

    private fun directRows(table: El): List<El> {
        val out = ArrayList<El>()
        for (c in table.elements) {
            when (c.tag) {
                "tr" -> out.add(c)
                "tbody", "thead", "tfoot" -> c.elements.filter { it.tag == "tr" }.forEach { out.add(it) }
            }
        }
        return out
    }

    private fun cellOf(td: El, base: String): Cell {
        val a = td.first("a")
        val href = a?.attr("href")?.takeIf { it.isNotBlank() && !it.startsWith("javascript", true) }?.let { absolute(it, base) }
        var color = 0
        val marker = td.first { e -> e.classes.any { it.startsWith("Farbew", true) || it.startsWith("Farbes", true) } }
        if (marker != null) color = if (marker.classes.any { it.startsWith("Farbew", true) }) 1 else 2
        var fed = td.classes.firstOrNull { it.length == 3 && it.all { ch -> ch.isUpperCase() } } ?: ""
        if (fed.isEmpty()) {
            td.first { e -> e.classes.any { it.startsWith("tn_") } }?.let { f -> fed = f.classes.first { it.startsWith("tn_") }.substring(3) }
        }
        return Cell(td.text(), href, color, fed)
    }

    fun parseTable(table: El, base: String = BASE): CrTable {
        val sections = ArrayList<Section>()
        var caption: String? = null
        var header: List<String> = emptyList()
        var rows = ArrayList<Row>()
        fun push() {
            if (rows.isNotEmpty() || header.isNotEmpty()) sections.add(Section(caption, header, rows))
            rows = ArrayList()
        }
        for (tr in directRows(table)) {
            val tds = tr.elements.filter { it.tag == "td" || it.tag == "th" }
            if (tds.isEmpty()) continue
            val cells = tds.map { cellOf(it, base) }
            if (cells.all { it.text.isEmpty() && it.href == null && it.color == 0 }) continue
            val isHeader = tr.classes.any { it.startsWith("CR") && it.endsWith("g1b") } || tds.all { it.tag == "th" }
            if (isHeader && cells.size == 1) {
                push(); header = emptyList(); caption = cells[0].text
            } else if (isHeader) {
                if (rows.isNotEmpty() || header.isNotEmpty()) { val keep = if (rows.isEmpty()) caption else null; push(); caption = keep }
                header = cells.map { it.text }
            } else {
                rows.add(Row(cells, Row.Kind.DATA))
            }
        }
        push()
        return CrTable(sections)
    }

    // ---------------------------------------------------------------- pages

    private val INFO_KEYS = setOf(
        "organizer(s)", "federation", "tournament director", "director", "chief arbiter", "deputy chief arbiter",
        "arbiter", "arbiter(s)", "time control", "time control (standard)", "time control (rapid)", "time control (blitz)",
        "location", "number of rounds", "tournament type", "rating calculation", "date", "rating-ø", "pairing program",
        "ident", "fide-eventid"
    )

    private fun navLinks(td: El, base: String, out: MutableList<NavLink>) {
        for (c in td.children) {
            if (c !is El) continue
            when {
                c.tag == "a" -> {
                    val h = c.attr("href")
                    if (h.isNotBlank() && !h.startsWith("javascript", true)) out.add(NavLink(c.text(), absolute(h, base), false))
                }
                (c.tag == "i" || c.tag == "b") && c.first("a") == null -> {
                    val t = c.text().trim().trimEnd(',').trim()
                    if (t.isNotEmpty()) out.add(NavLink(t, null, true))
                }
                else -> navLinks(c, base, out)
            }
        }
    }

    fun parsePage(html: String, url: String): CrPage {
        val root = Html.parse(html)
        val all = root.findAll { true }
        val h2s = all.filter { it.tag == "h2" }
        val titleEl = h2s.firstOrNull()
        val title = titleEl?.text() ?: ""
        val updated = titleEl?.let { h -> h.parent?.elements?.firstOrNull { it.tag == "p" && it.hasClass("CRsmall") }?.text() } ?: ""
        val contentH2 = h2s.getOrNull(1)
        val heading = contentH2?.text() ?: ""
        val idx = HashMap<El, Int>(all.size * 2)
        all.forEachIndexed { i, e -> idx[e] = i }
        val contentStart = contentH2?.let { idx[it] } ?: Int.MAX_VALUE
        val subheading = if (contentH2 != null) all.drop(contentStart).firstOrNull { it.tag == "h3" }?.text() ?: "" else ""

        fun headerLike(t: El): Boolean {
            val r = directRows(t).firstOrNull() ?: return false
            return r.classes.any { it.startsWith("CR") && it.endsWith("g1b") } || r.elements.any { it.tag == "th" }
        }
        val candidates = all.filter { t -> t.tag == "table" && (t.classes.any { it == "CRs1" || it == "CRs2" } ||
            ((idx[t] ?: 0) > contentStart && contentStart != Int.MAX_VALUE && headerLike(t))) }.toSet()
        val crTables = candidates.filter { t -> t.ancestors().none { it in candidates } }
        val firstCr = crTables.firstOrNull()?.let { idx[it] } ?: Int.MAX_VALUE
        val navEnd = minOf(contentStart, firstCr)

        val nav = ArrayList<NavGroup>()
        val info = ArrayList<Pair<String, String>>()
        val keyValues = ArrayList<Pair<String, String>>()
        for (t in all.filter { it.tag == "table" }) {
            if (t in candidates) continue
            if (t.first("table") != null) continue
            if (t.ancestors().any { it in candidates }) continue
            val pos = idx[t] ?: continue
            for (tr in directRows(t)) {
                val tds = tr.elements.filter { it.tag == "td" || it.tag == "th" }
                if (tds.size != 2) continue
                val label = tds[0].text().trim()
                if (pos < navEnd) {
                    val links = ArrayList<NavLink>()
                    navLinks(tds[1], url, links)
                    val value = tds[1].text()
                    val isInfo = label.lowercase() in INFO_KEYS || links.isEmpty() ||
                        (links.all { !it.current && it.url != null && !it.url.contains("chess-results.com") } && label.lowercase() !in setOf("links"))
                    if (label.isNotEmpty() && isInfo && value.isNotEmpty()) {
                        info.add(label to value)
                    } else if (links.isNotEmpty()) {
                        val clean = links.filter { it.text.isNotBlank() }
                        if (clean.isEmpty()) continue
                        val prev = nav.lastOrNull()
                        val prevIsRounds = prev != null && prev.links.any { roundOfLabel(it.text) != null }
                        val newAreRounds = clean.all { roundOfLabel(it.text) != null }
                        if (label.isEmpty() && prev != null && (!prevIsRounds || newAreRounds)) prev.links.addAll(clean)
                        else nav.add(NavGroup(label, clean.toMutableList()))
                    }
                } else if (pos > contentStart || contentStart == Int.MAX_VALUE) {
                    if (label.isNotEmpty()) keyValues.add(label to tds[1].text())
                }
            }
        }
        val tables = ArrayList<CrTable>()
        for (t in crTables) {
            val parsed = parseTable(t, url)
            // a header-less two-column table is a key/value block (player info)
            val secs = parsed.sections
            if (secs.size == 1 && secs[0].header.isEmpty() && secs[0].caption == null && secs[0].rows.isNotEmpty() && secs[0].rows.all { it.cells.size == 2 }) {
                secs[0].rows.forEach { keyValues.add(it.text(0) to it.text(1)) }
            } else tables.add(parsed)
        }
        val detailsHidden = nav.isEmpty() && root.first { it.tag == "input" && it.attr("type").equals("submit", true) && it.attr("value").contains("details", true) } != null
        val notFound = title.isEmpty() || title.equals("Tournament-Database", true) && tables.isEmpty()
        return CrPage(url, tnrOf(url), title, updated, heading, subheading, nav, info, tables, keyValues, detailsHidden, notFound)
    }

    // ---------------------------------------------------------------- schedule

    private val YMD = Regex("(\\d{4})[/.-](\\d{1,2})[/.-](\\d{1,2})")
    private val DMY = Regex("(\\d{1,2})[./-](\\d{1,2})[./-](\\d{4})")

    /** A date in yyyy/mm/dd, yyyy-mm-dd or dd.mm.yyyy form as yyyy-MM-dd, or null. */
    fun normDate(s: String): String? {
        YMD.find(s)?.let { m -> val (y, mo, d) = m.destructured; return "%s-%02d-%02d".format(y, mo.toInt(), d.toInt()) }
        DMY.find(s)?.let { m -> val (d, mo, y) = m.destructured; return "%s-%02d-%02d".format(y, mo.toInt(), d.toInt()) }
        return null
    }

    /** Rounds with dates from a "Playing schedule" page (art=14). Empty when the organizer gave no dates. */
    fun parseSchedule(p: CrPage): List<ScheduledRound> {
        val out = ArrayList<ScheduledRound>()
        for (t in p.tables) for (s in t.sections) {
            val h = s.header.map { it.lowercase() }
            val iR = h.indexOfFirst { it == "round" || it == "rd." }
            val iD = h.indexOf("date")
            if (iR < 0 || iD < 0) continue
            val iT = h.indexOf("time")
            for (r in s.rows) {
                val rd = r.text(iR).filter { it.isDigit() }.toIntOrNull() ?: continue
                val d = normDate(r.text(iD)) ?: continue
                out.add(ScheduledRound(rd, d, if (iT >= 0) r.text(iT) else ""))
            }
        }
        return out.sortedBy { it.round }
    }

    /**
     * Whether a tournament is worth checking on [day]: the day before a round day, the round day and
     * the day after. With no dates at all, or when dated rounds are over but some rounds had no date: always.
     */
    fun activeOn(rounds: List<ScheduledRound>, undated: Boolean, day: java.time.LocalDate): Boolean {
        val days = rounds.mapNotNull { runCatching { java.time.LocalDate.parse(it.date) }.getOrNull() }.toSet()
        if (days.isEmpty()) return true
        if (days.any { d -> !day.isBefore(d.minusDays(1)) && !day.isAfter(d.plusDays(1)) }) return true
        return undated && day.isAfter(days.max())
    }

    // ---------------------------------------------------------------- forms

    data class Form(val action: String, val fields: LinkedHashMap<String, String>, val textInputs: List<El>, val root: El)

    fun parseForm(html: String, pageUrl: String): Form {
        val root = Html.parse(html)
        val form = root.first("form") ?: root
        val action = absolute(form.attr("action").ifBlank { pageUrl }, pageUrl)
        val fields = LinkedHashMap<String, String>()
        val texts = ArrayList<El>()
        for (e in form.findAll { it.tag == "input" || it.tag == "select" || it.tag == "textarea" }) {
            val name = e.attr("name")
            if (name.isEmpty()) continue
            when (e.tag) {
                "input" -> {
                    val type = e.attr("type").lowercase()
                    when (type) {
                        "submit", "button", "image", "reset", "file" -> {}
                        "checkbox", "radio" -> if (e.attrs.containsKey("checked")) fields[name] = e.attr("value").ifEmpty { "on" }
                        else -> {
                            fields[name] = e.attr("value")
                            if (type in setOf("", "text", "date", "number", "search", "tel")) texts.add(e)
                        }
                    }
                }
                "select" -> {
                    val opts = e.findAll("option")
                    val sel = opts.firstOrNull { it.attrs.containsKey("selected") } ?: opts.firstOrNull()
                    if (sel != null) fields[name] = sel.attrs["value"] ?: sel.text()
                }
                "textarea" -> fields[name] = e.text()
            }
        }
        return Form(action, fields, texts, root)
    }

    fun submitButton(form: Form, vararg valueHints: String): Pair<String, String>? {
        val subs = form.root.findAll { it.tag == "input" && it.attr("type").equals("submit", true) && it.attr("name").isNotEmpty() }
        for (h in valueHints) subs.firstOrNull { it.attr("value").contains(h, true) || it.attr("name").contains(h, true) }?.let { return it.attr("name") to it.attr("value") }
        return null
    }

    /** Set a select (by its option text) when the select's options contain [optionText]. */
    fun selectByOptionText(form: Form, optionText: String, mustContain: Set<String>) {
        for (s in form.root.findAll("select")) {
            val opts = s.findAll("option")
            val texts = opts.map { it.text() }.toSet()
            if (!texts.containsAll(mustContain)) continue
            opts.firstOrNull { it.text() == optionText }?.let { form.fields[s.attr("name")] = it.attrs["value"] ?: it.text() }
        }
    }

    // ---------------------------------------------------------------- search results

    private fun headerIndex(header: List<String>): Map<String, Int> {
        val m = HashMap<String, Int>()
        header.forEachIndexed { i, h -> val k = h.lowercase(); if (k !in m) m[k] = i }
        return m
    }

    fun parseTournamentSearch(html: String, url: String = BASE): List<TournamentHit> {
        val root = Html.parse(html)
        val out = ArrayList<TournamentHit>()
        for (t in root.findAll("table")) {
            if (t.first("table") != null) continue
            val parsed = parseTable(t, url)
            for (s in parsed.sections) {
                val ix = headerIndex(s.header)
                if ("tournament" !in ix || "dbkey" !in ix && "from" !in ix) continue
                fun g(r: Row, k: String) = ix[k]?.let { r.text(it) } ?: ""
                for (r in s.rows) {
                    val tc = r.cells.getOrNull(ix["tournament"]!!) ?: continue
                    val tnr = tc.href?.let { tnrOf(it) } ?: g(r, "dbkey").toLongOrNull() ?: continue
                    out.add(TournamentHit(tnr, tc.text, g(r, "fed"), g(r, "last update"), g(r, "from"), g(r, "to"),
                        g(r, "tournament director"), g(r, "organizer(s)"), g(r, "chief arbiter"), g(r, "deputy chief arbiter"),
                        g(r, "arbiter"), g(r, "location"), g(r, "time control"), g(r, "rd."), g(r, "n")))
                }
            }
        }
        return out
    }

    fun parsePlayerSearch(html: String, url: String = BASE): List<PlayerHit> {
        val root = Html.parse(html)
        val out = ArrayList<PlayerHit>()
        for (t in root.findAll("table")) {
            if (t.first("table") != null) continue
            val parsed = parseTable(t, url)
            for (s in parsed.sections) {
                val ix = headerIndex(s.header)
                if ("name" !in ix || "tournament" !in ix) continue
                fun g(r: Row, k: String) = ix[k]?.let { r.text(it) } ?: ""
                for (r in s.rows) {
                    val nc = r.cells.getOrNull(ix["name"]!!) ?: continue
                    val tc = r.cells.getOrNull(ix["tournament"]!!)
                    val purl = nc.href
                    val tnr = purl?.let { tnrOf(it) } ?: tc?.href?.let { tnrOf(it) }
                    val snr = purl?.let { param(it, "snr")?.toIntOrNull() }
                    out.add(PlayerHit(nc.text.replace(" ,", ","), purl, tnr, snr, g(r, "id"), g(r, "fideid"),
                        g(r, "club/city"), g(r, "fed"), tc?.text ?: "", g(r, "end-date"), g(r, "rk."), g(r, "rd."), g(r, "n")))
                }
            }
        }
        return out
    }
}

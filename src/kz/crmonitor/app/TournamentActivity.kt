package kz.crmonitor.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import kz.crmonitor.core.Cell
import kz.crmonitor.core.Cr
import kz.crmonitor.core.CrPage
import kz.crmonitor.core.NavLink
import kz.crmonitor.core.Row
import kz.crmonitor.core.Section

class TournamentActivity : BaseActivity() {
    private val stack = ArrayList<String>()
    private var page: CrPage? = null
    private var infoMode = false
    private var filter = ""
    private var loadSeq = 0

    private lateinit var titleT: TextView
    private lateinit var subT: TextView
    private lateinit var star: TextView
    private lateinit var chips: LinearLayout
    private lateinit var rounds: LinearLayout
    private lateinit var roundsScroll: HorizontalScrollView
    private lateinit var filterBox: EditText
    private lateinit var filterRow: LinearLayout
    private var compact = false
    private lateinit var status: TextView
    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView

    private val autoRefresh = object : Runnable {
        override fun run() {
            if (isLiveRound()) load(stack.last(), push = false, quiet = true)
            main.postDelayed(this, 60_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        val start = savedInstanceState?.getStringArrayList("stack")
        if (start != null && start.isNotEmpty()) {
            stack.addAll(start)
            load(stack.last(), push = false)
        } else {
            val url = intent?.data?.toString() ?: intent?.getStringExtra("url")
            if (url == null || Cr.tnrOf(url) == null) { finish(); return }
            load(url, push = true)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList("stack", stack)
    }

    override fun onResume() { super.onResume(); main.postDelayed(autoRefresh, 60_000) }
    override fun onPause() { super.onPause(); main.removeCallbacks(autoRefresh) }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (infoMode) { infoMode = false; render(); return }
        if (stack.size > 1) { stack.removeAt(stack.size - 1); load(stack.last(), push = false) }
        else super.onBackPressed()
    }

    // ------------------------------------------------------------------ layout

    private fun buildUi() {
        val root = Ui.col(this)
        val top = Ui.row(this, 4)
        top.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 4))
        val back = iconButton("←") { onBackPressed() }
        top.addView(back)
        val home = iconButton("⌕") { goToSearch() }
        home.contentDescription = L.t("to_search")
        top.addView(home)
        val tcol = Ui.col(this)
        titleT = Ui.title(this, L.t("loading"), 16.5f)
        titleT.maxLines = 2; titleT.ellipsize = TextUtils.TruncateAt.END
        subT = Ui.text(this, "", 11.5f, Ui.DIM)
        subT.maxLines = 1; subT.ellipsize = TextUtils.TruncateAt.END
        tcol.addView(titleT); tcol.addView(subT)
        top.addView(tcol, Ui.lp(0, Ui.WRAP, 1f))
        star = iconButton("☆") { toggleFavorite() }
        top.addView(star)
        val menu = iconButton("⋮") {}
        menu.setOnClickListener { showMenu(it) }
        top.addView(menu)
        root.addView(top)

        // word search and compact switch, right under the title
        filterRow = Ui.row(this, 10)
        filterRow.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 8))
        filterBox = Ui.input(this, "🔎  " + L.t("filter_rows"))
        filterBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val v = s?.toString()?.trim() ?: ""
                if (v != filter) { filter = v; renderBody() }
            }
        })
        filterRow.addView(filterBox, Ui.lp(0, Ui.WRAP, 1f))
        compact = Store.compact(this)
        val cb = CheckBox(this)
        cb.text = L.t("compact")
        cb.setTextColor(Ui.TEXT)
        cb.textSize = 14f
        cb.buttonTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Ui.ACCENT, Ui.MUTED))
        cb.isChecked = compact
        cb.setOnCheckedChangeListener { _, v -> compact = v; Store.setCompact(this, v); renderBody() }
        filterRow.addView(cb)
        root.addView(filterRow)

        chips = Ui.row(this, 8)
        chips.setPadding(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 6))
        val cs = HorizontalScrollView(this); cs.isHorizontalScrollBarEnabled = false; cs.addView(chips)
        root.addView(cs)

        rounds = Ui.row(this, 6)
        rounds.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 6))
        roundsScroll = HorizontalScrollView(this); roundsScroll.isHorizontalScrollBarEnabled = false; roundsScroll.addView(rounds)
        root.addView(roundsScroll)

        status = Ui.text(this, "", 13f, Ui.MUTED)
        status.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 4))
        root.addView(status)

        scroll = ScrollView(this)
        body = Ui.col(this, 10)
        body.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 28))
        scroll.addView(body)
        root.addView(scroll, Ui.lp(Ui.MATCH, 0, 1f))
        setContentView(root)
    }

    private fun goToSearch() {
        startActivity(Intent(this, MainActivity::class.java).putExtra("tab", 0)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    private fun iconButton(s: String, onClick: () -> Unit): TextView {
        val t = Ui.text(this, s, 21f, Ui.TEXT)
        t.gravity = Gravity.CENTER
        t.minWidth = Ui.dp(this, 42); t.minHeight = Ui.dp(this, 42)
        Ui.clickable(t, this, Ui.BG, 21f)
        t.setOnClickListener { onClick() }
        return t
    }

    private fun showMenu(anchor: View) {
        val url = stack.lastOrNull() ?: return
        val pm = PopupMenu(this, anchor)
        pm.menu.add(0, 1, 0, L.t("refresh"))
        pm.menu.add(0, 2, 1, L.t("open_site"))
        pm.menu.add(0, 3, 2, L.t("share"))
        pm.setOnMenuItemClickListener { item ->
            val siteUrl = siteLink(url)
            when (item.itemId) {
                1 -> load(url, push = false)
                2 -> openBrowser(siteUrl)
                3 -> {
                    share(siteUrl, page?.title ?: "")
                    (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("url", siteUrl))
                }
            }
            true
        }
        pm.show()
    }

    /** A clean link for people: the site language follows the app language. */
    private fun siteLink(url: String): String {
        val lan = when (L.lang) { "ru" -> "11"; "kk" -> "38"; else -> "1" }
        return client.normalize(url).replace("?lan=1", "?lan=$lan").replace("&turdet=YES", "")
    }

    // ------------------------------------------------------------------ loading

    private fun withDetails(url: String): String = if (Cr.param(url, "turdet") == null) "$url&turdet=YES" else url

    private fun load(url0: String, push: Boolean, quiet: Boolean = false) {
        val url = withDetails(client.normalize(url0))
        if (push && stack.lastOrNull() != url) stack.add(url)
        else if (!push && stack.isNotEmpty()) stack[stack.size - 1] = url
        val seq = ++loadSeq
        if (!quiet) {
            status.text = L.t("loading")
            status.visibility = View.VISIBLE
        }
        async({ client.page(url) }) { p, err ->
            if (seq != loadSeq) return@async
            if (err != null || p == null) {
                if (quiet) return@async
                status.text = errText(err)
                body.removeAllViews()
                body.addView(Ui.button(this, L.t("retry"), false) { load(url, push = false) })
                return@async
            }
            val samePage = page?.url == p.url
            page = p
            if (!samePage) { infoMode = false }
            status.visibility = View.GONE
            render()
            if (!quiet && !samePage) scroll.scrollTo(0, 0)
            syncFavorite(p)
        }
    }

    /** Keep a favorite's round counter in step when the user views it (avoids stale alerts). */
    private fun syncFavorite(p: CrPage) {
        val tnr = p.tnr ?: return
        val r = p.latestPairedRound()
        if (r <= 0) return
        Store.updateFav(this, tnr) { f -> if (r > f.lastRound) f.lastRound = r; if (p.totalRounds() > 0) f.total = p.totalRounds() }
    }

    private fun curArt(): Int? = stack.lastOrNull()?.let { u -> Cr.param(u, "art")?.toIntOrNull() ?: 0 }
    private fun curRd(): Int? = stack.lastOrNull()?.let { Cr.param(it, "rd")?.toIntOrNull() }

    private fun isLiveRound(): Boolean {
        val p = page ?: return false
        val art = curArt() ?: return false
        if (art !in setOf(2, 3, 9)) return false
        if (art == 9) return true
        val rd = curRd() ?: return false
        return rd >= p.latestPairedRound()
    }

    // ------------------------------------------------------------------ rendering

    private fun render() {
        val p = page ?: return
        titleT.text = if (p.notFound) L.t("not_found") else p.title
        subT.text = listOf(p.heading, p.subheading).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { p.updated }
        val tnr = p.tnr
        star.text = if (tnr != null && Store.isFav(this, tnr)) "★" else "☆"
        star.setTextColor(if (star.text == "★") Ui.AMBER else Ui.TEXT)
        renderChips(p)
        renderRounds(p)
        renderBody()
    }

    private data class ViewChip(val label: String, val url: String?, val selected: Boolean)

    private val hiddenGroups = setOf("parameters", "excel and print", "links", "tournament selection", "games", "download files")

    private fun allLinks(p: CrPage): List<NavLink> =
        p.nav.filter { it.label.lowercase() !in hiddenGroups }.flatMap { it.links }.filter { it.url != null && it.tnr != null }

    private fun latest(links: List<NavLink>): NavLink? = links.maxByOrNull { it.rd ?: 0 }

    private fun buildChips(p: CrPage): List<ViewChip> {
        val links = allLinks(p)
        val art = curArt()
        val out = ArrayList<ViewChip>()
        out.add(ViewChip(L.t("v_info"), null, infoMode))
        fun add(labelKey: String, l: NavLink?, arts: Set<Int>, currentMatches: Boolean = art in arts) {
            if (l == null && !currentMatches) return
            out.add(ViewChip(L.t(labelKey), l?.url, !infoMode && currentMatches))
        }
        val team = p.isTeam
        if (team) {
            add("v_teams", links.firstOrNull { it.art == 32 }, setOf(32))
            add("v_team_pair", latest(links.filter { it.art == 2 }), setOf(2))
            add("v_boards", latest(links.filter { it.art == 3 && it.rd != null }), setOf(3), art == 3 && curRd() != null)
        } else {
            add("v_start", links.firstOrNull { it.art == 0 }, setOf(0))
            add("v_pairings", latest(links.filter { it.art == 2 }), setOf(2))
        }
        val ranking = links.filter { l ->
            val t = l.text.lowercase()
            (l.art == 1 || (team && t.contains("rank") && !t.contains("starting") && !t.contains("crosstable"))) && l.art != 0 && l.art != 32 && l.art != 16
        }
        val rk = latest(ranking.filter { it.art == 1 }) ?: ranking.firstOrNull()
        add("v_standings", rk, setOfNotNull(1, rk?.art?.takeIf { team }))
        add("v_cross", links.firstOrNull { it.art == 4 }, setOf(4))
        if (team) add("v_team_players", links.firstOrNull { it.art == 16 }, setOf(16))
        // de-duplicate selection: keep only the first selected chip
        var seen = false
        return out.map { c -> if (c.selected && seen) c.copy(selected = false) else { if (c.selected) seen = true; c } }
    }

    private fun renderChips(p: CrPage) {
        chips.removeAllViews()
        for (c in buildChips(p)) {
            chips.addView(Ui.chip(this, c.label, c.selected) {
                if (c.url == null && c.label == L.t("v_info")) { infoMode = true; render() }
                else if (c.url != null) { infoMode = false; load(c.url, push = true) }
            })
        }
        chips.addView(Ui.chip(this, L.t("v_more"), false) { showMore(p) })
    }

    private fun renderRounds(p: CrPage) {
        rounds.removeAllViews()
        val art = curArt()
        if (infoMode || art == null || art !in setOf(1, 2, 3)) { roundsScroll.visibility = View.GONE; return }
        val rds = sortedSetOf<Int>()
        val byRd = HashMap<Int, String>()
        for (l in p.nav.flatMap { it.links }) if (l.art == art && l.rd != null && l.url != null) { rds.add(l.rd!!); byRd[l.rd!!] = l.url }
        val cur = curRd()
        if (cur != null) rds.add(cur)
        if (rds.size < 2) { roundsScroll.visibility = View.GONE; return }
        roundsScroll.visibility = View.VISIBLE
        rounds.addView(Ui.text(this, L.t("rd"), 13f, Ui.MUTED))
        for (r in rds) {
            val sel = r == cur
            rounds.addView(Ui.chip(this, r.toString(), sel) {
                val u = byRd[r] ?: stack.last().let { s -> if (Cr.param(s, "rd") != null) s.replace(Regex("([?&])rd=\\d+"), "$1rd=$r") else "$s&rd=$r" }
                load(u, push = false)
            })
        }
        if (cur != null) main.post { rounds.getChildAt(rds.indexOf(cur) + 1)?.let { roundsScroll.smoothScrollTo(maxOf(0, it.left - Ui.dp(this, 60)), 0) } }
    }

    private fun showMore(p: CrPage) {
        val items = ArrayList<Pair<String, NavLink?>>()
        for (g in p.nav) {
            val lab = g.label.lowercase()
            if (lab == "parameters" || lab == "excel and print") continue
            items.add((g.label.ifBlank { "•" }) to null)
            for (l in g.links) if (l.url != null && !l.text.contains("Export", true) && !l.text.contains("QR-Code", true)) items.add("    " + l.text to l)
        }
        val labels = items.map { it.first }.toTypedArray()
        android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog)
            .setItems(labels) { _, which -> items[which].second?.let { follow(it.url!!) } }
            .show()
    }

    /** Open a link from the page: same-site tournament pages stay in the app, others go to the browser. */
    private fun follow(url: String) {
        if (Cr.tnrOf(url) != null) { infoMode = false; load(url, push = true) }
        else openBrowser(url)
    }

    private fun renderBody() {
        val p = page ?: return
        body.removeAllViews()
        if (p.notFound) { body.addView(Ui.text(this, L.t("not_found"), 15f, Ui.MUTED)); filterRow.visibility = View.GONE; return }
        if (infoMode) { filterRow.visibility = View.GONE; renderInfo(p); return }
        // word search and "Compact" only for long lists, never on a player card
        val totalRows = p.tables.sumOf { t -> t.allRows.size }
        val longList = curArt() != 9 && totalRows > 12
        if (!longList && filter.isNotEmpty()) { filter = ""; filterBox.setText("") }
        filterRow.visibility = if (longList) View.VISIBLE else View.GONE
        val followedSnrs = p.tnr?.let { Store.followedSnrs(this, it) } ?: emptySet()
        if (curArt() == 9 && p.keyValues.isNotEmpty()) renderPlayerHeader(p)
        else if (p.keyValues.isNotEmpty()) body.addView(keyValueCard(p.keyValues))
        var any = false
        for (t in p.tables) for (s in t.sections) {
            val rows = if (filter.isEmpty()) s.rows else s.rows.filter { r -> r.cells.any { it.text.contains(filter, true) } }
            if (rows.isEmpty() && filter.isNotEmpty()) continue
            any = true
            s.caption?.let { body.addView(Ui.text(this, it, 14f, Ui.ACCENT, true)) }
            renderSection(s, rows, followedSnrs)
        }
        if (!any && p.keyValues.isEmpty()) body.addView(Ui.text(this, if (filter.isNotEmpty()) L.t("nothing") else L.t("no_table"), 14f, Ui.MUTED))
    }

    private fun renderSection(s: Section, rows: List<Row>, followed: Set<Int>) {
        val h = s.header.map { it.lowercase() }
        val playerLinks = { r: Row -> r.cells.withIndex().filter { it.value.href?.contains("art=9") == true } }
        val gameLike = rows.isNotEmpty() && rows.count { playerLinks(it).size == 2 } * 2 >= rows.size
        when {
            h.contains("rd.") && h.contains("res.") && h.contains("name") -> renderPlayerGames(s, rows)
            gameLike -> renderGames(s, rows, followed)
            h.count { it == "team" } >= 2 -> renderTeamMatches(s, rows)
            else -> body.addView(genericTable(s, rows, followed))
        }
    }

    // ---------------- pairings: one card per board

    private fun idx(h: List<String>, name: String, from: Int, to: Int): Int {
        for (i in from until minOf(to, h.size)) if (h[i] == name) return i
        return -1
    }

    private fun renderGames(s: Section, rows: List<Row>, followed: Set<Int>) {
        val h = s.header.map { it.lowercase() }
        // team board pairings: the section header names the two teams
        if (h.firstOrNull() == "bo." && s.header.none { it.equals("White", true) }) {
            val parts = s.header.filter { x -> x.isNotBlank() && x !in setOf("Bo.", "Rtg", "-", "Pts.") && x.toIntOrNull() == null }
            if (parts.isNotEmpty()) {
                val title = if (parts.size >= 3) "${parts[0]} — ${parts[1]}   ${parts.last()}" else parts.joinToString(" — ")
                body.addView(Ui.text(this, title, 14.5f, Ui.TEXT, true))
            }
        }
        val resIdx = h.indexOfFirst { it == "result" || it == "res." }
        val box = Ui.col(this, 6)
        for (r in rows) {
            val pl = r.cells.withIndex().filter { it.value.href?.contains("art=9") == true }
            val card = Ui.card(this, 10, Ui.SURFACE)
            val isFollowed = pl.any { snrOf(it.value) in followed }
            if (isFollowed) card.background = Ui.round(this, Ui.HILITE, 14f, Ui.ACCENT_DARK)
            val line = Ui.row(this, 8)
            val board = Ui.text(this, r.text(0), 12.5f, Ui.DIM)
            board.minWidth = Ui.dp(this, 26)
            line.addView(board)
            if (pl.size >= 2) {
                val a = pl[0]; val b = pl[1]
                val res = when {
                    resIdx >= 0 && resIdx < r.cells.size -> r.text(resIdx)
                    else -> r.cells.subList(minOf(b.index + 1, r.cells.size), r.cells.size).map { it.text }.lastOrNull { looksLikeResult(it) }
                        ?: r.cells.subList(a.index + 1, b.index).map { it.text }.firstOrNull { looksLikeResult(it) } ?: ""
                }
                line.addView(playerBlock(r, a.index, a.value, s, true), Ui.lp(0, Ui.WRAP, 1f))
                val rt = Ui.text(this, res.ifBlank { "–" }, 15f, Ui.TEXT, true)
                rt.gravity = Gravity.CENTER
                rt.minWidth = Ui.dp(this, 52)
                line.addView(rt)
                line.addView(playerBlock(r, b.index, b.value, s, false), Ui.lp(0, Ui.WRAP, 1f))
            } else {
                val name = pl.firstOrNull()
                val t = Ui.text(this, (name?.value?.text ?: r.cells.joinToString(" ") { it.text }), 14f)
                line.addView(t, Ui.lp(0, Ui.WRAP, 1f))
                val tail = r.cells.lastOrNull { it.text.isNotBlank() }?.text ?: ""
                if (tail != name?.value?.text) line.addView(Ui.text(this, tail, 13.5f, Ui.MUTED))
                name?.value?.href?.let { u -> t.setOnClickListener { follow(u) } }
            }
            card.addView(line)
            box.addView(card)
        }
        body.addView(box)
    }

    private val resultRe = Regex("^(1|0|½|\\+|-|=)\\s*[-:]\\s*(1|0|½|\\+|-|=)$|^[+-]?\\s*[01½]F?\\s*[-:]\\s*[+-]?[01½]F?$|^\\d{1,2}(,5)?\\s*:\\s*\\d{1,2}(,5)?$")
    private fun looksLikeResult(s: String) = resultRe.matches(s.trim())

    private fun snrOf(c: Cell): Int? = c.href?.let { Cr.param(it, "snr")?.toIntOrNull() }

    private fun playerBlock(r: Row, i: Int, c: Cell, s: Section, left: Boolean): View {
        val col = Ui.col(this)
        col.gravity = if (left) Gravity.START else Gravity.END
        val nameRow = Ui.row(this, 5)
        nameRow.gravity = if (left) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.END or Gravity.CENTER_VERTICAL
        val title = r.cells.getOrNull(i - 1)?.text?.takeIf { isTitle(it) } ?: r.cells.getOrNull(i - 2)?.text?.takeIf { isTitle(it) }
        if (!left && c.color != 0) nameRow.addView(Ui.colorDot(this, c.color))
        val nt = Ui.text(this, (title?.let { "$it " } ?: "") + c.text, 14f, Ui.BLUE)
        nt.gravity = if (left) Gravity.START else Gravity.END
        nameRow.addView(nt)
        if (left && c.color != 0) nameRow.addView(Ui.colorDot(this, c.color))
        col.addView(nameRow)
        val meta = ArrayList<String>()
        val h = s.header
        fun near(name: String): String? {
            for (d in listOf(1, -1, 2, -2, 3)) {
                val j = i + d
                if (j in h.indices && h[j].equals(name, true)) return r.cells.getOrNull(j)?.text?.takeIf { it.isNotBlank() && it != "0" }
            }
            return null
        }
        (near("Rtg") ?: r.cells.getOrNull(i + 1)?.text?.takeIf { it.length in 3..4 && it.all(Char::isDigit) })?.let { meta.add(it) }
        near("Pts.")?.let { meta.add(it + " " + L.t("pts")) }
        if (c.fed.isNotBlank()) meta.add(c.fed)
        if (meta.isNotEmpty()) {
            val mt = Ui.text(this, meta.joinToString(" · "), 11.5f, Ui.DIM)
            mt.gravity = if (left) Gravity.START else Gravity.END
            col.addView(mt, Ui.lp(Ui.MATCH, Ui.WRAP))
        }
        c.href?.let { u -> col.setOnClickListener { follow(u) } }
        return col
    }

    private fun isTitle(s: String) = s.matches(Regex("^(W|A)?(GM|IM|FM|CM)$|^NM$|^WNM$"))

    // ---------------- team matches

    private fun renderTeamMatches(s: Section, rows: List<Row>) {
        val h = s.header.map { it.lowercase() }
        val t1 = h.indexOf("team"); val t2 = h.lastIndexOf("team")
        val r1 = h.indexOf("res."); val r2 = h.lastIndexOf("res.")
        val m1 = h.indexOf("mp"); val m2 = h.lastIndexOf("mp")
        val box = Ui.col(this, 6)
        for (r in rows) {
            val card = Ui.card(this, 10)
            val line = Ui.row(this, 8)
            line.addView(Ui.text(this, r.text(0), 12.5f, Ui.DIM))
            val a = Ui.text(this, r.text(t1), 14f, Ui.TEXT, true)
            line.addView(a, Ui.lp(0, Ui.WRAP, 1f))
            val score = if (r1 >= 0 && r2 > r1) "${r.text(r1).ifBlank { "" }} : ${r.text(r2)}".trim() else ":"
            val st = Ui.text(this, if (score == ":") "–" else score, 15f, Ui.TEXT, true)
            st.gravity = Gravity.CENTER; st.minWidth = Ui.dp(this, 58)
            line.addView(st)
            val b = Ui.text(this, r.text(t2), 14f, Ui.TEXT, true)
            b.gravity = Gravity.END
            line.addView(b, Ui.lp(0, Ui.WRAP, 1f))
            card.addView(line)
            if (m1 >= 0 && m2 > m1) {
                val mp = Ui.text(this, "MP ${r.text(m1)} · ${r.text(m2)}", 11.5f, Ui.DIM)
                mp.gravity = Gravity.CENTER
                card.addView(mp, Ui.lp(Ui.MATCH, Ui.WRAP))
            }
            r.cells.getOrNull(t1)?.href?.let { u -> a.setOnClickListener { follow(u) } }
            r.cells.getOrNull(t2)?.href?.let { u -> b.setOnClickListener { follow(u) } }
            box.addView(card)
        }
        body.addView(box)
    }

    // ---------------- player card

    private fun renderPlayerHeader(p: CrPage) {
        val kv = p.keyValues.toMap()
        val name = kv["Name"] ?: p.heading
        val card = Ui.card(this)
        val top = Ui.row(this, 8)
        val tl = Ui.col(this)
        tl.addView(Ui.text(this, L.t("player_card"), 12f, Ui.MUTED))
        tl.addView(Ui.title(this, listOfNotNull(kv["Title"]?.takeIf { it.isNotBlank() }, name).joinToString(" "), 19f))
        top.addView(tl, Ui.lp(0, Ui.WRAP, 1f))
        val snr = curSnr()
        val tnr = p.tnr
        if (snr != null && tnr != null) {
            val following = Store.isFollowed(this, tnr, snr)
            top.addView(Ui.chip(this, (if (following) "✓ " else "＋ ") + L.t(if (following) "unfollow" else "follow"), following) {
                toggleFollow(p, tnr, snr, name)
            })
        }
        card.addView(top)
        val stats = Ui.row(this, 18)
        stats.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 2))
        fun stat(label: String, v: String?) {
            if (v.isNullOrBlank() || v == "0") return
            val c = Ui.col(this)
            c.addView(Ui.text(this, v, 17f, Ui.TEXT, true))
            c.addView(Ui.text(this, label, 11.5f, Ui.MUTED))
            stats.addView(c)
        }
        stat(L.t("points"), kv["Points"])
        stat(L.t("rank"), kv["Rank"])
        stat(L.t("rating"), kv["Rating"] ?: kv["Rating international"])
        stat(L.t("perf"), kv["Performance rating"])
        val hs = HorizontalScrollView(this); hs.isHorizontalScrollBarEnabled = false; hs.addView(stats)
        card.addView(hs)
        val other = p.keyValues.filter { it.first in setOf("Federation", "Club/City", "Fide-ID", "Year of birth", "Starting rank", "Rating national", "FIDE rtg +/-") && it.second.isNotBlank() && it.second != "0" }
        if (other.isNotEmpty()) card.addView(Ui.text(this, other.joinToString(" · ") { "${it.first}: ${it.second}" }, 12.5f, Ui.DIM))
        body.addView(card)
    }

    private fun curSnr(): Int? = stack.lastOrNull()?.let { Cr.param(it, "snr")?.toIntOrNull() }

    private fun toggleFollow(p: CrPage, tnr: Long, snr: Int, name: String) {
        val list = Store.followed(this)
        val existing = list.firstOrNull { it.tnr == tnr && it.snr == snr }
        if (existing != null) {
            list.remove(existing)
        } else {
            list.add(Followed(tnr, snr, name, p.title, Monitor.playerGames(p).toMutableMap(), false, true))
            toast(L.f("followed_toast", name))
            askNotif()
        }
        Store.saveFollowed(this, list)
        renderBody()
    }

    private fun renderPlayerGames(s: Section, rows: List<Row>) {
        val h = s.header.map { it.lowercase() }
        val iRd = h.indexOf("rd."); val iName = h.indexOf("name"); val iRes = h.indexOf("res.")
        val iRtg = h.indexOf("rtg"); val iFed = h.indexOf("fed"); val iPts = h.indexOf("pts.")
        val iBo = h.indexOf("bo.")
        val iClubG = h.indexOfFirst { it in clubHeaders }
        body.addView(Ui.text(this, L.t("games"), 14f, Ui.ACCENT, true))
        val box = Ui.col(this, 6)
        for (r in rows) {
            val card = Ui.card(this, 10)
            val line = Ui.row(this, 10)
            val rd = Ui.text(this, r.text(iRd), 14f, Ui.MUTED, true)
            rd.minWidth = Ui.dp(this, 22)
            line.addView(rd)
            val color = r.cells.getOrNull(iRes)?.color?.takeIf { it != 0 } ?: r.cells.firstOrNull { it.color != 0 }?.color ?: 0
            line.addView(Ui.colorDot(this, color))
            val mid = Ui.col(this)
            val opp = r.cells.getOrNull(iName)
            mid.addView(Ui.text(this, opp?.text?.ifBlank { L.t("bye") } ?: L.t("bye"), 14.5f, if (opp?.href != null) Ui.BLUE else Ui.TEXT))
            val meta = listOf(r.text(iRtg).takeIf { it != "0" } ?: "", r.text(iFed), r.text(iPts).takeIf { it.isNotBlank() }?.let { it + " " + L.t("pts") } ?: "",
                r.text(iBo).takeIf { it.isNotBlank() }?.let { "Bo. $it" } ?: "", r.text(iClubG)).filter { it.isNotBlank() }.joinToString(" · ")
            if (meta.isNotBlank()) mid.addView(Ui.text(this, meta, 11.5f, Ui.DIM))
            line.addView(mid, Ui.lp(0, Ui.WRAP, 1f))
            val res = r.text(iRes)
            line.addView(Ui.text(this, res.ifBlank { "…" }, 17f, Ui.resultColor(res), true))
            card.addView(line)
            opp?.href?.let { u -> card.setOnClickListener { follow(u) }; Ui.clickable(card, this) }
            box.addView(card)
        }
        body.addView(box)
    }

    // ---------------- generic table

    private val clubHeaders = setOf("club/city", "club", "club/ort", "verein", "city", "club/town")
    /** Columns hidden in compact mode: ids, national ratings, extra tie-breaks, per-round crosstable cells, flags. */
    private val compactDrop = Regex("^(fideid|id|ident|ident-number|rtgn|rtg nat|sex|typ|gr|k|rp|w|we|w-we|\\+/-|rtg\\+/-|tb[2-9]|\\d+\\.rd|\\d+|fed|sno|bo\\.|birth|yob|pgn)$")

    private fun nameWithClub(name: String, title: String?, club: String?): CharSequence {
        val sb = SpannableStringBuilder()
        if (!title.isNullOrBlank()) sb.append(title).append(' ')
        sb.append(name)
        if (!club.isNullOrBlank()) {
            val st = sb.length
            sb.append('\n').append(club)
            sb.setSpan(RelativeSizeSpan(0.82f), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(ForegroundColorSpan(Ui.MUTED), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }

    private fun genericTable(s: Section, rows: List<Row>, followed: Set<Int>): View {
        val h = s.header
        val hl = h.map { it.lowercase().trim() }
        val iName = hl.indexOfFirst { it == "name" || it == "team" }
        val iClub = if (iName >= 0) hl.indexOfFirst { it in clubHeaders } else -1
        val iTitle = if (iName > 0 && hl[iName - 1].isEmpty() && rows.any { isTitle(it.text(iName - 1)) }) iName - 1 else -1
        val hasRank = hl.contains("rk.")
        var keep = h.indices.filter { i -> i != iClub && (h[i].isNotBlank() || rows.any { r -> r.cells.getOrNull(i)?.let { it.text.isNotBlank() || it.color != 0 } == true }) }
        if (compact && h.isNotEmpty()) {
            keep = keep.filter { i ->
                i == iName || (hl[i].isNotEmpty() && !compactDrop.matches(hl[i]) && hl.indexOf(hl[i]) == i && !(hl[i] == "no." && hasRank))
            }
        }
        val table = TableLayout(this)
        table.background = Ui.round(this, Ui.SURFACE, 12f)
        table.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4))
        val pad = Ui.dp(this, if (compact) 5 else 7)
        val size = if (compact) 12.5f else 13.5f
        val maxW = Ui.dp(this, 230)
        if (compact) {
            table.isShrinkAllColumns = true
            val pos = keep.indexOf(iName)
            if (pos >= 0) table.setColumnStretchable(pos, true)
        }
        if (h.isNotEmpty()) {
            val tr = TableRow(this)
            for (i in keep) {
                val t = Ui.text(this, h[i], 12f, Ui.MUTED, true)
                t.setPadding(pad, pad, pad, pad)
                tr.addView(t)
            }
            table.addView(tr)
        }
        val limit = 400
        rows.take(limit).forEachIndexed { n, r ->
            val tr = TableRow(this)
            val hl2 = r.cells.any { snrOf(it) in followed }
            tr.setBackgroundColor(if (hl2) Ui.HILITE else if (n % 2 == 1) Ui.SURFACE2 else 0)
            val cols = if (h.isEmpty()) r.cells.indices.toList() else keep
            for (i in cols) {
                val c = r.cells.getOrNull(i)
                val txt = c?.text ?: ""
                val t: View = when {
                    i == iName && c != null -> {
                        val title = if (compact && iTitle >= 0) r.text(iTitle) else null
                        val tv = Ui.text(this, nameWithClub(txt, title, if (iClub >= 0) r.text(iClub) else null), size, if (c.href != null) Ui.BLUE else Ui.TEXT)
                        if (!compact) tv.maxWidth = maxW
                        tv
                    }
                    c != null && c.color != 0 && txt.isNotEmpty() -> {
                        val rr = Ui.row(this, 4); rr.addView(Ui.colorDot(this, c.color)); rr.addView(Ui.text(this, txt, size)); rr
                    }
                    else -> {
                        val tv = Ui.text(this, txt, size, if (c?.href != null) Ui.BLUE else Ui.TEXT)
                        if (!compact) tv.maxWidth = maxW
                        tv
                    }
                }
                t.setPadding(pad, pad, pad, pad)
                c?.href?.let { u -> t.setOnClickListener { follow(u) } }
                tr.addView(t)
            }
            table.addView(tr)
        }
        val holder: View = if (compact) table else HorizontalScrollView(this).also { it.addView(table) }
        if (rows.size > limit) {
            val wrap = Ui.col(this, 6)
            wrap.addView(holder)
            wrap.addView(Ui.text(this, "… ${rows.size - limit} · " + L.t("filter_rows"), 12.5f, Ui.DIM))
            return wrap
        }
        return holder
    }

    private fun keyValueCard(kv: List<Pair<String, String>>): View {
        val card = Ui.card(this)
        for ((k, v) in kv) {
            val r = Ui.row(this, 10)
            r.setPadding(0, Ui.dp(this, 3), 0, Ui.dp(this, 3))
            val kt = Ui.text(this, k, 13f, Ui.MUTED)
            r.addView(kt, Ui.lp(0, Ui.WRAP, 0.42f))
            r.addView(Ui.text(this, v, 13.5f), Ui.lp(0, Ui.WRAP, 0.58f))
            card.addView(r)
        }
        return card
    }

    // ---------------- info view

    private fun renderInfo(p: CrPage) {
        val head = Ui.card(this)
        head.addView(Ui.title(this, p.title, 17f))
        if (p.updated.isNotBlank()) head.addView(Ui.text(this, p.updated, 12f, Ui.DIM))
        body.addView(head)
        if (p.info.isNotEmpty()) body.addView(keyValueCard(p.info))
        p.navGroup("Tournament selection")?.let { g ->
            body.addView(Ui.text(this, L.t("sections"), 14f, Ui.ACCENT, true))
            val wrap = Ui.col(this, 6)
            var row = Ui.row(this, 6)
            var count = 0
            for (l in g.links) {
                if (count == 3) { wrap.addView(row); row = Ui.row(this, 6); count = 0 }
                row.addView(Ui.chip(this, l.text, l.current) { l.url?.let { follow(it) } })
                count++
            }
            wrap.addView(row)
            body.addView(wrap)
        }
        p.navGroup("Links")?.let { g ->
            body.addView(Ui.text(this, L.t("links"), 14f, Ui.ACCENT, true))
            val card = Ui.card(this, 6)
            for (l in g.links) {
                val u = l.url ?: continue
                val t = Ui.text(this, "↗  " + l.text, 14f, Ui.BLUE)
                t.setPadding(Ui.dp(this, 8), Ui.dp(this, 9), Ui.dp(this, 8), Ui.dp(this, 9))
                t.setOnClickListener { openBrowser(u) }
                card.addView(t)
            }
            body.addView(card)
        }
    }

    // ------------------------------------------------------------------ favorites

    private fun toggleFavorite() {
        val p = page ?: return
        val tnr = p.tnr ?: return
        val favs = Store.favorites(this)
        if (favs.any { it.tnr == tnr }) {
            Store.saveFavorites(this, favs.filter { it.tnr != tnr })
            toast(L.t("fav_removed"))
        } else {
            val info = listOfNotNull(p.info.firstOrNull { it.first == "Date" }?.second, p.info.firstOrNull { it.first == "Location" }?.second).joinToString(" · ")
            favs.add(Fav(tnr, p.title, true, p.latestPairedRound(), p.totalRounds(), info))
            Store.saveFavorites(this, favs)
            toast(L.t("fav_added"))
            askNotif()
        }
        render()
    }

    private fun askNotif() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && !Store.notifAsked(this)) {
            Store.setNotifAsked(this)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 8)
        }
    }
}

package kz.crmonitor.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kz.crmonitor.core.Cr
import kz.crmonitor.core.Federations
import kz.crmonitor.core.PlayerHit
import kz.crmonitor.core.PlayerQuery
import kz.crmonitor.core.TournamentHit
import kz.crmonitor.core.TournamentQuery
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : BaseActivity() {
    private lateinit var content: FrameLayout
    private lateinit var tabBar: LinearLayout
    private var tab = 0
    private var searchView: View? = null

    // search state
    private var segment = 0
    private var moreOpen = false
    private val tq = TournamentQuery()
    private var period = 0
    private val pq = PlayerQuery()
    private var club = ""
    private var clubMode = 0
    private var results: LinearLayout? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val crash = App.takeCrash(this)
        if (crash != null) { showCrash(crash) { start(savedInstanceState) }; return }
        start(savedInstanceState)
    }

    /** Shows a saved crash report so it can be copied and sent to the developer. */
    private fun showCrash(text: String, onContinue: (() -> Unit)?) {
        val sv = ScrollView(this)
        val col = Ui.col(this, 12)
        col.setPadding(Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 24))
        col.addView(Ui.title(this, "ChessPing — error / ошибка", 18f))
        col.addView(Ui.text(this, "The app crashed last time. Copy this text and send it to the developer.\nПриложение упало. Скопируйте текст и отправьте разработчику.", 13.5f, Ui.MUTED))
        val r = Ui.row(this, 10)
        r.addView(Ui.button(this, "Copy / Копировать") {
            (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                .setPrimaryClip(android.content.ClipData.newPlainText("crash", text))
            toast("OK")
        })
        if (onContinue != null) r.addView(Ui.button(this, "Continue / Продолжить", false) { onContinue() })
        col.addView(r)
        val t = Ui.text(this, text, 12f, Ui.TEXT)
        t.setTextIsSelectable(true)
        t.typeface = android.graphics.Typeface.MONOSPACE
        col.addView(t)
        sv.addView(col)
        setContentView(sv)
    }

    private fun start(savedInstanceState: Bundle?) {
        try {
            startUi(savedInstanceState)
        } catch (e: Throwable) {
            App.saveCrash(this, e, "MainActivity.start")
            showCrash(App.takeCrash(this) ?: e.toString(), null)
        }
    }

    private fun startUi(savedInstanceState: Bundle?) {
        tab = savedInstanceState?.getInt("tab") ?: 0
        val root = Ui.col(this)
        content = FrameLayout(this)
        root.addView(content, Ui.lp(Ui.MATCH, 0, 1f))
        tabBar = Ui.row(this)
        tabBar.setBackgroundColor(Ui.SURFACE)
        root.addView(tabBar, Ui.lp(Ui.MATCH, Ui.WRAP))
        setContentView(root)
        tq.country = Store.tCountry(this)
        pq.country = ""
        try { Monitor.ensureChannel(this); Monitor.schedule(this) } catch (e: Throwable) { App.saveCrash(this, e, "Monitor.schedule (non-fatal)") }
        showTab(tab)
        handleShared(intent?.getStringExtra(android.content.Intent.EXTRA_TEXT))
        async({ Updates.check(applicationContext, client) }) { l, _ -> if (l != null && tab == 3) showTab(3) }
    }

    override fun onNewIntent(intent: android.content.Intent?) {
        super.onNewIntent(intent)
        if (intent?.hasExtra("tab") == true && ::content.isInitialized) showTab(intent.getIntExtra("tab", 0))
        handleShared(intent?.getStringExtra(android.content.Intent.EXTRA_TEXT))
    }

    private fun handleShared(text: String?) {
        if (text.isNullOrBlank()) return
        val link = Regex("https?://\\S*chess-results\\.com/\\S+", RegexOption.IGNORE_CASE).find(text)?.value
        if (link != null && Cr.tnrOf(link) != null) { openTournament(link); return }
        Cr.parseTournamentRef(text)?.let { openTournament(client.pageUrl(it)) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    override fun onResume() {
        super.onResume()
        if (::content.isInitialized && (tab == 1 || tab == 2)) showTab(tab)
    }

    private fun showTab(i: Int) {
        tab = i
        tabBar.removeAllViews()
        val tabs = listOf("⌕" to "tab_search", "☆" to "tab_fav", "♟" to "tab_players", "⚙" to "tab_settings")
        tabs.forEachIndexed { idx, (icon, key) ->
            val cell = Ui.col(this)
            cell.gravity = Gravity.CENTER
            cell.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8))
            val sel = idx == i
            val ic = Ui.text(this, icon, 19f, if (sel) Ui.ACCENT else Ui.MUTED)
            ic.gravity = Gravity.CENTER
            val lb = Ui.text(this, L.t(key), 11.5f, if (sel) Ui.ACCENT else Ui.MUTED, sel)
            lb.gravity = Gravity.CENTER
            lb.maxLines = 1; lb.ellipsize = TextUtils.TruncateAt.END
            cell.addView(ic); cell.addView(lb)
            Ui.clickable(cell, this, Ui.SURFACE, 0f)
            cell.setOnClickListener { showTab(idx) }
            tabBar.addView(cell, Ui.lp(0, Ui.WRAP, 1f))
        }
        content.removeAllViews()
        val v = when (i) {
            0 -> searchView ?: buildSearch().also { searchView = it }
            1 -> buildFavorites()
            2 -> buildFollowed()
            else -> buildSettings()
        }
        (v.parent as? android.view.ViewGroup)?.removeView(v)
        content.addView(v)
    }

    private fun page(): Pair<ScrollView, LinearLayout> {
        val sv = ScrollView(this)
        sv.isFillViewport = true
        val col = Ui.col(this, 10)
        col.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 24))
        sv.addView(col)
        return sv to col
    }

    private fun header(title: String, action: Pair<String, () -> Unit>? = null): View {
        val r = Ui.row(this)
        r.addView(Ui.title(this, title, 22f), Ui.lp(0, Ui.WRAP, 1f))
        if (action != null) r.addView(Ui.chip(this, action.first, false, action.second))
        return r
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        currentFocus?.let { imm.hideSoftInputFromWindow(it.windowToken, 0) }
    }

    // ================================================================ SEARCH

    private fun countryNames(withAny: Boolean): List<String> =
        (if (withAny) listOf(L.t("any_country")) else emptyList()) + Federations.ALL.map { "${it.second} (${it.first})" }

    private fun countrySpinner(current: String, withAny: Boolean, onPick: (String) -> Unit): View {
        val names = countryNames(withAny)
        val idx = Federations.ALL.indexOfFirst { it.first == current }
        val sel = if (idx < 0) 0 else idx + if (withAny) 1 else 0
        return Ui.spinner(this, names, sel) { pos ->
            val code = if (withAny) (if (pos == 0) "-" else Federations.ALL[pos - 1].first) else Federations.ALL[pos].first
            onPick(code)
        }
    }

    private fun label(s: String) = Ui.text(this, s, 12.5f, Ui.MUTED)

    private fun buildSearch(): View {
        val (sv, col) = page()
        col.addView(header(L.t("tab_search")))

        // quick open by link / number
        val quick = Ui.row(this, 8)
        val ref = Ui.input(this, L.t("open_ref"))
        ref.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        quick.addView(ref, Ui.lp(0, Ui.WRAP, 1f))
        val go = {
            val s = ref.text.toString()
            val tnr = Cr.parseTournamentRef(s)
            if (tnr == null) toast(L.t("bad_ref"))
            else openTournament(if (s.trim().startsWith("http")) s.trim() else client.pageUrl(tnr))
        }
        ref.imeOptions = EditorInfo.IME_ACTION_GO
        ref.setOnEditorActionListener { _, _, _ -> go(); true }
        quick.addView(Ui.button(this, L.t("open"), false) { go() })
        col.addView(quick)

        val segRow = Ui.row(this, 8)
        val form = Ui.col(this, 10)
        val res = Ui.col(this, 10)
        results = res
        fun renderSegments() {
            segRow.removeAllViews()
            listOf("seg_tourn", "seg_players", "seg_clubs").forEachIndexed { i, k ->
                segRow.addView(Ui.chip(this, L.t(k), segment == i) {
                    segment = i; renderSegments(); buildForm(form); res.removeAllViews()
                })
            }
        }
        renderSegments()
        val hs = HorizontalScrollView(this); hs.isHorizontalScrollBarEnabled = false; hs.addView(segRow)
        col.addView(hs)
        col.addView(form)
        col.addView(res)
        buildForm(form)
        return sv
    }

    private fun buildForm(form: LinearLayout) {
        form.removeAllViews()
        when (segment) {
            0 -> tournamentForm(form)
            1 -> playerForm(form)
            else -> clubForm(form)
        }
    }

    private fun bind(e: EditText, set: (String) -> Unit): EditText {
        e.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { set(s?.toString() ?: "") }
        })
        return e
    }

    private fun tournamentForm(form: LinearLayout) {
        form.addView(bind(Ui.input(this, L.t("f_name"), tq.name)) { tq.name = it })
        form.addView(countrySpinner(tq.country, true) { tq.country = it; Store.setTCountry(this, it) })
        form.addView(bind(Ui.input(this, L.t("f_city"), tq.location)) { tq.location = it })
        form.addView(Ui.spinner(this, listOf(L.t("pe_any"), L.t("pe_now"), L.t("pe_7"), L.t("pe_30"), L.t("pe_365")), period) { period = it })
        val more = Ui.col(this, 10)
        fun fillMore() {
            more.removeAllViews()
            if (!moreOpen) return
            more.addView(bind(Ui.input(this, L.t("f_chief"), tq.chiefArbiter)) { tq.chiefArbiter = it })
            more.addView(bind(Ui.input(this, L.t("f_arbiter"), tq.arbiter)) { tq.arbiter = it })
            more.addView(bind(Ui.input(this, L.t("f_org"), tq.organizer)) { tq.organizer = it })
            more.addView(bind(Ui.input(this, L.t("f_dir"), tq.director)) { tq.director = it })
            more.addView(Ui.spinner(this, listOf(L.t("tc_any"), L.t("tc_std"), L.t("tc_rapid"), L.t("tc_blitz")), tq.timeControl) { tq.timeControl = it })
            val types = listOf(5 to "ty_all", 0 to "ty_swiss", 1 to "ty_rr", 2 to "ty_trr", 3 to "ty_tswiss")
            more.addView(Ui.spinner(this, types.map { L.t(it.second) }, types.indexOfFirst { it.first == tq.type }.coerceAtLeast(0)) { tq.type = types[it].first })
            more.addView(Ui.switchRow(this, L.t("f_finished"), tq.finishedOnly) { tq.finishedOnly = it })
            more.addView(bind(Ui.input(this, L.t("f_filter"), tq.localFilter)) { tq.localFilter = it })
        }
        val toggle = Ui.text(this, if (moreOpen) "▲ " + L.t("less") else "▼ " + L.t("more"), 14f, Ui.ACCENT, true)
        toggle.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4))
        toggle.setOnClickListener {
            moreOpen = !moreOpen
            toggle.text = if (moreOpen) "▲ " + L.t("less") else "▼ " + L.t("more")
            fillMore()
        }
        form.addView(toggle)
        form.addView(more)
        fillMore()
        form.addView(Ui.button(this, L.t("search")) { runTournamentSearch() })
    }

    private fun isoDaysAgo(days: Int): String {
        val c = Calendar.getInstance(); c.add(Calendar.DAY_OF_YEAR, -days)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time)
    }

    private fun runTournamentSearch() {
        hideKeyboard()
        tq.endFrom = when (period) { 1 -> isoDaysAgo(0); 2 -> isoDaysAgo(7); 3 -> isoDaysAgo(30); 4 -> isoDaysAgo(365); else -> "" }
        tq.endTo = ""
        tq.sort = if (period == 1) 3 else 1
        if (tq.isEmpty()) { toast(L.t("need_one")); return }
        val q = tq.copy()
        loading()
        async({ client.searchTournaments(q) }) { hits, err ->
            if (err != null || hits == null) { showError(err) { runTournamentSearch() }; return@async }
            showTournamentHits(hits, 100)
        }
    }

    private fun loading() {
        val r = results ?: return
        r.removeAllViews()
        val t = Ui.text(this, L.t("loading"), 14f, Ui.MUTED)
        t.setPadding(0, Ui.dp(this, 10), 0, 0)
        r.addView(t)
    }

    private fun showError(e: Throwable?, retry: () -> Unit) {
        val r = results ?: return
        r.removeAllViews()
        r.addView(Ui.text(this, errText(e), 14f, Ui.RED))
        r.addView(Ui.button(this, L.t("retry"), false) { retry() })
    }

    private fun showTournamentHits(hits: List<TournamentHit>, limit: Int) {
        val r = results ?: return
        r.removeAllViews()
        if (hits.isEmpty()) { r.addView(Ui.text(this, L.t("nothing"), 14f, Ui.MUTED)); return }
        r.addView(Ui.text(this, if (hits.size >= limit) L.f("found_cut", hits.size) else L.f("found", hits.size), 13f, Ui.MUTED))
        for (h in hits) r.addView(tournamentCard(h))
    }

    private fun tournamentCard(h: TournamentHit): View {
        val card = Ui.card(this, 12)
        card.addView(Ui.text(this, h.name, 15.5f, Ui.TEXT, true))
        val dates = if (h.from.isNotBlank() || h.to.isNotBlank()) "${h.from} – ${h.to}" else ""
        val l2 = listOf(h.fed, dates, h.location).filter { it.isNotBlank() }.joinToString(" · ")
        if (l2.isNotBlank()) card.addView(Ui.text(this, l2, 13f, Ui.MUTED))
        val l3 = listOfNotNull(h.rounds.takeIf { it.isNotBlank() }?.let { L.f("rounds_n", it) },
            h.players.takeIf { it.isNotBlank() }?.let { L.f("players_n", it) }, h.timeControl.takeIf { it.isNotBlank() }?.take(40)).joinToString(" · ")
        if (l3.isNotBlank()) card.addView(Ui.text(this, l3, 12.5f, Ui.DIM))
        val people = listOfNotNull(
            h.chiefArbiter.takeIf { it.isNotBlank() }?.let { L.t("f_chief") + ": " + it },
            h.organizer.takeIf { it.isNotBlank() }?.let { L.t("f_org") + ": " + it }).joinToString("\n")
        if (people.isNotBlank()) card.addView(Ui.text(this, people, 12.5f, Ui.DIM))
        Ui.clickable(card, this)
        card.setOnClickListener { openTournament(client.pageUrl(h.tnr)) }
        return card
    }

    // ---------------------------------------------------------------- players

    private fun playerForm(form: LinearLayout) {
        form.addView(bind(Ui.input(this, L.t("p_last"), pq.lastName)) { pq.lastName = it })
        form.addView(Ui.text(this, L.t("p_last_hint"), 12f, Ui.DIM))
        form.addView(bind(Ui.input(this, L.t("p_first"), pq.firstName)) { pq.firstName = it })
        form.addView(bind(Ui.input(this, L.t("p_fide"), pq.fideId, numeric = true)) { pq.fideId = it })
        form.addView(countrySpinner(pq.country.ifBlank { "-" }, true) { pq.country = if (it == "-") "" else it })
        form.addView(bind(Ui.input(this, L.t("p_club"), pq.club)) { pq.club = it })
        form.addView(Ui.button(this, L.t("search")) { runPlayerSearch() })
    }

    /** Surname spellings typed as "Абдумалик, Abdumalik" (comma, semicolon or slash). */
    private fun surnameVariants(s: String): List<String> =
        s.split(',', ';', '/').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(6)

    private fun runPlayerSearch() {
        hideKeyboard()
        val variants = surnameVariants(pq.lastName)
        if (variants.isEmpty() && pq.fideId.isBlank() && pq.country.isBlank()) { toast(L.t("p_need")); return }
        val q = pq.copy()
        loading()
        async({
            if (variants.size <= 1) client.searchPlayers(q.copy(lastName = variants.firstOrNull() ?: ""))
            else variants.flatMap { v -> client.searchPlayers(q.copy(lastName = v)) }
                .distinctBy { it.playerUrl ?: (it.name + "|" + it.tournament + "|" + it.endDate) }
        }) { hits, err ->
            if (err != null || hits == null) { showError(err) { runPlayerSearch() }; return@async }
            showPlayerHits(hits)
        }
    }

    private fun showPlayerHits(hits: List<PlayerHit>) {
        val r = results ?: return
        r.removeAllViews()
        if (hits.isEmpty()) { r.addView(Ui.text(this, L.t("nothing"), 14f, Ui.MUTED)); return }
        val groups = LinkedHashMap<String, MutableList<PlayerHit>>()
        for (h in hits) groups.getOrPut(h.personKey) { ArrayList() }.add(h)
        r.addView(Ui.text(this, L.f("found", groups.size) + " · " + L.f("tournaments_n", hits.size), 13f, Ui.MUTED))
        for ((_, list) in groups) {
            val first = list.first()
            val card = Ui.card(this, 12)
            card.addView(Ui.text(this, first.name, 15.5f, Ui.TEXT, true))
            val meta = listOf(first.fed, if (first.fideId.isNotBlank() && first.fideId != "0") "FIDE " + first.fideId else "",
                list.map { it.club }.firstOrNull { it.isNotBlank() } ?: "").filter { it.isNotBlank() }.joinToString(" · ")
            if (meta.isNotBlank()) card.addView(Ui.text(this, meta, 13f, Ui.MUTED))
            val box = Ui.col(this, 2)
            fun fill(n: Int) {
                box.removeAllViews()
                for (h in list.take(n)) box.addView(playerTournamentLine(h))
                if (list.size > n) {
                    val more = Ui.text(this, "＋ ${list.size - n}", 13.5f, Ui.ACCENT, true)
                    more.setPadding(0, Ui.dp(this, 6), 0, 0)
                    more.setOnClickListener { fill(list.size) }
                    box.addView(more)
                }
            }
            fill(4)
            card.addView(box)
            r.addView(card)
        }
    }

    private fun playerTournamentLine(h: PlayerHit): View {
        val line = Ui.col(this)
        line.setPadding(Ui.dp(this, 8), Ui.dp(this, 7), Ui.dp(this, 8), Ui.dp(this, 7))
        line.addView(Ui.text(this, h.tournament, 14f, Ui.BLUE))
        val sub = listOf(h.endDate, if (h.rank.isNotBlank() && h.rank != "-") L.t("rank") + " " + h.rank + (if (h.players.isNotBlank()) "/" + h.players else "") else "",
            h.club).filter { it.isNotBlank() }.joinToString(" · ")
        if (sub.isNotBlank()) line.addView(Ui.text(this, sub, 12.5f, Ui.DIM))
        Ui.clickable(line, this, Ui.SURFACE2, 10f)
        line.setOnClickListener {
            val u = h.playerUrl ?: h.tnr?.let { client.pageUrl(it) }
            if (u != null) openTournament(u)
        }
        return line
    }

    // ---------------------------------------------------------------- clubs

    private fun clubForm(form: LinearLayout) {
        val modes = Ui.row(this, 8)
        fun renderModes() {
            modes.removeAllViews()
            listOf("club_mode_players", "club_mode_tourn").forEachIndexed { i, k ->
                modes.addView(Ui.chip(this, L.t(k), clubMode == i) { clubMode = i; renderModes(); results?.removeAllViews() })
            }
        }
        renderModes()
        form.addView(modes)
        form.addView(bind(Ui.input(this, L.t("p_club"), club)) { club = it })
        form.addView(countrySpinner(Store.country(this), true) { Store.setCountry(this, it) })
        form.addView(Ui.text(this, L.t("club_hint"), 12.5f, Ui.DIM))
        form.addView(Ui.button(this, L.t("search")) { runClubSearch() })
    }

    private fun runClubSearch() {
        hideKeyboard()
        val name = club.trim()
        val country = Store.country(this)
        if (name.isEmpty()) { toast(L.t("club_need")); return }
        if (clubMode == 0) {
            if (country == "-") { toast(L.t("club_country_need")); return }
            loading()
            async({ client.searchPlayers(PlayerQuery(club = name, country = country), "1000") }) { hits, err ->
                if (err != null || hits == null) { showError(err) { runClubSearch() }; return@async }
                showClubPlayers(hits)
            }
        } else {
            loading()
            async({
                val byOrg = client.searchTournaments(TournamentQuery(organizer = name, country = country))
                val byName = client.searchTournaments(TournamentQuery(name = name, country = country))
                (byOrg + byName).distinctBy { it.tnr }
            }) { hits, err ->
                if (err != null || hits == null) { showError(err) { runClubSearch() }; return@async }
                showTournamentHits(hits, 200)
            }
        }
    }

    private fun showClubPlayers(hits: List<PlayerHit>) {
        val r = results ?: return
        r.removeAllViews()
        if (hits.isEmpty()) { r.addView(Ui.text(this, L.t("nothing"), 14f, Ui.MUTED)); return }
        val byT = LinkedHashMap<Long, MutableList<PlayerHit>>()
        for (h in hits.sortedByDescending { it.endDate }) h.tnr?.let { byT.getOrPut(it) { ArrayList() }.add(h) }
        val people = hits.map { it.personKey }.toSet().size
        r.addView(Ui.text(this, L.f("found", people) + " · " + L.f("tournaments_n", byT.size), 13f, Ui.MUTED))
        for ((tnr, list) in byT) {
            val card = Ui.card(this, 12)
            val head = Ui.col(this)
            head.addView(Ui.text(this, list.first().tournament, 15f, Ui.BLUE, true))
            head.addView(Ui.text(this, listOf(list.first().endDate, list.first().fed).filter { it.isNotBlank() }.joinToString(" · "), 12.5f, Ui.DIM))
            head.setOnClickListener { openTournament(client.pageUrl(tnr)) }
            card.addView(head)
            for (h in list.sortedBy { it.rank.toIntOrNull() ?: 9999 }) {
                val t = Ui.text(this, "• " + h.name + (if (h.rank.isNotBlank() && h.rank != "-") "  —  " + L.t("rank") + " " + h.rank else ""), 13.5f, Ui.TEXT)
                t.setPadding(Ui.dp(this, 4), Ui.dp(this, 5), 0, Ui.dp(this, 5))
                t.setOnClickListener { h.playerUrl?.let { openTournament(it) } }
                card.addView(t)
            }
            r.addView(card)
        }
    }

    // ================================================================ FAVORITES

    private fun buildFavorites(): View {
        val (sv, col) = page()
        val favs = Store.favorites(this)
        col.addView(header(L.t("tab_fav"), if (favs.isEmpty()) null else ("⟳ " + L.t("refresh")) to { refreshFavorites() }))
        if (favs.isEmpty()) { col.addView(Ui.text(this, L.t("fav_empty"), 14f, Ui.MUTED)); return sv }
        for (f in favs) {
            val card = Ui.card(this, 12)
            val top = Ui.row(this, 8)
            val name = Ui.text(this, f.name, 15.5f, Ui.TEXT, true)
            top.addView(name, Ui.lp(0, Ui.WRAP, 1f))
            val bell = Ui.text(this, if (f.notify) "🔔" else "🔕", 18f)
            bell.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0)
            bell.setOnClickListener {
                Store.updateFav(this, f.tnr) { it.notify = !it.notify }
                askNotificationPermission(); showTab(1)
            }
            top.addView(bell)
            val del = Ui.text(this, "✕", 17f, Ui.MUTED)
            del.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 2), 0)
            del.setOnClickListener { Store.saveFavorites(this, Store.favorites(this).filter { it.tnr != f.tnr }); showTab(1) }
            top.addView(del)
            card.addView(top)
            val status = buildString {
                if (f.lastRound > 0) append(L.f("round", f.lastRound)).append(if (f.total > 0) "/${f.total}" else "")
                if (f.info.isNotBlank()) { if (isNotEmpty()) append(" · "); append(f.info) }
            }
            if (status.isNotBlank()) card.addView(Ui.text(this, status, 13f, Ui.MUTED))
            nextRoundLine(f.tnr)?.let { card.addView(it) }
            Ui.clickable(card, this)
            card.setOnClickListener { openTournament(client.pageUrl(f.tnr, 0)) }
            col.addView(card)
        }
        return sv
    }

    /** "Next: round 5 · Sat 27.12 · 10:00" from the cached playing schedule. */
    private fun nextRoundLine(tnr: Long): View? {
        val r = Monitor.nextRound(this, tnr) ?: return null
        val day = try {
            val d = java.time.LocalDate.parse(r.date)
            java.time.format.DateTimeFormatter.ofPattern("EEE dd.MM", Locale(if (L.lang == "kk") "kk" else L.lang)).format(d)
        } catch (e: Exception) { r.date }
        return Ui.text(this, L.f("next_round", r.round, listOf(day, r.time).filter { it.isNotBlank() }.joinToString(" · ")), 12.5f, Ui.ACCENT)
    }

    private fun refreshFavorites() {
        toast(L.t("loading"))
        async({ Monitor.check(applicationContext, notify = true) }) { n, err ->
            if (err != null) toast(errText(err)) else toast(L.f("s_check_done", n ?: 0))
            if (tab == 1 || tab == 2) showTab(tab)
        }
    }

    // ================================================================ FOLLOWED PLAYERS

    private fun buildFollowed(): View {
        val (sv, col) = page()
        val list = Store.followed(this)
        col.addView(header(L.t("tab_players"), if (list.isEmpty()) null else ("⟳ " + L.t("refresh")) to { refreshFavorites() }))
        if (list.isEmpty()) { col.addView(Ui.text(this, L.t("follow_empty"), 14f, Ui.MUTED)); return sv }
        for (p in list) {
            val card = Ui.card(this, 12)
            val top = Ui.row(this, 8)
            top.addView(Ui.text(this, p.name, 15.5f, Ui.TEXT, true), Ui.lp(0, Ui.WRAP, 1f))
            val del = Ui.text(this, "✕", 17f, Ui.MUTED)
            del.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 2), 0)
            del.setOnClickListener { Store.saveFollowed(this, Store.followed(this).filter { it.key != p.key }); showTab(2) }
            top.addView(del)
            card.addView(top)
            card.addView(Ui.text(this, p.tournament, 13f, Ui.BLUE))
            nextRoundLine(p.tnr)?.let { card.addView(it) }
            val last = p.games.keys.maxOrNull()
            if (last != null) {
                val g = p.games[last]!!
                val r = Ui.row(this, 8)
                r.addView(Ui.text(this, L.f("round", last), 13f, Ui.MUTED))
                if (g.color != 0) r.addView(Ui.colorDot(this, g.color))
                r.addView(Ui.text(this, g.opp.ifBlank { L.t("bye") }, 13f, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1f))
                r.addView(Ui.text(this, g.res, 14f, Ui.resultColor(g.res), true))
                card.addView(r)
            }
            Ui.clickable(card, this)
            card.setOnClickListener { openTournament(client.pageUrl(p.tnr, 9, snr = p.snr)) }
            col.addView(card)
        }
        return sv
    }

    // ================================================================ SETTINGS

    private fun buildSettings(): View {
        val (sv, col) = page()
        col.addView(header(L.t("tab_settings")))

        val langCard = Ui.card(this)
        langCard.addView(Ui.text(this, L.t("s_lang"), 13f, Ui.MUTED))
        val lr = Ui.row(this, 8); lr.setPadding(0, Ui.dp(this, 8), 0, 0)
        for ((code, key) in listOf("en" to "lang_en", "ru" to "lang_ru", "kk" to "lang_kk")) {
            lr.addView(Ui.chip(this, L.t(key), L.lang == code) {
                Store.setLang(this, code); L.lang = code
                searchView = null; recreate()
            })
        }
        langCard.addView(lr)
        col.addView(langCard)

        val nCard = Ui.card(this)
        nCard.addView(Ui.switchRow(this, L.t("s_bg"), Store.bg(this)) { Store.setBg(this, it); Monitor.schedule(this); if (it) askNotificationPermission() })
        nCard.addView(Ui.text(this, L.t("s_bg_hint"), 12.5f, Ui.DIM))
        nCard.addView(Ui.text(this, L.t("notif_disclaimer"), 12f, Ui.AMBER))
        nCard.addView(Ui.divider(this).also { (it.layoutParams as LinearLayout.LayoutParams).setMargins(0, Ui.dp(this, 10), 0, Ui.dp(this, 6)) })
        val intervals = listOf(60, 120, 240, 360)
        val ir = Ui.row(this, 10)
        ir.addView(Ui.text(this, L.t("s_interval"), 15f), Ui.lp(0, Ui.WRAP, 1f))
        ir.addView(Ui.spinner(this, intervals.map { L.f("min", it) }, intervals.indexOf(Store.interval(this)).coerceAtLeast(0)) {
            if (Store.interval(this) != intervals[it]) { Store.setInterval(this, intervals[it]); Monitor.schedule(this) }
        })
        nCard.addView(ir)
        nCard.addView(Ui.switchRow(this, L.t("s_n_pair"), Store.nPairings(this)) { Store.setNPairings(this, it) })
        nCard.addView(Ui.switchRow(this, L.t("s_n_res"), Store.nResults(this)) { Store.setNResults(this, it) })
        val lastT = Ui.text(this, lastCheckText(), 12.5f, Ui.DIM)
        nCard.addView(lastT)
        val btn = Ui.button(this, L.t("s_check"), false) {}
        btn.setOnClickListener {
            lastT.text = L.t("s_checking")
            askNotificationPermission()
            async({ Monitor.check(applicationContext, notify = true) }) { n, err ->
                lastT.text = if (err != null) errText(err) else L.f("s_check_done", n ?: 0) + "\n" + lastCheckText()
            }
        }
        val bl = Ui.lp(Ui.MATCH, Ui.WRAP); bl.topMargin = Ui.dp(this, 10)
        nCard.addView(btn, bl)
        col.addView(nCard)

        col.addView(updateCard())

        val about = Ui.card(this)
        about.addView(Ui.text(this, L.t("about_title"), 13f, Ui.MUTED))
        about.addView(Ui.text(this, "ChessPing $VERSION", 16f, Ui.TEXT, true))
        about.addView(Ui.text(this, L.t("about_desc"), 13f, Ui.TEXT))
        fun line(label: String, value: String, action: (() -> Unit)?) {
            val r = Ui.col(this)
            r.setPadding(0, Ui.dp(this, 8), 0, 0)
            r.addView(Ui.text(this, label, 12f, Ui.MUTED))
            val v = Ui.text(this, value, 14f, if (action != null) Ui.BLUE else Ui.TEXT)
            if (action != null) v.setOnClickListener { action() }
            r.addView(v)
            about.addView(r)
        }
        line(L.t("author"), AUTHOR, null)
        line(L.t("email"), EMAIL) {
            try {
                startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:$EMAIL"))
                    .putExtra(android.content.Intent.EXTRA_SUBJECT, "ChessPing $VERSION"))
            } catch (e: Exception) { toast(EMAIL) }
        }
        line(L.t("repo"), REPO) { openBrowser(REPO) }
        line(L.t("license"), L.t("license_text"), null)
        about.addView(Ui.text(this, L.t("notif_disclaimer"), 12f, Ui.DIM))
        val lic = Ui.text(this, "PolyForm Noncommercial 1.0.0 ↗", 13f, Ui.BLUE)
        lic.setOnClickListener { openBrowser("https://polyformproject.org/licenses/noncommercial/1.0.0") }
        about.addView(lic)
        about.addView(Ui.divider(this).also { (it.layoutParams as LinearLayout.LayoutParams).setMargins(0, Ui.dp(this, 12), 0, Ui.dp(this, 8)) })
        about.addView(Ui.text(this, L.t("s_about"), 12.5f, Ui.DIM))
        about.addView(Ui.text(this, L.t("third_party"), 12f, Ui.DIM))
        col.addView(about)
        return sv
    }

    private fun updateCard(): View {
        val card = Ui.card(this)
        val newer = Updates.known(this)
        val status = Ui.text(this, if (newer != null) L.f("upd_title", newer.version) else L.f("upd_current", VERSION), 14f, if (newer != null) Ui.AMBER else Ui.TEXT, newer != null)
        card.addView(status)
        val row = Ui.row(this, 10); row.setPadding(0, Ui.dp(this, 8), 0, 0)
        if (newer != null) {
            row.addView(Ui.button(this, L.t("upd_download")) { openBrowser(newer.apk) })
            row.addView(Ui.button(this, L.t("upd_page"), false) { openBrowser(newer.page) })
        } else {
            row.addView(Ui.button(this, L.t("upd_check"), false) {
                status.text = L.t("s_checking")
                async({ Updates.check(applicationContext, client, force = true) }) { l, err ->
                    when {
                        err is Updates.Unavailable -> status.text = L.t("upd_unavailable")
                        err != null -> status.text = errText(err)
                        l != null -> showTab(3)
                        else -> status.text = L.f("upd_current", VERSION)
                    }
                }
            })
        }
        card.addView(row)
        card.addView(Ui.text(this, L.t("upd_hint"), 12f, Ui.DIM))
        return card
    }

    private fun lastCheckText(): String {
        val t = Store.lastCheck(this)
        val s = if (t == 0L) L.t("s_never") else SimpleDateFormat("dd.MM HH:mm", Locale.US).format(Date(t))
        return L.f("s_last", s)
    }

    fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
        }
    }
}

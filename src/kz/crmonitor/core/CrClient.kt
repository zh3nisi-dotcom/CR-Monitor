package kz.crmonitor.core

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** HTTP access to chess-results.com. Blocking: call from a background thread. */
class CrClient(private val userAgent: String = "Mozilla/5.0 (Linux; Android) ChessPing/1.0") {
    private val cookies = LinkedHashMap<String, String>()
    @Volatile private var lastRequest = 0L
    /** Minimum gap between requests, to stay polite to the server. */
    var minGapMs = 350L

    class Response(val url: String, val body: String)

    @Synchronized
    private fun pace() {
        val wait = minGapMs - (System.currentTimeMillis() - lastRequest)
        if (wait > 0) Thread.sleep(wait)
        lastRequest = System.currentTimeMillis()
    }

    private fun storeCookies(c: HttpURLConnection) {
        val headers = c.headerFields ?: return
        for ((k, v) in headers) {
            if (k == null || !k.equals("Set-Cookie", true)) continue
            for (line in v) {
                val pair = line.substringBefore(';')
                val name = pair.substringBefore('=').trim()
                if (name.isNotEmpty()) synchronized(cookies) { cookies[name] = pair.substringAfter('=', "").trim() }
            }
        }
    }

    private fun cookieHeader(): String = synchronized(cookies) { cookies.entries.joinToString("; ") { it.key + "=" + it.value } }

    fun request(url0: String, form: Map<String, String>? = null): Response {
        var url = url0
        var body: ByteArray? = form?.let { encode(it).toByteArray(Charsets.UTF_8) }
        var hops = 0
        while (true) {
            pace()
            val c = URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 20000
            c.readTimeout = 30000
            c.setRequestProperty("User-Agent", userAgent)
            c.setRequestProperty("Accept", "text/html,application/xhtml+xml")
            c.setRequestProperty("Accept-Language", "en")
            val ck = cookieHeader()
            if (ck.isNotEmpty()) c.setRequestProperty("Cookie", ck)
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                c.setRequestProperty("Referer", url)
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            storeCookies(c)
            if (code in 300..399) {
                val loc = c.getHeaderField("Location") ?: throw IOException("Redirect without location")
                c.disconnect()
                url = Cr.absolute(loc, url)
                if (code != 307 && code != 308) body = null
                if (++hops > 6) throw IOException("Too many redirects")
                continue
            }
            val stream = if (code >= 400) c.errorStream else c.inputStream
            val bytes = stream?.use { s ->
                val bo = ByteArrayOutputStream()
                val buf = ByteArray(16384)
                while (true) { val r = s.read(buf); if (r < 0) break; bo.write(buf, 0, r) }
                bo.toByteArray()
            } ?: ByteArray(0)
            c.disconnect()
            if (code >= 400) throw IOException("HTTP $code")
            return Response(url, String(bytes, Charsets.UTF_8))
        }
    }

    private fun encode(m: Map<String, String>): String =
        m.entries.joinToString("&") { URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8") }

    // ------------------------------------------------------------- tournaments

    fun pageUrl(tnr: Long, art: Int? = null, rd: Int? = null, snr: Int? = null, extra: String = ""): String {
        val sb = StringBuilder(Cr.BASE).append("tnr").append(tnr).append(".aspx?lan=1")
        if (art != null) sb.append("&art=").append(art)
        if (rd != null) sb.append("&rd=").append(rd)
        if (snr != null) sb.append("&snr=").append(snr)
        if (extra.isNotEmpty()) sb.append('&').append(extra.trimStart('&'))
        return sb.toString()
    }

    /** Make sure we ask for English labels (parsing relies on them) and keep the rest of the link. */
    fun normalize(url: String): String {
        val u = url.trim().replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
        val q = u.substringAfter('?', "")
        val parts = q.split('&').filter { it.isNotEmpty() && !it.startsWith("lan=", true) && !it.startsWith("SNode=", true) }
        val path = u.substringBefore('?')
        return path + "?lan=1" + (if (parts.isEmpty()) "" else "&" + parts.joinToString("&"))
    }

    /** Load a tournament page; when the site hides the navigation for older events, press its "show details" button. */
    fun page(url: String): CrPage {
        val r = request(normalize(url))
        var page = Cr.parsePage(r.body, r.url)
        if (page.detailsHidden) {
            val form = Cr.parseForm(r.body, r.url)
            val btn = Cr.submitButton(form, "details")
            if (btn != null) {
                form.fields[btn.first] = btn.second
                val r2 = request(form.action, form.fields)
                val p2 = Cr.parsePage(r2.body, r.url)
                if (!p2.notFound) page = p2
            }
        }
        return page
    }

    fun searchTournaments(q: TournamentQuery): List<TournamentHit> {
        val r = request(Cr.BASE + "TurnierSuche.aspx?lan=1")
        val form = Cr.parseForm(r.body, r.url)
        val f = form.fields
        f["ctl00\$P1\$txt_tnr"] = q.tnr
        f["ctl00\$P1\$txt_bez"] = q.name
        f["ctl00\$P1\$txt_veranstalter"] = q.organizer
        f["ctl00\$P1\$txt_leiter"] = q.director
        f["ctl00\$P1\$txt_Hauptschiedsrichter"] = q.chiefArbiter
        f["ctl00\$P1\$txt_Schiedsrichter"] = q.arbiter
        f["ctl00\$P1\$txt_ort"] = q.location
        f["ctl00\$P1\$txt_von_tag"] = q.endFrom
        f["ctl00\$P1\$txt_bis_tag"] = q.endTo
        f["ctl00\$P1\$combo_art"] = q.type.toString()
        f["ctl00\$P1\$combo_sort"] = q.sort.toString()
        f["ctl00\$P1\$combo_land"] = q.country.ifBlank { "-" }
        f["ctl00\$P1\$combo_bedenkzeit"] = q.timeControl.toString()
        f["ctl00\$P1\$combo_anzahl_zeilen"] = q.maxLinesIndex.toString()
        if (q.finishedOnly) f["ctl00\$P1\$cbox_zuEnde"] = "on" else f.remove("ctl00\$P1\$cbox_zuEnde")
        val btn = Cr.submitButton(form, "cb_suchen", "Search") ?: ("ctl00\$P1\$cb_suchen" to "Search")
        f[btn.first] = btn.second
        var hits: List<TournamentHit> = emptyList()
        for (attempt in 1..2) {
            val res = request(form.action, f)
            hits = Cr.parseTournamentSearch(res.body, res.url)
            if (hits.isNotEmpty() || res.body.contains("TurnierSuche", true)) break
        }
        return if (q.localFilter.isBlank()) hits else hits.filter { it.matches(q.localFilter) }
    }

    // ------------------------------------------------------------- players

    fun searchPlayers(q: PlayerQuery, maxLines: String = "250"): List<PlayerHit> {
        val r = request(Cr.BASE + "SpielerSuche.aspx?lan=1")
        val form = Cr.parseForm(r.body, r.url)
        val inputs = form.textInputs
        fun byName(vararg keys: String, not: Array<String> = emptyArray()): El? = inputs.firstOrNull { e ->
            val n = (e.attr("name") + " " + e.attr("id")).lowercase()
            keys.any { n.contains(it) } && not.none { n.contains(it) }
        }
        val last = byName("nachname", "lastname", "familienname") ?: byName("name", not = arrayOf("vorname", "first", "verein", "club")) ?: inputs.getOrNull(0)
        val first = byName("vorname", "firstname") ?: inputs.getOrNull(1)
        val club = byName("verein", "club") ?: inputs.getOrNull(2)
        val fide = byName("fide") ?: inputs.getOrNull(4)
        val country = byName("land", "fed", "nation", "country", not = arrayOf("turnier", "tournament", "tnr")) ?: inputs.getOrNull(5)
        fun set(e: El?, v: String) { if (e != null) form.fields[e.attr("name")] = v }
        set(last, q.lastName); set(first, q.firstName); set(club, q.club); set(fide, q.fideId); set(country, q.country.uppercase())
        Cr.selectByOptionText(form, maxLines, setOf("250", "500", "1000"))
        val btn = Cr.submitButton(form, "Search", "such")
        if (btn != null) form.fields[btn.first] = btn.second
        val res = request(form.action, form.fields)
        return Cr.parsePlayerSearch(res.body, res.url)
    }
}

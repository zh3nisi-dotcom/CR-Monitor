package kz.crmonitor.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class Fav(var tnr: Long, var name: String, var notify: Boolean, var lastRound: Int, var total: Int, var info: String) {
    fun json(): JSONObject = JSONObject().put("tnr", tnr).put("name", name).put("notify", notify)
        .put("lastRound", lastRound).put("total", total).put("info", info)
    companion object {
        fun of(o: JSONObject) = Fav(o.optLong("tnr"), o.optString("name"), o.optBoolean("notify", true),
            o.optInt("lastRound", -1), o.optInt("total", 0), o.optString("info"))
    }
}

/** A game of a followed player as last seen: opponent, result text, colour (0/1/2). */
class SeenGame(val opp: String, val res: String, val color: Int)

class Followed(var tnr: Long, var snr: Int, var name: String, var tournament: String,
               var games: MutableMap<Int, SeenGame>, var done: Boolean, var initialized: Boolean) {
    val key get() = "$tnr:$snr"
    fun json(): JSONObject {
        val g = JSONObject()
        for ((rd, s) in games) g.put(rd.toString(), JSONObject().put("o", s.opp).put("r", s.res).put("c", s.color))
        return JSONObject().put("tnr", tnr).put("snr", snr).put("name", name).put("tournament", tournament)
            .put("games", g).put("done", done).put("init", initialized)
    }
    companion object {
        fun of(o: JSONObject): Followed {
            val m = HashMap<Int, SeenGame>()
            val g = o.optJSONObject("games")
            if (g != null) for (k in g.keys()) {
                val v = g.getJSONObject(k)
                k.toIntOrNull()?.let { m[it] = SeenGame(v.optString("o"), v.optString("r"), v.optInt("c")) }
            }
            return Followed(o.optLong("tnr"), o.optInt("snr"), o.optString("name"), o.optString("tournament"),
                m, o.optBoolean("done"), o.optBoolean("init", m.isNotEmpty()))
        }
    }
}

object Store {
    private fun p(c: Context): SharedPreferences = c.getSharedPreferences("crm", Context.MODE_PRIVATE)
    private val lock = Any()

    // ---------------- settings
    fun lang(c: Context) = p(c).getString("lang", "en") ?: "en"
    fun setLang(c: Context, v: String) = p(c).edit().putString("lang", v).apply()
    fun bg(c: Context) = p(c).getBoolean("bg", true)
    fun setBg(c: Context, v: Boolean) = p(c).edit().putBoolean("bg", v).apply()
    /** Minutes between background checks; at least 60 to keep the load on chess-results.com low. */
    fun interval(c: Context) = p(c).getInt("interval", 60).coerceAtLeast(60)
    fun setInterval(c: Context, v: Int) = p(c).edit().putInt("interval", v).apply()
    fun nPairings(c: Context) = p(c).getBoolean("nPair", true)
    fun setNPairings(c: Context, v: Boolean) = p(c).edit().putBoolean("nPair", v).apply()
    fun nResults(c: Context) = p(c).getBoolean("nRes", true)
    fun setNResults(c: Context, v: Boolean) = p(c).edit().putBoolean("nRes", v).apply()
    fun lastCheck(c: Context) = p(c).getLong("lastCheck", 0)
    fun setLastCheck(c: Context, v: Long) = p(c).edit().putLong("lastCheck", v).apply()
    fun country(c: Context) = p(c).getString("country", "KAZ") ?: "KAZ"
    fun setCountry(c: Context, v: String) = p(c).edit().putString("country", v).apply()
    fun tCountry(c: Context) = p(c).getString("tCountry", "-") ?: "-"
    fun setTCountry(c: Context, v: String) = p(c).edit().putString("tCountry", v).apply()
    fun latestVersion(c: Context): String? = p(c).getString("latestVer", null)
    fun latestApk(c: Context): String? = p(c).getString("latestApk", null)
    fun setLatest(c: Context, v: String, apk: String) = p(c).edit().putString("latestVer", v).putString("latestApk", apk).apply()
    fun lastUpdateCheck(c: Context) = p(c).getLong("lastUpd", 0)
    fun setLastUpdateCheck(c: Context, v: Long) = p(c).edit().putLong("lastUpd", v).apply()
    fun notifiedVersion(c: Context): String? = p(c).getString("notifiedVer", null)
    fun setNotifiedVersion(c: Context, v: String) = p(c).edit().putString("notifiedVer", v).apply()
    fun compact(c: Context) = p(c).getBoolean("compact", false)
    fun setCompact(c: Context, v: Boolean) = p(c).edit().putBoolean("compact", v).apply()
    fun notifAsked(c: Context) = p(c).getBoolean("notifAsked", false)
    fun setNotifAsked(c: Context) = p(c).edit().putBoolean("notifAsked", true).apply()
    fun nextNotifId(c: Context): Int = synchronized(lock) {
        val n = p(c).getInt("nid", 100) + 1
        p(c).edit().putInt("nid", if (n > 100000) 100 else n).apply(); n
    }

    // ---------------- playing schedules (cache per tournament)
    class Sched(val rounds: List<kz.crmonitor.core.ScheduledRound>, val undated: Boolean, val at: Long)

    fun schedule(c: Context, tnr: Long): Sched? = synchronized(lock) {
        val o = JSONObject(p(c).getString("sched", "{}")).optJSONObject(tnr.toString()) ?: return null
        val a = o.optJSONArray("r") ?: JSONArray()
        val rounds = (0 until a.length()).map { val x = a.getJSONArray(it); kz.crmonitor.core.ScheduledRound(x.getInt(0), x.getString(1), x.optString(2)) }
        Sched(rounds, o.optBoolean("u"), o.optLong("at"))
    }

    fun setSchedule(c: Context, tnr: Long, s: Sched, keep: Set<Long>) = synchronized(lock) {
        val all = JSONObject(p(c).getString("sched", "{}"))
        val out = JSONObject()
        for (k in all.keys()) if (k.toLongOrNull() in keep) out.put(k, all.get(k))
        val a = JSONArray(); s.rounds.forEach { a.put(JSONArray().put(it.round).put(it.date).put(it.time)) }
        out.put(tnr.toString(), JSONObject().put("r", a).put("u", s.undated).put("at", s.at))
        p(c).edit().putString("sched", out.toString()).apply()
    }

    // ---------------- favorites
    fun favorites(c: Context): MutableList<Fav> = synchronized(lock) {
        val a = JSONArray(p(c).getString("favs", "[]"))
        (0 until a.length()).map { Fav.of(a.getJSONObject(it)) }.toMutableList()
    }
    fun saveFavorites(c: Context, l: List<Fav>) = synchronized(lock) {
        val a = JSONArray(); l.forEach { a.put(it.json()) }
        p(c).edit().putString("favs", a.toString()).apply()
    }
    fun isFav(c: Context, tnr: Long) = favorites(c).any { it.tnr == tnr }
    fun updateFav(c: Context, tnr: Long, f: (Fav) -> Unit) = synchronized(lock) {
        val l = favorites(c); l.firstOrNull { it.tnr == tnr }?.let { f(it); saveFavorites(c, l) }
    }

    // ---------------- followed players
    fun followed(c: Context): MutableList<Followed> = synchronized(lock) {
        val a = JSONArray(p(c).getString("follow", "[]"))
        (0 until a.length()).map { Followed.of(a.getJSONObject(it)) }.toMutableList()
    }
    fun saveFollowed(c: Context, l: List<Followed>) = synchronized(lock) {
        val a = JSONArray(); l.forEach { a.put(it.json()) }
        p(c).edit().putString("follow", a.toString()).apply()
    }
    fun isFollowed(c: Context, tnr: Long, snr: Int) = followed(c).any { it.tnr == tnr && it.snr == snr }
    fun followedSnrs(c: Context, tnr: Long): Set<Int> = followed(c).filter { it.tnr == tnr }.map { it.snr }.toSet()
}

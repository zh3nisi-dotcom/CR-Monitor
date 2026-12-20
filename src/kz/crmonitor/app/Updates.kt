package kz.crmonitor.app

import android.content.Context
import kz.crmonitor.core.CrClient
import org.json.JSONObject

/** New-version check against version.json in the GitHub repository (at most once a day). */
object Updates {
    const val VERSION_URL = "https://raw.githubusercontent.com/zh3nisi-dotcom/cr-monitor/main/version.json"
    private const val DAY = 24 * 3600_000L

    class Latest(val version: String, val apk: String, val page: String)

    /** The version file can't be read: the repository is private or the file is missing (HTTP 404). */
    class Unavailable : Exception("updates unavailable")

    /** Compares dotted versions: positive if a > b. */
    fun compare(a: String, b: String): Int {
        val x = a.trim().trimStart('v').split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.trim().trimStart('v').split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }

    fun fetch(client: CrClient): Latest {
        val r = try { client.request(VERSION_URL) } catch (e: java.io.IOException) {
            if (e.message?.contains("404") == true || e.message?.contains("403") == true) throw Unavailable() else throw e
        }
        val o = JSONObject(r.body)
        return Latest(o.getString("version"), o.optString("apk", BaseActivity.REPO), o.optString("page", BaseActivity.REPO))
    }

    /** The newer version if one is known, else null. */
    fun known(c: Context): Latest? {
        val v = Store.latestVersion(c) ?: return null
        if (compare(v, BaseActivity.VERSION) <= 0) return null
        return Latest(v, Store.latestApk(c) ?: BaseActivity.REPO, BaseActivity.REPO)
    }

    /** Checks if the last check was over a day ago (or [force]); returns a newer version, if any. */
    fun check(c: Context, client: CrClient, force: Boolean = false): Latest? {
        if (!force && System.currentTimeMillis() - Store.lastUpdateCheck(c) < DAY) return known(c)
        val l = fetch(client)
        Store.setLatest(c, l.version, l.apk)
        Store.setLastUpdateCheck(c, System.currentTimeMillis())
        return if (compare(l.version, BaseActivity.VERSION) > 0) l else null
    }
}

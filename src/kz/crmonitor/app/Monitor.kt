package kz.crmonitor.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import kz.crmonitor.core.CrClient
import kz.crmonitor.core.CrPage

/** Background checks: new round pairings in favorite tournaments, pairings/results of followed players. */
object Monitor {
    private const val CHANNEL = "updates"
    private const val JOB_ID = 4711
    private val runLock = Any()

    fun ensureChannel(c: Context) {
        L.lang = Store.lang(c)
        val nm = c.getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CHANNEL, L.t("ch_name"), NotificationManager.IMPORTANCE_DEFAULT)
        nm.createNotificationChannel(ch)
    }

    fun schedule(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java)
        if (!Store.bg(c)) { js.cancel(JOB_ID); return }
        val minutes = Store.interval(c)
        val period = minutes * 60_000L
        val flex = period / 2   // lets Android spread runs of many phones over half the interval
        val existing = js.getPendingJob(JOB_ID)
        if (existing != null && existing.intervalMillis == period && existing.flexMillis == flex) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(c, MonitorJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(period, flex)
            .setPersisted(true)
            .build()
        js.schedule(job)
    }

    private const val DAY = 24 * 3600_000L

    /** The tournament's playing schedule, fetched at most once a day. Null if the site gives no dates. */
    fun schedule(c: Context, client: CrClient, tnr: Long, keep: Set<Long>): Store.Sched? {
        val cached = Store.schedule(c, tnr)
        if (cached != null && System.currentTimeMillis() - cached.at < DAY) return cached.takeIf { it.rounds.isNotEmpty() }
        return try {
            val p = client.page(client.pageUrl(tnr, 14))
            val rounds = kz.crmonitor.core.Cr.parseSchedule(p)
            val rows = p.tables.flatMap { it.sections }.filter { s -> s.header.any { it.equals("Date", true) } }.sumOf { it.rows.size }
            val s = Store.Sched(rounds, rows > rounds.size, System.currentTimeMillis())
            Store.setSchedule(c, tnr, s, keep)
            s.takeIf { rounds.isNotEmpty() }
        } catch (e: Exception) { cached?.takeIf { it.rounds.isNotEmpty() } }
    }

    private fun today(): java.time.LocalDate = java.time.LocalDate.now()

    /**
     * Whether a tournament is worth checking today: the day before a round day (pairings are often
     * published the evening before), the round day itself and the day after (late results).
     * Without a schedule, or once its dated rounds are over while some rounds have no date, always.
     */
    fun activeToday(s: Store.Sched?, day: java.time.LocalDate = today()): Boolean =
        s == null || kz.crmonitor.core.Cr.activeOn(s.rounds, s.undated, day)

    /** The next scheduled round from today on, if the schedule is known. */
    fun nextRound(c: Context, tnr: Long): kz.crmonitor.core.ScheduledRound? {
        val s = Store.schedule(c, tnr) ?: return null
        val t = today().toString()
        return s.rounds.firstOrNull { it.date >= t }
    }

    /** Games on a player card: round → opponent, result, colour. */
    fun playerGames(p: CrPage): Map<Int, SeenGame> {
        val out = LinkedHashMap<Int, SeenGame>()
        for (t in p.tables) for (s in t.sections) {
            val h = s.header.map { it.lowercase() }
            val iRd = h.indexOf("rd."); val iRes = h.indexOf("res."); val iName = h.indexOf("name")
            if (iRd < 0 || iRes < 0 || iName < 0) continue
            for (r in s.rows) {
                val rd = r.text(iRd).toIntOrNull() ?: continue
                val color = r.cells.getOrNull(iRes)?.color?.takeIf { it != 0 } ?: r.cells.firstOrNull { it.color != 0 }?.color ?: 0
                out[rd] = SeenGame(r.text(iName), r.text(iRes), color)
            }
        }
        return out
    }

    private fun canNotify(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun notify(c: Context, title: String, text: String, open: Intent) {
        if (!canNotify(c)) return
        val id = Store.nextNotifId(c)
        val pi = PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        c.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    private fun openIntent(c: Context, url: String) =
        Intent(c, TournamentActivity::class.java).putExtra("url", url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Runs one check. Returns the number of new events found. Blocking. */
    /**
     * Runs one check. With [bySchedule] (the background job) tournaments with no round today,
     * yesterday or tomorrow are skipped; a manual check looks at everything.
     */
    fun check(c: Context, notify: Boolean, bySchedule: Boolean = false): Int = synchronized(runLock) {
        L.lang = Store.lang(c)
        ensureChannel(c)
        val client = CrClient(BaseActivity.userAgent())
        client.minGapMs = 1500
        var events = 0

        val keep = (Store.favorites(c).map { it.tnr } + Store.followed(c).map { it.tnr }).toSet()
        val active = HashMap<Long, Boolean>()
        fun isActive(tnr: Long): Boolean = active.getOrPut(tnr) { activeToday(schedule(c, client, tnr, keep)) }

        // favorites: new round pairings
        val wantPairings = Store.nPairings(c)
        for (f in Store.favorites(c)) {
            if (!f.notify) continue
            if (f.total > 0 && f.lastRound >= f.total) continue
            if (!isActive(f.tnr) && bySchedule) continue
            try {
                val p = client.page(client.pageUrl(f.tnr, 0))
                if (p.notFound) continue
                val r = p.latestPairedRound()
                val total = p.totalRounds()
                val prev = f.lastRound
                if (prev >= 0 && r > prev && wantPairings && notify) {
                    events++
                    notify(c, L.f("n_pair_title", r), f.name, openIntent(c, client.pageUrl(f.tnr, if (p.isTeam) 2 else 2, r)))
                }
                Store.updateFav(c, f.tnr) { it.lastRound = maxOf(it.lastRound, r); if (total > 0) it.total = total; if (p.title.isNotBlank()) it.name = p.title }
            } catch (e: Exception) { /* network hiccup: try next time */ }
        }

        // followed players: new pairing and new result
        val wantResults = Store.nResults(c)
        val players = Store.followed(c)
        var changed = false
        for (fp in players) {
            if (fp.done) continue
            if (!isActive(fp.tnr) && bySchedule) continue
            try {
                val p = client.page(client.pageUrl(fp.tnr, 9, snr = fp.snr))
                if (p.notFound) continue
                val games = playerGames(p)
                for ((rd, g) in games.toSortedMap()) {
                    val old = fp.games[rd]
                    if (!fp.initialized) continue
                    val opp = g.opp.ifBlank { L.t("bye") }
                    if (old == null && wantResults && notify) {
                        events++
                        val col = when (g.color) { 1 -> L.t("white"); 2 -> L.t("black"); else -> "" }
                        notify(c, fp.name, L.f("n_pl_pair", fp.name, rd, col, opp).replace(" ,", ""), openIntent(c, client.pageUrl(fp.tnr, 9, snr = fp.snr)))
                    }
                    if (g.res.isNotBlank() && (old == null || old.res.isBlank()) && wantResults && notify) {
                        events++
                        notify(c, fp.name, L.f("n_pl_res", fp.name, rd, g.res, opp), openIntent(c, client.pageUrl(fp.tnr, 9, snr = fp.snr)))
                    }
                }
                fp.games = games.toMutableMap()
                fp.initialized = true
                val total = p.totalRounds()
                if (total > 0 && games.size >= total && games.values.all { it.res.isNotBlank() }) fp.done = true
                changed = true
            } catch (e: Exception) { }
        }
        if (changed) {
            // merge with the latest list so a follow/unfollow made meanwhile is kept
            val latest = Store.followed(c)
            val byKey = players.associateBy { it.key }
            Store.saveFollowed(c, latest.map { byKey[it.key] ?: it })
        }
        // new app version: one notification per version, checked at most once a day
        try {
            val l = Updates.check(c, client)
            if (l != null && notify && Store.notifiedVersion(c) != l.version) {
                Store.setNotifiedVersion(c, l.version)
                events++
                val open = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(l.page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                notify(c, L.f("upd_title", l.version), L.t("upd_text"), open)
            }
        } catch (e: Exception) { }
        Store.setLastCheck(c, System.currentTimeMillis())
        events
    }
}

class MonitorJob : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        Thread {
            try { Monitor.check(applicationContext, notify = true, bySchedule = true) } catch (e: Throwable) { }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = true
}

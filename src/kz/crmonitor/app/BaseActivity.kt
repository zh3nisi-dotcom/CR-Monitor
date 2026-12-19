package kz.crmonitor.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kz.crmonitor.core.CrClient
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Dark theme, language and background-work helpers shared by all screens. */
open class BaseActivity : Activity() {
    protected val main = Handler(Looper.getMainLooper())
    private var builtLang: String? = null

    companion object {
        val pool: ExecutorService = Executors.newFixedThreadPool(3)
        val client = CrClient(userAgent())
        const val VERSION = "1.1.1"
        const val AUTHOR = "Zhenis Talgatuly"
        const val EMAIL = "zh3nisi@gmail.com"
        const val REPO = "https://github.com/zh3nisi-dotcom/cr-monitor"
        /** Identifies the app and how to reach its author in every request. */
        fun userAgent() = "Mozilla/5.0 (Linux; Android) ChessPing/$VERSION (+$REPO; $EMAIL)"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        L.lang = Store.lang(this)
        super.onCreate(savedInstanceState)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.SURFACE
        window.decorView.setBackgroundColor(Ui.BG)
        builtLang = L.lang
    }

    override fun onResume() {
        super.onResume()
        L.lang = Store.lang(this)
        if (builtLang != null && builtLang != L.lang) recreate()
    }

    fun <T> async(work: () -> T, done: (T?, Throwable?) -> Unit) {
        pool.execute {
            try {
                val r = work()
                main.post { if (!isFinishing && !isDestroyed) done(r, null) }
            } catch (e: Throwable) {
                main.post { if (!isFinishing && !isDestroyed) done(null, e) }
            }
        }
    }

    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    fun errText(e: Throwable?): String {
        val m = e?.message ?: e?.javaClass?.simpleName ?: "?"
        return L.f("error", m)
    }

    fun openTournament(url: String) {
        startActivity(Intent(this, TournamentActivity::class.java).putExtra("url", url))
    }

    fun openBrowser(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { toast(errText(e)) }
    }

    fun share(url: String, title: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "$title\n$url")
        startActivity(Intent.createChooser(i, L.t("share")))
    }
}

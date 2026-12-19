package kz.crmonitor.app

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** Records any crash to a file so the next launch can show it (there is no logcat on the phone). */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { saveCrash(this, e, t.name) } catch (_: Throwable) { }
            previous?.uncaughtException(t, e)
        }
    }

    companion object {
        fun crashFile(c: Context) = File(c.filesDir, "crash.txt")

        fun saveCrash(c: Context, e: Throwable, where: String) {
            val sw = StringWriter()
            e.printStackTrace(PrintWriter(sw))
            val head = "CR Monitor ${BaseActivity.VERSION} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL} · $where\n\n"
            crashFile(c).writeText(head + sw.toString())
        }

        /** Returns and clears the last saved crash report, if any. */
        fun takeCrash(c: Context): String? {
            val f = crashFile(c)
            if (!f.exists()) return null
            val s = try { f.readText() } catch (_: Throwable) { null }
            f.delete()
            return s
        }
    }
}

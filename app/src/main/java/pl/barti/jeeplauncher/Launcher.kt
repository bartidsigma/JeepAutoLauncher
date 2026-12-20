package pl.barti.jeeplauncher

import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import java.util.Calendar

object Launcher {
    const val SPOTIFY = "com.spotify.music"
    const val YANOSIK = "pl.neptis.yanosik.mobi.android"
    const val MAPS = "com.google.android.apps.maps"
    const val TOTAL_MS = 6500L
    const val STOP_MS = 12000L

    // Android 10+ blokuje startowanie aktywności z tła. Wyjątek: aplikacja
    // z uprawnieniem "wyświetlanie nad innymi" i widocznym oknem. Dajemy więc
    // na kilka sekund niewidoczne okienko 1x1 px.
    private fun addOverlay(app: Context): View? {
        if (!Settings.canDrawOverlays(app)) return null
        return try {
            val wm = app.getSystemService(WindowManager::class.java)
            val v = View(app)
            val lp = WindowManager.LayoutParams(
                1, 1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            )
            lp.gravity = Gravity.TOP or Gravity.START
            wm.addView(v, lp)
            v
        } catch (_: Exception) {
            null
        }
    }

    private fun removeOverlay(app: Context, v: View?) {
        if (v == null) return
        try {
            app.getSystemService(WindowManager::class.java).removeView(v)
        } catch (_: Exception) {
        }
    }

    fun run(context: Context) {
        val app = context.applicationContext
        val p = Prefs(app)
        val h = Handler(Looper.getMainLooper())
        val overlay = addOverlay(app)

        // Kolejne aplikacje z przerwami, żeby każda zdążyła wstać.
        if (p.spotify) h.post { open(app, SPOTIFY) }
        if (p.yanosik) h.postDelayed({ open(app, YANOSIK) }, 1500)
        if (p.spotify && p.playSpotify) h.postDelayed({ pressPlay(app) }, 3000)
        // Nawigacja na końcu: do tej pory NavListener zdąży się podpiąć.
        if (p.nav) h.postDelayed({ navigate(app, p) }, 4000)

        h.postDelayed({ removeOverlay(app, overlay) }, TOTAL_MS - 500)
    }

    /**
     * Zatrzymanie Yanosika, dwustopniowo:
     * 1) prośba do systemu o ubicie procesów w tle (działa, gdy nie ma usługi pierwszoplanowej),
     * 2) kliknięcie "Wymuś zatrzymanie" w Ustawieniach przez ForceStopService.
     *
     * Ekran Ustawień da się obsłużyć tylko przy włączonym i odblokowanym ekranie. Jeśli telefon
     * jest zgaszony lub zablokowany (zwykle tuż po wyjściu z auta), zadanie czeka do odblokowania.
     */
    fun stopYanosik(ctx: Context) {
        val app = ctx.applicationContext
        try {
            app.getSystemService(ActivityManager::class.java).killBackgroundProcesses(YANOSIK)
        } catch (_: Exception) {
        }
        if (!ForceStopService.isEnabled(app)) return

        ForceStopService.request(YANOSIK)
        val pm = app.getSystemService(PowerManager::class.java)
        val km = app.getSystemService(KeyguardManager::class.java)
        if (pm.isInteractive && !km.isKeyguardLocked) {
            openAppSettings(app, YANOSIK)
        } else {
            ForceStopService.armUnlock()
        }
    }

    /** Otwiera ekran informacji o aplikacji (z niewidocznym okienkiem, by ominąć blokadę startu z tła). */
    fun openAppSettings(app: Context, pkg: String) {
        val overlay = addOverlay(app)
        try {
            app.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
        Handler(Looper.getMainLooper()).postDelayed({ removeOverlay(app, overlay) }, STOP_MS - 500)
    }

    private fun open(ctx: Context, pkg: String) {
        try {
            val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } catch (_: Exception) {
        }
    }

    private fun navigate(ctx: Context, p: Prefs) {
        try {
            val dest = matchDestination(p)
            val i = if (dest != null && !NavListener.isNavActive()) {
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("google.navigation:q=" + Uri.encode(dest) + "&mode=d")
                ).setPackage(MAPS)
            } else {
                ctx.packageManager.getLaunchIntentForPackage(MAPS) ?: return
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } catch (_: Exception) {
        }
    }

    /** Zwraca cel z pierwszej reguły pasującej do aktualnej godziny albo null. */
    fun matchDestination(p: Prefs): String? {
        val c = Calendar.getInstance()
        val now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        val dow = c.get(Calendar.DAY_OF_WEEK)
        val workday = dow != Calendar.SATURDAY && dow != Calendar.SUNDAY
        for (i in 0..1) {
            val r = p.rule(i)
            if (!r.on || r.dest.isBlank()) continue
            if (r.weekdays && !workday) continue
            val inWindow = if (r.from <= r.to) now in r.from..r.to else now >= r.from || now <= r.to
            if (inWindow) return if (r.geo.isNotEmpty()) r.geo else r.dest.trim()
        }
        return null
    }

    private fun pressPlay(ctx: Context) {
        try {
            val am = ctx.getSystemService(AudioManager::class.java)
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
        } catch (_: Exception) {
        }
    }
}

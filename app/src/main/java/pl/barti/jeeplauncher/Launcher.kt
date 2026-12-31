package pl.barti.jeeplauncher

import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.Build
import pl.barti.jeeplauncher.RoutePolicy.State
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
    const val TOTAL_MS = 24000L
    const val STOP_MS = 12000L

    // Android 10+ blokuje startowanie aktywności z tła. Wyjątek: aplikacja
    // z uprawnieniem "wyświetlanie nad innymi" i widocznym oknem. Dajemy więc
    // na kilka sekund niewidoczne okienko 1x1 px.
    fun addOverlay(app: Context): View? {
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
        } catch (e: Exception) {
            AppLog.error(app, "Nie udało się dodać okienka nad aplikacjami", e)
            null
        }
    }

    fun removeOverlay(app: Context, v: View?) {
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
        AppLog.info(app, "Start sekwencji uruchamiania")
        if (!Settings.canDrawOverlays(app)) {
            AppLog.warn(app, "Brak uprawnienia wyświetlania nad innymi: system może zablokować start z tła")
        }
        val overlay = addOverlay(app)

        cancelTrip(app)
        val session = trip
        fun later(ms: Long, action: () -> Unit) {
            h.postDelayed({ if (session == trip) action() }, ms)
        }
        if (!screenReady(app)) Notify.shortcuts(app, p)
        if (p.spotify) later(400) { open(app, SPOTIFY) }
        if (p.yanosik) later(1500) { open(app, YANOSIK) }
        if (p.spotify && p.playSpotify) later(3000) { pressPlay(app) }
        if (p.nav) later(4000) {
            if (p.nav) {
                val dest = matchDestination(p)
                if (dest == null) open(app, MAPS)
                else {
                    deadline = android.os.SystemClock.elapsedRealtime() + 15 * 60_000L
                    navHandler.postDelayed({ routeConfirmed(app) }, 15 * 60_000L)
                    attempt(app, p, dest, true)
                }
            }
        }

        h.postDelayed({ removeOverlay(app, overlay) }, TOTAL_MS - 500)
    }

    /**
     * Najpierw prośba o ubicie procesów w tle (nie działa na usługi pierwszoplanowe),
     * potem "Wymuś zatrzymanie" w Ustawieniach (ForceStopService).
     */
    fun stopYanosik(ctx: Context) {
        val app = ctx.applicationContext
        try {
            app.getSystemService(ActivityManager::class.java).killBackgroundProcesses(YANOSIK)
            AppLog.info(app, "Poproszono system o zakończenie Yanosika w tle")
        } catch (e: Exception) {
            AppLog.error(app, "Nie udało się zakończyć procesów Yanosika", e)
        }
        if (!ForceStopService.isEnabled(app)) {
            AppLog.error(app, "Ułatwienia dostępu są wyłączone: nie mogę wymusić zatrzymania Yanosika")
            Prefs(app).lastStop = "[BŁĄD] Ułatwienia dostępu wyłączone"
            return
        }
        ForceStopService.request(app)
    }

    /**
     * Otwiera ekran informacji o aplikacji. Android 15+ pozwala na start z tła tylko, gdy okienko
     * jest już WIDOCZNE, dlatego po jego dodaniu chwilę czekamy. Przez serwis ułatwień dostępu
     * dodajemy też okienko jego własnego typu.
     */
    fun openAppSettings(app: Context, pkg: String) {
        val context = ForceStopService.context(app)
        val overlay = addOverlay(app)
        var serviceView: View? = null
        if (context is ForceStopService) {
            try {
                val lp = WindowManager.LayoutParams(
                    1, 1,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT
                )
                val v = View(context)
                context.getSystemService(WindowManager::class.java).addView(v, lp)
                serviceView = v
            } catch (e: Exception) {
                AppLog.warn(app, "Nie udało się dodać okienka serwisu: ${e.message}")
            }
        }
        val h = Handler(Looper.getMainLooper())
        h.postDelayed({
            try {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
            } catch (e: Exception) {
                AppLog.error(app, "Nie można otworzyć ekranu aplikacji w Ustawieniach", e)
            }
        }, 700)
        h.postDelayed({
            removeOverlay(app, overlay)
            serviceView?.let {
                try {
                    context.getSystemService(WindowManager::class.java).removeView(it)
                } catch (_: Exception) {
                }
            }
        }, STOP_MS - 500)
    }

    private fun open(ctx: Context, pkg: String) {
        try {
            val i = ctx.packageManager.getLaunchIntentForPackage(pkg)
            if (i == null) {
                AppLog.error(ctx, "Nie znaleziono aplikacji $pkg")
                return
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ForceStopService.context(ctx).startActivity(i)
            // Android nie potwierdza, czy okno się pokazało, więc to tylko "wysłano".
            AppLog.info(ctx, "Wysłano uruchomienie: $pkg")
        } catch (e: Exception) {
            AppLog.error(ctx, "Nie udało się uruchomić $pkg", e)
        }
    }

    // All callbacks run on the main looper. Invalidate old work on disconnect or a new trip.
    private val navHandler = Handler(Looper.getMainLooper())
    private var unlock: BroadcastReceiver? = null
    private var deadline = 0L
    private var trip = 0

    fun cancelTrip(app: Context) {
        trip++
        Notify.cancelShortcuts(app)
        routeConfirmed(app)
    }

    fun routeConfirmed(app: Context) {
        navHandler.removeCallbacksAndMessages(null)
        unlock?.let { runCatching { app.applicationContext.unregisterReceiver(it) } }
        unlock = null
        deadline = 0L
        Notify.cancelRoute(app)
    }

    private fun screenReady(app: Context) =
        app.getSystemService(PowerManager::class.java).isInteractive &&
            !app.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun routeIntent(dest: String) = Intent(
        Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(dest) + "&mode=d")
    ).setPackage(MAPS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun attempt(app: Context, p: Prefs, dest: String, retry: Boolean, checks: Int = 2) {
        if (android.os.SystemClock.elapsedRealtime() >= deadline || !p.nav || matchDestination(p) != dest) {
            routeConfirmed(app)
            return
        }
        val state = NavListener.state()
        AppLog.info(app, "Stan trasy Map: $state")
        when (state) {
            State.ACTIVE -> routeConfirmed(app)
            State.UNKNOWN -> {
                if (checks > 0) {
                    navHandler.postDelayed({ attempt(app, p, dest, retry, checks - 1) }, 1000)
                } else {
                    AppLog.warn(app, "Nie można potwierdzić stanu trasy. Wybór celu pozostawiam użytkownikowi.")
                    if (retry && !screenReady(app)) waitForScreen(app, p, dest)
                    else Notify.route(app, routeIntent(dest))
                }
            }
            State.IDLE -> {
                try {
                    ForceStopService.context(app).startActivity(routeIntent(dest))
                    AppLog.info(app, "Wysłano cel do Map")
                } catch (e: RuntimeException) {
                    AppLog.error(app, "Nie udało się otworzyć nawigacji", e)
                }
                navHandler.postDelayed({
                    if (android.os.SystemClock.elapsedRealtime() >= deadline || !p.nav || matchDestination(p) != dest || NavListener.state() == State.ACTIVE) {
                        routeConfirmed(app)
                    } else if (retry && !screenReady(app)) {
                        waitForScreen(app, p, dest)
                    } else if (retry) {
                        attempt(app, p, dest, false)
                    } else {
                        Notify.route(app, routeIntent(dest))
                    }
                }, 8000)
            }
        }
    }

    private fun waitForScreen(app: Context, p: Prefs, dest: String) {
        AppLog.info(app, "Brak potwierdzenia trasy. Ponowię po odblokowaniu.")
        Notify.route(app, routeIntent(dest))
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (unlock !== this || !screenReady(app)) return
                app.unregisterReceiver(this)
                unlock = null
                Notify.cancelRoute(app)
                attempt(app, p, dest, false)
            }
        }
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_SCREEN_ON) }
        try {
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else app.registerReceiver(receiver, filter)
            unlock = receiver
            if (screenReady(app)) receiver.onReceive(app, Intent())
        } catch (e: RuntimeException) {
            AppLog.error(app, "Nie można poczekać na odblokowanie", e)
        }
    }

    /** Zwraca cel z pierwszej reguły pasującej do aktualnej godziny albo null. */
    fun matchDestination(p: Prefs): String? {
        val c = Calendar.getInstance()
        val now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        val dow = c.get(Calendar.DAY_OF_WEEK)
        for (i in 0..1) {
            val r = p.rule(i)
            if (!r.on || r.dest.isBlank()) continue
            if (RoutePolicy.inWindow(r.from, r.to, now, dow, r.weekdays))
                return if (r.geo.isNotEmpty()) r.geo else r.dest.trim()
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

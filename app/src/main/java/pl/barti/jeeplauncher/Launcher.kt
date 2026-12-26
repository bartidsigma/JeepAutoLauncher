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
    const val TOTAL_MS = 14000L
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

        // Kolejne aplikacje z przerwami, żeby każda zdążyła wstać.
        if (p.spotify) h.postDelayed({ open(app, SPOTIFY) }, 400) // okienko musi zdążyć się pokazać
        if (p.yanosik) h.postDelayed({ open(app, YANOSIK) }, 1500)
        if (p.spotify && p.playSpotify) h.postDelayed({ pressPlay(app) }, 3000)
        // Nawigacja na końcu: do tej pory NavListener zdąży się podpiąć.
        if (p.nav) {
            h.postDelayed({ navigate(app, p) }, 4000)
            h.postDelayed({ verifyNav(app, p) }, 12000)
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

    /** Sprawdza, czy trasa naprawdę ruszyła; jeśli nie, ponawia raz lub czeka na odblokowanie. */
    private fun verifyNav(ctx: Context, p: Prefs) {
        if (matchDestination(p) == null) return
        if (NavListener.instance == null) {
            AppLog.warn(ctx, "Nie mogę sprawdzić trasy: serwis powiadomień niepołączony")
        } else if (NavListener.isNavActive()) {
            AppLog.ok(ctx, "Trasa aktywna")
        } else if (ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            AppLog.warn(ctx, "Trasa nie ruszyła przy zablokowanym ekranie, ponowię po odblokowaniu")
            ForceStopService.navAfterUnlock(ctx)
        } else {
            AppLog.warn(ctx, "Trasa nie ruszyła, ponawiam")
            navigate(ctx, p)
        }
    }

    fun navigate(ctx: Context, p: Prefs) {
        try {
            val dest = matchDestination(p)
            val active = NavListener.isNavActive()
            if (active) AppLog.info(ctx, "Powiadomienie Map uznane za trasę: ${NavListener.describe()}")
            AppLog.info(ctx, "Nawigacja: cel z reguły ${if (dest != null) "jest" else "brak"}, aktywna trasa ${if (active) "tak" else "nie"}")
            val i = if (dest != null && !active) {
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("google.navigation:q=" + Uri.encode(dest) + "&mode=d")
                ).setPackage(MAPS)
            } else {
                ctx.packageManager.getLaunchIntentForPackage(MAPS) ?: return
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ForceStopService.context(ctx).startActivity(i)
            AppLog.info(ctx, "Wysłano uruchomienie Map")
        } catch (e: Exception) {
            AppLog.error(ctx, "Nie udało się uruchomić nawigacji", e)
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

package pl.barti.jeeplauncher

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Zatrzymuje Yanosika klikając "Wymuś zatrzymanie" w Ustawieniach.
 *
 * Zadanie jest zapisane w Prefs (stopAt), więc nie ginie, gdy system ubije proces albo serwis
 * połączy się później. Gdy ekran jest zgaszony lub zablokowany, serwis czeka na odblokowanie.
 * Klika tylko przyciski rozpoznane po tekście, nigdy po pozycji, żeby nie trafić w "Odinstaluj".
 */
class ForceStopService : AccessibilityService() {

    companion object {
        @Volatile private var instance: ForceStopService? = null

        private const val TTL_MS = 3 * 60 * 60_000L
        private val SETTINGS_PKGS = arrayOf("com.android.settings", "com.coloros.settings", "com.oplus.settings")
        private val STOP_TEXTS = listOf("Wymuś zatrzymanie", "Force stop", "Wymuś zamknięcie", "Wymuś zatrz")
        private val CONFIRM_TEXTS = listOf("OK", "Wymuś zatrzymanie", "Force stop", "Wymuś zamknięcie")

        fun isConnected() = instance != null

        /**
         * Android wiąże serwisy ułatwień dostępu z prawem startu aktywności z tła,
         * więc gdy serwis działa, uruchamiamy aplikacje przez niego.
         */
        fun context(fallback: Context): Context = instance ?: fallback

        /** Trasa nie ruszyła przy zablokowanym ekranie: ponów po odblokowaniu. */
        fun navAfterUnlock(ctx: Context) {
            Prefs(ctx).navAt = System.currentTimeMillis()
            instance?.waitForUnlock()
        }

        fun request(ctx: Context) {
            Prefs(ctx).stopAt = System.currentTimeMillis()
            val s = instance
            if (s == null) {
                AppLog.warn(ctx, "Serwis ułatwień dostępu nie jest jeszcze połączony; zadanie czeka")
            } else {
                s.begin()
            }
        }

        fun cancel(ctx: Context) {
            Prefs(ctx).stopAt = 0L
            instance?.stopWork()
        }

        fun isEnabled(ctx: Context): Boolean {
            val s = Settings.Secure.getString(
                ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return s.contains(ctx.packageName) && s.contains("ForceStopService")
        }
    }

    private val h = Handler(Looper.getMainLooper())
    private var unlockReceiver: BroadcastReceiver? = null
    private var waiting = false
    private var active = false
    private var opened = false
    private var retried = false
    private var startedAt = 0L
    private var clickedAt = 0L
    private var confirmedAt = 0L

    private val poll = object : Runnable {
        override fun run() {
            if (!active) return
            step()
            if (active) h.postDelayed(this, 500)
        }
    }

    override fun onServiceConnected() {
        instance = this
        AppLog.info(this, "Serwis ułatwień dostępu połączony")
        val at = Prefs(this).stopAt
        if ((at > 0 && System.currentTimeMillis() - at < TTL_MS) || Prefs(this).navAt > 0) begin()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        AppLog.warn(this, "Serwis ułatwień dostępu odłączony")
        instance = null
        stopWork()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        stopWork()
        super.onDestroy()
    }

    private fun begin() {
        stopWork()
        // Sam zgaszony ekran to nie przeszkoda: jeśli nie ma blokady, budzimy go i działamy.
        if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            Wake.hold(this, 20_000L, true)
            resume()
        } else {
            waitForUnlock()
        }
    }

    private fun unlocked() = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun resume() {
        stopWork()
        val p = Prefs(this)
        val now = System.currentTimeMillis()
        if (p.navAt > 0 && now - p.navAt < 15 * 60_000L) Launcher.navigate(applicationContext, p)
        p.navAt = 0L
        if (p.stopAt > 0 && now - p.stopAt < TTL_MS) openPage()
    }

    private fun waitForUnlock() {
        stopWork()
        waiting = true
        // Zapas na wypadek, gdyby system nie dostarczył ACTION_USER_PRESENT.
        watchAll(true)
        AppLog.info(this, "Ekran zablokowany: dokończę po odblokowaniu")
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == Intent.ACTION_USER_PRESENT || unlocked()) resume()
            }
        }
        unlockReceiver = r
        val f = IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_SCREEN_ON) }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(r, f)
        }
    }

    private fun openPage() {
        active = true
        retried = false
        // Na czas zadania słuchamy wszystkich pakietów: niektóre nakładki mają ekran w innym.
        watchAll(true)
        minimizeThenOpen()
    }

    /**
     * Gdy Yanosik jest na pierwszym planie, ekran Ustawień potrafi się nad nim nie pokazać.
     * Dlatego najpierw idziemy na ekran główny, a po chwili otwieramy Ustawienia.
     */
    private fun minimizeThenOpen() {
        opened = false
        clickedAt = 0L
        confirmedAt = 0L
        h.removeCallbacks(poll)
        val front = rootInActiveWindow?.packageName?.toString()
        AppLog.info(this, "Na ekranie: $front")
        if (front == Launcher.YANOSIK) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            h.postDelayed(openSettings, 1200)
        } else {
            // Po odblokowaniu dajemy telefonowi chwilę na narysowanie ekranu.
            h.postDelayed(openSettings, 600)
        }
    }

    private val openSettings = Runnable {
        if (!active) return@Runnable
        opened = true
        startedAt = System.currentTimeMillis()
        AppLog.info(this, "Otwieram ekran Yanosika w Ustawieniach")
        Launcher.openAppSettings(applicationContext, Launcher.YANOSIK)
        h.postDelayed(poll, 500)
    }

    private fun stopWork() {
        active = false
        waiting = false
        h.removeCallbacks(poll)
        h.removeCallbacks(openSettings)
        unlockReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Exception) {
            }
        }
        unlockReceiver = null
        watchAll(false)
    }

    private fun watchAll(all: Boolean) {
        try {
            val info = serviceInfo ?: return
            info.packageNames = if (all) null else SETTINGS_PKGS
            serviceInfo = info
        } catch (_: Exception) {
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (active) step() else if (waiting && unlocked()) resume()
    }

    private fun step() {
        if (!opened) return
        val now = System.currentTimeMillis()
        val root = rootInActiveWindow
        if (confirmedAt > 0) {
            // Weryfikacja: po zatrzymaniu przycisk powinien być nieaktywny.
            val btn = root?.let { find(it, STOP_TEXTS) }
            if (btn != null && !btn.isEnabled) {
                done("[OK]", "Yanosik zatrzymany (potwierdzone)")
            } else if (now - confirmedAt > 3000) {
                done("[UWAGA]", "Kliknięto zatrzymanie, ale nie udało się potwierdzić efektu")
            }
            return
        }
        if (now - startedAt > 12000) {
            val what = if (clickedAt == 0L) "przycisku zatrzymania" else "przycisku potwierdzenia"
            val blocked = clickedAt == 0L && root?.packageName?.toString()?.contains("settings") != true
            done("[BŁĄD]", "Nie znaleziono $what. Na ekranie: ${describe(root)}")
            if (blocked) Notify.stopYanosik(this)
            return
        }
        // Po 6 s nadal nie widać Ustawień: jedna ponowna próba.
        val inSettings = root?.packageName?.toString()?.contains("settings") == true
        if (!retried && clickedAt == 0L && !inSettings && now - startedAt > 6000) {
            retried = true
            AppLog.warn(this, "Ustawienia się nie pokazały, próbuję ponownie")
            minimizeThenOpen()
            return
        }
        if (root == null) return

        if (clickedAt == 0L) {
            if (root.findAccessibilityNodeInfosByText("Yanosik").isEmpty()) return
            val btn = find(root, STOP_TEXTS) ?: return
            if (!btn.isEnabled) {
                // Zaraz po otwarciu przycisk bywa jeszcze nieaktywny, więc dajemy mu czas.
                if (now - startedAt > 4000) done("[OK]", "Przycisk nieaktywny: Yanosik już nie działa")
                return
            }
            btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            clickedAt = now
            AppLog.info(this, "Kliknięto: Wymuś zatrzymanie")
        } else {
            if (now - clickedAt < 600) return
            val ok = root.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull()
                ?: find(root, CONFIRM_TEXTS)
                ?: return
            ok.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            confirmedAt = now
            AppLog.info(this, "Kliknięto potwierdzenie")
        }
    }

    private fun done(level: String, msg: String) {
        when (level) {
            "[OK]" -> AppLog.ok(this, msg)
            "[UWAGA]" -> AppLog.warn(this, msg)
            else -> AppLog.error(this, msg)
        }
        val p = Prefs(this)
        p.lastStop = "$level $msg"
        p.stopAt = 0L
        stopWork()
        CloudSync.upload(this, force = true)
        h.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 500)
    }

    /** Opis ekranu do dziennika. Teksty zbieramy tylko z Ustawień, z innych aplikacji sam pakiet. */
    private fun describe(root: AccessibilityNodeInfo?): String {
        if (root == null) return "brak dostępu do okna"
        val pkg = root.packageName?.toString() ?: "?"
        if (!pkg.contains("settings")) return "okno aplikacji $pkg"
        val texts = mutableListOf<String>()
        fun walk(n: AccessibilityNodeInfo) {
            if (texts.size >= 40) return
            n.text?.let { texts.add(it.toString().take(60)) }
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it) }
        }
        walk(root)
        return "$pkg: ${texts.joinToString(" | ")}"
    }

    private fun find(root: AccessibilityNodeInfo, texts: List<String>): AccessibilityNodeInfo? {
        for (t in texts) {
            for (n in root.findAccessibilityNodeInfosByText(t)) {
                val s = n.text?.toString() ?: continue
                val match = s.equals(t, ignoreCase = true) || (t.length > 3 && s.contains(t, ignoreCase = true))
                if (!match) continue
                var c: AccessibilityNodeInfo? = n
                while (c != null && !c.isClickable) c = c.parent
                if (c != null) return c
            }
        }
        return null
    }

    override fun onInterrupt() {}
}

package pl.barti.jeeplauncher

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Jedyny sposób bez roota, żeby naprawdę zatrzymać cudzą aplikację: kliknąć
 * "Wymuś zatrzymanie" na jej ekranie w Ustawieniach, tak jak zrobiłby to człowiek.
 *
 * Serwis słucha WYŁĄCZNIE okien Ustawień (patrz accessibility_config.xml) i bez
 * oczekującego zadania natychmiast wychodzi z onAccessibilityEvent, więc praktycznie
 * nie zużywa baterii. Nie czyta niczego poza tym jednym ekranem.
 *
 * Gdy telefon jest zgaszony lub zablokowany, Ustawień nie da się obsłużyć. Wtedy serwis
 * czeka na odblokowanie (ACTION_USER_PRESENT) i dopiero wtedy otwiera ekran aplikacji.
 */
class ForceStopService : AccessibilityService() {

    companion object {
        @Volatile private var instance: ForceStopService? = null
        @Volatile private var pendingPkg: String? = null
        @Volatile private var since = 0L
        @Volatile private var clickedAt = 0L

        private const val TASK_TTL_MS = 10 * 60_000L
        private const val ARM_TTL_MS = 3 * 60 * 60_000L

        private val STOP_TEXTS = listOf("Wymuś zatrzymanie", "Force stop", "Wymuś zatrz")
        private val CONFIRM_TEXTS = listOf("OK", "Wymuś zatrzymanie", "Force stop")

        fun request(pkg: String) {
            pendingPkg = pkg
            since = System.currentTimeMillis()
            clickedAt = 0L
        }

        /** Czekaj na odblokowanie telefonu i wtedy zatrzymaj aplikację z ostatniego request(). */
        fun armUnlock() {
            instance?.arm()
        }

        /** Odwołanie zadania (np. wróciłeś do auta). */
        fun cancel() {
            pendingPkg = null
            clickedAt = 0L
            instance?.disarm()
        }

        fun isEnabled(ctx: Context): Boolean {
            val s = Settings.Secure.getString(
                ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return s.contains(ctx.packageName) && s.contains("ForceStopService")
        }
    }

    private var unlockReceiver: BroadcastReceiver? = null
    private var armedAt = 0L

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        disarm()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        disarm()
        super.onDestroy()
    }

    private fun arm() {
        disarm()
        armedAt = System.currentTimeMillis()
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val pkg = pendingPkg
                val fresh = System.currentTimeMillis() - armedAt < ARM_TTL_MS
                disarm()
                if (pkg != null && fresh) {
                    request(pkg)
                    Launcher.openAppSettings(applicationContext, pkg)
                }
            }
        }
        unlockReceiver = r
        val f = IntentFilter(Intent.ACTION_USER_PRESENT)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(r, f)
        }
    }

    private fun disarm() {
        unlockReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Exception) {
            }
        }
        unlockReceiver = null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (pendingPkg == null) return
        val now = System.currentTimeMillis()
        if (now - since > TASK_TTL_MS) {
            // Zadanie oczekujące na odblokowanie ma własny, dłuższy limit (patrz arm()).
            if (unlockReceiver == null) pendingPkg = null
            return
        }
        val root = rootInActiveWindow ?: return

        if (clickedAt == 0L) {
            // Krok 1: ekran informacji o aplikacji. Klikamy tylko, jeśli widać nazwę Yanosika.
            if (root.findAccessibilityNodeInfosByText("Yanosik").isEmpty()) return
            val btn = findById(root, "com.android.settings:id/right_button")
                ?: find(root, STOP_TEXTS)
                ?: return
            if (!btn.isEnabled) {
                finish() // przycisk nieaktywny = aplikacja już zatrzymana
                return
            }
            btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            clickedAt = now
        } else {
            // Krok 2: okno potwierdzenia.
            if (now - clickedAt > 8000) {
                finish()
                return
            }
            val ok = findById(root, "android:id/button1") ?: find(root, CONFIRM_TEXTS) ?: return
            ok.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            finish()
        }
    }

    private fun finish() {
        pendingPkg = null
        clickedAt = 0L
        // Wyjście z Ustawień z lekkim opóźnieniem, żeby kliknięcie zdążyło się wykonać.
        Handler(Looper.getMainLooper()).postDelayed({
            performGlobalAction(GLOBAL_ACTION_HOME)
        }, 700)
    }

    private fun findById(root: AccessibilityNodeInfo, id: String): AccessibilityNodeInfo? =
        root.findAccessibilityNodeInfosByViewId(id).firstOrNull()

    private fun find(root: AccessibilityNodeInfo, texts: List<String>): AccessibilityNodeInfo? {
        for (t in texts) {
            for (n in root.findAccessibilityNodeInfosByText(t)) {
                val s = n.text?.toString() ?: continue
                // Krótkie teksty ("OK") tylko dokładnie, dłuższe także jako fragment.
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

package pl.barti.jeeplauncher

import android.accessibilityservice.AccessibilityService
import android.content.Context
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
 */
class ForceStopService : AccessibilityService() {

    companion object {
        @Volatile private var pendingPkg: String? = null
        @Volatile private var since = 0L
        @Volatile private var clickedAt = 0L

        private const val TASK_TTL_MS = 10 * 60_000L

        private val STOP_TEXTS = listOf("Wymuś zatrzymanie", "Force stop", "Wymuś zatrz")
        private val CONFIRM_TEXTS = listOf("OK", "Wymuś zatrzymanie", "Force stop")

        fun request(pkg: String) {
            pendingPkg = pkg
            since = System.currentTimeMillis()
            clickedAt = 0L
        }

        fun isEnabled(ctx: Context): Boolean {
            val s = Settings.Secure.getString(
                ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return s.contains(ctx.packageName) && s.contains("ForceStopService")
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (pendingPkg == null) return
        val now = System.currentTimeMillis()
        if (now - since > TASK_TTL_MS) {
            pendingPkg = null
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

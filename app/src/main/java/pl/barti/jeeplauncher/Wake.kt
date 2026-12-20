package pl.barti.jeeplauncher

import android.content.Context
import android.os.PowerManager

/**
 * Przy zgaszonym ekranie procesor może zasnąć w trakcie naszej sekwencji (opóźnienia
 * Handlera liczą się w czasie pracy procesora). Krótka blokada trzyma go na chodzie.
 * Zawsze z limitem czasu, więc sama się zwalnia i nie obciąża baterii.
 */
object Wake {
    @Suppress("DEPRECATION")
    fun hold(ctx: Context, ms: Long, screen: Boolean) {
        try {
            val pm = ctx.getSystemService(PowerManager::class.java)
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jeepauto:cpu").acquire(ms)
            if (screen && !pm.isInteractive) {
                pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "jeepauto:screen"
                ).acquire(minOf(ms, 10_000L))
            }
        } catch (_: Exception) {
        }
    }
}

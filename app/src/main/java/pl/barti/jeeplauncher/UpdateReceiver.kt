package pl.barti.jeeplauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Handler
import android.os.Looper

/** Wynik instalacji oraz ponowne otwarcie aplikacji po aktualizacji. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val p = Prefs(context)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            p.lastUpdate = "Zaktualizowano do ${BuildConfig.VERSION_NAME}"
            AppLog.ok(context, p.lastUpdate)
            if (p.reopenAfterUpdate) {
                p.reopenAfterUpdate = false
                start(context, Intent(context, MainActivity::class.java), goAsync())
            }
            return
        }
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                start(context, confirm, goAsync())
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> {
                p.reopenAfterUpdate = false
                p.lastUpdate = "Instalacja nieudana ($status): " +
                    intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                AppLog.error(context, p.lastUpdate)
            }
        }
    }

    // Start z tła: przez serwis ułatwień dostępu, a dodatkowo z niewidocznym okienkiem.
    private fun start(context: Context, target: Intent, pending: PendingResult) {
        val app = context.applicationContext
        val overlay = Launcher.addOverlay(app)
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                ForceStopService.context(app).startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                AppLog.error(app, "Nie można otworzyć okna po aktualizacji", e)
            }
            Handler(Looper.getMainLooper()).postDelayed({
                Launcher.removeOverlay(app, overlay)
                pending.finish()
            }, 1500)
        }, 1500)
    }
}

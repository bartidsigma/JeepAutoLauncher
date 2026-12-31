package pl.barti.jeeplauncher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * Wyjście awaryjne: gdy system zablokuje otwarcie Ustawień z tła, dotknięcie powiadomienia
 * otwiera naszą aplikację, a z pierwszego planu zatrzymanie działa tak jak z przycisku.
 */
object Notify {
    const val EXTRA_STOP = "stopYanosik"

    fun cancelShortcuts(c: Context) {
        runCatching { c.getSystemService(NotificationManager::class.java).cancel(3) }
    }

    fun shortcuts(c: Context, p: Prefs) {
        try {
            val nm = c.getSystemService(NotificationManager::class.java)
            if (!nm.areNotificationsEnabled()) return
            nm.createNotificationChannel(
                NotificationChannel("apps", "Skróty w aucie", NotificationManager.IMPORTANCE_LOW)
            )
            val builder = Notification.Builder(c, "apps")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Jeep Auto")
                .setContentText("Jeśli aplikacja nie ruszyła, otwórz ją skrótem poniżej.")
                .setTimeoutAfter(5 * 60_000L)
            var count = 0
            fun add(pkg: String, name: String) {
                val intent = c.packageManager.getLaunchIntentForPackage(pkg) ?: return
                val tap = PendingIntent.getActivity(c, 10 + count, intent, PendingIntent.FLAG_IMMUTABLE)
                if (count++ == 0) builder.setContentIntent(tap)
                builder.addAction(Notification.Action.Builder(null, name, tap).build())
            }
            if (p.spotify) add(Launcher.SPOTIFY, "Spotify")
            if (p.yanosik) add(Launcher.YANOSIK, "Yanosik")
            if (p.nav) add(Launcher.MAPS, "Mapy")
            if (count > 0) nm.notify(3, builder.build())
        } catch (e: RuntimeException) {
            AppLog.error(c, "Nie można pokazać skrótów", e)
        }
    }

    fun cancelRoute(c: Context) {
        runCatching { c.getSystemService(NotificationManager::class.java).cancel(2) }
    }

    fun route(c: Context, intent: Intent) {
        try {
            val nm = c.getSystemService(NotificationManager::class.java)
            if (!nm.areNotificationsEnabled()) {
                AppLog.warn(c, "Włącz powiadomienia Jeep Auto, aby ręcznie uruchomić trasę")
                return
            }
            nm.createNotificationChannel(
                NotificationChannel("route", "Start trasy", NotificationManager.IMPORTANCE_LOW)
            )
            val tap = PendingIntent.getActivity(c, 2, intent,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE)
            nm.notify(2, Notification.Builder(c, "route")
                .setSmallIcon(android.R.drawable.ic_dialog_map)
                .setContentTitle("Nie potwierdzono trasy w Mapach")
                .setContentText("Dotknij, aby ustawić zaplanowany cel")
                .setContentIntent(tap)
                .setTimeoutAfter(15 * 60_000L)
                .setAutoCancel(true)
                .build())
        } catch (e: RuntimeException) {
            AppLog.error(c, "Nie można pokazać skrótu do trasy", e)
        }
    }

    fun stopYanosik(c: Context) {
        try {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel("stop", "Zamykanie Yanosika", NotificationManager.IMPORTANCE_HIGH)
            )
            val open = Intent(c, MainActivity::class.java)
                .putExtra(EXTRA_STOP, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            val tap = PendingIntent.getActivity(
                c, 1, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            nm.notify(
                1,
                Notification.Builder(c, "stop")
                    .setSmallIcon(android.R.drawable.ic_dialog_alert)
                    .setContentTitle("Yanosik nadal działa")
                    .setContentText("Dotknij, aby go zamknąć")
                    .setContentIntent(tap)
                    .setAutoCancel(true)
                    .build()
            )
            AppLog.info(c, "Pokazano powiadomienie o niezamkniętym Yanosiku")
        } catch (e: Exception) {
            AppLog.error(c, "Nie udało się pokazać powiadomienia", e)
        }
    }
}

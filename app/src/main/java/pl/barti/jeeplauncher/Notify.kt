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

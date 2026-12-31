package pl.barti.jeeplauncher

import pl.barti.jeeplauncher.RoutePolicy.State
import android.app.Notification
import android.service.notification.NotificationListenerService

/**
 * Jedyne zadanie: pozwolić sprawdzić, czy Mapy Google mają teraz aktywną nawigację
 * (trwające powiadomienie Map). Nie robi nic w tle, system wiąże go tylko gdy trzeba,
 * więc nie zużywa baterii.
 */
class NavListener : NotificationListenerService() {

    companion object {
        @Volatile
        var instance: NavListener? = null

        fun state(): State {
            val service = instance ?: return State.UNKNOWN
            return try {
                val notifications = service.activeNotifications ?: return State.UNKNOWN
                var result = State.IDLE
                for (entry in notifications) {
                    if (entry.packageName != Launcher.MAPS) continue
                    val n = entry.notification
                    val state = RoutePolicy.classify(n.category, n.channelId,
                        (n.flags and Notification.FLAG_ONGOING_EVENT) != 0,
                        (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0)
                    if (state == State.ACTIVE) return State.ACTIVE
                    if (state == State.UNKNOWN) result = State.UNKNOWN
                }
                result
            } catch (_: RuntimeException) {
                State.UNKNOWN
            }
        }
    }

    override fun onNotificationPosted(entry: android.service.notification.StatusBarNotification) {
        if (entry.packageName == Launcher.MAPS && state() == State.ACTIVE) {
            Launcher.routeConfirmed(applicationContext)
        }
    }

    override fun onListenerConnected() {
        instance = this
        AppLog.info(this, "Serwis powiadomień połączony")
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        // ColorOS potrafi odłączyć serwis: prosimy o ponowne podłączenie.
        runCatching { requestRebind(android.content.ComponentName(this, NavListener::class.java)) }
    }
}

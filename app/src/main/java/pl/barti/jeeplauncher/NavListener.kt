package pl.barti.jeeplauncher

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

        fun describe(): String = try {
            instance?.activeNotifications?.filter { it.packageName == Launcher.MAPS }
                ?.joinToString { "kanał=${it.notification.channelId}, kategoria=${it.notification.category}" } ?: ""
        } catch (e: Exception) {
            ""
        }

        fun isNavActive(): Boolean {
            val s = instance ?: return false
            return try {
                s.activeNotifications.any {
                    it.packageName == Launcher.MAPS &&
                        (it.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
                }
            } catch (e: Exception) {
                false
            }
        }
    }

    override fun onListenerConnected() {
        instance = this
        AppLog.info(this, "Serwis powiadomień połączony")
    }

    override fun onListenerDisconnected() {
        instance = null
        // ColorOS potrafi odłączyć serwis: prosimy o ponowne podłączenie.
        requestRebind(android.content.ComponentName(this, NavListener::class.java))
    }
}

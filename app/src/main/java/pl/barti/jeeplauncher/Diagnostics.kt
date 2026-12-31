package pl.barti.jeeplauncher

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.PowerManager
import android.provider.Settings

/** Jedno źródło prawdy o stanie aplikacji: dla panelu admina i dla wysyłki. */
object Diagnostics {

    class Check(val ok: Boolean, val title: String, val detail: String = "")

    fun format(list: List<Check>) =
        list.joinToString("\n") { "${if (it.ok) "✓" else "✗"} ${it.title}\t${it.detail.replace('\n', ' ')}" }

    fun hasBluetoothPermission(c: Context): Boolean {
        val permission = if (android.os.Build.VERSION.SDK_INT >= 31)
            Manifest.permission.BLUETOOTH_CONNECT else Manifest.permission.BLUETOOTH
        return c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    fun checks(c: Context): List<Check> {
        val p = Prefs(c)
        val adapter = c.getSystemService(BluetoothManager::class.java)?.adapter
        val listener = c.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(c, NavListener::class.java))
        fun app(name: String, pkg: String) =
            Check(c.packageManager.getLaunchIntentForPackage(pkg) != null, "Zainstalowany: $name")
        return listOf(
            Check(p.enabled, "Automatyka włączona"),
            Check(hasBluetoothPermission(c) && runCatching { adapter?.isEnabled == true }.getOrDefault(false), "Bluetooth włączony"),
            Check(
                hasBluetoothPermission(c),
                "Uprawnienie Bluetooth"
            ),
            Check(p.devAddr.isNotEmpty(), "Wybrane auto", p.devName),
            Check(p.lastEvent.isNotEmpty(), "Zdarzenia Bluetooth docierają", p.lastEvent),
            Check(Settings.canDrawOverlays(c), "Wyświetlanie nad innymi aplikacjami"),
            Check(listener, "Dostęp do powiadomień"),
            Check(NavListener.instance != null, "Serwis powiadomień połączony"),
            Check(
                c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName),
                "Bez ograniczeń baterii"
            ),
            Check(c.getSystemService(NotificationManager::class.java).areNotificationsEnabled(), "Powiadomienia"),
            Check(ForceStopService.isEnabled(c), "Ułatwienia dostępu włączone"),
            Check(ForceStopService.isConnected(), "Serwis ułatwień dostępu połączony"),
            app("Yanosik", Launcher.YANOSIK),
            app("Spotify", Launcher.SPOTIFY),
            app("Mapy Google", Launcher.MAPS),
            Check(Geocoder.isPresent(), "Podpowiedzi adresów dostępne"),
            Check(!p.lastUpdate.startsWith("Instalacja nieudana"), "Aktualizacje",
                (if (p.remoteUpdate) "zdalne włączone. " else "zdalne wyłączone. ") + p.lastUpdate),
            Check(!p.lastStop.startsWith("[BŁĄD]"), "Ostatnie zatrzymanie Yanosika",
                p.lastStop.ifEmpty { "jeszcze nie było" })
        )
    }
}

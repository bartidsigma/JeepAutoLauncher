package pl.barti.jeeplauncher

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Odbiornik zarejestrowany w manifeście: system budzi aplikację tylko w chwili
 * połączenia lub rozłączenia Bluetooth. Żadnej usługi w tle, żadnego odpytywania.
 */
class BtReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val connected = action == BluetoothDevice.ACTION_ACL_CONNECTED
        if (!connected && action != BluetoothDevice.ACTION_ACL_DISCONNECTED) return

        val device: BluetoothDevice = (if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }) ?: return
        val addr = device.address ?: return

        val p = Prefs(context)

        // Zapisujemy każde zdarzenie, także z innych urządzeń. Widać je w aplikacji
        // i pozwala sprawdzić, czy zdarzenia w ogóle docierają i z jakim adresem.
        val name = try { device.name } catch (_: SecurityException) { null }
        val time = SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault()).format(Date())
        p.lastEvent = (if (connected) "połączono" else "rozłączono") + ": ${name ?: "?"} ($addr), $time"

        if (!p.enabled || p.devAddr.isEmpty() || !addr.equals(p.devAddr, ignoreCase = true)) return

        val h = Handler(Looper.getMainLooper())

        if (connected) {
            // Samochód zgłasza kilka połączeń (audio, telefon...), więc jedno uruchomienie na minutę.
            val now = System.currentTimeMillis()
            if (now - p.lastRun < 60_000) return
            p.lastRun = now

            val pending = goAsync()
            Launcher.run(context)
            h.postDelayed({ pending.finish() }, Launcher.TOTAL_MS)
        } else if (p.stopYanosik) {
            val pending = goAsync()
            h.postDelayed({
                Launcher.stopYanosik(context)
                h.postDelayed({ pending.finish() }, Launcher.STOP_MS)
            }, 3000)
        }
    }
}

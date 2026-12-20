package pl.barti.jeeplauncher

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Odbiornik zarejestrowany w manifeście: system budzi aplikację tylko w chwili
 * połączenia Bluetooth. Żadnej usługi w tle, żadnego odpytywania, więc zużycie baterii ~0.
 */
class BtReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return

        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
        val addr = device?.address ?: return

        val p = Prefs(context)
        if (!p.enabled || p.devAddr.isEmpty() || !addr.equals(p.devAddr, ignoreCase = true)) return

        // Samochód zgłasza kilka połączeń (audio, telefon...), więc jedno uruchomienie na minutę.
        val now = System.currentTimeMillis()
        if (now - p.lastRun < 60_000) return
        p.lastRun = now

        val pending = goAsync()
        Launcher.run(context)
        Handler(Looper.getMainLooper()).postDelayed({ pending.finish() }, Launcher.TOTAL_MS)
    }
}

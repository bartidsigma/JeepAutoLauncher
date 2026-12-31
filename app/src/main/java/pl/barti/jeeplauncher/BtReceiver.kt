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

        if (p.devAddr.isEmpty() || !addr.equals(p.devAddr, ignoreCase = true)) return

        if (!connected) {
            Launcher.cancelTrip(context.applicationContext)
            p.lastRun = 0L
        }
        if (!p.enabled) return

        AppLog.info(context, "Auto: ${p.lastEvent}")

        val h = Handler(Looper.getMainLooper())
        val now = System.currentTimeMillis()

        if (connected) {
            p.lastConnect = now
            // Wróciłeś do auta: odwołaj oczekujące zatrzymanie Yanosika.
            ForceStopService.cancel(context)

            // Samochód zgłasza kilka połączeń (audio, telefon...), więc jedno uruchomienie na minutę.
            if (now - p.lastRun < 60_000) return
            p.lastRun = now

            // Zgaszony ekran: trzymamy procesor na chodzie i (opcjonalnie) budzimy ekran.
            Wake.hold(context, Launcher.TOTAL_MS + 1500L, p.wakeScreen)
            val pending = goAsync()
            Launcher.run(context)
            h.postDelayed({ CloudSync.upload(context) }, 5000)
            // Kończymy przed limitem systemu; dalsze kroki dzieją się w żyjącym procesie.
            h.postDelayed({ pending.finish() }, 9000L)
        } else if (p.stopYanosik) {
            Wake.hold(context, 3000L + Launcher.STOP_MS + 1000L, false)
            val pending = goAsync()
            h.postDelayed({
                // Krótkie przerwy w łączności nie powinny zamykać Yanosika.
                if (p.lastConnect > now) {
                    AppLog.info(context, "Ponownie połączono: nie zamykam Yanosika")
                    pending.finish()
                } else {
                    Launcher.stopYanosik(context)
                    pending.finish()
                }
            }, 3000)
        }
    }
}

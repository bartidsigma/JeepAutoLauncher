package pl.barti.jeeplauncher

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var p: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Prefs(this)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        setContentView(buildUi())
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun fmt(min: Int) = "%02d:%02d".format(min / 60, min % 60)

    private fun installed(pkg: String) = packageManager.getLaunchIntentForPackage(pkg) != null

    private fun buildUi(): ScrollView {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(56), dp(16), dp(32))
        }

        fun title(t: String) {
            root.addView(TextView(this).apply {
                text = t
                textSize = 18f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, dp(20), 0, dp(6))
            })
        }

        fun label(t: String) {
            root.addView(TextView(this).apply {
                text = t
                textSize = 14f
            })
        }

        fun button(t: String, onClick: () -> Unit) {
            root.addView(Button(this).apply {
                text = t
                setOnClickListener { onClick() }
            })
        }

        fun check(t: String, v: Boolean, onChange: (Boolean) -> Unit) {
            root.addView(CheckBox(this).apply {
                text = t
                isChecked = v
                setOnCheckedChangeListener { _, c -> onChange(c) }
            })
        }

        root.addView(TextView(this).apply {
            text = "Jeep Auto Launcher v${BuildConfig.VERSION_NAME}"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        })

        check("Włączone", p.enabled) { p.enabled = it }

        // --- Samochód ---
        title("Samochód (Bluetooth)")
        label(if (p.devAddr.isEmpty()) "Nie wybrano urządzenia" else "Wybrane: ${p.devName} (${p.devAddr})")
        button("Wybierz urządzenie z listy sparowanych") {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
            } else {
                pickDevice()
            }
        }

        // --- Co uruchamiać ---
        title("Co uruchamiać po połączeniu")
        check("Spotify" + if (installed(Launcher.SPOTIFY)) "" else " (nie znaleziono aplikacji)", p.spotify) { p.spotify = it }
        check("Yanosik" + if (installed(Launcher.YANOSIK)) "" else " (nie znaleziono aplikacji)", p.yanosik) { p.yanosik = it }
        check("Nawigacja (Mapy Google)" + if (installed(Launcher.MAPS)) "" else " (nie znaleziono aplikacji)", p.nav) { p.nav = it }
        check("Wciśnij Play w Spotify (eksperymentalne)", p.playSpotify) { p.playSpotify = it }

        // --- Reguły godzinowe ---
        title("Automatyczny cel nawigacji")
        label("Jeśli w podanych godzinach nie ma aktywnej trasy, nawigacja ruszy do celu.")
        for (i in 0..1) {
            val r = p.rule(i)
            title("Cel ${i + 1}")
            check("Włączony", r.on) { p.sp.edit().putBoolean("r${i}_on", it).apply() }
            check("Tylko dni robocze (pn–pt)", r.weekdays) { p.sp.edit().putBoolean("r${i}_wd", it).apply() }
            button("Od: ${fmt(r.from)}") {
                pickTime(r.from) { m -> p.sp.edit().putInt("r${i}_from", m).apply(); refresh() }
            }
            button("Do: ${fmt(r.to)}") {
                pickTime(r.to) { m -> p.sp.edit().putInt("r${i}_to", m).apply(); refresh() }
            }
            label("Adres lub współrzędne:")
            root.addView(EditText(this).apply {
                hint = "np. Piotrkowska 1, Łódź  albo  51.7592,19.4560"
                setText(r.dest)
                addTextChangedListener(object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) {
                        p.sp.edit().putString("r${i}_dest", s.toString()).apply()
                    }
                    override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                    override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                })
            })
        }

        // --- Uprawnienia ---
        title("Uprawnienia")
        val btOk = checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        val overlayOk = Settings.canDrawOverlays(this)
        val listenerOk = getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(this, NavListener::class.java))
        val battOk = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

        label((if (btOk) "✓" else "✗") + " Bluetooth (wykrywanie połączenia)")
        if (!btOk) button("Przyznaj") {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
        }

        label((if (overlayOk) "✓" else "✗") + " Wyświetlanie nad innymi aplikacjami (wymagane do startu z tła)")
        if (!overlayOk) button("Przyznaj") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }

        label((if (listenerOk) "✓" else "✗") + " Dostęp do powiadomień (wykrywanie aktywnej trasy w Mapach)")
        if (!listenerOk) button("Przyznaj") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        label((if (battOk) "✓" else "✗") + " Bez ograniczeń baterii (zalecane na Oppo/ColorOS)")
        if (!battOk) button("Otwórz ustawienia baterii") {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }

        // --- Test ---
        title("Test")
        button("Uruchom teraz (jak po połączeniu)") { Launcher.run(this) }

        return ScrollView(this).apply { addView(root) }
    }

    @SuppressLint("MissingPermission")
    private fun pickDevice() {
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        val list = adapter?.bondedDevices?.toList() ?: emptyList()
        if (list.isEmpty()) {
            Toast.makeText(this, "Brak sparowanych urządzeń", Toast.LENGTH_LONG).show()
            return
        }
        val names = list.map { "${it.name ?: "?"} (${it.address})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Wybierz samochód")
            .setItems(names) { _, which ->
                val d = list[which]
                p.devName = d.name ?: d.address
                p.devAddr = d.address
                refresh()
            }
            .show()
    }

    private fun pickTime(current: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(this, { _, h, m -> onPicked(h * 60 + m) }, current / 60, current % 60, true).show()
    }
}

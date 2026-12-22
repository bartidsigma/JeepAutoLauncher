package pl.barti.jeeplauncher

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.location.Geocoder
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Panel diagnostyczny: stan uprawnień, aplikacji i dziennik zdarzeń. */
class AdminActivity : Activity() {

    private class Check(val ok: Boolean, val title: String, val detail: String = "")

    private lateinit var p: Prefs
    private var onlyProblems = false

    private val cText = Color.parseColor("#F2F5F9")
    private val cDim = Color.parseColor("#8A94A6")
    private val cOk = Color.parseColor("#3DDC97")
    private val cBad = Color.parseColor("#FF6B7A")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Prefs(this)
    }

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(t: String, size: Float, color: Int) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
    }

    private fun button(parent: LinearLayout, label: String, onClick: () -> Unit) {
        parent.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { onClick() }
        })
    }

    private fun title(parent: LinearLayout, t: String) {
        parent.addView(tv(t, 18f, cText).apply {
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(20), 0, dp(8))
        })
    }

    private fun checks(): List<Check> {
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        val listener = getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(this, NavListener::class.java))
        fun app(name: String, pkg: String) =
            Check(packageManager.getLaunchIntentForPackage(pkg) != null, "Zainstalowany: $name")
        return listOf(
            Check(p.enabled, "Automatyka włączona"),
            Check(adapter?.isEnabled == true, "Bluetooth włączony"),
            Check(
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED,
                "Uprawnienie Bluetooth"
            ),
            Check(p.devAddr.isNotEmpty(), "Wybrane auto", p.devName),
            Check(p.lastEvent.isNotEmpty(), "Zdarzenia Bluetooth docierają", p.lastEvent),
            Check(Settings.canDrawOverlays(this), "Wyświetlanie nad innymi aplikacjami"),
            Check(listener, "Dostęp do powiadomień"),
            Check(NavListener.instance != null, "Serwis powiadomień połączony"),
            Check(
                getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName),
                "Bez ograniczeń baterii"
            ),
            Check(ForceStopService.isEnabled(this), "Ułatwienia dostępu włączone"),
            Check(ForceStopService.isConnected(), "Serwis ułatwień dostępu połączony"),
            app("Yanosik", Launcher.YANOSIK),
            app("Spotify", Launcher.SPOTIFY),
            app("Mapy Google", Launcher.MAPS),
            Check(Geocoder.isPresent(), "Podpowiedzi adresów dostępne"),
            Check(!p.lastStop.startsWith("[BŁĄD]"), "Ostatnie zatrzymanie Yanosika",
                p.lastStop.ifEmpty { "jeszcze nie było" })
        )
    }

    private fun logLines(): List<String> {
        val all = AppLog.read(this).lines().filter { it.isNotBlank() }
        val list = if (onlyProblems) all.filter { "[BŁĄD]" in it || "[UWAGA]" in it } else all
        return list.takeLast(300).reversed()
    }

    private fun report(): String {
        val head = "Jeep Auto ${BuildConfig.VERSION_NAME}, ${Build.MANUFACTURER} ${Build.MODEL}, " +
            "Android ${Build.VERSION.RELEASE}, użytkownik: ${p.userName}"
        val state = checks().joinToString("\n") { "${if (it.ok) "OK " else "NIE"} ${it.title} ${it.detail}" }
        return "$head\n\n$state\n\n${AppLog.read(this).takeLast(60_000)}"
    }

    private fun build() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(32))
        }

        root.addView(tv("Panel admina", 26f, cText).apply { typeface = Typeface.DEFAULT_BOLD })
        root.addView(tv(
            "v${BuildConfig.VERSION_NAME} · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
            12f, cDim
        ))
        root.addView(Switch(this).apply {
            text = "Panel admina włączony"
            setTextColor(cText)
            isChecked = true
            setPadding(0, dp(14), 0, dp(6))
            setOnCheckedChangeListener { _, on ->
                if (!on) {
                    p.adminEnabled = false
                    finish()
                }
            }
        })

        title(root, "Nazwa użytkownika")
        val name = EditText(this).apply {
            setText(p.userName)
            setTextColor(cText)
            isSingleLine = true
        }
        root.addView(name)
        button(root, "Zapisz nazwę") {
            val n = name.text.toString().trim()
            if (n.isNotEmpty()) {
                p.userName = n
                AppLog.info(this, "Zmieniono nazwę użytkownika")
                Toast.makeText(this, "Zapisano", Toast.LENGTH_SHORT).show()
            }
        }

        title(root, "Stan")
        checks().forEach {
            root.addView(tv((if (it.ok) "✓ " else "✗ ") + it.title, 15f, if (it.ok) cOk else cBad).apply {
                setPadding(0, dp(5), 0, 0)
            })
            if (it.detail.isNotEmpty()) root.addView(tv(it.detail, 12f, cDim))
        }

        title(root, "Testy")
        button(root, "Uruchom aplikacje") { Launcher.run(this) }
        button(root, "Zatrzymaj Yanosika") { Launcher.stopYanosik(this) }

        title(root, "Dziennik (najnowsze na górze)")
        root.addView(CheckBox(this).apply {
            text = "Tylko błędy i ostrzeżenia"
            setTextColor(cText)
            isChecked = onlyProblems
            setOnCheckedChangeListener { _, c ->
                onlyProblems = c
                build()
            }
        })
        button(root, "Odśwież") { build() }
        button(root, "Kopiuj raport") {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Jeep Auto", report()))
            Toast.makeText(this, "Skopiowano", Toast.LENGTH_SHORT).show()
        }
        button(root, "Udostępnij raport") {
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report())
            startActivity(Intent.createChooser(i, "Udostępnij raport"))
        }
        button(root, "Wyczyść dziennik") {
            AlertDialog.Builder(this)
                .setTitle("Wyczyścić dziennik?")
                .setPositiveButton("Wyczyść") { _, _ -> AppLog.clear(this); build() }
                .setNegativeButton("Anuluj", null)
                .show()
        }
        val lines = logLines()
        root.addView(tv(if (lines.isEmpty()) "Brak wpisów" else lines.joinToString("\n\n"), 11f, cDim).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        })

        setContentView(ScrollView(this).apply {
            clipToPadding = false
            setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
                insets
            }
            addView(root)
        })
    }
}

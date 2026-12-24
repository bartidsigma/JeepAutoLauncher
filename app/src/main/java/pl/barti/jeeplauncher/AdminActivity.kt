package pl.barti.jeeplauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Panel diagnostyczny: stan uprawnień, aplikacji i dziennik zdarzeń. */
class AdminActivity : Activity() {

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

    private fun bg(color: String, radius: Int) = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(radius).toFloat()
    }

    private fun tv(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun add(parent: LinearLayout, v: android.view.View, top: Int = 0) {
        parent.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })
    }

    private fun card(root: LinearLayout, title: String): LinearLayout {
        add(root, tv(title.uppercase(), 12f, cDim, true).apply { letterSpacing = 0.08f }, 20)
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bg("#171B22", 20)
            setPadding(dp(16), dp(12), dp(16), dp(14))
        }
        add(root, c, 8)
        return c
    }

    private fun button(parent: LinearLayout, label: String, color: String = "#232A36", onClick: () -> Unit) {
        add(parent, Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(cText)
            background = bg(color, 14)
            stateListAnimator = null
            setOnClickListener { onClick() }
        }, 8)
    }

    private fun toggle(parent: LinearLayout, label: String, on: Boolean, change: (Boolean) -> Unit) {
        add(parent, Switch(this).apply {
            text = label
            textSize = 16f
            setTextColor(cText)
            isChecked = on
            setPadding(0, dp(6), 0, dp(6))
            setOnCheckedChangeListener { _, v -> change(v) }
        })
    }

    private fun logLines(): List<String> {
        val all = AppLog.read(this).lines().filter { it.isNotBlank() }
        val list = if (onlyProblems) all.filter { "[BŁĄD]" in it || "[UWAGA]" in it } else all
        return list.takeLast(300).reversed()
    }

    private fun report(): String {
        val head = "Jeep Auto ${BuildConfig.VERSION_NAME}, ${Build.MANUFACTURER} ${Build.MODEL}, " +
            "Android ${Build.VERSION.RELEASE}, użytkownik: ${p.userName}"
        val state = Diagnostics.format(Diagnostics.checks(this))
        return "$head\n\n$state\n\n${AppLog.read(this).takeLast(60_000)}"
    }

    private var scroll: ScrollView? = null
    private var taps = 0
    private var lastTap = 0L

    private fun build() {
        val y = scroll?.scrollY ?: 0
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(32))
        }
        val checks = Diagnostics.checks(this)
        val bad = checks.count { !it.ok }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#2E5BFF"), Color.parseColor("#6B3CFF"))
            ).apply { cornerRadius = dp(28).toFloat() }
            setPadding(dp(20), dp(18), dp(20), dp(16))
        }
        // 7 szybkich dotknięć: logowanie do panelu zdalnego.
        header.setOnClickListener {
            val now = System.currentTimeMillis()
            taps = if (now - lastTap < 1500) taps + 1 else 1
            lastTap = now
            if (taps >= 7) {
                taps = 0
                startActivity(Intent(this, RemoteAdminActivity::class.java))
            }
        }
        add(header, tv("Panel admina", 26f, Color.WHITE, true))
        add(header, tv("v${BuildConfig.VERSION_NAME} · ${Build.MODEL} · Android ${Build.VERSION.RELEASE}", 12f, Color.WHITE), 2)
        add(header, tv(if (bad == 0) "✓ Wszystko działa" else "Do sprawdzenia: $bad", 18f, Color.WHITE, true), 14)
        add(root, header)

        val main = card(root, "Panel")
        toggle(main, "Panel admina włączony", true) { if (!it) { p.adminEnabled = false; finish() } }
        val name = EditText(this).apply {
            setText(p.userName)
            setTextColor(cText)
            isSingleLine = true
            background = bg("#10141A", 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        add(main, name, 8)
        button(main, "Zapisz nazwę") {
            val n = name.text.toString().trim()
            if (n.isNotEmpty()) {
                p.userName = n
                Toast.makeText(this, "Zapisano", Toast.LENGTH_SHORT).show()
            }
        }

        val state = card(root, "Stan")
        checks.sortedBy { it.ok }.forEach {
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(7), 0, dp(7))
            }
            val dot = android.view.View(this).apply { background = bg(if (it.ok) "#3DDC97" else "#FF6B7A", 6) }
            row.addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(12) })
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            add(col, tv(it.title, 15f, cText))
            if (it.detail.isNotEmpty()) add(col, tv(it.detail.take(200), 12f, cDim))
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            add(state, row)
        }

        val tests = card(root, "Testy")
        button(tests, "Uruchom aplikacje", "#4C7DFF") { Launcher.run(this) }
        button(tests, "Zatrzymaj Yanosika") { Launcher.stopYanosik(this) }

        val cloud = card(root, "Panel zdalny")
        toggle(cloud, "Wysyłaj diagnostykę", p.cloudConsent == 1) {
            p.cloudConsent = if (it) 1 else 2
            if (it) CloudSync.upload(this, force = true) { build() }
        }
        add(cloud, tv(p.lastUploadResult.ifEmpty { "Jeszcze nic nie wysłano" }, 12f, cDim))
        button(cloud, "Wyślij teraz") { CloudSync.upload(this, force = true) { build() } }
        button(cloud, "Usuń moje dane z chmury") { CloudSync.delete(this) { build() } }

        val log = card(root, "Dziennik")
        toggle(log, "Tylko błędy i ostrzeżenia", onlyProblems) { onlyProblems = it; build() }
        button(log, "Odśwież") { build() }
        button(log, "Kopiuj raport") {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Jeep Auto", report()))
            Toast.makeText(this, "Skopiowano", Toast.LENGTH_SHORT).show()
        }
        button(log, "Udostępnij raport") {
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report())
            startActivity(Intent.createChooser(i, "Udostępnij raport"))
        }
        button(log, "Wyczyść dziennik") {
            AlertDialog.Builder(this)
                .setTitle("Wyczyścić dziennik?")
                .setPositiveButton("Wyczyść") { _, _ -> AppLog.clear(this); build() }
                .setNegativeButton("Anuluj", null)
                .show()
        }
        logLines().take(120).forEach {
            val color = when {
                "[BŁĄD]" in it -> cBad
                "[UWAGA]" in it -> Color.parseColor("#FFB020")
                "[OK]" in it -> cOk
                else -> cDim
            }
            add(log, tv(it, 11f, color).apply {
                background = bg("#10141A", 10)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                setTextIsSelectable(true)
            }, 6)
        }

        val sv = ScrollView(this).apply {
            clipToPadding = false
            setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
                insets
            }
            addView(root)
        }
        scroll = sv
        setContentView(sv)
        sv.post { sv.scrollTo(0, y) }
    }
}

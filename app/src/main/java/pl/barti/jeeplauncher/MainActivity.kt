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
import android.os.Build
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var p: Prefs
    private var scroll: ScrollView? = null
    private var nameDialogShown = false
    private var taps = 0
    private var lastTap = 0L

    // Paleta. Jedna ciemna, spójna z ikoną: granat/fiolet jako akcent.
    private val cBg = Color.parseColor("#0E1116")
    private val cCard = Color.parseColor("#171B22")
    private val cField = Color.parseColor("#1F2530")
    private val cStroke = Color.parseColor("#262C37")
    private val cText = Color.parseColor("#F2F5F9")
    private val cDim = Color.parseColor("#8A94A6")
    private val cAccent = Color.parseColor("#4C7DFF")
    private val cOk = Color.parseColor("#3DDC97")
    private val cWarn = Color.parseColor("#FFB020")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Prefs(this)
    }

    override fun onResume() {
        super.onResume()
        refresh()
        if (intent.getBooleanExtra(Notify.EXTRA_STOP, false)) {
            intent.removeExtra(Notify.EXTRA_STOP)
            // Krótka chwila, żeby okno aplikacji było już widoczne.
            window.decorView.postDelayed({ Launcher.stopYanosik(this) }, 500)
        }
        if (p.userName.isEmpty()) {
            askName()
        } else if (p.cloudConsent == 0) {
            askConsent()
        } else {
            CloudSync.upload(this)
        }
    }

    /** Nic nie wychodzi z telefonu bez wyraźnej zgody. */
    private fun askConsent() {
        if (nameDialogShown) return
        nameDialogShown = true
        AlertDialog.Builder(this)
            .setTitle("Wysyłać diagnostykę?")
            .setMessage(
                "Autor aplikacji zobaczy: Twoją nazwę, model telefonu, wersję Androida i aplikacji, " +
                    "stan uprawnień, nazwy i adresy urządzeń Bluetooth oraz dziennik zdarzeń i błędów " +
                    "(w tym teksty z ekranu Ustawień, gdy zatrzymanie Yanosika się nie uda). " +
                    "Dane trafiają do bazy Google Firebase. Możesz to wyłączyć i usunąć dane w panelu admina " +
                    "(7 dotknięć w nagłówek)."
            )
            .setCancelable(false)
            .setPositiveButton("Zgadzam się") { _, _ ->
                p.cloudConsent = 1
                nameDialogShown = false
                CloudSync.upload(this, force = true)
            }
            .setNegativeButton("Nie") { _, _ ->
                p.cloudConsent = 2
                nameDialogShown = false
            }
            .show()
    }

    /** Przy pierwszym otwarciu prosimy o nazwę (widać ją w raporcie diagnostycznym). */
    private fun askName() {
        if (nameDialogShown) return
        nameDialogShown = true
        val input = EditText(this).apply {
            hint = "np. Bartek"
            isSingleLine = true
        }
        AlertDialog.Builder(this)
            .setTitle("Jak się nazywasz?")
            .setView(input)
            .setCancelable(false)
            .setPositiveButton("Zapisz") { _, _ ->
                p.userName = input.text.toString().trim().ifEmpty { "Kierowca" }
                nameDialogShown = false
                refresh()
                if (p.cloudConsent == 0) askConsent()
            }
            .show()
    }

    /** 7 szybkich dotknięć w nagłówek włącza panel admina. */
    private fun onHeaderTap() {
        val now = System.currentTimeMillis()
        taps = if (now - lastTap < 1500) taps + 1 else 1
        lastTap = now
        if (taps >= 7) {
            taps = 0
            p.adminEnabled = true
            refresh()
            startActivity(Intent(this, AdminActivity::class.java))
        }
    }

    /** Przebudowa ekranu z zachowaniem pozycji przewijania. */
    private fun refresh() {
        val y = scroll?.scrollY ?: 0
        val sv = buildUi()
        scroll = sv
        setContentView(sv)
        sv.post { sv.scrollTo(0, y) }
    }

    // ---------------------------------------------------------------- pomocnicze

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun fmt(min: Int) = "%02d:%02d".format(min / 60, min % 60)

    private fun installed(pkg: String) = packageManager.getLaunchIntentForPackage(pkg) != null

    private fun rounded(fill: Int, radiusDp: Int, strokeColor: Int = 0, strokeDp: Int = 0) =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeDp > 0) setStroke(dp(strokeDp), strokeColor)
        }

    private fun tv(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
    }

    private fun space(parent: LinearLayout, hDp: Int) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(hDp)))
    }

    private fun section(parent: LinearLayout, t: String) {
        parent.addView(tv(t.uppercase(), 12f, cDim, true).apply {
            letterSpacing = 0.08f
            setPadding(dp(6), dp(14), 0, dp(8))
        })
    }

    private fun card(parent: LinearLayout): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cCard, 20, cStroke, 1)
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        parent.addView(c, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(4) })
        return c
    }

    private fun divider(parent: LinearLayout) {
        val d = View(this).apply { setBackgroundColor(cStroke) }
        parent.addView(d, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
    }

    private fun styledSwitch(checked: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        isChecked = checked
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        thumbTintList = ColorStateList(states, intArrayOf(Color.WHITE, Color.parseColor("#B6BDC9")))
        trackTintList = ColorStateList(states, intArrayOf(cAccent, Color.parseColor("#2F3743")))
        setOnCheckedChangeListener { _, c -> onChange(c) }
    }

    private fun toggleRow(
        parent: LinearLayout, title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tv(title, 16f, cText))
        if (sub != null) col.addView(tv(sub, 12f, cDim))
        val sw = styledSwitch(checked, onChange)
        row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(sw)
        row.setOnClickListener { sw.toggle() }
        parent.addView(row)
    }

    private fun styledButton(label: String, primary: Boolean, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(if (primary) Color.WHITE else cText)
        stateListAnimator = null
        minHeight = 0
        minimumHeight = 0
        setPadding(dp(18), dp(13), dp(18), dp(13))
        val bg = rounded(if (primary) cAccent else cField, 14, cStroke, if (primary) 0 else 1)
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), bg, null)
        setOnClickListener { onClick() }
    }

    private fun pill(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 13f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(cAccent)
        stateListAnimator = null
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(14), dp(8), dp(14), dp(8))
        val bg = rounded(Color.parseColor("#264C7DFF"), 20)
        background = RippleDrawable(ColorStateList.valueOf(0x334C7DFF), bg, null)
        setOnClickListener { onClick() }
    }

    private fun fullWidth(parent: LinearLayout, b: View, topDp: Int = 8) {
        parent.addView(b, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(topDp) })
    }

    private fun permRow(
        parent: LinearLayout, ok: Boolean, title: String, hint: String?, action: (() -> Unit)?
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (ok) cOk else cWarn)
            }
        }
        row.addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(12) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tv(title, 15f, cText))
        if (!ok && hint != null) col.addView(tv(hint, 12f, cDim))
        row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (!ok && action != null) {
            row.addView(pill("Przyznaj") { action() },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(10) })
        }
        parent.addView(row)
    }

    // ---------------------------------------------------------------- ekran

    private fun update() {
        Toast.makeText(this, "Sprawdzam aktualizacje…", Toast.LENGTH_SHORT).show()
        Updater.check(this) { msg ->
            if (isFinishing || isDestroyed) return@check
            AlertDialog.Builder(this)
                .setTitle("Aktualizacja")
                .setMessage(msg)
                .setPositiveButton("OK") { _, _ ->
                    if (msg == Updater.NEEDS_PERMISSION) {
                        startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                    }
                }
                .show()
        }
    }

    private fun buildUi(): ScrollView {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(32))
        }
        val sv = ScrollView(this).apply {
            setBackgroundColor(cBg)
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            // Edge-to-edge (targetSdk 35): odsuwamy treść od pasków systemowych.
            setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
                insets
            }
            addView(content)
        }

        // ---------- Nagłówek
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#2E5BFF"), Color.parseColor("#6B3CFF"))
            ).apply { cornerRadius = dp(28).toFloat() }
            setPadding(dp(20), dp(20), dp(20), dp(8))
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(
            tv("Jeep Auto", 28f, Color.WHITE, true),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        topRow.addView(tv("v${BuildConfig.VERSION_NAME}", 12f, Color.WHITE, true).apply {
            background = rounded(Color.parseColor("#33FFFFFF"), 20)
            setPadding(dp(12), dp(5), dp(12), dp(5))
        })
        header.setOnClickListener { onHeaderTap() }
        header.addView(topRow)
        if (p.userName.isNotEmpty()) {
            header.addView(tv("Cześć, ${p.userName}", 15f, Color.WHITE, true).apply { setPadding(0, dp(4), 0, 0) })
        }
        header.addView(tv("Spotify, Yanosik i nawigacja startują same po połączeniu z autem.", 13f,
            Color.parseColor("#D5DDFF")).apply { setPadding(0, dp(6), 0, dp(14)) })

        val stateTv = tv(if (p.enabled) "Włączona" else "Wyłączona", 13f, Color.parseColor("#D5DDFF"))
        val masterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        val masterCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        masterCol.addView(tv("Automatyka", 17f, Color.WHITE, true))
        masterCol.addView(stateTv)
        val masterSw = styledSwitch(p.enabled) {
            p.enabled = it
            stateTv.text = if (it) "Włączona" else "Wyłączona"
        }
        masterRow.addView(masterCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        masterRow.addView(masterSw)
        masterRow.setOnClickListener { masterSw.toggle() }
        val sep = View(this).apply { setBackgroundColor(Color.parseColor("#33FFFFFF")) }
        header.addView(sep, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
        header.addView(masterRow)
        content.addView(header)

        // ---------- Samochód
        section(content, "Samochód")
        val car = card(content)
        if (p.devAddr.isEmpty()) {
            car.addView(tv("Nie wybrano auta", 18f, cWarn, true))
            car.addView(tv("Wybierz sparowane urządzenie Bluetooth swojego Jeepa.", 12f, cDim))
        } else {
            car.addView(tv(p.devName, 18f, cText, true))
            car.addView(tv(p.devAddr, 12f, cDim))
        }
        car.addView(tv(
            if (p.lastEvent.isEmpty()) "Ostatnie zdarzenie: jeszcze nic nie dotarło"
            else "Ostatnie zdarzenie: ${p.lastEvent}",
            11f, cDim
        ).apply { setPadding(0, dp(10), 0, 0) })
        fullWidth(car, styledButton(if (p.devAddr.isEmpty()) "Wybierz auto z listy" else "Zmień auto", true) {
            if (Build.VERSION.SDK_INT >= 31 && !Diagnostics.hasBluetoothPermission(this)) {
                requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), pickCarRequest)
            } else {
                pickDevice()
            }
        }, 12)
        space(car, 4)

        // ---------- Aplikacje
        section(content, "Po połączeniu")
        val apps = card(content)
        toggleRow(apps, "Spotify", if (installed(Launcher.SPOTIFY)) "Zainstalowany" else "Nie znaleziono aplikacji", p.spotify) { p.spotify = it }
        divider(apps)
        toggleRow(apps, "Yanosik", if (installed(Launcher.YANOSIK)) "Zainstalowany" else "Nie znaleziono aplikacji", p.yanosik) { p.yanosik = it }
        divider(apps)
        toggleRow(apps, "Nawigacja", if (installed(Launcher.MAPS)) "Mapy Google" else "Nie znaleziono Map Google", p.nav) { p.nav = it }
        divider(apps)
        toggleRow(apps, "Play w Spotify", "Wciska Play po uruchomieniu (eksperymentalne)", p.playSpotify) { p.playSpotify = it }
        divider(apps)
        toggleRow(apps, "Wybudź ekran na czas startu", "Opcjonalne. Wyłącz, aby próbować startu bez podświetlenia.", p.wakeScreen) { p.wakeScreen = it }

        section(content, "Po wyjściu z auta")
        val after = card(content)
        toggleRow(after, "Zamknij Yanosika", "Zatrzymuje aplikację po rozłączeniu z autem", p.stopYanosik) { p.stopYanosik = it }

        // ---------- Cele nawigacji
        section(content, "Automatyczny cel nawigacji")
        for (i in 0..1) {
            val r = p.rule(i)
            val c = card(content)
            toggleRow(c, "Cel ${i + 1}", "W podanych godzinach, gdy nie ma aktywnej trasy", r.on) {
                p.sp.edit().putBoolean("r${i}_on", it).apply()
            }
            divider(c)
            toggleRow(c, "Tylko dni robocze", "Poniedziałek – piątek", r.weekdays) {
                p.sp.edit().putBoolean("r${i}_wd", it).apply()
            }
            val times = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            times.addView(styledButton("Od  ${fmt(r.from)}", false) {
                pickTime(r.from) { m -> p.sp.edit().putInt("r${i}_from", m).apply(); refresh() }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            times.addView(styledButton("Do  ${fmt(r.to)}", false) {
                pickTime(r.to) { m -> p.sp.edit().putInt("r${i}_to", m).apply(); refresh() }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(6) })
            fullWidth(c, times, 10)
            // --- Pole adresu z podpowiedziami i potwierdzeniem
            val status = tv("", 12f, cDim).apply { setPadding(dp(4), dp(8), dp(4), dp(2)) }
            val sugBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val main = Handler(Looper.getMainLooper())
            var pendingSearch: Runnable? = null
            var revision = 0
            var suppress = false

            fun showStatus(ok: Boolean?, msg: String) {
                status.text = msg
                status.setTextColor(if (ok == true) cOk else if (ok == false) cWarn else cDim)
            }

            // geo puste = adres nieweryfikowany; wtedy Mapy dostaną tekst tak, jak wpisany.
            fun saveDest(text: String, geo: String) {
                p.sp.edit()
                    .putString("r${i}_dest", text)
                    .putString("r${i}_geo", geo)
                    .putString("r${i}_geoText", if (geo.isEmpty()) "" else text)
                    .apply()
            }

            if (r.dest.isBlank()) {
                showStatus(null, "Zacznij wpisywać adres, a podpowiem pasujące miejsca.")
            } else if (r.geo.isNotEmpty()) {
                showStatus(true, "✓ Zapisano. Nawigacja ruszy dokładnie tutaj.")
            } else {
                showStatus(null, "Adres zostanie przekazany do Map tak, jak wpisany. Zmień go, by zobaczyć podpowiedzi.")
            }

            val field = EditText(this).apply {
                hint = "Adres lub współrzędne"
                setHintTextColor(cDim)
                setTextColor(cText)
                textSize = 15f
                isSingleLine = true
                background = rounded(Color.parseColor("#10141A"), 12, cStroke, 1)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setText(r.dest)
            }

            fun addSuggestion(h: AddressSuggest.Hit) {
                val row = TextView(this).apply {
                    text = h.label
                    textSize = 14f
                    setTextColor(cText)
                    background = rounded(cField, 12, cStroke, 1)
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    setOnClickListener {
                        revision++
                        suppress = true
                        field.setText(h.label)
                        field.setSelection(field.text.length)
                        suppress = false
                        saveDest(h.label, "${h.lat},${h.lng}")
                        sugBox.removeAllViews()
                        showStatus(true, "✓ Wybrano. Nawigacja ruszy dokładnie tutaj.")
                    }
                }
                sugBox.addView(row, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) })
            }

            val clear = pill("Wyczyść cel") { field.text.clear() }
            clear.visibility = if (field.text.isEmpty()) View.GONE else View.VISIBLE
            field.addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    clear.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                    if (suppress) return
                    val request = ++revision
                    val text = s.toString()
                    // Ręczna zmiana unieważnia wcześniej wybrane współrzędne.
                    saveDest(text, "")
                    pendingSearch?.let { main.removeCallbacks(it) }
                    sugBox.removeAllViews()
                    val q = text.trim()
                    if (q.isEmpty()) {
                        showStatus(null, "Zacznij wpisywać adres, a podpowiem pasujące miejsca.")
                        return
                    }
                    val coords = AddressSuggest.parseCoords(q)
                    if (coords != null) {
                        saveDest(text, "${coords.lat},${coords.lng}")
                        showStatus(true, "✓ Współrzędne rozpoznane: ${coords.lat}, ${coords.lng}")
                        return
                    }
                    if (q.length < 3) {
                        showStatus(null, "Wpisuj dalej…")
                        return
                    }
                    showStatus(null, "Szukam…")
                    // Czekamy chwilę po ostatniej literze, żeby nie pytać o każdą z osobna.
                    val run = Runnable {
                        if (!field.isAttachedToWindow || request != revision) return@Runnable
                        AddressSuggest.search(this@MainActivity, q) { hits ->
                            if (!field.isAttachedToWindow || request != revision) return@search
                            sugBox.removeAllViews()
                            if (hits == null) {
                                showStatus(null, "Podpowiedzi są niedostępne na tym telefonie. Adres trafi do Map tak, jak wpisany.")
                            } else if (hits.isEmpty()) {
                                showStatus(false, "✗ Nie znaleziono takiego adresu. Sprawdź pisownię.")
                            } else {
                                showStatus(null, "Wybierz podpowiedź, żeby potwierdzić adres:")
                                hits.forEach { addSuggestion(it) }
                            }
                        }
                    }
                    pendingSearch = run
                    main.postDelayed(run, 700)
                }
                override fun beforeTextChanged(s: CharSequence?, st: Int, c2: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c2: Int) {}
            })

            fullWidth(c, field, 10)
            c.addView(status)
            c.addView(sugBox)
            c.addView(clear)
            space(c, 4)
        }

        // ---------- Uprawnienia
        section(content, "Uprawnienia")
        val perms = card(content)
        val btOk = Diagnostics.hasBluetoothPermission(this)
        val overlayOk = Settings.canDrawOverlays(this)
        val listenerOk = getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(this, NavListener::class.java))
        val battOk = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        val a11yOk = ForceStopService.isEnabled(this)

        permRow(perms, btOk, "Bluetooth", "Potrzebne do wykrycia połączenia z autem") {
            if (Build.VERSION.SDK_INT >= 31) requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
        }
        divider(perms)
        permRow(perms, overlayOk, "Wyświetlanie nad innymi aplikacjami", "Wymagane do uruchamiania aplikacji z tła") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        divider(perms)
        permRow(perms, listenerOk, "Dostęp do powiadomień", "Wymagany do automatycznego wyboru celu w Mapach") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        divider(perms)
        permRow(perms, battOk, "Bez ograniczeń baterii", "Zalecane na Oppo / ColorOS") {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        divider(perms)
        val notifyOk = getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        permRow(perms, notifyOk, "Powiadomienia", "Skróty do aplikacji, start trasy i zamykanie Yanosika") {
            if (Build.VERSION.SDK_INT >= 33 && !askedNotifications) {
                askedNotifications = true
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3)
            } else {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
        }
        divider(perms)
        permRow(
            perms, a11yOk, "Ułatwienia dostępu",
            "Pewne zatrzymanie Yanosika. Jeśli opcja jest wyszarzona: Ustawienia → Aplikacje → Jeep Auto → ⋮ → Zezwól na ustawienia z ograniczeniami"
        ) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        // ---------- Aktualizacje
        section(content, "Aktualizacje")
        val upd = card(content)
        fullWidth(upd, styledButton("Automatycznie aktualizuj", true) { update() }, 8)
        toggleRow(upd, "Zdalne aktualizacje", "Administrator może zlecić instalację nowej wersji (wymaga wysyłania diagnostyki)", p.remoteUpdate) {
            p.remoteUpdate = it
            CommandJob.sync(this)
            if (it) CloudSync.upload(this, force = true)
        }

        // ---------- Test
        section(content, "Test")
        val test = card(content)
        fullWidth(test, styledButton("Uruchom teraz", true) { Launcher.run(this) }, 8)
        fullWidth(test, styledButton("Zatrzymaj Yanosika teraz", false) { Launcher.stopYanosik(this) }, 8)
        space(test, 4)

        if (p.adminEnabled) {
            fullWidth(content, styledButton("Panel admina", false) {
                startActivity(Intent(this, AdminActivity::class.java))
            }, 16)
        }

        content.addView(tv("Jeep Auto Launcher v${BuildConfig.VERSION_NAME}", 11f, cDim).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        return sv
    }

    private val pickCarRequest = 2
    private var askedNotifications = false

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == pickCarRequest && results.isNotEmpty()) {
            if (Diagnostics.hasBluetoothPermission(this)) pickDevice()
            else Toast.makeText(this, "Aby wybrać auto, zezwól na dostęp do urządzeń w pobliżu.", Toast.LENGTH_LONG).show()
        }
    }

    private fun bluetoothHelp(message: String) {
        AlertDialog.Builder(this).setTitle("Wybierz samochód").setMessage(message)
            .setPositiveButton("Ustawienia Bluetooth") { _, _ ->
                startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }.setNegativeButton("Anuluj", null).show()
    }

    @SuppressLint("MissingPermission")
    private fun pickDevice() {
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) {
            Toast.makeText(this, "Bluetooth niedostępny", Toast.LENGTH_LONG).show()
            return
        }
        val devices = try {
            if (!adapter.isEnabled) return bluetoothHelp("Włącz Bluetooth, aby wybrać auto.")
            adapter.bondedDevices.orEmpty().map { device ->
                device.address to device.name.orEmpty().ifBlank { "Bez nazwy" }
            }.sortedBy { it.second.lowercase() }
        } catch (_: SecurityException) {
            Toast.makeText(this, "Brak uprawnienia Bluetooth", Toast.LENGTH_LONG).show()
            return
        }
        if (devices.isEmpty()) return bluetoothHelp("Najpierw sparuj telefon z samochodem.")
        val names = devices.map { (address, name) -> "$name ($address)" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Wybierz samochód")
            .setSingleChoiceItems(names, devices.indexOfFirst { it.first == p.devAddr }) { dialog, which ->
                val (address, name) = devices[which]
                p.devName = name
                p.devAddr = address
                dialog.dismiss()
                refresh()
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun pickTime(current: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(this, { _, h, m -> onPicked(h * 60 + m) }, current / 60, current % 60, true).show()
    }
}

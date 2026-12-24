package pl.barti.jeeplauncher

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

/**
 * To samo co panel .exe: logowanie kontem admina i podgląd telefonów.
 * Ukrycie ekranu to tylko wygoda; danych pilnują zasady Firestore (czyta tylko admin).
 * Hasło nie jest zapisywane, a sesja żyje tylko w pamięci procesu.
 */
class RemoteAdminActivity : Activity() {

    private companion object {
        var token = ""
        var refresh = ""
        var expires = 0L
        val pool = Executors.newSingleThreadExecutor()
    }

    private var devices = listOf<Map<String, String>>()
    private var selected: String? = null
    private var onlyProblems = false

    private val cText = Color.parseColor("#F2F5F9")
    private val cDim = Color.parseColor("#8A94A6")
    private val cOk = Color.parseColor("#3DDC97")
    private val cWarn = Color.parseColor("#FFB020")
    private val cBad = Color.parseColor("#FF6B7A")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (refresh.isEmpty()) showLogin() else load()
    }

    // ---------------------------------------------------------------- sieć

    private fun <T> run(work: () -> T, done: (T) -> Unit) {
        pool.execute {
            val result = runCatching(work)
            Handler(Looper.getMainLooper()).post {
                if (isDestroyed) return@post
                result.onSuccess(done).onFailure {
                    Toast.makeText(this, "Błąd: ${it.message?.take(200)}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun login(email: String, password: String) {
        val body = JSONObject().put("email", email).put("password", password).put("returnSecureToken", true)
        val r = JSONObject(
            CloudSync.call(
                "POST", "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${CloudSync.KEY}",
                body.toString(), "application/json", null
            )
        )
        token = r.getString("idToken")
        refresh = r.getString("refreshToken")
        expires = System.currentTimeMillis() + (r.getString("expiresIn").toLong() - 60) * 1000
    }

    private fun freshToken(): String {
        if (System.currentTimeMillis() > expires) {
            val r = JSONObject(
                CloudSync.call(
                    "POST", "https://securetoken.googleapis.com/v1/token?key=${CloudSync.KEY}",
                    "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refresh, "UTF-8"),
                    "application/x-www-form-urlencoded", null
                )
            )
            token = r.getString("id_token")
            refresh = r.getString("refresh_token")
            expires = System.currentTimeMillis() + (r.getString("expires_in").toLong() - 60) * 1000
        }
        return token
    }

    private fun fetch(): List<Map<String, String>> {
        val list = mutableListOf<Map<String, String>>()
        var page = ""
        do {
            val url = CloudSync.DOCS.trimEnd('/') + "?pageSize=100" +
                (if (page.isEmpty()) "" else "&pageToken=" + URLEncoder.encode(page, "UTF-8"))
            val r = JSONObject(CloudSync.call("GET", url, null, "application/json", freshToken()))
            val docs = r.optJSONArray("documents")
            for (i in 0 until (docs?.length() ?: 0)) {
                val d = docs!!.getJSONObject(i)
                val fields = d.optJSONObject("fields") ?: JSONObject()
                val item = mutableMapOf("id" to d.getString("name").substringAfterLast('/'))
                for (key in fields.keys()) {
                    val v = fields.getJSONObject(key)
                    item[key] = v.optString("stringValue", v.optString("timestampValue"))
                }
                list.add(item)
            }
            page = r.optString("nextPageToken")
        } while (page.isNotEmpty())
        return list.sortedByDescending { it["updated"] }
    }

    private fun load() {
        showMessage("Pobieranie…")
        run({ fetch() }) {
            devices = it
            render()
        }
    }

    private fun sendUpdate(id: String) {
        run({
            val time = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
            val body = JSONObject().put("fields",
                JSONObject().put("updateAt", JSONObject().put("timestampValue", time)))
            CloudSync.call("PATCH", CloudSync.DOCS.replace("/devices/", "/commands/") + id,
                body.toString(), "application/json", freshToken())
        }) {
            Toast.makeText(this, "Wysłano. Telefon wykona to przy najbliższym połączeniu.", Toast.LENGTH_LONG).show()
        }
    }

    // ---------------------------------------------------------------- widok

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

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun card(root: LinearLayout): LinearLayout {
        val c = column().apply {
            background = bg("#171B22", 20)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        add(root, c, 10)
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

    private fun show(root: LinearLayout) {
        setContentView(ScrollView(this).apply {
            clipToPadding = false
            setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
                insets
            }
            addView(root)
        })
    }

    private fun page(title: String) = column().apply {
        setPadding(dp(16), dp(16), dp(16), dp(32))
        add(this, tv(title, 26f, cText, true))
    }

    private fun showMessage(msg: String) {
        val root = page("Panel zdalny")
        add(root, tv(msg, 14f, cDim), 12)
        show(root)
    }

    private fun showLogin() {
        val root = page("Logowanie admina")
        val c = card(root)
        fun field(hintText: String, type: Int) = EditText(this).apply {
            hint = hintText
            inputType = type
            setTextColor(cText)
            setHintTextColor(cDim)
            background = bg("#10141A", 12)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            add(c, this, 8)
        }
        val email = field("E-mail", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val password = field("Hasło", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        button(c, "Zaloguj się", "#4C7DFF") {
            val e = email.text.toString().trim()
            val pw = password.text.toString()
            run({ login(e, pw) }) { load() }
        }
        show(root)
    }

    private fun localTime(stamp: String): String = try {
        val d = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(stamp.take(19))!!
        SimpleDateFormat("dd.MM HH:mm", Locale.US).format(d)
    } catch (e: Exception) {
        stamp
    }

    private fun render() {
        val d = devices.firstOrNull { it["id"] == selected }
        if (d == null) renderList() else renderDevice(d)
    }

    private fun renderList() {
        val root = page("Urządzenia")
        button(root, "Odśwież", "#4C7DFF") { load() }
        button(root, "Wyloguj") {
            token = ""
            refresh = ""
            showLogin()
        }
        if (devices.isEmpty()) add(root, tv("Brak urządzeń", 14f, cDim), 16)
        devices.forEach { d ->
            val c = card(root)
            val problems = d["problems"] ?: "0"
            add(c, tv(d["name"] ?: "?", 18f, cText, true))
            add(c, tv("${d["model"]} · v${d["version"]}", 12f, cDim))
            add(c, tv(
                (if (problems == "0") "● OK" else "● Do sprawdzenia: $problems") + "   " + localTime(d["updated"] ?: ""),
                12f, if (problems == "0") cOk else cWarn
            ), 4)
            c.setOnClickListener {
                selected = d["id"]
                render()
            }
        }
        show(root)
    }

    private fun renderDevice(d: Map<String, String>) {
        val root = page(d["name"] ?: "?")
        add(root, tv("${d["model"]} · Android ${d["android"]} · v${d["version"]} · ${localTime(d["updated"] ?: "")}", 12f, cDim))
        button(root, "← Lista urządzeń") {
            selected = null
            render()
        }
        button(root, "Zaktualizuj telefon", "#4C7DFF") { sendUpdate(d["id"]!!) }
        button(root, "Kopiuj raport") {
            val report = "${d["name"]} | ${d["model"]} | v${d["version"]}\n${d["checks"]}\n\n${d["log"]}"
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Jeep Auto", report))
            Toast.makeText(this, "Skopiowano", Toast.LENGTH_SHORT).show()
        }

        val state = card(root)
        (d["checks"] ?: "").lines().filter { it.length > 2 }.sortedBy { it.startsWith("✓") }.forEach {
            val detail = it.substringAfter('\t', "")
            add(state, tv("● " + it.drop(2).substringBefore('\t'), 15f, if (it.startsWith("✓")) cOk else cBad), 6)
            if (detail.isNotEmpty()) add(state, tv(detail.take(200), 12f, cDim))
        }

        button(root, if (onlyProblems) "Pokaż wszystko" else "Pokaż tylko problemy") {
            onlyProblems = !onlyProblems
            render()
        }
        val log = card(root)
        val lines = (d["log"] ?: "").lines().filter {
            it.isNotBlank() && (!onlyProblems || "[BŁĄD]" in it || "[UWAGA]" in it)
        }.takeLast(150).reversed()
        if (lines.isEmpty()) add(log, tv("Brak wpisów", 12f, cDim))
        lines.forEach {
            val color = when {
                "[BŁĄD]" in it -> cBad
                "[UWAGA]" in it -> cWarn
                "[OK]" in it -> cOk
                else -> cDim
            }
            add(log, tv(it, 11f, color).apply { setTextIsSelectable(true) }, 6)
        }
        show(root)
    }

    @Deprecated("Wystarcza przy targetSdk 35")
    override fun onBackPressed() {
        if (selected != null) {
            selected = null
            render()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }
}

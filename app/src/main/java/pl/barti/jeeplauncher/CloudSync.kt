package pl.barti.jeeplauncher

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

/**
 * Wysyła diagnostykę do Firestore przez zwykłe REST API (bez bibliotek Firebase).
 * Klucz Web API jest publiczny z założenia; dostępu pilnują zasady bazy.
 * Działa tylko po zgodzie użytkownika (Prefs.cloudConsent == 1).
 */
object CloudSync {
    private const val KEY = "AIzaSyCbCzUUK2jVd534AOt4zr_uaZXS8O_KgRQ"
    private const val DOCS =
        "https://firestore.googleapis.com/v1/projects/jeep-auto-a61f2/databases/(default)/documents/devices/"

    // Jeden wątek: wysyłki nie nakładają się na siebie.
    private val pool = Executors.newSingleThreadExecutor()

    private class HttpError(val code: Int, message: String) : IOException("HTTP $code: $message")

    /** force = pomiń ograniczenie częstotliwości (przycisk, wynik zatrzymania). */
    fun upload(ctx: Context, force: Boolean = false, onDone: ((String) -> Unit)? = null) {
        val app = ctx.applicationContext
        val p = Prefs(app)
        if (p.cloudConsent != 1) {
            onDone?.invoke("Wysyłanie jest wyłączone")
            return
        }
        val now = System.currentTimeMillis()
        if (!force && now - p.lastUpload < 30_000) return
        p.lastUpload = now
        pool.execute {
            val result = try {
                val token = token(p)
                val time = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                    .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
                val checks = Diagnostics.checks(app)
                val fields = JSONObject()
                    .put("name", text(p.userName))
                    .put("model", text("${Build.MANUFACTURER} ${Build.MODEL}"))
                    .put("android", text(Build.VERSION.RELEASE))
                    .put("version", text(BuildConfig.VERSION_NAME))
                    .put("updated", JSONObject().put("timestampValue", time))
                    .put("problems", text(checks.count { !it.ok }.toString()))
                    .put("checks", text(Diagnostics.format(checks)))
                    .put("log", text(AppLog.read(app).takeLast(60_000)))
                call("PATCH", DOCS + p.cloudUid, JSONObject().put("fields", fields).toString(), "application/json", token)
                checkCommand(app, p, token)
                "Wysłano " + SimpleDateFormat("dd.MM HH:mm:ss", Locale.US).format(Date())
            } catch (e: Exception) {
                AppLog.warn(app, "Nie wysłano diagnostyki: ${e.message?.take(200)}")
                "Błąd wysyłania: ${e.message?.take(200)}"
            }
            p.lastUploadResult = result
            if (onDone != null) Handler(Looper.getMainLooper()).post { onDone(result) }
        }
    }

    /** Usuwa dokument tego telefonu i wyłącza wysyłanie. */
    fun delete(ctx: Context, onDone: (String) -> Unit) {
        val p = Prefs(ctx.applicationContext)
        p.cloudConsent = 2
        pool.execute {
            val result = try {
                if (p.cloudUid.isNotEmpty()) {
                    val token = token(p)
                    call("DELETE", DOCS + p.cloudUid, null, "application/json", token)
                }
                "Dane usunięte, wysyłanie wyłączone"
            } catch (e: Exception) {
                "Nie udało się usunąć: ${e.message?.take(200)}"
            }
            p.lastUploadResult = result
            Handler(Looper.getMainLooper()).post { onDone(result) }
        }
    }

    /** Polecenie od administratora; wykonywane tylko za zgodą na zdalne aktualizacje. */
    private fun checkCommand(app: Context, p: Prefs, token: String) {
        if (!p.remoteUpdate) return
        try {
            val answer = call("GET", DOCS.replace("/devices/", "/commands/") + p.cloudUid, null, "application/json", token)
            val at = JSONObject(answer).optJSONObject("fields")?.optJSONObject("updateAt")
                ?.optString("timestampValue") ?: return
            if (at.isNotEmpty() && at != p.lastCommand) {
                p.lastCommand = at
                AppLog.info(app, "Administrator zlecił aktualizację")
                Updater.check(app)
            }
        } catch (e: HttpError) {
            if (e.code != 404) AppLog.warn(app, "Nie można odczytać poleceń: ${e.message}")
        }
    }

    private fun text(v: String) = JSONObject().put("stringValue", v)

    /** Anonimowe konto tego telefonu: zakładane raz, potem tylko odświeżany token. */
    private fun token(p: Prefs): String {
        if (p.refreshToken.isNotEmpty()) try {
            val body = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(p.refreshToken, "UTF-8")
            val r = JSONObject(
                call("POST", "https://securetoken.googleapis.com/v1/token?key=$KEY", body,
                    "application/x-www-form-urlencoded", null)
            )
            p.refreshToken = r.getString("refresh_token")
            p.cloudUid = r.getString("user_id")
            return r.getString("id_token")
        } catch (e: HttpError) {
            if (e.code != 400) throw e
            p.refreshToken = ""
        }
        val r = JSONObject(
            call("POST", "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$KEY",
                "{\"returnSecureToken\":true}", "application/json", null)
        )
        p.refreshToken = r.getString("refreshToken")
        p.cloudUid = r.getString("localId")
        return r.getString("idToken")
    }

    private fun call(method: String, url: String, body: String?, type: String, token: String?): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 8000
            c.readTimeout = 8000
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", type)
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val answer = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = try {
                    JSONObject(answer).getJSONObject("error").getString("message")
                } catch (_: Exception) {
                    answer.take(200)
                }
                throw HttpError(code, msg)
            }
            return answer
        } finally {
            c.disconnect()
        }
    }
}

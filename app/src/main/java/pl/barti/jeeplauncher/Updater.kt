package pl.barti.jeeplauncher

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Aktualizacja z GitHub Releases. Android sam sprawdza, czy nowy APK ma ten sam podpis,
 * więc podmieniony plik z innym kluczem się nie zainstaluje.
 */
object Updater {
    const val NEEDS_PERMISSION = "Zezwól aplikacji na instalowanie aktualizacji i kliknij ponownie"
    private const val LATEST = "https://api.github.com/repos/bartidsigma/JeepAutoLauncher/releases/latest"
    private val pool = Executors.newSingleThreadExecutor()

    /** onResult dostaje komunikat końcowy na wątku głównym (przy instalacji aplikacja się zamknie). */
    fun check(ctx: Context, onResult: (String) -> Unit = {}) {
        val app = ctx.applicationContext
        pool.execute {
            val msg = try {
                run(app)
            } catch (e: Exception) {
                AppLog.error(app, "Aktualizacja nieudana", e)
                "Nie udało się zaktualizować: ${e.message}"
            }
            Prefs(app).lastUpdate = msg
            Handler(Looper.getMainLooper()).post { onResult(msg) }
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 30_000
        if (responseCode != 200) throw java.io.IOException("serwer odpowiedział $responseCode")
    }

    private fun newer(remote: String, local: String): Boolean {
        val a = remote.split('.').map { it.toIntOrNull() ?: 0 }
        val b = local.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    private fun run(app: Context): String {
        val release = JSONObject(open(LATEST).inputStream.bufferedReader().use { it.readText() })
        val version = release.getString("tag_name").removePrefix("v")
        if (!newer(version, BuildConfig.VERSION_NAME)) {
            return "Masz najnowszą wersję (${BuildConfig.VERSION_NAME})"
        }
        val assets = release.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(".apk") }
            ?: return "Wersja $version jeszcze się buduje, spróbuj za chwilę"
        if (!app.packageManager.canRequestPackageInstalls()) return NEEDS_PERMISSION

        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(app.packageName)
        // Aplikacja aktualizująca samą siebie może od Androida 12 pominąć potwierdzenie.
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("app.apk", 0, -1).use { out ->
                open(apk.getString("browser_download_url")).inputStream.use { it.copyTo(out) }
                session.fsync(out)
            }
            val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val result = PendingIntent.getBroadcast(
                app, id, Intent(app, UpdateReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or mutable
            )
            Prefs(app).reopenAfterUpdate = true
            AppLog.info(app, "Instaluję wersję $version")
            session.commit(result.intentSender)
        }
        return "Instaluję wersję $version…"
    }
}

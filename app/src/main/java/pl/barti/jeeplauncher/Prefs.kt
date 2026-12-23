package pl.barti.jeeplauncher

import android.content.Context

class Rule(
    val on: Boolean,
    val from: Int,      // minuty od północy
    val to: Int,
    val dest: String,
    val weekdays: Boolean,
    val geo: String        // "lat,lng" wybrane z podpowiedzi albo puste
)

class Prefs(ctx: Context) {
    val sp = ctx.applicationContext.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = sp.getBoolean("enabled", true)
        set(v) { sp.edit().putBoolean("enabled", v).apply() }

    var devName: String
        get() = sp.getString("devName", "") ?: ""
        set(v) { sp.edit().putString("devName", v).apply() }

    var devAddr: String
        get() = sp.getString("devAddr", "") ?: ""
        set(v) { sp.edit().putString("devAddr", v).apply() }

    var spotify: Boolean
        get() = sp.getBoolean("spotify", true)
        set(v) { sp.edit().putBoolean("spotify", v).apply() }

    var yanosik: Boolean
        get() = sp.getBoolean("yanosik", true)
        set(v) { sp.edit().putBoolean("yanosik", v).apply() }

    var nav: Boolean
        get() = sp.getBoolean("nav", true)
        set(v) { sp.edit().putBoolean("nav", v).apply() }

    var playSpotify: Boolean
        get() = sp.getBoolean("playSpotify", false)
        set(v) { sp.edit().putBoolean("playSpotify", v).apply() }

    var stopYanosik: Boolean
        get() = sp.getBoolean("stopYanosik", true)
        set(v) { sp.edit().putBoolean("stopYanosik", v).apply() }

    var wakeScreen: Boolean
        get() = sp.getBoolean("wakeScreen", true)
        set(v) { sp.edit().putBoolean("wakeScreen", v).apply() }

    var lastConnect: Long
        get() = sp.getLong("lastConnect", 0L)
        set(v) { sp.edit().putLong("lastConnect", v).apply() }

    /** 0 = jeszcze nie pytano, 1 = zgoda na wysyłanie, 2 = brak zgody. */
    var cloudConsent: Int
        get() = sp.getInt("cloudConsent", 0)
        set(v) { sp.edit().putInt("cloudConsent", v).apply() }

    var refreshToken: String
        get() = sp.getString("refreshToken", "") ?: ""
        set(v) { sp.edit().putString("refreshToken", v).apply() }

    var cloudUid: String
        get() = sp.getString("cloudUid", "") ?: ""
        set(v) { sp.edit().putString("cloudUid", v).apply() }

    var lastUpload: Long
        get() = sp.getLong("lastUpload", 0L)
        set(v) { sp.edit().putLong("lastUpload", v).apply() }

    var lastUploadResult: String
        get() = sp.getString("lastUploadResult", "") ?: ""
        set(v) { sp.edit().putString("lastUploadResult", v).apply() }

    var userName: String
        get() = sp.getString("userName", "") ?: ""
        set(v) { sp.edit().putString("userName", v).apply() }

    var adminEnabled: Boolean
        get() = sp.getBoolean("adminEnabled", false)
        set(v) { sp.edit().putBoolean("adminEnabled", v).apply() }

    /** Czas zlecenia zatrzymania Yanosika; 0 = brak zadania. */
    var stopAt: Long
        get() = sp.getLong("stopAt", 0L)
        set(v) { sp.edit().putLong("stopAt", v).apply() }

    /** Czas odłożonego uruchomienia trasy; 0 = brak. */
    var navAt: Long
        get() = sp.getLong("navAt", 0L)
        set(v) { sp.edit().putLong("navAt", v).apply() }

    var remoteUpdate: Boolean
        get() = sp.getBoolean("remoteUpdate", false)
        set(v) { sp.edit().putBoolean("remoteUpdate", v).apply() }

    var reopenAfterUpdate: Boolean
        get() = sp.getBoolean("reopenAfterUpdate", false)
        set(v) { sp.edit().putBoolean("reopenAfterUpdate", v).commit() }

    var lastUpdate: String
        get() = sp.getString("lastUpdate", "") ?: ""
        set(v) { sp.edit().putString("lastUpdate", v).apply() }

    var lastCommand: String
        get() = sp.getString("lastCommand", "") ?: ""
        set(v) { sp.edit().putString("lastCommand", v).apply() }

    var lastStop: String
        get() = sp.getString("lastStop", "") ?: ""
        set(v) { sp.edit().putString("lastStop", v).apply() }

    var lastEvent: String
        get() = sp.getString("lastEvent", "") ?: ""
        set(v) { sp.edit().putString("lastEvent", v).apply() }

    var lastRun: Long
        get() = sp.getLong("lastRun", 0L)
        set(v) { sp.edit().putLong("lastRun", v).apply() }

    fun rule(i: Int): Rule {
        val dest = sp.getString("r${i}_dest", "") ?: ""
        // Współrzędne obowiązują tylko, gdy tekst nadal jest tym, który je zwrócił.
        val geoText = sp.getString("r${i}_geoText", "") ?: ""
        val geo = if (geoText.isNotEmpty() && geoText == dest) sp.getString("r${i}_geo", "") ?: "" else ""
        return Rule(
            sp.getBoolean("r${i}_on", false),
            sp.getInt("r${i}_from", if (i == 0) 6 * 60 else 14 * 60),
            sp.getInt("r${i}_to", if (i == 0) 9 * 60 else 18 * 60),
            dest,
            sp.getBoolean("r${i}_wd", true),
            geo
        )
    }
}

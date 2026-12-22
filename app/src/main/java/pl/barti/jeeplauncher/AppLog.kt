package pl.barti.jeeplauncher

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dziennik w prywatnym pliku aplikacji. Plik (a nie pamięć), bo system często ubija proces
 * między jazdami. Rozmiar jest ograniczony, a zapis nigdy nie może wywrócić aplikacji.
 */
object AppLog {
    private const val MAX = 200_000

    private fun file(c: Context) = File(c.applicationContext.filesDir, "app.log")

    fun ok(c: Context, msg: String) = write(c, "[OK]", msg)
    fun info(c: Context, msg: String) = write(c, "[INFO]", msg)
    fun warn(c: Context, msg: String) = write(c, "[UWAGA]", msg)
    fun error(c: Context, msg: String, t: Throwable? = null) =
        write(c, "[BŁĄD]", if (t == null) msg else "$msg: ${t.stackTraceToString().take(1500)}")

    @Synchronized
    private fun write(c: Context, level: String, msg: String) {
        try {
            val f = file(c)
            if (f.length() > MAX) f.writeText(f.readText().takeLast(MAX / 2))
            val time = SimpleDateFormat("dd.MM HH:mm:ss", Locale.US).format(Date())
            f.appendText("$time $level ${msg.replace('\n', ' ')}\n")
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun read(c: Context): String = try {
        if (file(c).exists()) file(c).readText() else ""
    } catch (e: Exception) {
        "Nie można odczytać dziennika: ${e.message}"
    }

    @Synchronized
    fun clear(c: Context) {
        try {
            file(c).delete()
        } catch (_: Exception) {
        }
    }
}

package pl.barti.jeeplauncher

import android.app.Application

/** Zapisuje w dzienniku awarie aplikacji, a potem pozwala systemowi obsłużyć je jak zwykle. */
class JeepApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CommandJob.sync(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            AppLog.error(this, "Awaria aplikacji", e)
            previous?.uncaughtException(thread, e)
        }
    }
}

package pl.barti.jeeplauncher

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

/**
 * Co ok. 3 godziny (gdy jest internet) sprawdza, czy administrator zlecił aktualizację.
 * JobScheduler sam grupuje takie zadania, więc koszt baterii jest znikomy.
 */
class CommandJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        if (Prefs(this).cloudConsent != 1) return false
        CloudSync.upload(this, force = true) { jobFinished(params, false) }
        return true
    }

    override fun onStopJob(params: JobParameters) = false

    companion object {
        private const val ID = 7

        /** Włącza lub wyłącza cykliczne sprawdzanie zgodnie z ustawieniem. */
        fun sync(c: Context) {
            // Wywoływane przy starcie procesu: błąd tutaj nie może wywrócić całej aplikacji.
            try {
                val s = c.getSystemService(JobScheduler::class.java)
                if (!Prefs(c).remoteUpdate) {
                    s.cancel(ID)
                } else if (s.getPendingJob(ID) == null) {
                    s.schedule(
                        JobInfo.Builder(ID, ComponentName(c, CommandJob::class.java))
                            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                            .setPeriodic(3 * 60 * 60_000L)
                            .build()
                    )
                }
            } catch (e: Exception) {
                AppLog.error(c, "Nie można zaplanować sprawdzania aktualizacji", e)
            }
        }
    }
}

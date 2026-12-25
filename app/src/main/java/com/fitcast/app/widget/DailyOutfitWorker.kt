package com.fitcast.app.widget

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fitcast.app.FitCastApplication
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * Background worker invoked daily at the user's preferred morning hour (and whenever the widget
 * refresh button is tapped) to fetch weather, pick the best outfit, render the AI look, and update widgets.
 */
class DailyOutfitWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FitCastApplication ?: return Result.failure()
        app.repository.initialize()
        return runCatching {
            app.lookGenerator.generateTodayLook(tryLocalSd = true)
            Result.success()
        }.getOrElse {
            FitCastWidgetProvider.updateAllWidgets(applicationContext)
            Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_NAME = "fitcast_daily_outfit_refresh"

        fun scheduleDaily(context: Context, hour: Int, minute: Int) {
            val now = LocalDateTime.now()
            var target = now.withHour(hour.coerceIn(0, 23)).withMinute(minute.coerceIn(0, 59)).withSecond(0)
            if (!target.isAfter(now)) target = target.plusDays(1)
            val delayMinutes = Duration.between(now, target).toMinutes().coerceAtLeast(1)

            val request = PeriodicWorkRequestBuilder<DailyOutfitWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}

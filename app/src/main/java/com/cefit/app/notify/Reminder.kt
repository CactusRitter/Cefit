package com.cefit.app.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ce.kit.notify.Notifications
import com.cefit.app.CefitApp
import com.cefit.app.MainActivity
import com.cefit.app.R
import com.cefit.app.data.AppSettings
import com.cefit.app.data.Meal
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** One notice a day to write down what was eaten, only if it was switched on. Silent on a day of rest or with something already written. */
object Reminder {
    private const val WORK = "reminder"
    private const val CHANNEL = "reminder"
    private const val ID = 1

    fun next(now: LocalDateTime, minuteOfDay: Int): LocalDateTime =
        now.toLocalDate().atTime(LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)).let { if (it > now) it else it.plusDays(1) }

    /** [again]: from the notice itself, which must not be cancelled by planning the next one. */
    fun plan(context: Context, settings: AppSettings, again: Boolean = false) {
        val work = WorkManager.getInstance(context)
        if (!settings.reminder) { work.cancelUniqueWork(WORK); return }
        val now = LocalDateTime.now()
        val wait = Duration.between(now, next(now, settings.reminderAt))
        val request = OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(wait.toMillis(), TimeUnit.MILLISECONDS).build()
        work.enqueueUniqueWork(WORK, if (again) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, request)
    }

    fun wanted(settings: AppSettings, meals: List<Meal>, now: Instant, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val today = now.atZone(zone).toLocalDate()
        return settings.reminder && !settings.resting(today) && meals.none { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == today }
    }

    fun show(context: Context) {
        if (!Notifications.permissionGranted(context)) return
        Notifications.ensureChannel(context, CHANNEL, context.getString(R.string.reminder_channel))
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).putExtra(MainActivity.LOG, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notice = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(context.getString(R.string.reminder_title)).setContentText(context.getString(R.string.reminder_text))
            .setContentIntent(open).setAutoCancel(true).build()
        try {
            NotificationManagerCompat.from(context).notify(ID, notice)
        } catch (_: SecurityException) {
            // The permission went away between the question and the notice.
        }
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as CefitApp
        app.awaitReady()
        val settings = app.settings.state.value
        if (Reminder.wanted(settings, app.meals.state.value, Instant.now())) Reminder.show(app)
        Reminder.plan(app, settings, again = true)
        return Result.success()
    }
}

package com.cefit.app.notify

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ce.kit.log.AppLog
import com.ce.kit.notify.Notifications
import com.cefit.app.MainActivity
import com.cefit.app.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Counting down for one step of a recipe. [endAt] is a moment and not a rest, so it is right after the app was closed too. */
data class Timer(val endAt: Long, val seconds: Int, val recipe: String, val name: String, val step: Int)

/** The timer of the kitchen: one at a time, with an exact alarm of Android behind it, so it rings with Cefit closed. */
object CookTimer {
    private const val CHANNEL = "cook"
    private const val ID = 2
    private const val PREFS = "cook_timer"
    private val _state = MutableStateFlow<Timer?>(null)
    val state: StateFlow<Timer?> = _state

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** What was counting when the app was closed. */
    fun load(context: Context) {
        val p = prefs(context)
        val end = p.getLong("end", 0)
        // One that rang long ago is of no use to anybody.
        _state.value = if (end < System.currentTimeMillis() - 30 * 60_000) null
        else Timer(end, p.getInt("seconds", 0), p.getString("recipe", "").orEmpty(), p.getString("name", "").orEmpty(), p.getInt("step", 0))
    }

    fun start(context: Context, timer: Timer) {
        prefs(context).edit().putLong("end", timer.endAt).putInt("seconds", timer.seconds).putString("recipe", timer.recipe).putString("name", timer.name).putInt("step", timer.step).apply()
        _state.value = timer
        // Made before it is needed: the sound of a channel is chosen when it is created.
        Notifications.ensureChannel(context, CHANNEL, context.getString(R.string.cook_channel), importance = NotificationManager.IMPORTANCE_HIGH) {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            enableVibration(true)
        }
        val alarms = context.getSystemService(AlarmManager::class.java)
        try {
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.endAt, alarm(context))
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.endAt, alarm(context))
        } catch (e: SecurityException) {
            AppLog.e("timer", "no exact alarm", e)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.endAt, alarm(context))
        }
    }

    fun stop(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(alarm(context))
        NotificationManagerCompat.from(context).cancel(ID)
        prefs(context).edit().clear().apply()
        _state.value = null
    }

    private fun alarm(context: Context) =
        PendingIntent.getBroadcast(context, 0, Intent(context, CookTimerReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    internal fun ring(context: Context) {
        if (_state.value == null) load(context)
        val timer = _state.value ?: return
        if (!Notifications.permissionGranted(context)) return
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java).putExtra(MainActivity.COOK, timer.recipe).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notice = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(context.getString(R.string.cook_timer_done)).setContentText(timer.name)
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_HIGH).setContentIntent(open).setAutoCancel(true).build()
        try {
            NotificationManagerCompat.from(context).notify(ID, notice)
        } catch (_: SecurityException) {
            // The permission went away between the question and the notice.
        }
    }
}

class CookTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) = CookTimer.ring(context)
}

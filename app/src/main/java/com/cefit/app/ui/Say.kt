package com.cefit.app.ui

import android.content.res.Resources
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.cefit.app.R
import com.cefit.app.data.From
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

fun Long.day(zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

/** Days, amounts and app names said the way the language of the app says them. */
class Say(private val res: Resources, val locale: Locale, private val clock24: Boolean) {
    private fun pattern(skeleton: String) = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
    private fun number(value: Number, least: Int, most: Int): String =
        NumberFormat.getNumberInstance(locale).apply { minimumFractionDigits = least; maximumFractionDigits = most }.format(value)

    fun one(value: Double): String = number(value, 1, 1)
    fun whole(value: Number): String = number(value, 0, 0)
    /** A change with its sign, with a real minus. */
    fun signed(value: Double): String = (if (value < 0) "−" else "+") + one(abs(value))
    /** Kilos on a bar: "50", "52,5". */
    fun kilos(value: Double): String = number(value, 0, 2)

    fun longDay(day: LocalDate): String = pattern("EEEEdMMMM").format(day).replaceFirstChar { it.titlecase(locale) }
    /** "3 de enero", with the year when it is far away. */
    fun day(day: LocalDate, today: LocalDate): String = pattern(if (abs(ChronoUnit.DAYS.between(day, today)) < 180) "dMMMM" else "dMMMMy").format(day)
    fun fullDay(day: LocalDate): String = pattern("dMMMMy").format(day)
    /** "3 nov" */
    fun shortDay(day: LocalDate): String = pattern("dMMM").format(day)
    fun month(day: LocalDate): String = day.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)
    fun shortMonth(day: LocalDate): String = day.month.getDisplayName(TextStyle.SHORT_STANDALONE, locale)
    fun monthYear(day: LocalDate): String = pattern("MMMMy").format(day)
    fun letter(day: LocalDate): String = day.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, locale)
    fun weekday(day: LocalDate): String = day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
    fun time(at: LocalDateTime): String = pattern(if (clock24) "Hm" else "hm").format(at)
    fun time(at: Long, zone: ZoneId = ZoneId.systemDefault()): String = time(Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime())
    fun time(minuteOfDay: Int): String = time(LocalDate.now().atTime(minuteOfDay / 60, minuteOfDay % 60))

    /** "hoy", "ayer", "el martes" and then the date. */
    fun near(day: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(day, today)) {
        0L -> res.getString(R.string.day_today)
        1L -> res.getString(R.string.day_yesterday)
        in 2..6 -> res.getString(R.string.day_on, weekday(day))
        else -> day(day, today)
    }

    /** "7 h 05 min", "45 min". */
    fun length(minutes: Int): String =
        if (minutes < 60) res.getString(R.string.length_minutes, minutes) else res.getString(R.string.length_hours, minutes / 60, minutes % 60)

    /** The name of the app a piece of data came from. */
    fun app(source: String): String = when (source) {
        From.HAND -> res.getString(R.string.from_hand)
        From.RENPHO_FILE -> "RENPHO"
        From.HEVY_FILE, From.HEVY -> "Hevy"
        // Android gives the steps the device counts by itself a made-up name, different on each one.
        else -> names[source] ?: "Android".takeIf { source.startsWith("com.android.healthconnect.") } ?: source.split('.').last { it != "app" && it != "android" }.replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

    private companion object {
        val names = mapOf(
            "com.sec.android.app.shealth" to "Samsung Health", "com.hevy" to "Hevy", "com.renpho.health" to "RENPHO", "com.fitbit.FitbitMobile" to "Fitbit",
            "com.google.android.apps.fitness" to "Google Fit", "com.garmin.android.apps.connectmobile" to "Garmin Connect", "com.withings.wiscale2" to "Withings",
            "com.xiaomi.wearable" to "Mi Fitness", "com.google.android.apps.healthdata" to "Health Connect", "android" to "Android", "x.hc" to "Android",
            "com.google.android.healthconnect.controller" to "Android",
        )
    }
}

@Composable
fun rememberSay(): Say {
    val res = LocalResources.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(res, configuration) { Say(res, configuration.locales[0], DateFormat.is24HourFormat(context)) }
}

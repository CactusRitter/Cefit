package com.cefit.app.think

import com.cefit.app.data.BodyView
import com.cefit.app.data.Kind
import com.cefit.app.data.Meal
import com.cefit.app.data.Recipe
import com.cefit.app.data.Tag
import com.cefit.app.data.Workout
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Something cooked in the week; [first] when it was the first time ever. */
data class Cooked(val name: String, val first: Boolean)

/** What was done in a week, and only that: what is not there is null, 0 or empty, and nobody mentions it. */
data class WeekReview(
    val from: LocalDate, val to: LocalDate,
    val gym: Int = 0, val gymMinutes: Int = 0,
    /** The longest other thing: a walk, two hours of dancing. */
    val other: Workout? = null,
    val cooked: List<Cooked> = emptyList(),
    val meals: Int = 0, val withProtein: Int = 0, val withVeg: Int = 0,
    /** Nights of seven hours or more, and the day the best one ended on. */
    val goodNights: Int = 0, val bestNight: LocalDate? = null,
    /** Where the weight goes, only when it goes down or stays. */
    val way: Way? = null,
    /** Centimetres less of waist than some weeks before, only when they are less. */
    val waistLess: Double? = null,
) {
    /** Too little for a page of its own. */
    val isEmpty: Boolean get() = listOf(gym > 0, other != null, cooked.isNotEmpty(), withProtein + withVeg > 0 || meals >= 3, goodNights > 0, way != null, waistLess != null).count { it } < 2
}

object Weeks {
    private const val GOOD_NIGHT = 420

    fun review(from: LocalDate, body: BodyView, meals: List<Meal>, recipes: List<Recipe>, zone: ZoneId = ZoneId.systemDefault()): WeekReview {
        val to = from.plusDays(6)
        fun on(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate() in from..to
        val gym = body.gym.filter { on(it.start) }
        val eaten = meals.filter { on(it.at) }
        val nights = body.nights.filter { it.day in from..to && it.asleep >= GOOD_NIGHT }
        val waist = body.waists.lastOrNull { it.day in from..to }
        val before = waist?.let { w -> body.waists.lastOrNull { it.day <= w.day.minusDays(25) } }
        return WeekReview(
            from, to, gym.size, gym.sumOf { it.minutes },
            other = body.workouts.filter { it.kind != Kind.GYM && on(it.start) && it.minutes >= 20 }.maxByOrNull { it.minutes },
            cooked = recipes.filter { r -> r.made.any { it in from..to } }.map { r -> Cooked(r.name, r.made.min() >= from) },
            meals = eaten.size, withProtein = eaten.count { Tag.PROTEIN in it.tags }, withVeg = eaten.count { Tag.VEG in it.tags },
            goodNights = nights.size, bestNight = nights.maxByOrNull { it.asleep }?.day,
            way = Weights.way(body.weights, minOf(to, body.today)).takeIf { it == Way.DOWN || it == Way.DOWN_SLOW || it == Way.STEADY },
            waistLess = if (waist != null && before != null) (before.cm - waist.cm).takeIf { it >= 0.5 } else null,
        )
    }
}

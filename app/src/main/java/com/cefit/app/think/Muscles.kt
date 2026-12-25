package com.cefit.app.think

import com.cefit.app.data.Workout
import java.text.Normalizer

enum class Muscle { CHEST, BACK, SHOULDERS, BICEPS, TRICEPS, FOREARMS, CORE, GLUTES, LEGS }

/** What an exercise works: mostly [main], and [help] along with it. Neither for what is not of a muscle (the treadmill). */
data class Works(val main: Muscle?, val help: Set<Muscle> = emptySet())

object Muscles {
    /** Hevy's names for them. */
    fun hevy(name: String): Muscle? = when (name) {
        "chest" -> Muscle.CHEST
        "lats", "upper_back", "lower_back", "traps" -> Muscle.BACK
        "shoulders" -> Muscle.SHOULDERS
        "biceps" -> Muscle.BICEPS
        "triceps" -> Muscle.TRICEPS
        "forearms" -> Muscle.FOREARMS
        "abdominals" -> Muscle.CORE
        "glutes" -> Muscle.GLUTES
        "quadriceps", "hamstrings", "calves", "abductors", "adductors" -> Muscle.LEGS
        else -> null
    }

    // For whoever has no key of Hevy (its file, or what it leaves in Health Connect): by the name, in the three languages.
    // The first that matches wins, so what is more particular goes first ("leg curl" before "curl").
    private val words: List<Pair<Regex, Works>> = listOf(
        "leg curl|hamstring|femoral|beinbeuger|romanian|rumano|rumanisch|stiff" to Works(Muscle.LEGS, setOf(Muscle.GLUTES)),
        "wrist|forearm|muneca|antebrazo|unterarm|handgelenk|farmer" to Works(Muscle.FOREARMS),
        "hip thrust|glute|gluteo|kickback machine|po(brucke|muskel)|hip abduct" to Works(Muscle.GLUTES, setOf(Muscle.LEGS)),
        "tricep|trizeps|skull|pushdown|kickback|extension de codo" to Works(Muscle.TRICEPS),
        "leg raise|knee raise|crunch|plank|plancha|abdominal|\\babs?\\b|sit.?up|twist|oblic|obliqu|wheel|core|bauch|dead bug|hollow" to Works(Muscle.CORE),
        "squat|sentadilla|kniebeuge|leg press|prensa|beinpresse|lunge|zancada|ausfallschritt|step.?up|split" to Works(Muscle.LEGS, setOf(Muscle.GLUTES)),
        "leg|pierna|bein|calf|gemelo|waden|adduct|abduct|aductor|abductor|cuadriceps|quadri" to Works(Muscle.LEGS),
        "deadlift|peso muerto|kreuzheben|good morning|hyperext|back extension|lumbar" to Works(Muscle.BACK, setOf(Muscle.LEGS, Muscle.GLUTES)),
        "upright row|remo al menton|lateral raise|front raise|elevacion|seitheben|frontheben|rear delt|reverse fly|face pull|posterior|hombro|schulter" to Works(Muscle.SHOULDERS),
        "shoulder|overhead press|military|arnold|press militar" to Works(Muscle.SHOULDERS, setOf(Muscle.TRICEPS)),
        "bench|chest press|push.?up|flexion|liegestutz|press (de )?banca|press de pecho|bankdrucken|brustpresse|incline press|decline press" to Works(Muscle.CHEST, setOf(Muscle.TRICEPS, Muscle.SHOULDERS)),
        "chest|pecho|brust|fly|apertura|butterfly|crossover|pec deck" to Works(Muscle.CHEST),
        "\\bdips?\\b|fondos" to Works(Muscle.CHEST, setOf(Muscle.TRICEPS)),
        "row\\b|rows\\b|remo|rudern|pull.?down|pull.?up|chin.?up|dominada|klimmzu|jalon|latzug|pullover" to Works(Muscle.BACK, setOf(Muscle.BICEPS)),
        "shrug|encogimiento|back|espalda|rucken" to Works(Muscle.BACK),
        "curl|bicep|bizeps" to Works(Muscle.BICEPS, setOf(Muscle.FOREARMS)),
    ).map { (pattern, works) -> Regex(pattern) to works }

    // Machines that are not of a muscle, before "row" takes the rowing machine for a pull.
    private val cardio = Regex("treadmill|running|walking|cycling|elliptical|rowing machine|stair|spinning|cinta|bicicleta|eliptica|laufband|crosstrainer|rudergerat|jump rope|warm.?up|stretch")

    fun guess(exercise: String): Works? {
        val name = Normalizer.normalize(exercise.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        return if (cardio.containsMatchIn(name)) Works(null) else words.firstOrNull { it.first.containsMatchIn(name) }?.second
    }

    /** Sets of each muscle in [sessions], the most worked first. What only helps counts half, as usual when training is counted. */
    fun work(sessions: List<Workout>, known: Map<String, Works>): List<Pair<Muscle, Double>> {
        val sum = mutableMapOf<Muscle, Double>()
        sessions.flatMap { it.exercises }.forEach { e ->
            val works = known[e.name] ?: guess(e.name) ?: return@forEach
            val sets = e.sets.count { !it.warmUp }.toDouble()
            if (sets == 0.0) return@forEach
            works.main?.let { sum.merge(it, sets, Double::plus) }
            (works.help - setOfNotNull(works.main)).forEach { sum.merge(it, sets / 2, Double::plus) }
        }
        return sum.entries.sortedWith(compareByDescending<Map.Entry<Muscle, Double>> { it.value }.thenBy { it.key.ordinal }).map { it.key to it.value }
    }
}

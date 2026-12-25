package com.cefit.app.data

import android.content.Context
import com.ce.kit.backup.PrefsBackup
import com.ce.kit.settings.CommonKeys
import com.ce.kit.settings.CommonSettings
import com.ce.kit.ui.theme.Accent
import com.ce.kit.ui.theme.AccentPalette
import com.ce.kit.ui.theme.CeAppearance
import com.ce.kit.ui.theme.Skin
import com.ce.kit.ui.theme.ThemeMode
import com.ce.kit.ui.theme.ThemeStyle
import com.ce.kit.ui.theme.customPalette
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Two ways of seeing the same data. Cefit never changes from one to the other by itself, nor suggests it. */
enum class Version { CALM, NUMBERS }

/** What the calm version may show besides what it always does (Settings → What you want to see). */
enum class See { WEIGHT_WAY, WEIGHT_NUMBER, PLATE_TAGS, KCAL, PROTEIN, EXERCISE_KCAL }

data class AppSettings(
    override val accent: Accent = Accent.INDIGO,
    override val customHue: Float? = null,
    override val themeMode: ThemeMode = ThemeMode.SYSTEM,
    override val themeStyle: ThemeStyle = ThemeStyle.AURORA,
    override val skin: Skin = Skin.GLASS,
    override val depth3d: Boolean = false,
    override val transparency: Int = 65,
    val checkUpdates: Boolean = true,
    val settingsDock: Int = 0,
    val version: Version = Version.CALM,
    val see: Set<See> = setOf(See.WEIGHT_WAY, See.PLATE_TAGS, See.EXERCISE_KCAL),
    /** Who this Cefit belongs to: all of it only if they want to say it. */
    val name: String? = null,
    val born: LocalDate? = null,
    /** A small square JPEG in base64 (see [portrait]). */
    val portrait: String? = null,
    /** A weight chosen by the person, only shown if they switched it on. */
    val goalOn: Boolean = false,
    val goalKg: Float? = null,
    /** Amounts of a day and a week for the version with numbers; null (as installed) shows only what there is. */
    val dayKcal: Int? = null,
    val dayProtein: Int? = null,
    val weekGym: Int? = null,
    val reminder: Boolean = false,
    /** Minutes after midnight. */
    val reminderAt: Int = 21 * 60,
    /** "Not up to anything today": that day, nothing is suggested. */
    val restDay: LocalDate? = null,
    /** Not looking at the weight until this day. */
    val weightRestsUntil: LocalDate? = null,
    val heightCm: Int? = null,
    /** The small idea that was asked for, and when: another one comes a week later at the earliest. */
    val idea: Int? = null,
    val ideaDay: LocalDate? = null,
    val sources: Map<Source, String> = emptyMap(),
    /** The welcome was answered with "Not now". */
    val welcomed: Boolean = false,
    /** The card about the automatic backup was answered with "Not now". */
    val backupLater: Boolean = false,
    /** "Not now" to the calories that Health Connect does not let read yet. */
    val caloriesLater: Boolean = false,
    /** Cefit opens with the fingerprint or the lock of this device. Of each device: it does not go to the others. */
    val lock: Boolean = false,
) : CeAppearance {
    override val accentPalette: AccentPalette
        get() = customHue?.let { customPalette(it) } ?: accent.palette

    val numbers: Boolean get() = version == Version.NUMBERS
    fun shows(what: See): Boolean = numbers || what in see
    fun resting(today: LocalDate): Boolean = restDay == today
    fun weightRests(today: LocalDate): Boolean = weightRestsUntil?.let { today < it } == true
}

/** Small app preferences (the common ones with the same keys as every Ce app), kept in SharedPreferences and exposed as a StateFlow. */
class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    private fun number(key: String) = prefs.getInt(key, 0).takeIf { it > 0 }
    private fun day(key: String) = prefs.getString(key, null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private fun read(): AppSettings {
        val c = CommonSettings.read(prefs, CommonKeys())
        val first = AppSettings()
        return AppSettings(
            c.accent, c.customHue, c.themeMode, c.themeStyle, c.skin, c.depth3d, c.transparency, c.checkUpdates, c.settingsDock,
            version = enumOr(prefs.getString(VERSION, null), first.version),
            see = See.entries.filter { prefs.getBoolean(SEE + it.name, it in first.see) }.toSet(),
            name = prefs.getString(NAME, null)?.ifBlank { null }, born = day(BORN), portrait = prefs.getString(PORTRAIT, null)?.ifEmpty { null },
            goalOn = prefs.getBoolean(GOAL_ON, false),
            goalKg = prefs.getFloat(GOAL_KG, 0f).takeIf { it > 0 },
            dayKcal = number(DAY_KCAL), dayProtein = number(DAY_PROTEIN), weekGym = number(WEEK_GYM),
            reminder = prefs.getBoolean(REMINDER, false),
            reminderAt = prefs.getInt(REMINDER_AT, first.reminderAt).coerceIn(0, 24 * 60 - 1),
            restDay = day(REST_DAY), weightRestsUntil = day(WEIGHT_RESTS),
            heightCm = number(HEIGHT),
            idea = prefs.getInt(IDEA, -1).takeIf { it >= 0 }, ideaDay = day(IDEA_DAY),
            sources = Source.entries.mapNotNull { s -> prefs.getString(SOURCE + s.name, null)?.let { s to it } }.toMap(),
            welcomed = prefs.getBoolean(WELCOMED, false),
            backupLater = prefs.getBoolean(BACKUP_LATER, false),
            caloriesLater = prefs.getBoolean(CALORIES_LATER, false),
            lock = prefs.getBoolean(LOCK, false),
        )
    }

    private fun save(edit: android.content.SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(edit).apply()
        _state.value = read()
    }

    private val keys = CommonKeys()
    fun setAccent(accent: Accent) = save { putString(keys.accent, accent.name); remove(keys.customHue) }
    fun setCustomHue(hue: Float) = save { putFloat(keys.customHue, hue) }
    fun setThemeMode(mode: ThemeMode) = save { putString(keys.themeMode, mode.name) }
    fun setThemeStyle(style: ThemeStyle) = save { putString(keys.themeStyle, style.name) }
    fun setSkin(skin: Skin) = save { putString(keys.skin, skin.name) }
    fun setDepth3d(value: Boolean) = save { putBoolean(keys.depth3d, value) }
    fun setTransparency(value: Int) = save { putInt(keys.transparency, value) }
    fun setCheckUpdates(value: Boolean) = save { putBoolean(keys.checkUpdates, value) }
    fun setSettingsDock(value: Int) = save { putInt(keys.settingsDock, value.coerceIn(-1, 1)) }

    fun setVersion(value: Version) = save { putString(VERSION, value.name) }
    fun setSee(what: See, on: Boolean) = save { putBoolean(SEE + what.name, on) }
    fun setGoal(on: Boolean, kg: Float? = _state.value.goalKg) = save { putBoolean(GOAL_ON, on); if (kg != null) putFloat(GOAL_KG, kg) else remove(GOAL_KG) }
    fun setDayKcal(value: Int?) = save { putInt(DAY_KCAL, value ?: 0) }
    fun setDayProtein(value: Int?) = save { putInt(DAY_PROTEIN, value ?: 0) }
    fun setWeekGym(value: Int?) = save { putInt(WEEK_GYM, value ?: 0) }
    fun setReminder(on: Boolean, at: Int = _state.value.reminderAt) = save { putBoolean(REMINDER, on); putInt(REMINDER_AT, at) }
    fun rest(day: LocalDate?) = save { putString(REST_DAY, day?.toString()) }
    fun restWeight(until: LocalDate?) = save { putString(WEIGHT_RESTS, until?.toString()) }
    fun setName(value: String) = save { putString(NAME, value.trim().ifEmpty { null }) }
    fun setBorn(day: LocalDate?) = save { putString(BORN, day?.toString()) }
    fun setPortrait(photo: String?) = save { putString(PORTRAIT, photo) }
    fun setHeight(cm: Int?) = save { putInt(HEIGHT, cm ?: 0) }
    fun setIdea(index: Int, day: LocalDate) = save { putInt(IDEA, index); putString(IDEA_DAY, day.toString()) }
    fun setSource(what: Source, app: String?) = save { putString(SOURCE + what.name, app) }
    fun welcomed() = save { putBoolean(WELCOMED, true) }
    fun backupLater() = save { putBoolean(BACKUP_LATER, true) }
    fun caloriesLater() = save { putBoolean(CALORIES_LATER, true) }
    fun setLock(on: Boolean) = save { putBoolean(LOCK, on) }

    /** The settings as typed JSON; keys that look like secrets are never included. */
    fun exportValues(): org.json.JSONObject = PrefsBackup.export(prefs)

    /** Only what belongs to the data and not to how this device shows it: that is what the other devices get. */
    fun exportShared(): org.json.JSONObject = PrefsBackup.export(prefs) { !shared(it) }

    /** What the device that writes has, in place of what is here; how this one looks stays as it is. */
    fun importShared(values: org.json.JSONObject) {
        prefs.edit().apply { prefs.all.keys.filter { shared(it) && !values.has(it) }.forEach(::remove) }.commit()
        PrefsBackup.importChecked(prefs, values, { !shared(it) }) { read() }
        _state.value = read()
    }

    private fun shared(key: String) = key in sharedKeys || key.startsWith(SOURCE)

    /** Puts the settings of a backup over these (keys it lacks stay) and tells whoever is watching. */
    fun importValues(values: org.json.JSONObject) {
        PrefsBackup.importChecked(prefs, values) { read() }
        _state.value = read()
    }

    private companion object {
        const val VERSION = "version"
        const val SEE = "see_"
        const val NAME = "person_name"
        const val BORN = "birthday"
        const val PORTRAIT = "portrait"
        const val GOAL_ON = "goal_on"
        const val GOAL_KG = "goal_kg"
        const val DAY_KCAL = "day_kcal"
        const val DAY_PROTEIN = "day_protein"
        const val WEEK_GYM = "week_gym"
        const val REMINDER = "reminder"
        const val REMINDER_AT = "reminder_at"
        const val REST_DAY = "rest_day"
        const val WEIGHT_RESTS = "weight_rests"
        const val HEIGHT = "height_cm"
        const val IDEA = "idea"
        const val IDEA_DAY = "idea_day"
        const val SOURCE = "source_"
        const val WELCOMED = "welcomed"
        const val BACKUP_LATER = "backup_later"
        const val CALORIES_LATER = "calories_later"
        const val LOCK = "lock"
        val sharedKeys = setOf(NAME, BORN, PORTRAIT, GOAL_ON, GOAL_KG, DAY_KCAL, DAY_PROTEIN, WEEK_GYM, REST_DAY, WEIGHT_RESTS, HEIGHT, IDEA, IDEA_DAY)
    }
}

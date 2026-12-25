package com.cefit.app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.DevicesIcon
import com.ce.kit.ui.BackupIcon
import com.ce.kit.ui.CeRadius
import com.ce.kit.ui.CeReveal
import com.ce.kit.ui.DownloadIcon
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.LinkIcon
import com.ce.kit.ui.PaletteIcon
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.glass.GlassProgressBar
import com.ce.kit.ui.glass.selectedOutline
import com.ce.kit.ui.settings.AutoBackupCard
import com.ce.kit.ui.settings.BackupController
import com.ce.kit.ui.settings.BackupDialogs
import com.ce.kit.ui.settings.BackupOps
import com.ce.kit.ui.settings.BackupPage
import com.ce.kit.ui.settings.BackupSection
import com.ce.kit.ui.settings.BackupTexts
import com.ce.kit.ui.settings.BigRow
import com.ce.kit.ui.settings.CeAppearanceActions
import com.ce.kit.ui.settings.ChoiceChip
import com.ce.kit.ui.settings.IconBubble
import com.ce.kit.ui.settings.SettingsCard
import com.ce.kit.ui.settings.SettingsShell
import com.ce.kit.ui.settings.SwitchRow
import com.ce.kit.ui.settings.orderedSettingsRows
import com.ce.kit.ui.settings.rememberBackupController
import com.ce.kit.ui.settings.rememberRawText
import com.ce.kit.ui.theme.Accent
import com.ce.kit.ui.theme.Skin
import com.ce.kit.ui.theme.ThemeMode
import com.ce.kit.ui.theme.ThemeStyle
import com.ce.kit.ui.update.DiagnosticsPage
import com.ce.kit.ui.update.UpdatesPage
import com.cefit.app.BuildConfig
import com.cefit.app.R
import com.cefit.app.data.Backup
import com.cefit.app.data.Brought
import com.cefit.app.data.See
import com.cefit.app.data.Source
import com.cefit.app.data.Version
import com.cefit.app.files.Csv
import com.cefit.app.health.HealthConnect
import com.cefit.app.health.HealthStatus
import com.cefit.app.hevy.HevyProblem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The pages of Settings: a short tree (main → page) walked with the Back button. */
object SettingsRoute {
    const val MAIN = "main"
    const val APPEARANCE = "appearance"
    const val PROFILE = "profile"
    const val VERSION = "version"
    const val SEE = "see"
    const val DATA = "data"
    const val SHARE = "share"
    const val UPDATES = "updates"
    const val BACKUP = "backup"
    const val DIAGNOSTICS = "diagnostics"
}

/** A number being asked for in a dialog: an amount of the day, the goal. */
private class Question(val title: Int, val label: Int, val now: Double?, val range: ClosedFloatingPointRange<Double>, val save: (Double?) -> Unit)

@Composable
fun SettingsScreen(c: Now, start: String, onBack: () -> Unit) {
    var route by rememberSaveable { mutableStateOf(start) }
    // Opened straight on a page (from the menu or a card), Back goes where it came from.
    val goBack = { if (route == SettingsRoute.MAIN || route == start) onBack() else route = SettingsRoute.MAIN }
    val title = stringResource(when (route) {
        SettingsRoute.APPEARANCE -> R.string.appearance
        SettingsRoute.PROFILE -> R.string.profile_title
        SettingsRoute.VERSION -> R.string.version_title
        SettingsRoute.SEE -> R.string.see_title
        SettingsRoute.DATA -> R.string.data_title
        SettingsRoute.SHARE -> R.string.share_title
        SettingsRoute.UPDATES -> R.string.settings_section_updates
        SettingsRoute.BACKUP -> R.string.backup
        SettingsRoute.DIAGNOSTICS -> R.string.settings_section_diagnostics
        else -> R.string.settings
    })
    val repo = c.app.settings
    val backup = rememberBackupUi(c)
    var asked by remember { mutableStateOf<Question?>(null) }
    var about by remember { mutableStateOf<ProfileAsk?>(null) }
    var stopping by remember { mutableStateOf(false) }
    CompositionLocalProvider(LocalNow provides c) {
        SettingsShell(
            route = route, title = title, depth = { if (it == SettingsRoute.MAIN) 0 else 1 }, onBack = goBack,
            dock = c.settings.settingsDock, onDock = repo::setSettingsDock,
            overlay = { BackupDialogs(backup); AskDialog(asked) { asked = null }; ProfileDialogs(c, about) { about = null }; StopSharingDialog(c, stopping) { stopping = false } },
            modalOpen = backup.modalOpen || asked != null || about != null || stopping,
        ) { target ->
            when (target) {
                SettingsRoute.MAIN -> MainPage(c) { route = it }
                SettingsRoute.APPEARANCE -> AppearancePage(c)
                SettingsRoute.PROFILE -> ProfilePage(c, { about = it }) { asked = Question(R.string.height, R.string.cm_label, c.settings.heightCm?.toDouble(), 100.0..230.0) { cm -> repo.setHeight(cm?.toInt()) } }
                SettingsRoute.VERSION -> VersionPage(c) { asked = it }
                SettingsRoute.SEE -> SeePage(c) { asked = it }
                SettingsRoute.DATA -> DataPage(c)
                SettingsRoute.SHARE -> SharePage(c) { stopping = true }
                SettingsRoute.UPDATES -> UpdatesPage(c.settings.checkUpdates, repo::setCheckUpdates, rememberRawText(R.raw.changelog))
                SettingsRoute.BACKUP -> { AutoBackupCard(c.app.scope); if (!c.reads) BackupPage(backup) }
                SettingsRoute.DIAGNOSTICS -> DiagnosticsPage()
            }
        }
    }
}

@Composable
private fun MainPage(c: Now, onRoute: (String) -> Unit) {
    class Row(val title: String, val body: String, val route: String, val icon: ImageVector)
    orderedSettingsRows(
        appearance = Row(stringResource(R.string.appearance), stringResource(R.string.settings_row_appearance_body), SettingsRoute.APPEARANCE, PaletteIcon),
        backup = Row(stringResource(R.string.backup), stringResource(R.string.backup_summary), SettingsRoute.BACKUP, BackupIcon),
        own = listOfNotNull(
            Row(stringResource(R.string.profile_title), stringResource(R.string.profile_row), SettingsRoute.PROFILE, PersonIcon),
            Row(stringResource(R.string.version_title), stringResource(R.string.version_row), SettingsRoute.VERSION, TwoIcon),
            Row(stringResource(R.string.see_title), stringResource(R.string.see_row), SettingsRoute.SEE, EyeIcon),
            Row(stringResource(R.string.data_title), stringResource(R.string.data_row), SettingsRoute.DATA, LinkIcon).takeIf { !c.reads },
            Row(stringResource(R.string.share_title), stringResource(R.string.share_row), SettingsRoute.SHARE, DevicesIcon),
        ),
        updates = Row(stringResource(R.string.settings_section_updates), stringResource(com.ce.kit.R.string.settings_version, BuildConfig.VERSION_NAME), SettingsRoute.UPDATES, DownloadIcon),
        diagnostics = Row(stringResource(R.string.settings_section_diagnostics), stringResource(R.string.settings_row_diagnostics_body), SettingsRoute.DIAGNOSTICS, Icons.Filled.Info),
    ).forEachIndexed { index, row ->
        BigRow(row.title, row.body, index, onClick = { onRoute(row.route) }) { IconBubble { Icon(row.icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) } }
    }
}

@Composable
private fun AppearancePage(c: Now) {
    val repo = c.app.settings
    val actions = remember(repo) {
        object : CeAppearanceActions {
            override fun setSkin(skin: Skin) = repo.setSkin(skin)
            override fun setThemeMode(mode: ThemeMode) = repo.setThemeMode(mode)
            override fun setDepth3d(on: Boolean) = repo.setDepth3d(on)
            override fun setThemeStyle(style: ThemeStyle) = repo.setThemeStyle(style)
            override fun setAccent(accent: Accent) = repo.setAccent(accent)
            override fun setCustomHue(hue: Float) = repo.setCustomHue(hue)
            override fun setTransparency(percent: Int) = repo.setTransparency(percent)
        }
    }
    com.ce.kit.ui.settings.AppearancePage(c.settings, actions)
}

/** "How to see it": the two versions, each with a small sample of itself. */
@Composable
private fun VersionPage(c: Now, ask: (Question) -> Unit) {
    val say = rememberSay()
    val repo = c.app.settings
    val sample = remember { listOf(0.05f, 0.12f, 0.22f, 0.27f, 0.33f, 0.46f, 0.55f, 0.6f, 0.72f, 0.85f) }
    VersionCard(R.string.version_calm, R.string.version_calm_body, !c.settings.numbers, { repo.setVersion(Version.CALM) }) {
        Text(stringResource(R.string.way_down_slow), style = MaterialTheme.typography.titleSmall)
        Ribbon(sample, height = 62.dp, band = 18.dp)
    }
    VersionCard(R.string.version_numbers, R.string.version_numbers_body, c.settings.numbers, { repo.setVersion(Version.NUMBERS) }) {
        Text(stringResource(R.string.kg, say.one(72.4)) + "   " + stringResource(R.string.kcal, say.whole(1180)) + "   " + stringResource(R.string.protein_grams, "68"), style = MaterialTheme.typography.titleSmall)
    }
    Tip(HeartIcon, stringResource(R.string.version_same_data))
    if (c.reads) return
    BackdropTitle(stringResource(R.string.amounts_title))
    @Composable
    fun row(name: Int, value: Int?, range: ClosedFloatingPointRange<Double>, label: Int, save: (Int?) -> Unit) = Line(
        stringResource(name), value?.let { say.whole(it) } ?: stringResource(R.string.amounts_none),
        { ask(Question(name, label, value?.toDouble(), range) { save(it?.toInt()) }) },
    ) { }
    RowsCard(listOf(0, 1, 2)) { i ->
        when (i) {
            0 -> row(R.string.amounts_kcal, c.settings.dayKcal, 500.0..9000.0, R.string.kcal_label, repo::setDayKcal)
            1 -> row(R.string.amounts_protein, c.settings.dayProtein, 10.0..500.0, R.string.protein_label, repo::setDayProtein)
            else -> row(R.string.amounts_gym, c.settings.weekGym, 1.0..14.0, R.string.amounts_gym_label, repo::setWeekGym)
        }
    }
    Foot(stringResource(R.string.amounts_note))
}

@Composable
private fun VersionCard(title: Int, body: Int, on: Boolean, onClick: () -> Unit, sample: @Composable () -> Unit) = GlassCard(
    (if (on) Modifier.selectedOutline(RoundedCornerShape(CeRadius.panel)) else Modifier).semantics { selected = on; role = Role.RadioButton }, onClick,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (on) Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
    }
    sample()
}

/** "What you want to see": each number of the calm version, the goal and the notice. All off as installed. */
@Composable
private fun SeePage(c: Now, ask: (Question) -> Unit) {
    val repo = c.app.settings
    val say = rememberSay()
    @Composable
    fun toggle(what: See, title: Int, body: Int) = SwitchRow(title, body, what in c.settings.see) { repo.setSee(what, it) }
    if (c.settings.numbers) Foot(stringResource(R.string.see_for_calm))
    BackdropTitle(stringResource(R.string.see_today))
    toggle(See.WEIGHT_WAY, R.string.see_way, R.string.see_way_body)
    toggle(See.WEIGHT_NUMBER, R.string.see_number, R.string.see_number_body)
    BackdropTitle(stringResource(R.string.see_food))
    toggle(See.PLATE_TAGS, R.string.see_tags, R.string.see_tags_body)
    toggle(See.KCAL, R.string.see_kcal, R.string.see_kcal_body)
    toggle(See.PROTEIN, R.string.see_protein, R.string.see_protein_body)
    BackdropTitle(stringResource(R.string.see_activity))
    toggle(See.EXERCISE_KCAL, R.string.see_exercise_kcal, R.string.see_exercise_kcal_body)
    if (c.reads) return
    BackdropTitle(stringResource(R.string.see_maybe))
    val askGoal = { ask(Question(R.string.goal_yours, R.string.kg_label, c.settings.goalKg?.toDouble(), 30.0..300.0) { kg -> repo.setGoal(kg != null, kg?.toFloat()) }) }
    val goal = c.settings.goalKg?.takeIf { c.settings.goalOn }
    SwitchRow(stringResource(R.string.see_goal), if (goal != null) stringResource(R.string.kg, say.kilos(goal.toDouble())) else stringResource(R.string.see_goal_body), goal != null) { on -> if (on) askGoal() else repo.setGoal(false) }
    val notices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed -> repo.setReminder(allowed) }
    SwitchRow(stringResource(R.string.see_reminder), if (c.settings.reminder) stringResource(R.string.see_reminder_at, say.time(c.settings.reminderAt)) else stringResource(R.string.see_reminder_body), c.settings.reminder) { on ->
        if (on && Build.VERSION.SDK_INT >= 33) notices.launch(Manifest.permission.POST_NOTIFICATIONS) else repo.setReminder(on)
    }
    CeReveal(c.settings.reminder) {
        FlowRow(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(14, 18, 20, 21, 22).forEach { hour -> ChoiceChip(say.time(hour * 60), c.settings.reminderAt == hour * 60) { repo.setReminder(true, hour * 60) } }
        }
    }
}

/** "Where your data comes from": Health Connect, which app is believed for each thing, and the files of RENPHO and Hevy. */
@Composable
private fun DataPage(c: Now) {
    val app = c.app
    val say = rememberSay()
    val scope = rememberCoroutineScope()
    val res = LocalResources.current
    val context = LocalContext.current
    val permissions = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { app.settings.welcomed(); app.scope.launch { app.read() } }
    SettingsCard {
        Text("Health Connect", style = MaterialTheme.typography.titleMedium)
        val sync = c.sync
        Quiet(when {
            sync.status == HealthStatus.MISSING -> stringResource(R.string.data_missing)
            sync.status == HealthStatus.NEEDS_UPDATE -> stringResource(R.string.data_old)
            sync.reading -> stringResource(R.string.data_reading)
            sync.connected && sync.lastAt > 0 -> stringResource(R.string.data_last, say.near(sync.lastAt.day(), c.today), say.time(sync.lastAt))
            else -> stringResource(R.string.data_why)
        })
        if (sync.connected && sync.allowed < HealthConnect.kinds.size) Quiet(stringResource(R.string.data_some, sync.allowed, HealthConnect.kinds.size))
        if (sync.connected && !sync.history) Quiet(stringResource(R.string.data_no_history))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val complete = sync.allowed == HealthConnect.kinds.size && sync.history
            if (sync.status == HealthStatus.READY && !complete) AccentButton(stringResource(if (sync.connected) R.string.data_allow_more else R.string.data_connect), { permissions.launch(app.health.wanted()) })
            if (sync.connected) SoftButton(stringResource(R.string.data_read_now), { app.scope.launch { app.read() } })
            if (sync.connected || sync.status != HealthStatus.READY) SoftButton(stringResource(if (sync.status == HealthStatus.READY) R.string.data_open else R.string.data_install), app.health::openSettings)
        }
    }
    HevyCard(c)
    // Only when there is something to choose.
    Source.entries.forEach { what ->
        val apps = c.body.sources[what].orEmpty()
        // The steps this phone counts and those an older Android did have the same name: the last day of each tells them apart.
        fun name(app: String): String {
            val last = c.body.raw.steps[app]?.keys?.maxOrNull()
            return if (what != Source.STEPS || last == null || apps.count { say.app(it) == say.app(app) } < 2) say.app(app) else say.app(app) + " · " + say.near(last, c.today)
        }
        if (apps.size > 1) SettingsCard {
            Text(stringResource(if (what == Source.STEPS) R.string.source_steps else R.string.source_sleep), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.source_body, say.app(apps.first())), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(stringResource(R.string.source_auto), what !in c.settings.sources) { app.settings.setSource(what, null) }
                apps.forEach { one -> ChoiceChip(name(one), c.settings.sources[what] == one) { app.settings.setSource(what, one) } }
            }
        }
    }
    var said by rememberSaveable { mutableStateOf<String?>(null) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val brought = runCatching {
                withContext(Dispatchers.IO) { app.body.bring(context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }) }
            }.getOrDefault(Brought.Unknown)
            if (brought is Brought.Weights && brought.heightCm != null && app.settings.state.value.heightCm == null) app.settings.setHeight(brought.heightCm)
            said = when (brought) {
                is Brought.Weights -> res.getQuantityString(R.plurals.file_weights, brought.count, brought.count, say.fullDay(brought.from), say.fullDay(brought.to)) + if (brought.learned) " " + res.getString(R.string.file_learned) else ""
                is Brought.Workouts -> res.getQuantityString(R.plurals.file_workouts, brought.count, brought.count, say.fullDay(brought.from), say.fullDay(brought.to))
                Brought.Empty -> res.getString(R.string.file_empty)
                Brought.Unknown -> res.getString(R.string.file_unknown)
            }
        }
    }
    SettingsCard {
        Text(stringResource(R.string.file_title), style = MaterialTheme.typography.titleMedium)
        Quiet(stringResource(R.string.file_body))
        // Any file: some phones give a .csv another type and the picker would grey it out.
        SoftButton(stringResource(R.string.file_pick), { file.launch(arrayOf("*/*")) })
        said?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
    }

    Foot(stringResource(R.string.data_private))
}

/** Hevy's own service, for whoever has its Pro. The key is written here and stays encrypted on the phone. */
@Composable
private fun HevyCard(c: Now) = SettingsCard {
    val say = rememberSay()
    val context = LocalContext.current
    val hevy = c.hevy
    var key by remember { mutableStateOf("") }
    // The box is only there for whoever is going to write in it.
    var writing by rememberSaveable { mutableStateOf(false) }
    Text("Hevy", style = MaterialTheme.typography.titleMedium)
    val progress = hevy.progress
    Quiet(when {
        progress != null -> stringResource(R.string.hevy_first, say.whole(progress * 100))
        hevy.reading -> stringResource(R.string.data_reading)
        hevy.problem == HevyProblem.KEY -> stringResource(R.string.hevy_bad_key)
        hevy.problem == HevyProblem.CONNECTION -> stringResource(R.string.hevy_offline)
        hevy.connected && hevy.lastAt > 0 -> stringResource(R.string.data_last, say.near(hevy.lastAt.day(), c.today), say.time(hevy.lastAt))
        else -> stringResource(R.string.hevy_body)
    })
    if (progress != null) GlassProgressBar(progress)
    val connect = { if (key.isNotBlank() && !hevy.reading) { val typed = key; c.app.scope.launch { c.app.hevy.connect(typed) } }; Unit }
    if (!hevy.connected && writing) GlassTextField(key, { key = it }, label = stringResource(R.string.hevy_key), singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { connect() }))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!hevy.connected) {
            AccentButton(stringResource(R.string.data_connect), { if (writing) connect() else writing = true }, enabled = !writing || (key.isNotBlank() && !hevy.reading))
            if (writing) SoftButton(stringResource(R.string.hevy_where), { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://developers.hevy.com/api-key"))) } })
        } else {
            SoftButton(stringResource(R.string.data_read_now), { c.app.scope.launch { c.app.hevy.run() } })
            SoftButton(stringResource(R.string.hevy_forget), c.app.hevy::forget)
        }
    }
}

/** Asks for one number; "Remove" leaves it without any. */
@Composable
private fun AskDialog(asked: Question?, close: () -> Unit) {
    var last by remember { mutableStateOf(asked) }
    var text by remember { mutableStateOf("") }
    val say = rememberSay()
    if (asked != null && asked !== last) { last = asked; text = asked.now?.let(say::kilos)?.filter { it.isDigit() || it == ',' || it == '.' }?.let { if (asked.now >= 1000) asked.now.toInt().toString() else it }.orEmpty() }
    val shown = last ?: return
    val value = Csv.number(text)?.takeIf { it in shown.range }
    val focus = remember { FocusRequester() }
    // Once the dialog has come in, so the keyboard does not fight its animation.
    LaunchedEffect(asked) { if (asked != null) { delay(350); runCatching { focus.requestFocus() } } }
    GlassDialog(
        asked != null, stringResource(shown.title), "", stringResource(R.string.save), { shown.save(value); close() }, close,
        confirmEnabled = value != null,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassTextField(text, { t -> text = t.filter { it.isDigit() || it == ',' || it == '.' }.take(6) }, Modifier.focusRequester(focus), label = stringResource(shown.label), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            if (shown.now != null) SoftButton(stringResource(R.string.amounts_remove), { shown.save(null); close() })
        }
    }
}

// --- Backup: the page, the dialogs and the controller are the kit's; here only what is Cefit's. ---

private val sections = listOf(
    BackupSection(Backup.Section.BODY.file, R.string.backup_body),
    BackupSection(Backup.Section.MEALS.file, R.string.backup_meals),
    BackupSection(Backup.Section.RECIPES.file, R.string.backup_recipes),
    BackupSection(Backup.Section.PLAN.file, R.string.plan_title),
    BackupSection(Backup.Section.SETTINGS.file, R.string.settings),
)

private val texts = BackupTexts(
    title = R.string.backup, summary = R.string.backup_summary, working = R.string.backup_working,
    createTitle = R.string.backup_create_title, createConfirm = R.string.backup_create_confirm,
    restoreTitle = R.string.backup_restore_title, restoreConfirm = R.string.backup_restore_confirm,
    notThisApp = R.string.backup_not_cefit, tooNew = R.string.backup_too_new, failed = R.string.backup_failed,
)

@Composable
private fun rememberBackupUi(c: Now): BackupController {
    val res = LocalResources.current
    val backup = c.app.backup
    fun of(ids: Set<String>) = Backup.Section.entries.filter { it.file in ids }.toSet()
    val ops = remember(backup, res) {
        object : BackupOps {
            override suspend fun inspect(uri: Uri): Set<String> = backup.inspect(uri).map { it.file }.toSet()
            override suspend fun export(uri: Uri, chosen: Set<String>): String { backup.export(uri, of(chosen)); return res.getString(R.string.backup_exported) }
            override suspend fun import(uri: Uri, chosen: Set<String>): String {
                val r = backup.import(uri, of(chosen))
                return listOfNotNull(
                    if (r.body) res.getString(R.string.backup_imported_body) else null,
                    r.meals?.let { res.getString(R.string.backup_imported_meals, it) },
                    r.recipes?.let { res.getString(R.string.backup_imported_recipes, it) },
                    if (r.plan) res.getString(R.string.backup_imported_plan) else null,
                    if (r.settings) res.getString(R.string.backup_imported_settings) else null,
                ).joinToString(" ")
            }
            override fun fileName(chosen: Set<String>, date: String): String = res.getString(R.string.backup_file, date)
        }
    }
    return rememberBackupController(ops, sections, texts, c.app.scope)
}

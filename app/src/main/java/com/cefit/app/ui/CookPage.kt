package com.cefit.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.CeSizes
import com.ce.kit.ui.LocalSnack
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.Stepper
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.glass.PillAction
import com.ce.kit.ui.rememberGlassSheetController
import com.ce.kit.ui.settings.SettingsSwitchRow
import com.ce.kit.notify.Notifications
import com.cefit.app.R
import com.cefit.app.data.Meal
import com.cefit.app.data.Recipe
import com.cefit.app.notify.CookTimer
import com.cefit.app.notify.Timer
import com.cefit.app.think.Cooking
import com.cefit.app.think.Ingredients
import com.cefit.app.think.Planning
import com.cefit.app.think.Step
import java.util.UUID
import kotlinx.coroutines.delay

/** Cooking step by step, with big letters, what each step needs, why it is done like that and its timer. The screen stays on. */
@Composable
fun CookPage(c: Now, nav: Nav, id: String, wanted: Int?) {
    val name = if (wanted == null) "cook:$id" else "cook:$id:$wanted"
    val recipe = c.recipes.firstOrNull { it.id == id }
    LaunchedEffect(recipe == null) { if (recipe == null) nav.back(name) }
    if (recipe == null) return
    val steps = remember(recipe.steps) { Cooking.steps(recipe.steps) }
    LaunchedEffect(steps.isEmpty()) { if (steps.isEmpty()) nav.back(name) }
    if (steps.isEmpty()) return
    val portions = wanted ?: recipe.portions
    val say = rememberSay()
    val timer by CookTimer.state.collectAsStateWithLifecycle()
    // Coming from the timer's notice, it opens where the timer was.
    var at by rememberSaveable(id) { mutableStateOf(timer?.takeIf { it.recipe == id }?.step ?: 0) }
    val step = steps[at.coerceIn(steps.indices)]
    val scroll = rememberScrollState()
    LaunchedEffect(at) { scroll.scrollTo(0) }
    val view = LocalView.current
    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }

    Page(recipe.name, stringResource(R.string.cook_step, at + 1, steps.size), { nav.back(name) }, scroll = scroll, actions = {
        PillAction(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cook_back), { at-- }, enabled = at > 0)
        if (at < steps.lastIndex) PillAction(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.cook_next), { at++ }, selected = true)
        else PillAction(Icons.Filled.Check, stringResource(R.string.cook_finish), { if (c.reads) nav.back(name) else nav.sheet { close -> CookedSheet(recipe, portions, close) { nav.back(name) } } }, selected = true)
    }) {
        val spoken = stringResource(R.string.cook_step, at + 1, steps.size)
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp).semantics { contentDescription = spoken }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val colors = MaterialTheme.colorScheme
            steps.indices.forEach { Box(Modifier.weight(1f).height(6.dp).background(if (it <= at) colors.primary else colors.primary.copy(alpha = 0.16f), CircleShape)) }
        }
        GlassCard(padding = PaddingValues(20.dp)) {
            Text(step.text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            val needed = remember(recipe.ingredients, portions, step) { Planning.ingredients(recipe, portions).filter { Ingredients.namedIn(it, step.text) } }
            if (needed.isNotEmpty()) FlowRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                needed.forEach { Label(Ingredients.line(it.copy(note = null), say.locale)) }
            }
        }
        step.why?.let { why ->
            GlassCard {
                Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    Icon(IdeaIcon, null, Modifier.size(CeSizes.icon), tint = MaterialTheme.colorScheme.primary)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(R.string.cook_why), style = MaterialTheme.typography.titleSmall)
                        Text(why, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        // The one that is counting is always in sight, also while another step is being read.
        val running = timer?.takeIf { it.recipe == id }
        if (running != null) RunningTimer(running, at)
        else if (step.seconds != null) NewTimer(step, recipe, at)
        steps.getOrNull(at + 1)?.let { next ->
            GlassCard {
                Text(stringResource(R.string.cook_then), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(next.text, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun clock(seconds: Long): String =
    if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%02d:%02d".format(seconds / 60, seconds % 60)

@Composable
private fun NewTimer(step: Step, recipe: Recipe, at: Int) = GlassCard {
    val context = LocalContext.current
    val range = step.seconds ?: return@GlassCard
    fun start(seconds: Int) = CookTimer.start(context, Timer(System.currentTimeMillis() + seconds * 1000L, seconds, recipe.id, recipe.name, at))
    var waiting by remember { mutableStateOf(0) }
    // Refused or not, the timer counts on the screen; the permission is only for ringing with Cefit closed.
    val notices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { start(waiting) }
    fun go(seconds: Int) { if (Build.VERSION.SDK_INT >= 33 && !Notifications.permissionGranted(context)) { waiting = seconds; notices.launch(Manifest.permission.POST_NOTIFICATIONS) } else start(seconds) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.cook_timer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(clock(range.first.toLong()), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        if (range.last > range.first) TextAction(clock(range.last.toLong()), { go(range.last) })
        AccentButton(stringResource(R.string.cook_start), { go(range.first) })
    }
}

@Composable
private fun RunningTimer(timer: Timer, at: Int) = GlassCard {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(timer) { while (true) { now = System.currentTimeMillis(); delay(250) } }
    // Rounded up, so it starts at the whole time and "00:00" is the end.
    val left = ((timer.endAt - now + 999) / 1000).coerceAtLeast(0)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            val what = if (left == 0L) stringResource(R.string.cook_timer_done) else if (timer.step != at) stringResource(R.string.cook_timer_of, timer.step + 1) else stringResource(R.string.cook_timer)
            Text(what, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(clock(left), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        if (left == 0L) TextAction(stringResource(R.string.cook_timer_more), { CookTimer.start(context, timer.copy(endAt = System.currentTimeMillis() + 5 * 60_000, seconds = 300)) })
        SoftButton(stringResource(if (left == 0L) R.string.done else R.string.cook_stop), { CookTimer.stop(context) })
    }
}

/** After the last step: what is left for another day and, if one wants, the plate that is about to be eaten. */
@Composable
private fun CookedSheet(recipe: Recipe, portions: Int, close: () -> Unit, onDone: () -> Unit) {
    val c = LocalNow.current
    val context = LocalContext.current
    val snack = LocalSnack.current
    val controller = rememberGlassSheetController()
    var eat by rememberSaveable { mutableStateOf(true) }
    var left by rememberSaveable { mutableStateOf((portions - 1).coerceAtLeast(0)) }
    FormSheet(stringResource(R.string.cooked_title), close, controller = controller) {
        Quiet(stringResource(R.string.cooked_body))
        SettingsSwitchRow(stringResource(R.string.cooked_eat), eat, { eat = it })
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.cooked_left), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.recipe_have_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Stepper(left, { left = it }, 0..20, left.toString())
        }
        AccentButton(stringResource(R.string.save), {
            c.app.recipes.cooked(recipe.id, c.today, left)
            if (eat) c.app.meals.add(Meal(UUID.randomUUID().toString(), System.currentTimeMillis(), recipe.name, recipe.look, tags = recipe.tags, kcal = recipe.kcal, protein = recipe.protein, recipe = recipe.id))
            if (CookTimer.state.value?.recipe == recipe.id) CookTimer.stop(context)
            snack.show(context, R.string.cooked_saved)
            controller.close(); onDone()
        }, Modifier.fillMaxWidth())
    }
}

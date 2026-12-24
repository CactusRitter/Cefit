package com.cefit.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ce.kit.CeKit
import com.ce.kit.ui.CeSystemBars
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.glass.glassSpring
import com.ce.kit.ui.theme.CeTheme
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.cefit.app.data.AppSettings
import com.cefit.app.share.Role
import com.cefit.app.share.ShareWorker
import kotlinx.coroutines.delay
import com.cefit.app.ui.Asked
import com.cefit.app.ui.MainScreen
import com.cefit.app.ui.Now
import com.cefit.app.ui.SettingsRoute
import com.cefit.app.ui.SettingsScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** What was asked for from outside: a notice that was tapped, a recipe that was shared. */
    private var asked by mutableStateOf<Asked?>(null)
    /** Android asks why Cefit wants health data: the page that says it. */
    private var reasonAsked by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only on a fresh start: a recreated activity gets the same intent again.
        if (savedInstanceState == null) read(intent)
        val app = application as CefitApp
        setContent {
            val settings by app.settings.state.collectAsStateWithLifecycle()
            CeSystemBars(settings)
            // Once or twice a day (Updates skips earlier asks by itself): is there a newer Cefit on GitHub?
            LaunchedEffect(settings.checkUpdates) { if (settings.checkUpdates) runCatching { CeKit.updates.check() } }
            CeTheme(settings) { Screens(app, settings) }
        }
    }

    @Composable
    private fun Screens(app: CefitApp, settings: AppSettings) {
        val body by app.view.collectAsStateWithLifecycle()
        val meals by app.meals.state.collectAsStateWithLifecycle()
        val recipes by app.recipes.state.collectAsStateWithLifecycle()
        val plan by app.plan.state.collectAsStateWithLifecycle()
        val sync by app.sync.state.collectAsStateWithLifecycle()
        val hevy by app.hevy.state.collectAsStateWithLifecycle()
        val share by app.share.state.collectAsStateWithLifecycle()
        // The page of Settings that is open; null while the tabs are.
        var inSettings by rememberSaveable { mutableStateOf<String?>(null) }
        LaunchedEffect(reasonAsked) { if (reasonAsked) { inSettings = SettingsRoute.DATA; reasonAsked = false } }
        // Whatever is asked for from outside is not in Settings.
        LaunchedEffect(asked) { if (asked != null) inSettings = null }
        val view = body
        if (view == null) { GlassBackground {}; return }
        val now = Now(app, settings, view, meals, recipes, plan, sync, hevy, share)
        // A mirror asks now and then while it is being looked at.
        if (now.reads) {
            val owner = LocalLifecycleOwner.current
            LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { delay(60_000); app.share.sync() } } }
        }
        AnimatedContent(inSettings != null, transitionSpec = { fadeIn(glassSpring()) togetherWith fadeOut(glassSpring()) }, label = "screen") { settingsOpen ->
            if (settingsOpen) SettingsScreen(now, inSettings ?: SettingsRoute.MAIN) { inSettings = null }
            else MainScreen(now, asked, { asked = null }) { inSettings = it ?: SettingsRoute.MAIN }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
    }

    private fun read(intent: Intent?) {
        // Opened again from the recent apps, maybe days later: Android repeats the intent, nobody tapped the notice.
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (intent.getBooleanExtra(LOG, false)) asked = Asked.Log
        intent.getStringExtra(COOK)?.let { asked = Asked.Cook(it) }
        if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT)?.let { (application as CefitApp).incoming.bring(it); asked = Asked.Arrival }
        if (intent.action == Intent.ACTION_VIEW_PERMISSION_USAGE || intent.action == RATIONALE) reasonAsked = true
    }

    override fun onStart() {
        super.onStart()
        val app = application as CefitApp
        app.dayChanged()
        app.scope.launch { app.refresh() }
    }

    override fun onStop() {
        super.onStop()
        val app = application as CefitApp
        if (app.share.state.value.role == Role.WRITES) ShareWorker.soon(app)
    }

    companion object {
        const val LOG = "log"
        const val COOK = "cook"
        private const val RATIONALE = "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE"
    }
}

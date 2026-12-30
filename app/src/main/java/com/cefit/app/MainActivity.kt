package com.cefit.app

import android.content.Intent
import android.os.Bundle
import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.fragment.app.FragmentActivity
import com.ce.kit.security.Unlock
import com.cefit.app.ui.LockedPage
import com.cefit.app.ui.Tab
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
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import com.cefit.app.data.saidWith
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

class MainActivity : FragmentActivity() {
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
            LaunchedEffect(settings.lock) { hideFromRecents(settings.lock) }
            val open by app.lock.open.collectAsStateWithLifecycle()
            val kept = rememberSaveableStateHolder()
            CeTheme(settings) {
                // Without a lock on the phone (taken away later, or a backup brought here) nobody could open it.
                if (settings.lock && !open && Unlock.available(this)) LockedPage(settings, ::unlock)
                else kept.SaveableStateProvider("screens") { Screens(app, settings) }
            }
        }
    }

    private fun unlock() = Unlock.ask(this, getString(R.string.lock_ask), getString(R.string.lock_ask_body)) { (application as CefitApp).lock.opened() }

    /** The picture of the recent apps shows nothing. Screenshots are still the person's business where Android tells them apart (13 on). */
    private fun hideFromRecents(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!hide)
        else if (hide) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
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
        // The book is read in the language of the app, as far as it knows it.
        val language = LocalConfiguration.current.locales[0].language
        val book = remember(recipes, language) { recipes.map { it.saidIn(language) } }
        val eaten = remember(meals, book) { book.associateBy { it.id }.let { all -> meals.map { it.saidWith(all) } } }
        val now = Now(app, settings, view, eaten, book, plan, sync, hevy, share)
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
        if (intent.getBooleanExtra(LOG, false) || intent.action == EAT) asked = Asked.Log
        if (intent.action == PLAN) asked = Asked.Page("plan")
        if (intent.action == ACTIVITY) asked = Asked.Go(Tab.ACTIVITY)
        intent.getStringExtra(COOK)?.let { asked = Asked.Cook(it) }
        if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT)?.let { (application as CefitApp).incoming.bring(it); asked = Asked.Arrival }
        if (intent.action == Intent.ACTION_VIEW_PERMISSION_USAGE || intent.action == RATIONALE) reasonAsked = true
    }

    override fun onStart() {
        super.onStart()
        val app = application as CefitApp
        app.lock.back()
        app.dayChanged()
        app.scope.launch { app.refresh() }
    }

    override fun onStop() {
        super.onStop()
        val app = application as CefitApp
        app.lock.left()
        if (app.share.state.value.role == Role.WRITES) ShareWorker.soon(app)
    }

    companion object {
        const val LOG = "log"
        const val COOK = "cook"
        /** What the menu of the icon asks for (res/xml/shortcuts.xml), and the "+" of the widget. */
        const val EAT = "com.cefit.app.EAT"
        const val PLAN = "com.cefit.app.PLAN"
        const val ACTIVITY = "com.cefit.app.ACTIVITY"
        fun shortcut(context: Context, action: String): Intent = Intent(context, MainActivity::class.java).setAction(action)
        private const val RATIONALE = "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE"
    }
}

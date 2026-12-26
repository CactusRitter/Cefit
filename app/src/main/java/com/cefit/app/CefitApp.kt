package com.cefit.app

import android.app.Application
import com.ce.kit.CeAppConfig
import com.ce.kit.CeKit
import com.ce.kit.backup.AutoBackup
import com.ce.kit.backup.AutoBackupSource
import com.ce.kit.log.CrashLog
import com.ce.kit.log.Health
import com.ce.kit.net.CeHttp
import com.cefit.app.data.Backup
import com.cefit.app.data.BodyStore
import com.cefit.app.data.BodyView
import com.cefit.app.data.MealStore
import com.cefit.app.data.PlanStore
import com.cefit.app.data.RecipeStore
import com.cefit.app.data.SettingsRepository
import com.cefit.app.health.HealthConnect
import com.cefit.app.health.HealthSync
import com.cefit.app.hevy.HevyApi
import com.cefit.app.hevy.HevySync
import com.cefit.app.notify.CookTimer
import com.cefit.app.notify.Reminder
import com.cefit.app.share.Role
import com.cefit.app.share.Share
import com.cefit.app.web.Incoming
import com.cefit.app.widget.TodayWidget
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CefitApp : Application() {
    /** Lives as long as the process: what is written while leaving a screen always gets written. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, error -> CrashLog.write(this, error) })

    val settings by lazy { SettingsRepository(this) }
    val body by lazy { BodyStore(this, scope) }
    val meals by lazy { MealStore(this, scope) }
    val recipes by lazy { RecipeStore(this, scope) }
    val plan by lazy { PlanStore(this, scope) }
    val hevy by lazy { HevySync(this, HevyApi(CeHttp.client), body) }
    val incoming by lazy { Incoming(this) }
    val health by lazy { HealthConnect(this) }
    val sync by lazy { HealthSync(this, health, body) }
    val backup by lazy { Backup(this) }
    val lock = Lock()
    val share by lazy { Share(this, CeHttp.client, BuildConfig.SYNC_URL, BuildConfig.SYNC_APP_KEY) }

    /** The day it is; the screens that say "today" follow it. */
    private val today = MutableStateFlow(LocalDate.now())
    fun dayChanged() { today.value = LocalDate.now() }

    private val loaded = CompletableDeferred<Unit>()
    private val _ready = MutableStateFlow(false)
    /** False for the instant it takes to read the files at the start. */
    val ready: StateFlow<Boolean> = _ready
    suspend fun awaitReady() = loaded.await()

    /** What is new in the other apps of this device: Health Connect and, with a key, Hevy. A mirror has nothing to read. */
    /** [closed]: without Cefit on screen. */
    suspend fun read(closed: Boolean = false) {
        awaitReady()
        if (share.reads) return
        coroutineScope { launch { sync.run(closed) }; launch { hevy.run() } }
        sync.efforts(closed)
    }

    /** Everything new: from the other apps here, and to or from the other devices. */
    suspend fun refresh() { read(); share.sync() }

    /** The body as the screens show it, worked out again (off the main thread) when something changes. Null until the first time. */
    val view: StateFlow<BodyView?> by lazy {
        combine(ready, body.state, settings.state.map { it.sources }.distinctUntilChanged(), today) { ready, data, sources, day -> if (ready) BodyView(data, day, sources) else null }
            .stateIn(scope, SharingStarted.Eagerly, null)
    }

    override fun onCreate() {
        super.onCreate()
        CeKit.init(this, CeAppConfig("Cefit", BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, "CactusRitter/Cefit"))
        scope.launch(Dispatchers.IO) {
            // Before anything can write: on a mirror nothing does.
            share
            body.load(); meals.load(); recipes.load(); plan.load()
            loaded.complete(Unit)
            _ready.value = true
            meals.tidy()
            plan.tidy(LocalDate.now())
            CookTimer.load(this@CefitApp)
            hevy.load()
        }
        // Left open over midnight, "today" becomes the new day.
        scope.launch { while (true) { delay(Duration.between(LocalDateTime.now(), LocalDate.now().plusDays(1).atStartOfDay()).toMillis() + 1_000); dayChanged() } }
        // Only amounts: never a weight or what was eaten.
        Health.counts = {
            val b = body.state.value
            linkedMapOf("weights" to b.weights.size, "sleeps" to b.sleeps.size, "workouts" to b.workouts.size, "meals" to meals.state.value.size, "recipes" to recipes.state.value.size)
        }
        AutoBackup.init(
            this,
            AutoBackupSource(
                icon = R.drawable.ic_notification,
                write = { file ->
                    awaitReady()
                    val made = backup.export(android.net.Uri.fromFile(file), Backup.Section.entries.toSet())
                    resources.getQuantityString(R.plurals.meals_count, made.meals ?: 0, made.meals ?: 0)
                },
                check = { file -> check(Backup.Section.MEALS in backup.inspect(android.net.Uri.fromFile(file))) { "the copy has no meals" } },
                signature = { awaitReady(); backup.signature() },
                isEmpty = { awaitReady(); backup.isEmpty() },
                months = 12,
            ),
        )
        // The one that writes sends what changes a moment after it does.
        scope.launch {
            awaitReady()
            merge(body.state, meals.state, recipes.state, plan.state, settings.state).drop(1).conflate().collect {
                delay(4_000)
                if (share.state.value.role == Role.WRITES) share.sync()
            }
        }
        // The widget shows what the screens do, a moment later.
        scope.launch {
            awaitReady()
            merge(view, meals.state, settings.state, share.state.map { it.role }.distinctUntilChanged()).conflate().collect { runCatching { TodayWidget.refresh(this@CefitApp) }; delay(2_000) }
        }
        // The planned notice survives a restart of the phone by itself; it is only planned again when it changes.
        scope.launch { settings.state.map { it.reminder to it.reminderAt }.distinctUntilChanged().drop(1).collect { Reminder.plan(this@CefitApp, settings.state.value) } }
    }
}

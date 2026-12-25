package com.cefit.app.widget

import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.ce.kit.widget.NARROW_WIDGET
import com.ce.kit.widget.WidgetAddButton
import com.ce.kit.widget.WidgetColors
import com.ce.kit.widget.WidgetHeader
import com.ce.kit.widget.WidgetPage
import com.ce.kit.widget.WidgetTokens
import com.ce.kit.widget.widgetListEnd
import com.cefit.app.CefitApp
import com.cefit.app.MainActivity
import com.cefit.app.R
import com.cefit.app.data.BodyView
import com.cefit.app.data.Meal
import com.cefit.app.ui.kindName
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What there already is today, for the home screen: what was done, what was eaten and the night. Never a weight, nor what there is not. */
fun widgetLines(context: Context, body: BodyView, meals: List<Meal>, zone: ZoneId = ZoneId.systemDefault()): List<Pair<String, String?>> = buildList {
    fun length(minutes: Int) = if (minutes < 60) context.getString(R.string.length_minutes, minutes) else context.getString(R.string.length_hours, minutes / 60, minutes % 60)
    body.workoutsOn(body.today, zone).groupBy { it.kind }.forEach { (kind, list) -> add(context.getString(kindName(kind), length(list.sumOf { it.minutes })) to list.last().title) }
    body.nights.lastOrNull()?.takeIf { it.day == body.today }?.let { add(context.getString(if (it.asleep >= 420) R.string.night_good else R.string.night_some) to length(it.asleep)) }
    meals.filter { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == body.today }.forEach { add(it.name to null) }
}

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as CefitApp
        app.dayChanged()
        app.awaitReady()
        provideContent { Content(context, app) }
    }

    @Composable
    private fun Content(context: Context, app: CefitApp) {
        val settings by app.settings.state.collectAsState()
        val body by app.view.collectAsState()
        val meals by app.meals.state.collectAsState()
        val share by app.share.state.collectAsState()
        val colors = WidgetColors(settings)
        val open = actionStartActivity(Intent(context, MainActivity::class.java))
        val lines = body?.takeIf { !settings.lock }?.let { widgetLines(context, it, meals) }.orEmpty()
        WidgetPage(colors) {
            WidgetHeader(
                title = context.getString(R.string.tab_today), colors = colors, onTitle = open, sideSlots = 1,
                subtitle = (body?.today ?: LocalDate.now()).format(context.resources.configuration.locales[0].let { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(it, "EEEEMMMMd"), it) }),
                leading = if (LocalSize.current.width < NARROW_WIDGET) null else { {} },
                // A device that only shows what another one writes has nothing to add.
                trailing = { if (share.role != com.cefit.app.share.Role.READS) WidgetAddButton(context.getString(R.string.log_title), colors, actionStartActivity(MainActivity.shortcut(context, MainActivity.EAT))) },
            )
            if (lines.isEmpty()) Box(GlanceModifier.fillMaxSize().clickable(open), contentAlignment = Alignment.Center) {
                Text(context.getString(if (settings.lock) R.string.widget_locked else R.string.widget_quiet), style = TextStyle(color = colors.secondary, fontSize = WidgetTokens.bodySize, textAlign = TextAlign.Center))
            } else LazyColumn(GlanceModifier.fillMaxSize()) {
                items(lines) { (title, below) ->
                    Box(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                        Column(GlanceModifier.fillMaxWidth().background(colors.chip).cornerRadius(16.dp).padding(horizontal = 12.dp, vertical = 8.dp).clickable(open)) {
                            Text(title, style = TextStyle(color = colors.ink, fontSize = WidgetTokens.bodySize, fontWeight = FontWeight.Medium), maxLines = 1)
                            if (below != null) Text(below, style = TextStyle(color = colors.secondary, fontSize = WidgetTokens.smallSize), maxLines = 1)
                        }
                    }
                }
                widgetListEnd()
            }
        }
    }

    companion object {
        suspend fun refresh(context: Context) {
            if (GlanceAppWidgetManager(context).getGlanceIds(TodayWidget::class.java).isNotEmpty()) TodayWidget().updateAll(context)
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

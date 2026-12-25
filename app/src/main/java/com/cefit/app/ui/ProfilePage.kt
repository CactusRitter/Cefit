package com.cefit.app.ui

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.ce.kit.ui.CameraIcon
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.GlassDialogRow
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.ImageIcon
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.DeleteForeverIcon
import android.content.ContextWrapper
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ce.kit.security.Unlock
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.WheelPicker
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.settings.SwitchRow
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.springClickable
import com.cefit.app.R
import com.cefit.app.data.AppSettings
import com.cefit.app.data.portrait
import com.cefit.app.think.Efforts
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Who this Cefit belongs to: their photo, their initial or, until they say, just somebody. */
@Composable
fun Avatar(settings: AppSettings, size: Dp, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val photo = remember(settings.portrait) {
        settings.portrait?.let { runCatching { Base64.decode(it, Base64.NO_WRAP).let { b -> BitmapFactory.decodeByteArray(b, 0, b.size) }?.asImageBitmap() }.getOrNull() }
    }
    Box(modifier.size(size).clip(CircleShape).background(colors.primaryContainer).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        val letter = settings.name?.firstOrNull()?.uppercase()
        // As big as its circle, whatever the size of the text of the phone.
        if (photo != null) Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (letter != null) Text(letter, fontSize = with(LocalDensity.current) { (size * 0.42f).toSp() }, fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer)
        else Icon(PersonIcon, null, Modifier.size(size * 0.5f), tint = colors.onPrimaryContainer)
    }
}

/** At the top of "Today": a greeting, not a summary. */
@Composable
fun Hello(c: Now, nav: Nav) {
    val birthday = c.settings.born?.let { it.month == c.today.month && it.dayOfMonth == c.today.dayOfMonth } == true
    val hour = remember(c.today, c.sync.lastAt) { LocalTime.now().hour }
    val words = stringResource(when {
        birthday -> R.string.hello_birthday
        hour in 5..11 -> R.string.hello_morning
        hour in 12..19 -> R.string.hello_afternoon
        else -> R.string.hello_evening
    })
    val text = c.settings.name?.let { stringResource(R.string.hello_name, words, it) } ?: words
    Row(
        Modifier.fillMaxWidth().springClickable(role = Role.Button, shape = rounded()) { nav.settings(SettingsRoute.PROFILE) }.padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Avatar(c.settings, 52.dp)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = onBackdrop(MaterialTheme.colorScheme.onSurface))
    }
}

enum class ProfileAsk { PHOTO, NAME, BIRTHDAY }

/** "About you": what is known is shown; it is only written when a row is touched, and saved with its button. */
@Composable
fun ProfilePage(c: Now, ask: (ProfileAsk) -> Unit, askHeight: () -> Unit) {
    val say = rememberSay()
    val s = c.settings
    val none = stringResource(R.string.amounts_none)
    fun may(action: () -> Unit) = if (c.reads) null else action
    GlassCard(padding = PaddingValues(20.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Avatar(s, 112.dp, if (c.reads) Modifier else Modifier.springClickable(role = Role.Button, shape = CircleShape) { ask(ProfileAsk.PHOTO) })
            s.name?.let { Text(it, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
            if (!c.reads) TextAction(stringResource(if (s.portrait == null) R.string.portrait_add else R.string.portrait_change), { ask(ProfileAsk.PHOTO) })
        }
    }
    RowsCard(listOf(0, 1, 2)) { i ->
        when (i) {
            0 -> Line(stringResource(R.string.profile_name), s.name ?: none, may { ask(ProfileAsk.NAME) }) { Bubble(PersonIcon) }
            1 -> Line(stringResource(R.string.birthday), s.born?.let { val age = Efforts.age(it, c.today); say.fullDay(it) + " · " + pluralStringResource(R.plurals.years, age, age) } ?: none, may { ask(ProfileAsk.BIRTHDAY) }) { Bubble(CakeIcon) }
            else -> Line(stringResource(R.string.height), s.heightCm?.let { stringResource(R.string.cm, say.whole(it)) } ?: none, may(askHeight)) { Bubble(HeightIcon) }
        }
    }
    Foot(stringResource(R.string.profile_note))
    BackdropTitle(stringResource(R.string.lock_section))
    LockRow(c)
    Foot(stringResource(R.string.data_private))
}

/** Asked for once when it is switched on: whoever does it can open it again. */
@Composable
private fun LockRow(c: Now) {
    val context = LocalContext.current
    val can = Unlock.available(context)
    val title = stringResource(R.string.lock_ask); val body = stringResource(R.string.lock_ask_body)
    SwitchRow(stringResource(R.string.lock_title), stringResource(if (can || c.settings.lock) R.string.lock_body else R.string.lock_none), c.settings.lock) { on ->
        val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<FragmentActivity>().firstOrNull()
        if (!on) c.app.settings.setLock(false)
        else if (can && activity != null) Unlock.ask(activity, title, body) { c.app.lock.opened(); c.app.settings.setLock(true) }
    }
}

/** What there is until the phone's lock is given. It asks by itself each time it comes up; the button is for whoever put it away. */
@Composable
fun LockedPage(settings: AppSettings, ask: () -> Unit) = GlassBackground {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { ask() } }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        Avatar(settings, 96.dp)
        Text(stringResource(R.string.lock_ask), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = onBackdrop(MaterialTheme.colorScheme.onSurface))
        AccentButton(stringResource(R.string.lock_open), ask)
    }
}

@Composable
fun ProfileDialogs(c: Now, asked: ProfileAsk?, close: () -> Unit) {
    NameDialog(c, asked == ProfileAsk.NAME, close)
    BirthdayDialog(c, asked == ProfileAsk.BIRTHDAY, close)
    PortraitDialog(c, asked == ProfileAsk.PHOTO, close)
}

@Composable
private fun NameDialog(c: Now, open: Boolean, close: () -> Unit) {
    var text by remember(open) { mutableStateOf(c.settings.name.orEmpty()) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(open) { if (open) { delay(350); runCatching { focus.requestFocus() } } }
    val save = { c.app.settings.setName(text); close() }
    GlassDialog(open, stringResource(R.string.profile_name), stringResource(R.string.profile_name_body), stringResource(R.string.save), save, close) {
        GlassTextField(
            text, { text = it.take(40) }, Modifier.focusRequester(focus), label = stringResource(R.string.profile_name), singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }),
        )
    }
}

@Composable
private fun BirthdayDialog(c: Now, open: Boolean, close: () -> Unit) {
    val say = rememberSay()
    var day by remember(open) { mutableStateOf(c.settings.born ?: LocalDate.of(c.today.year - 35, 6, 15)) }
    fun move(year: Int = day.year, month: Int = day.monthValue, dayOfMonth: Int = day.dayOfMonth) {
        day = LocalDate.of(year, month, dayOfMonth.coerceAtMost(YearMonth.of(year, month).lengthOfMonth())).coerceAtMost(c.today)
    }
    GlassDialog(open, stringResource(R.string.birthday), stringResource(R.string.birthday_body), stringResource(R.string.save), { c.app.settings.setBorn(day); close() }, close) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val more = stringResource(com.ce.kit.R.string.action_increase); val less = stringResource(com.ce.kit.R.string.action_decrease)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WheelPicker((1..YearMonth.from(day).lengthOfMonth()).toList(), day.dayOfMonth, { move(dayOfMonth = it) }, { "$it" }, stringResource(R.string.date_day), more, less, Modifier.weight(0.8f))
                WheelPicker((1..12).toList(), day.monthValue, { move(month = it) }, { say.shortMonth(LocalDate.of(2000, it, 1)) }, stringResource(R.string.date_month), more, less, Modifier.weight(1f))
                WheelPicker((c.today.year - 110..c.today.year).toList(), day.year, { move(year = it) }, { "$it" }, stringResource(R.string.date_year), more, less, Modifier.weight(1.1f))
            }
            if (c.settings.born != null) SoftButton(stringResource(R.string.amounts_remove), { c.app.settings.setBorn(null); close() })
        }
    }
}

@Composable
private fun PortraitDialog(c: Now, open: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    var failed by remember(open) { mutableStateOf(false) }
    // What is chosen arrives when the dialog is still there: it closes when the photo is in its place.
    val keep: (Uri) -> Unit = { uri -> c.app.scope.launch { val photo = portrait(c.app, uri); if (photo == null) failed = true else { c.app.settings.setPortrait(photo); close() } } }
    val shot = remember { File(context.cacheDir, "camera").apply { mkdirs() }.let { File(it, "portrait.jpg") } }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken -> if (taken) keep(Uri.fromFile(shot)) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) keep(uri) }
    GlassDialog(open, stringResource(R.string.portrait), if (failed) stringResource(R.string.photo_failed) else "", null, {}, close) {
        Column {
            GlassDialogRow(CameraIcon, stringResource(R.string.photo_take), {
                runCatching { camera.launch(FileProvider.getUriForFile(context, context.packageName + ".photos", shot)) }.onFailure { failed = true }
            })
            GlassDialogRow(ImageIcon, stringResource(R.string.photo_choose), { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
            if (c.settings.portrait != null) GlassDialogRow(DeleteForeverIcon, stringResource(R.string.portrait_remove), { c.app.settings.setPortrait(null); close() })
        }
    }
}

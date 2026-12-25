package com.cefit.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.CeBackHeader
import com.ce.kit.ui.CeRadius
import com.ce.kit.ui.CeSizes
import com.ce.kit.ui.CeUnderHeader
import com.ce.kit.ui.ChevronRightIcon
import com.ce.kit.ui.GlassSheet
import com.ce.kit.ui.GlassSheetController
import com.ce.kit.ui.HairlineDivider
import com.ce.kit.ui.centeredContent
import com.ce.kit.ui.glass.ActionPill
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.glass.pressScale
import com.ce.kit.ui.rememberGlassSheetController
import com.ce.kit.ui.settings.IconBubble
import com.ce.kit.ui.theme.LocalSkin
import com.ce.kit.ui.springClickable
import com.cefit.app.R
import dev.chrisbanes.haze.rememberHazeState

/** Space the floating bar takes over the content (the content scrolls under it, to the edge of the screen). */
val BottomBarSpace = 96.dp

/** The cards of a tab: one column on a phone, two or three side by side when there is room. */
@Composable
fun Cards(top: Dp, width: Dp = 330.dp, content: LazyStaggeredGridScope.() -> Unit) {
    val state = rememberLazyStaggeredGridState()
    TellScrolled(state)
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(width),
        modifier = Modifier.centeredContent(1240.dp),
        state = state,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = top + 8.dp, bottom = BottomBarSpace + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** One item of [Cards]; [wide] ones take the whole width, over the columns. The space after it is its own, so one with nothing to say leaves no hole. */
fun LazyStaggeredGridScope.card(key: String, wide: Boolean = false, content: @Composable () -> Unit) = item(key = key, span = if (wide) StaggeredGridItemSpan.FullLine else null) {
    Layout({ if (wide) Box(contentAlignment = Alignment.Center) { Box(Modifier.widthIn(max = CeSizes.maxFormWidth)) { content() } } else content() }) { measurables, constraints ->
        val inside = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
        val height = inside.maxOfOrNull { it.height } ?: 0
        layout(constraints.maxWidth, if (height > 0) height + 11.dp.roundToPx() else 0) { inside.forEach { it.placeRelative(0, 0) } }
    }
}

/** A rounded box, or whatever the chosen design makes of it (Retro 98 has no round corners). */
@Composable
fun rounded(radius: Dp = CeRadius.panel): Shape = LocalSkin.current.shape(RoundedCornerShape(radius))

/** A glass card; with [onClick] the whole of it is the button. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, padding: PaddingValues = PaddingValues(horizontal = 17.dp, vertical = 15.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(CeRadius.panel)
    Column(
        modifier.fillMaxWidth()
            // As the kit's BigRow: clipped after the glass, or the hard shadow of Brutalist would be cut off.
            .then(if (onClick != null) Modifier.pressScale(0.97f) else Modifier)
            .glass(shape, GlassKind.Card)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** A title on the background and, under it, its card: they move together when there are several columns. */
@Composable
fun Titled(title: String, content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    BackdropTitle(title)
    content()
}

/** The kit's title of a group, in a colour that can be read on the background of every design. */
@Composable
fun BackdropTitle(text: String) =
    Text(text, Modifier.padding(start = 8.dp, top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = onBackdrop(MaterialTheme.colorScheme.primary))

/** Rows inside one card with a hairline between them. */
@Composable
fun <T> RowsCard(rows: List<T>, modifier: Modifier = Modifier, row: @Composable (T) -> Unit) = GlassCard(modifier, padding = PaddingValues(vertical = 4.dp)) {
    rows.forEachIndexed { i, one ->
        if (i > 0) HairlineDivider(Modifier.padding(horizontal = 17.dp))
        row(one)
    }
}

/** What goes first in a [Line]. */
@Composable
fun Bubble(icon: ImageVector) = IconBubble(38.dp) { Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary) }

/** One row: something to look at, a title, a line under it and, if it opens something, its arrow. */
@Composable
fun Line(title: String, below: String?, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, leading: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.springClickable(role = Role.Button, shape = rounded(), onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        leading()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            if (!below.isNullOrEmpty()) Text(below, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        trailing?.invoke()
        if (onClick != null) Icon(ChevronRightIcon, null, Modifier.size(CeSizes.icon), tint = colors.onSurfaceVariant)
    }
}

/** A thought with its drawing: why something happens, or a word of calm. */
@Composable
fun Tip(icon: ImageVector, text: String) = GlassCard {
    Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        Icon(icon, null, Modifier.size(CeSizes.icon), tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** A number (or a few words) and what it is. */
@Composable
fun Stat(value: String, what: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: (() -> Unit)? = null) =
    GlassCard(modifier, onClick, PaddingValues(horizontal = 15.dp, vertical = 13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (icon != null) Icon(icon, null, Modifier.size(CeSizes.icon), tint = MaterialTheme.colorScheme.primary)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(value, style = MaterialTheme.typography.titleMedium)
                Text(what, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

/** Several [Stat] side by side, all as tall as the tallest (each with `weight(1f).fillMaxHeight()`). */
@Composable
fun StatRow(content: @Composable RowScope.() -> Unit) = Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(11.dp), content = content)

/** Small print on the background. */
@Composable
fun Foot(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.bodySmall, color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant))

@Composable
fun Quiet(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = color)

/** A screen opened from a tab: its own background, the header to go back, one column of cards and, if it has any, its actions in the pill at the bottom. */
@Composable
fun Page(
    title: String, subtitle: String?, onBack: () -> Unit, end: @Composable () -> Unit = {}, actions: (@Composable RowScope.() -> Unit)? = null,
    scroll: ScrollState = rememberScrollState(), width: Dp = CeSizes.maxFormWidth, content: @Composable ColumnScope.() -> Unit,
) {
    val haze = rememberHazeState()
    // It covers the tab below for the finger too, not only for the eye.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        CeUnderHeader(
            scroll.canScrollBackward, background = true, hazeState = haze,
            header = { CeBackHeader(onBack, stringResource(R.string.back), title, Modifier.padding(horizontal = 12.dp), subtitle = subtitle, end = end) },
        ) { top ->
            Column(
                Modifier.centeredContent(width).verticalScroll(scroll).padding(start = 12.dp, end = 12.dp, top = top + 8.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                content()
                Spacer(Modifier.height(if (actions != null) 96.dp else 24.dp))
            }
        }
        if (actions != null) ActionPill(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 16.dp), haze, actions)
    }
}

/** The usual sheet of Cefit: a title and what it asks, which scrolls when it does not fit. */
@Composable
fun FormSheet(
    title: String, onDismiss: () -> Unit, expandable: Boolean = false, controller: GlassSheetController = rememberGlassSheetController(),
    content: @Composable ColumnScope.() -> Unit,
) = GlassSheet(onDismissed = onDismiss, controller = controller, paneTitle = title, expandable = expandable) {
    Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        content()
        Spacer(Modifier.height(16.dp))
    }
}

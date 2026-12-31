package com.droidspaces.app.ui.component

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.theme.MonoMedium
import com.droidspaces.app.ui.theme.MonoSmall
import com.droidspaces.app.ui.util.LoadingIndicator
import com.droidspaces.app.ui.util.LoadingSize

/** The gap between two rows of a group, through which the screen shows. It is the app's only divider. */
val GroupGap = 2.dp

/**
 * A stack of rows, clipped to the group's outer corners. Every row draws its own background with
 * [groupRow], so rows can come and go and none has to know where it stands. For a group in a
 * dialog or a sheet; on a page use [SettingsGroup], which adds the page's margins.
 */
@Composable
fun RowGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.fillMaxWidth().clip(MaterialTheme.shapes.largeIncreased),
        verticalArrangement = Arrangement.spacedBy(GroupGap),
        content = content
    )
}

/** A [RowGroup] on a page. It carries the gap under it, so a page never puts a Spacer between groups. */
@Composable
fun SettingsGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    RowGroup(modifier.padding(horizontal = screenGutter()).padding(bottom = 12.dp), content)
}

/** The surface of one row or block. What makes it tappable goes after it, so the ripple stays inside. */
@Composable
fun Modifier.groupRow(): Modifier =
    clip(MaterialTheme.shapes.extraSmall).background(MaterialTheme.colorScheme.surfaceContainer)

/** The same for a group in a LazyColumn, which has no column to clip: the row takes its corners from its place. */
@Composable
fun Modifier.groupRow(index: Int, count: Int): Modifier {
    val inner = MaterialTheme.shapes.extraSmall.topStart
    val outer = MaterialTheme.shapes.largeIncreased.topStart
    val top: CornerSize = if (index == 0) outer else inner
    val bottom: CornerSize = if (index == count - 1) outer else inner
    return clip(RoundedCornerShape(top, top, bottom, bottom)).background(MaterialTheme.colorScheme.surfaceContainer)
}

/** The label above a group. */
@Composable
fun GroupHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.fillMaxWidth().padding(horizontal = screenGutter() + rowInset(), vertical = 8.dp).semantics { heading() }
    )
}

/** Helper text under a [GroupHeader], above its group. */
@Composable
fun GroupIntro(text: String, modifier: Modifier = Modifier) = GroupIntro(AnnotatedString(text), modifier)

/** The same, with styled spans: emphasis is a bold span in the same style and colour. */
@Composable
fun GroupIntro(text: AnnotatedString, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = screenGutter() + rowInset()).padding(bottom = 12.dp)
    )
}

/** The icon of a setting or a fact: 24dp in a 40dp tinted circle. */
@Composable
fun RowIcon(icon: Painter) {
    Box(
        Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        // The title is read out already, so the icon stays silent
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(24.dp))
    }
}

@Composable
fun RowIcon(icon: ImageVector) = RowIcon(rememberVectorPainter(icon))

/**
 * A value that has to be read first. Until it is [live] the place it will take stays free, with the
 * loading indicator in it where [sign] says so, and [value] is only what TalkBack reads. Then it
 * fades in, and again whenever [key] changes. An [old] value is dimmed like something disabled until
 * it has been read again.
 */
@Composable
fun LiveText(
    value: String,
    live: Boolean,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    sign: Boolean = true,
    key: Any? = null,
    old: Boolean = false,
) {
    val strength = if (old) 0.38f else 1f
    // What a page opens with just stands there
    val opening = remember { booleanArrayOf(true) }
    val alpha = remember(live, sign, key) { Animatable(if (opening[0]) strength else 0f).also { opening[0] = false } }
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    // Dimmed at once, in the frame that finds it old: until it is read again it may be about an
    // earlier run, and must not stand at full strength for the length of a fade
    LaunchedEffect(alpha, strength) { if (old) alpha.snapTo(strength) else alpha.animateTo(strength, spec) }
    val faded = modifier.graphicsLayer { this.alpha = if (old) strength else alpha.value }
    if (live) {
        // What the dimming says to the eye
        val checking = stringResource(R.string.checking)
        Text(value, if (old) faded.semantics { stateDescription = checking } else faded, style = style, color = color)
    } else {
        Box(faded.clearAndSetSemantics { contentDescription = value }) {
            // As high as the line that comes, so the 24dp indicator lies over it and moves nothing
            Text("", Modifier.width(LoadingSize.Small.size), style = style)
            if (sign) LoadingIndicator(LoadingSize.Small, Modifier.matchParentSize().wrapContentSize(Alignment.CenterStart, unbounded = true))
        }
    }
}

/** Eases to a new height, for a value that can take another line. The width is always the full one. */
@Composable
fun Modifier.easeHeight(): Modifier = fillMaxWidth().animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())

/**
 * The inside of every row: a 40dp leading slot, a title over one supporting line, and what stands
 * at the end. [modifier] carries [groupRow] and the click. [error] takes the supporting line's
 * place. [endPadding] is [iconButtonInset] for a row that ends in an icon button. [live] is for a
 * supporting line that has to be read first, and [old] for one from an earlier visit, see
 * [LiveText]. Null for one that is just there.
 */
@Composable
fun GroupRow(
    title: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    supporting: String? = null,
    error: String? = null,
    enabled: Boolean = true,
    titleStyle: TextStyle = MaterialTheme.typography.titleMedium,
    supportingStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    supportingModifier: Modifier = Modifier,
    live: Boolean? = null,
    old: Boolean = false,
    endPadding: Dp = rowInset(),
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val line = error ?: supporting
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .heightIn(min = if (line == null) 56.dp else 72.dp)
            .padding(start = rowInset(), end = endPadding, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(rowInset()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) { leading() }
        Column(Modifier.weight(1f)) {
            Text(title, style = titleStyle, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (line != null && live != null) {
                LiveText(line, live, supportingStyle, supportingModifier.easeHeight(), MaterialTheme.colorScheme.onSurfaceVariant, old = old)
            } else if (line != null) {
                Text(
                    line,
                    style = if (error != null) MaterialTheme.typography.bodyMedium else supportingStyle,
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = supportingModifier
                )
            }
        }
        if (trailing != null) Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}

/**
 * A row that leads somewhere. Under the title stands the setting's current [value], or a [summary]
 * of what it does, or the [error] that keeps the page behind it from being saved. The chevron means
 * something opens in the app; [external] shows that it leaves the app. [tinted] is false for an
 * action under a container's own icon, which then stays the only coloured one. [live] and [old] are
 * those of [GroupRow].
 */
@Composable
fun NavRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tinted: Boolean = true,
    value: String? = null,
    summary: String? = null,
    mono: Boolean = false,
    enabled: Boolean = true,
    error: String? = null,
    external: Boolean = false,
    live: Boolean? = null,
    old: Boolean = false,
) {
    GroupRow(
        title = title,
        modifier = modifier.groupRow().clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        leading = icon?.let {
            {
                if (tinted) RowIcon(it)
                else Icon(it, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        supporting = value ?: summary,
        supportingStyle = if (mono && value != null) MonoSmall else MaterialTheme.typography.bodyMedium,
        error = error,
        enabled = enabled,
        live = live,
        old = old
    ) {
        Icon(
            if (external) Icons.AutoMirrored.Outlined.OpenInNew else Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * A row that only states something, so it has nothing at its end and no ripple. [mono] is for what a
 * machine wrote, [live] is that of [GroupRow].
 */
@Composable
fun FactRow(icon: ImageVector, title: String, summary: String, mono: Boolean = false, live: Boolean? = null) {
    GroupRow(
        title = title,
        modifier = Modifier.groupRow().semantics(mergeDescendants = true) {},
        leading = { RowIcon(icon) },
        supporting = summary,
        supportingStyle = if (mono) MonoSmall else MaterialTheme.typography.bodyMedium,
        live = live
    )
}

/**
 * One option of a list to pick from; the whole row is the target. A [fontFamily] shows the title in
 * that face, the font picker's preview. [delete] (its description to its action) adds a trash button.
 */
@Composable
fun RadioRow(
    title: String,
    description: String?,
    selected: Boolean,
    enabled: Boolean = true,
    fontFamily: FontFamily? = null,
    delete: Pair<String, () -> Unit>? = null,
    onClick: () -> Unit,
) {
    val style = MaterialTheme.typography.titleMedium
    GroupRow(
        title = title,
        modifier = Modifier
            .groupRow()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        leading = { RadioButton(selected = selected, onClick = null) },
        supporting = description,
        enabled = enabled,
        titleStyle = if (fontFamily != null) style.copy(fontFamily = fontFamily, textDirection = TextDirection.Ltr) else style,
        endPadding = if (delete != null) iconButtonInset() else rowInset(),
        trailing = delete?.let { (label, onDelete) ->
            {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.Delete, contentDescription = label, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    )
}

/**
 * A value told apart by its icon alone, for a flow of them where there is no room for labels.
 * [label] is the word for the icon, for TalkBack. Null where the value says it all.
 */
@Composable
fun IconFact(icon: Painter, value: String, label: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** One solid block for facts about one thing, with nothing to tap and no gaps inside. */
@Composable
fun GroupBlock(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.groupRow().fillMaxWidth().padding(rowInset(), 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

/** A field in a group, with a surface of its own like the rows around it. */
@Composable
fun GroupField(top: Dp = 16.dp, content: @Composable () -> Unit) {
    Column(Modifier.groupRow().fillMaxWidth().padding(start = rowInset(), end = rowInset(), top = top, bottom = 16.dp)) { content() }
}

/**
 * One fact in a [GroupBlock]: the label at the start, the value at the end, or under the label when
 * they do not fit. [live], [sign] and [old] are those of [LiveText]. A new [mono] value fades in, because
 * it can stand on another line than the last one. A number that is measured all the time just changes.
 * [trailing] stands at the end, beside both.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FactLine(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    live: Boolean = true,
    sign: Boolean = false,
    old: Boolean = false,
    trailing: @Composable () -> Unit = {}
) {
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        FlowRow(
            modifier = Modifier.weight(1f).easeHeight(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 16.dp)
            )
            LiveText(value, live, if (mono) MonoMedium else MaterialTheme.typography.labelLarge, sign = sign, key = value.takeIf { mono }, old = old)
        }
        trailing()
    }
}

/** The arrow at the end of a row that opens in place. It points down, and turns over while the row is [open]. */
@Composable
fun FoldArrow(open: Boolean, modifier: Modifier = Modifier) {
    val turn = animateFloatAsState(if (open) 180f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "fold arrow")
    Icon(
        Icons.Outlined.ExpandMore,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.graphicsLayer { rotationZ = turn.value }
    )
}

/** What a tap on such a row does, for TalkBack, which then says "expanded" or "collapsed". */
fun Modifier.foldSemantics(open: Boolean, onOpen: (Boolean) -> Unit): Modifier =
    semantics { if (open) collapse { onOpen(false); true } else expand { onOpen(true); true } }

/**
 * Side margin for screen content. Droidspaces runs on flip phones as narrow as
 * 240px, where 16dp a side plus a group's own padding leaves too little room
 * for a field label, so narrow windows get half.
 */
@Composable
fun screenGutter(): Dp = if (isCompactWidth()) 8.dp else 16.dp

/** Side padding inside a row, and the gap after its icon. */
@Composable
fun rowInset(): Dp = if (isCompactWidth()) 12.dp else 16.dp

/** What is left of [rowInset] beside an icon button: its icon stands 12 inside its 48 touch area. */
@Composable
fun iconButtonInset(): Dp = rowInset() - 12.dp

/** True below the width where two fields or two buttons still fit side by side. */
@Composable
fun isCompactWidth(): Boolean = LocalConfiguration.current.screenWidthDp < 320

/**
 * True on a window too short for full-size bars, a 320px-tall flip phone or a
 * phone in landscape with the keyboard up, where a 64dp top bar and a 100dp
 * action bar would leave the content a sliver.
 */
@Composable
fun isShortHeight(): Boolean = LocalConfiguration.current.screenHeightDp < 480

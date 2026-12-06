package app.aerie.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// The building blocks of Aerie's dialogs and panels (see CONTRIBUTING.md). Use these instead of styling Material
// components one by one, so every dialog looks and behaves the same.

/** A 1dp line across its parent. */
@Composable
fun HorizontalLine(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(AerieColors.divider))
}

/** A 1dp line down its parent. */
@Composable
fun VerticalLine(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxHeight().width(1.dp).background(AerieColors.divider))
}

/** Explanation under or beside a control: muted, smaller. */
@Composable
fun HelpText(text: String, modifier: Modifier = Modifier, color: Color = AerieColors.textMuted) {
    Text(text, modifier, style = AerieType.help, color = color)
}

/** Ordinary text in a dialog. */
@Composable
fun BodyText(text: String, modifier: Modifier = Modifier, color: Color = AerieColors.text) {
    Text(text, modifier, style = AerieType.body, color = color)
}

/** A section's heading with an optional one-line description under it. */
@Composable
fun SectionHeader(title: String, description: String? = null, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
        Text(title, style = AerieType.section, color = AerieColors.text)
        description?.let { HelpText(it) }
    }
}

/** Settings that belong together, on a raised card, with an optional heading. */
@Composable
fun Group(
    modifier: Modifier = Modifier,
    title: String? = null,
    description: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        if (title != null) SectionHeader(title, description)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(Radius.card)
                .background(AerieColors.surfaceRaised)
                .border(1.dp, AerieColors.divider, Radius.card)
                .padding(Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.m),
            content = content,
        )
    }
}

/** A labelled setting: [label] and [description] on the left, its [control] on the right. */
@Composable
fun SettingRow(label: String, description: String? = null, modifier: Modifier = Modifier, control: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
            Text(label, style = AerieType.label, color = AerieColors.text)
            description?.let { HelpText(it) }
        }
        Row(Modifier.widthIn(max = 280.dp), verticalAlignment = Alignment.CenterVertically, content = control)
    }
}

/** A checkbox with its label (and description); the whole row toggles it. */
@Composable
fun CheckRow(checked: Boolean, onChange: (Boolean) -> Unit, label: String, description: String? = null, enabled: Boolean = true, modifier: Modifier = Modifier) {
    ChoiceRow(enabled, { onChange(!checked) }, label, description, modifier) {
        Checkbox(
            checked, { onChange(it) }, Modifier.size(20.dp), enabled = enabled,
            colors = CheckboxDefaults.colors(uncheckedColor = AerieColors.textMuted),
        )
    }
}

/** One choice of several, with its label (and description); the whole row picks it. */
@Composable
fun RadioRow(selected: Boolean, onClick: () -> Unit, label: String, description: String? = null, enabled: Boolean = true, modifier: Modifier = Modifier) {
    ChoiceRow(enabled, onClick, label, description, modifier) {
        RadioButton(selected, onClick, Modifier.size(20.dp), enabled = enabled, colors = RadioButtonDefaults.colors(unselectedColor = AerieColors.textMuted))
    }
}

@Composable
private fun ChoiceRow(enabled: Boolean, onClick: () -> Unit, label: String, description: String?, modifier: Modifier, mark: @Composable () -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(Radius.control)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand).onPrimaryClick(onClick) else Modifier)
            .padding(vertical = Space.xs),
        horizontalArrangement = Arrangement.spacedBy(Space.m),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.padding(top = Space.xxs)) { mark() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
            Text(label, style = AerieType.body, color = if (enabled) AerieColors.text else AerieColors.textFaint)
            description?.let { HelpText(it) }
        }
    }
}

/** What a [Notice] says: always shown with its symbol and words, never by colour alone. */
enum class NoticeKind(val symbol: String) { Info("i"), Success("✓"), Warning("!"), Error("✕"), Progress("…") }

private fun NoticeKind.color(): Color = when (this) {
    NoticeKind.Info, NoticeKind.Progress -> AerieColors.accent
    NoticeKind.Success -> AerieColors.working
    NoticeKind.Warning -> AerieColors.needsInput
    NoticeKind.Error -> AerieColors.error
}

/** A tinted box with a symbol: an outcome, a warning, what is going on. [content] adds more under the text (a list, a field). */
@Composable
fun Notice(
    kind: NoticeKind,
    text: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val color = kind.color()
    Row(
        modifier
            .fillMaxWidth()
            .clip(Radius.card)
            .background(color.copy(alpha = if (AerieColors.palette.dark) 0.10f else 0.08f))
            .border(1.dp, color.copy(alpha = 0.35f), Radius.card)
            .padding(horizontal = Space.m, vertical = Space.s + Space.xxs),
        horizontalArrangement = Arrangement.spacedBy(Space.m),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.padding(top = 1.dp).size(18.dp).clip(Radius.dialog).background(color.copy(alpha = 0.9f)),
            contentAlignment = Alignment.Center,
        ) { Text(kind.symbol, style = AerieType.caption, color = Color.White) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            Text(text, style = AerieType.body, color = AerieColors.text)
            content?.invoke(this)
        }
        if (action != null) Box(Modifier.align(Alignment.CenterVertically)) { action() }
    }
}

private val buttonPadding = PaddingValues(horizontal = Space.l, vertical = 0.dp)
private val buttonHeight = Modifier.heightIn(min = 34.dp)

/** The one main action of a dialog or step. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick, modifier.then(buttonHeight), enabled = enabled, shape = Radius.control, contentPadding = buttonPadding,
        colors = ButtonDefaults.buttonColors(containerColor = AerieColors.accent, contentColor = Color.White),
    ) { Text(text, style = AerieType.label, maxLines = 1) }
}

/** Another action next to the main one. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(
        onClick, modifier.then(buttonHeight), enabled = enabled, shape = Radius.control, contentPadding = buttonPadding,
        border = androidx.compose.foundation.BorderStroke(1.dp, AerieColors.control),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = AerieColors.text),
    ) { Text(text, style = AerieType.label, maxLines = 1) }
}

/** A light action: Cancel, Close, "Add a link". [color] for a destructive one (see [DangerButton] for the filled kind). */
@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = AerieColors.textMuted) {
    TextButton(
        onClick, modifier.then(buttonHeight), enabled = enabled, shape = Radius.control, contentPadding = PaddingValues(horizontal = Space.m),
        colors = ButtonDefaults.textButtonColors(contentColor = color),
    ) { Text(text, style = AerieType.label, maxLines = 1) }
}

/** The main action when it deletes or loses something. */
@Composable
fun DangerButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick, modifier.then(buttonHeight), enabled = enabled, shape = Radius.control, contentPadding = buttonPadding,
        colors = ButtonDefaults.buttonColors(containerColor = AerieColors.error, contentColor = Color.White),
    ) { Text(text, style = AerieType.label, maxLines = 1) }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
/** A small square button with a symbol ([tooltip] says what it does), e.g. a dialog's ✕ or a row's remove. */
@Composable
fun SymbolButton(symbol: String, tooltip: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = AerieColors.textMuted) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    androidx.compose.foundation.TooltipArea(
        tooltip = {
            Text(
                tooltip,
                Modifier.clip(Radius.control).background(AerieColors.surfaceRaised).border(1.dp, AerieColors.divider, Radius.control)
                    .padding(horizontal = Space.s, vertical = Space.xs),
                style = AerieType.help, color = AerieColors.text,
            )
        },
        delayMillis = 500,
    ) {
        Box(
            modifier
                .size(28.dp)
                .clip(Radius.control)
                .background(if (hovered) AerieColors.hover else Color.Transparent)
                .hoverable(hover)
                .pointerHoverIcon(PointerIcon.Hand)
                .onPrimaryClick(onClick),
            contentAlignment = Alignment.Center,
        ) { Text(symbol, style = AerieType.label, color = if (hovered) AerieColors.text else color) }
    }
}

/**
 * A text field in Aerie's style: [label] above the box, [help] (or [error], which marks it) under it. [mono] for
 * commands and paths. Several lines unless [singleLine].
 */
@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    help: String? = null,
    error: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    mono: Boolean = false,
    enabled: Boolean = true,
    password: Boolean = false,
    prefix: String? = null,
    textStyle: TextStyle = if (mono) AerieType.mono.copy(fontSize = AerieType.body.fontSize) else AerieType.body,
    /** For the text box itself (e.g. a focus requester). */
    fieldModifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.xs + Space.xxs)) {
        if (label != null) Text(label, style = AerieType.label, color = if (enabled) AerieColors.text else AerieColors.textFaint)
        CompactTextField(
            value, onChange, fieldModifier.fillMaxWidth(),
            placeholder = placeholder, singleLine = singleLine, minLines = minLines, maxLines = maxLines,
            textStyle = textStyle, enabled = enabled, isError = error != null, password = password, prefix = prefix,
        )
        when {
            error != null -> HelpText(error, color = AerieColors.error)
            help != null -> HelpText(help)
        }
    }
}

/**
 * The text box of a [Field], also usable on its own (e.g. in a table): about 38dp tall for one line, instead of
 * Material's 56dp, with Aerie's border, focus and error colours.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CompactTextField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    textStyle: TextStyle = AerieType.body,
    enabled: Boolean = true,
    isError: Boolean = false,
    password: Boolean = false,
    prefix: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val transformation = if (password) PasswordVisualTransformation() else VisualTransformation.None
    val colors = fieldColors()
    androidx.compose.foundation.text.BasicTextField(
        value, onChange, modifier.heightIn(min = 38.dp),
        enabled = enabled, singleLine = singleLine, minLines = minLines, maxLines = maxLines,
        textStyle = textStyle.copy(color = if (enabled) AerieColors.text else AerieColors.textMuted),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(AerieColors.accent),
        visualTransformation = transformation,
        keyboardOptions = if (password) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
        interactionSource = interaction,
    ) { inner ->
        OutlinedTextFieldDefaults.DecorationBox(
            value = value, innerTextField = inner, enabled = enabled, singleLine = singleLine,
            visualTransformation = transformation, interactionSource = interaction, isError = isError,
            placeholder = placeholder?.let { { Text(it, style = textStyle, color = AerieColors.textFaint, maxLines = if (singleLine) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis) } },
            prefix = prefix?.let { { Text(it, style = textStyle, color = AerieColors.textMuted) } },
            colors = colors,
            contentPadding = PaddingValues(horizontal = Space.m, vertical = Space.s),
            container = {
                OutlinedTextFieldDefaults.Container(
                    enabled = enabled, isError = isError, interactionSource = interaction, colors = colors, shape = Radius.control,
                    focusedBorderThickness = 1.5.dp, unfocusedBorderThickness = 1.dp,
                )
            },
        )
    }
}

/** The colours of Aerie's text fields. */
@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = AerieColors.surfaceSunken,
    unfocusedContainerColor = AerieColors.surfaceSunken,
    disabledContainerColor = AerieColors.surfaceSunken.copy(alpha = 0.5f),
    focusedBorderColor = AerieColors.accent,
    unfocusedBorderColor = AerieColors.control,
    disabledBorderColor = AerieColors.divider,
    cursorColor = AerieColors.accent,
    focusedTextColor = AerieColors.text,
    unfocusedTextColor = AerieColors.text,
)

/** A few short, exclusive options side by side (e.g. "Started by a command" / "Running at a URL"). */
@Composable
fun <T> Segmented(options: List<T>, selected: T, text: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(Radius.control).background(AerieColors.surfaceSunken).border(1.dp, AerieColors.control, Radius.control).padding(Space.xxs),
        horizontalArrangement = Arrangement.spacedBy(Space.xxs),
    ) {
        options.forEach { option ->
            val chosen = option == selected
            Text(
                text(option),
                Modifier
                    .clip(RoundedCorner4)
                    .background(if (chosen) AerieColors.accent else Color.Transparent)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .onPrimaryClick { onSelect(option) }
                    .padding(horizontal = Space.m, vertical = Space.xs + Space.xxs),
                style = AerieType.label,
                color = if (chosen) Color.White else AerieColors.textMuted,
            )
        }
    }
}

private val RoundedCorner4 = androidx.compose.foundation.shape.RoundedCornerShape(4.dp)

/** A row of a list to pick from (presets, servers, a side navigation): highlighted when [selected], tinted on hover. */
@Composable
fun SelectableRow(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(
        modifier
            .fillMaxWidth()
            .clip(Radius.control)
            .background(
                when {
                    selected -> AerieColors.accent.copy(alpha = if (AerieColors.palette.dark) 0.20f else 0.12f)
                    hovered -> AerieColors.hover
                    else -> Color.Transparent
                },
            )
            .hoverable(hover)
            .pointerHoverIcon(PointerIcon.Hand)
            .onPrimaryClick(onClick)
            .padding(horizontal = Space.m, vertical = Space.s),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** One page of a dialog's side navigation. */
data class NavItem(val label: String, val badge: String? = null)

/**
 * A dialog body with a side navigation: [items] on the left (the [selected] one highlighted), the chosen page on the
 * right, scrolling on its own. Pages keep their padding and spacing the same as a plain dialog's body.
 */
@Composable
fun NavLayout(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit, navWidth: Dp = 196.dp, page: @Composable ColumnScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().fillMaxHeight()) {
        Column(
            Modifier
                .width(navWidth)
                .fillMaxHeight()
                .background(if (AerieColors.palette.dark) AerieColors.surfaceSunken else AerieColors.surfaceRaised)
                .padding(Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.xxs),
        ) {
            items.forEachIndexed { i, item ->
                SelectableRow(i == selected, { onSelect(i) }) {
                    Text(item.label, Modifier.weight(1f), style = AerieType.label, color = if (i == selected) AerieColors.text else AerieColors.textMuted)
                    item.badge?.let { Text(it, style = AerieType.caption, color = AerieColors.needsInput) }
                }
            }
        }
        VerticalLine()
        val scroll = remember(selected) { androidx.compose.foundation.ScrollState(0) }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = Space.xl, vertical = Space.l + Space.xs),
                verticalArrangement = Arrangement.spacedBy(Space.l),
                content = page,
            )
            ScrollBar(scroll, Modifier.matchParentSize())
        }
    }
}



/** A key or key combination, drawn as a key cap. */
@Composable
fun KeyCap(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier
            .clip(Radius.control)
            .background(AerieColors.surfaceSunken)
            .border(1.dp, AerieColors.control, Radius.control)
            .padding(horizontal = Space.s, vertical = Space.xxs),
        style = AerieType.mono.copy(fontSize = AerieType.help.fontSize),
        color = AerieColors.text,
    )
}

/** A list of short lines (file names, commits) that scrolls past [maxHeight]. */
@Composable
fun ScrollingLines(lines: List<String>, maxHeight: Dp = 160.dp, mono: Boolean = true) {
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
        Column(Modifier.fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
            lines.forEach { Text(it, style = if (mono) AerieType.mono else AerieType.help, color = AerieColors.textMuted) }
        }
        ScrollBar(scroll, Modifier.matchParentSize())
    }
}

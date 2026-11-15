package app.aerie.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** A field showing [selected] that opens a list of [branches] to pick from. [hint] explains an empty choice. */
@Composable
fun BranchPicker(label: String, branches: List<String>, selected: String?, hint: String, help: String? = null, onSelect: (String) -> Unit) =
    Picker(label, branches, selected, hint, { it }, help = help, onSelect = onSelect)

/**
 * A field showing [selected] (as [text]) that opens a list of [items] to pick from. [hint] explains an empty choice,
 * [help] the choice itself. [label] null: no label (e.g. in a [SettingRow], which has its own).
 */
@Composable
fun <T> Picker(
    label: String?,
    items: List<T>,
    selected: T?,
    hint: String,
    text: (T) -> String,
    modifier: Modifier = Modifier,
    help: String? = null,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.xs + Space.xxs)) {
        if (label != null) Text(label, style = AerieType.label, color = AerieColors.text)
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 38.dp)
                    .clip(Radius.control)
                    .background(AerieColors.surfaceSunken)
                    .border(1.dp, if (open) AerieColors.accent else AerieColors.control, Radius.control)
                    .then(if (items.isNotEmpty()) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                    .onPrimaryClick { if (items.isNotEmpty()) open = true }
                    .padding(horizontal = Space.m, vertical = Space.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    selected?.let(text) ?: hint,
                    Modifier.weight(1f),
                    style = AerieType.body,
                    color = if (selected == null) AerieColors.textFaint else AerieColors.text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (items.isNotEmpty()) Text("▾", style = AerieType.body, color = AerieColors.textMuted)
            }
            DropdownMenu(open, { open = false }, Modifier.heightIn(max = 340.dp)) {
                items.forEach { item ->
                    MenuChoice(text(item), item == selected) { open = false; onSelect(item) }
                }
            }
        }
        help?.let { HelpText(it) }
    }
}

/** A row of a dropdown list: a check mark in front of the chosen one, so it is not shown by colour alone. */
@Composable
fun MenuChoice(text: String, chosen: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (chosen) "✓" else "", Modifier.width(20.dp), style = AerieType.label, color = AerieColors.accent)
                Text(text, style = AerieType.body, color = if (enabled) AerieColors.text else AerieColors.textMuted)
            }
        },
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = 32.dp),
    )
}

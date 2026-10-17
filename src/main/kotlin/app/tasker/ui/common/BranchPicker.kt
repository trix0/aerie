package app.tasker.ui.common

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A field showing [selected] that opens a list of [branches] to pick from. [hint] explains an empty choice. */
@Composable
fun BranchPicker(label: String, branches: List<String>, selected: String?, hint: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, color = TaskerColors.textMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.dp, TaskerColors.workspaceBorder, RoundedCornerShape(4.dp))
                    .onPrimaryClick { if (branches.isNotEmpty()) open = true }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    selected ?: hint,
                    color = if (selected == null) TaskerColors.textMuted else TaskerColors.text,
                    modifier = Modifier.weight(1f),
                )
                if (branches.isNotEmpty()) Text("▾", color = TaskerColors.textMuted)
            }
            DropdownMenu(open, { open = false }, Modifier.heightIn(max = 320.dp)) {
                branches.forEach { branch ->
                    DropdownMenuItem(
                        text = { Text((if (branch == selected) "✓  " else "     ") + branch) },
                        onClick = { open = false; onSelect(branch) },
                    )
                }
            }
        }
    }
}

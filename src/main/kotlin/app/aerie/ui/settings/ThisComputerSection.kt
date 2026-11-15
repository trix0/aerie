package app.aerie.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.app.AerieServices
import app.aerie.workspaces.application.SetUpThisComputer.Finding
import app.aerie.ui.common.AerieColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings › Sync › This computer: what Aerie did at start to make the shared state work here (commands made for this
 * computer's shell, repositories cloned, workspaces made again), and what needs the user (a repository's address,
 * Git Bash). Each item says it with text and a symbol, not colour alone.
 */
@Composable
fun ThisComputerSection(services: AerieServices) {
    val findings by services.setUpThisComputer.findings.collectAsState()
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }

    Text("This computer", color = AerieColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Text(
        "At every start Aerie makes the synced state work here: terminal commands for this computer's shell, missing " +
            "repositories cloned from where they came from, their workspaces made again. Nothing here changes what the other computers need.",
        color = AerieColors.textMuted, fontSize = 12.sp,
    )
    if (findings.isEmpty()) {
        Text("✓ Everything is in place.", color = AerieColors.working, fontSize = 13.sp)
    }
    findings.forEach { finding -> Item(finding, services) }
    OutlinedButton(
        onClick = {
            checking = true
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { services.checkThisComputer() } }
                checking = false
            }
        },
        enabled = !checking,
    ) { Text(if (checking) "Checking…" else "Check again") }
}

@Composable
private fun Item(finding: Finding, services: AerieServices) {
    val scope = rememberCoroutineScope()
    when (finding) {
        is Finding.CommandsAdapted -> Line("✓", AerieColors.working, "Made ${finding.count} terminal command${if (finding.count == 1) "" else "s"} for this computer's shell.")
        is Finding.Cloned -> Line(
            "✓", AerieColors.working,
            "Cloned ${finding.name} into ${finding.path}" +
                if (finding.recreating > 0) " and making its ${finding.recreating} workspace${if (finding.recreating == 1) "" else "s"} again." else ".",
        )
        is Finding.Cloning -> Line("↓", AerieColors.text, "Cloning ${finding.name} from ${finding.url} into ${finding.path}…")
        is Finding.NeedsGitBash -> Line(
            "!", AerieColors.needsInput,
            "${finding.name}'s scripts are written for bash. Install Git for Windows (it brings Git Bash), then Check again.",
        )
        is Finding.CloneFailed -> Box(AerieColors.error) {
            Line("✕", AerieColors.error, "Could not clone ${finding.name} from ${finding.url}: ${finding.reason}")
            AddressField(finding.url, "Try again") { url -> scope.launch(Dispatchers.IO) { services.setUpThisComputer.clone(finding.project, url) } }
        }
        is Finding.NeedsAddress -> Box(AerieColors.needsInput) {
            Line("!", AerieColors.needsInput, "${finding.name} is not on this computer (${finding.path}). Where is its repository?")
            AddressField(finding.suggestion.orEmpty(), "Clone it here") { url -> scope.launch(Dispatchers.IO) { services.setUpThisComputer.clone(finding.project, url) } }
        }
    }
}

@Composable
private fun AddressField(initial: String, action: String, onClone: (String) -> Unit) {
    var url by remember(initial) { mutableStateOf(initial) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            url, { url = it }, Modifier.weight(1f), singleLine = true,
            label = { Text("Repository address") }, placeholder = { Text("https://github.com/you/project.git") },
        )
        Button(onClick = { onClone(url.trim()) }, enabled = url.isNotBlank()) { Text(action) }
    }
}

@Composable
private fun Line(symbol: String, color: Color, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(symbol, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(text, color = AerieColors.text, fontSize = 13.sp)
    }
}

@Composable
private fun Box(edge: Color, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier.fillMaxWidth().background(AerieColors.workspace, shape).border(1.dp, edge.copy(alpha = 0.5f), shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

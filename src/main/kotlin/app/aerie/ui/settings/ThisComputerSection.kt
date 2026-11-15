package app.aerie.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.aerie.app.AerieServices
import app.aerie.ui.common.*
import app.aerie.workspaces.application.SetUpThisComputer.Finding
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

    Group(
        title = "This computer",
        description = "At every start Aerie makes the synced state work here: terminal commands for this computer's shell, missing " +
            "repositories cloned from where they came from, their workspaces made again. Nothing here changes what the other computers need.",
    ) {
        if (findings.isEmpty()) Notice(NoticeKind.Success, "Everything is in place.")
        findings.forEach { finding -> Item(finding, services) }
        SecondaryButton(
            if (checking) "Checking…" else "Check again",
            {
                checking = true
                scope.launch {
                    withContext(Dispatchers.IO) { runCatching { services.checkThisComputer() } }
                    checking = false
                }
            },
            enabled = !checking,
        )
    }
}

@Composable
private fun Item(finding: Finding, services: AerieServices) {
    val scope = rememberCoroutineScope()
    when (finding) {
        is Finding.CommandsAdapted -> Notice(
            NoticeKind.Success, "Made ${finding.count} terminal command${if (finding.count == 1) "" else "s"} for this computer's shell.",
        )
        is Finding.Cloned -> Notice(
            NoticeKind.Success,
            "Cloned ${finding.name} into ${finding.path}" +
                if (finding.recreating > 0) " and making its ${finding.recreating} workspace${if (finding.recreating == 1) "" else "s"} again." else ".",
        )
        is Finding.Cloning -> Notice(NoticeKind.Progress, "Cloning ${finding.name} from ${finding.url} into ${finding.path}…")
        is Finding.NeedsGitBash -> Notice(
            NoticeKind.Warning, "${finding.name}'s scripts are written for bash. Install Git for Windows (it brings Git Bash), then Check again.",
        )
        is Finding.CloneFailed -> Notice(NoticeKind.Error, "Could not clone ${finding.name} from ${finding.url}: ${finding.reason}") {
            AddressField(finding.url, "Try again") { url -> scope.launch(Dispatchers.IO) { services.setUpThisComputer.clone(finding.project, url) } }
        }
        is Finding.NeedsAddress -> Notice(NoticeKind.Warning, "${finding.name} is not on this computer (${finding.path}). Where is its repository?") {
            AddressField(finding.suggestion.orEmpty(), "Clone it here") { url -> scope.launch(Dispatchers.IO) { services.setUpThisComputer.clone(finding.project, url) } }
        }
    }
}

@Composable
private fun AddressField(initial: String, action: String, onClone: (String) -> Unit) {
    var url by remember(initial) { mutableStateOf(initial) }
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.Bottom) {
        Field(url, { url = it }, "Repository address", Modifier.weight(1f), placeholder = "https://github.com/you/project.git", mono = true)
        PrimaryButton(action, { onClone(url.trim()) }, enabled = url.isNotBlank())
    }
}

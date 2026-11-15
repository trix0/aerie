package app.aerie.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.app.AerieServices
import app.aerie.sync.application.RemoteBranches
import app.aerie.sync.application.SyncException
import app.aerie.sync.domain.SyncBranch
import app.aerie.sync.domain.SyncPart
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.primaryModifierLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/**
 * Settings › Sync: the user's own git repository, what to sync (ticked parts), the password, and a restore from a
 * repository onto this computer. The password is used once (to make the key or check it) and never kept.
 */
@Composable
fun SyncSection(services: AerieServices, onPush: () -> Unit, onQuit: () -> Unit) {
    val settings by services.syncStore.settings.collectAsState()
    val pushing by services.pushState.pushing.collectAsState()
    val scope = rememberCoroutineScope()
    var repo by remember { mutableStateOf(settings.repoUrl.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // text, went wrong
    var restoring by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }
    var repeat by remember { mutableStateOf("") }
    var restored by remember { mutableStateOf(services.restorePending) }
    var branch by remember { mutableStateOf(settings.branch.orEmpty()) }
    var remoteBranches by remember { mutableStateOf<RemoteBranches?>(null) }
    var branchMenu by remember { mutableStateOf(false) }
    var loadingBranches by remember { mutableStateOf(false) }
    val sameRepo = repo.trim() == settings.repoUrl.orEmpty()
    val connected = settings.connected && sameRepo

    fun run(what: String, block: () -> String) {
        busy = what
        outcome = null
        scope.launch {
            outcome = try {
                withContext(Dispatchers.IO) { block() } to false
            } catch (e: SyncException) {
                (e.message ?: "Sync failed") to true
            } catch (e: Exception) {
                "Sync failed: ${e.message ?: e.javaClass.simpleName}" to true
            }
            busy = null
        }
    }

    Muted(
        "Push an encrypted copy of Aerie's state to your own private git repository with ${primaryModifierLabel}S, " +
            "and restore it on another computer with the same password. Git uses your usual login for it.",
    )
    OutlinedTextField(
        repo, { repo = it; outcome = null }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Repository") }, placeholder = { Text("https://github.com/you/aerie-state.git") },
    )
    val branchValid = branch.isBlank() || SyncBranch.isValid(branch.trim())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            branch,
            { value ->
                branch = value
                outcome = null // an old error must not look like it belongs to the new branch
                // While connected the branch applies at once; otherwise with Connect or Restore.
                if (connected && (value.isBlank() || SyncBranch.isValid(value.trim()))) services.updateSync.setBranch(value)
            },
            Modifier.weight(1f), singleLine = true,
            label = { Text("Branch") }, placeholder = { Text("The repository's default branch") },
            isError = !branchValid,
            supportingText = if (branchValid) null else ({ Text("Use letters, digits, '.', '_', '-' and '/'.") }),
        )
        Box {
            OutlinedButton(
                onClick = {
                    val url = repo.trim()
                    loadingBranches = true
                    scope.launch {
                        try {
                            remoteBranches = withContext(Dispatchers.IO) { services.listSyncBranches(url) }
                            branchMenu = true
                        } catch (e: SyncException) {
                            outcome = (e.message ?: "Could not list the branches.") to true
                        } finally {
                            loadingBranches = false
                        }
                    }
                },
                enabled = repo.isNotBlank() && !loadingBranches && busy == null,
            ) { Text(if (loadingBranches) "Loading…" else "Branches ▾") }
            DropdownMenu(branchMenu, { branchMenu = false }, Modifier.heightIn(max = 320.dp)) {
                val found = remoteBranches
                fun pick(name: String) {
                    branchMenu = false
                    branch = name
                    if (connected) services.updateSync.setBranch(name)
                }
                DropdownMenuItem(
                    text = { Text((if (branch.isBlank()) "✓  " else "     ") + "Default" + (found?.default?.let { " ($it)" } ?: "")) },
                    onClick = { pick("") },
                )
                found?.names?.forEach { name ->
                    DropdownMenuItem(text = { Text((if (branch.trim() == name) "✓  " else "     ") + name) }, onClick = { pick(name) })
                }
                if (found != null && found.names.isEmpty()) {
                    DropdownMenuItem(text = { Text("     No branches yet: type a name to create one", color = AerieColors.textMuted) }, onClick = {}, enabled = false)
                }
            }
        }
    }

    Text("Sync", color = AerieColors.text, fontSize = 13.sp)
    Column {
        SyncPart.entries.forEach { part ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(part in settings.parts, { on -> services.updateSync.setPart(part, on) })
                Column {
                    Text(part.label, color = AerieColors.text, fontSize = 13.sp)
                    Text(part.detail, color = AerieColors.textMuted, fontSize = 11.sp)
                }
            }
        }
    }

    if (connected) {
        val last = settings.lastPushMillis?.let { "last pushed ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))}" }
            ?: "not pushed yet"
        Text("✓ Connected · $last", color = AerieColors.working, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onPush, enabled = !pushing && settings.parts.isNotEmpty()) {
                Text(if (pushing) "Pushing…" else "Push now  (${primaryModifierLabel}S)")
            }
            OutlinedButton(onClick = { changing = !changing; password = ""; repeat = "" }, enabled = busy == null) { Text("Change password…") }
            TextButton(onClick = { services.updateSync.disconnect(); outcome = null }) { Text("Disconnect") }
        }
        if (changing) {
            OutlinedTextField(
                password, { password = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("New password") }, visualTransformation = PasswordVisualTransformation(),
            )
            OutlinedTextField(
                repeat, { repeat = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("New password again") }, visualTransformation = PasswordVisualTransformation(),
                isError = repeat.isNotEmpty() && repeat != password,
            )
            Muted(
                "The old password is not needed. Aerie pushes at once with the new one; other computers then need the new " +
                    "password to push or restore. Copies already in the repository's history keep the old one.",
            )
            Button(
                onClick = {
                    val chars = password.toCharArray()
                    password = ""
                    repeat = ""
                    run("Pushing with the new password…") {
                        val pushed = services.changeSyncPassword(chars)
                        changing = false
                        "Password changed: ${pushed.files} files pushed with the new one."
                    }
                },
                enabled = busy == null && !pushing && password.isNotEmpty() && password == repeat,
            ) { Text("Change and push") }
        }
    } else {
        OutlinedTextField(
            password, { password = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(),
        )
        Muted(
            "A new repository gets this password. If it already holds a snapshot, use the password it was made with. " +
                "Without the password nobody can read it, you included: there is no way to recover it.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = {
                    val chars = password.toCharArray()
                    password = ""
                    val url = repo.trim()
                    val onBranch = branch
                    run("Connecting…") {
                        services.updateSync.setRepo(url)
                        services.updateSync.setBranch(onBranch)
                        if (services.connectSync(chars)) "Connected. The repository already held a snapshot; the next push replaces it."
                        else "Connected. Push with ${primaryModifierLabel}S."
                    }
                },
                enabled = busy == null && repo.isNotBlank() && password.isNotEmpty() && branchValid,
            ) { Text("Connect") }
            OutlinedButton(onClick = { restoring = !restoring }, enabled = busy == null) { Text("Restore from it…") }
        }
    }

    if (restoring && !connected) {
        Muted(
            "Restoring replaces the parts held in the repository's snapshot on this computer (projects, canvases, scrollback… " +
                "whatever was ticked where it was pushed). Paths under the other computer's home folder are moved to this one's. " +
                "Aerie applies it when it starts next.",
        )
        Button(
            onClick = {
                val chars = password.toCharArray()
                password = ""
                val url = repo.trim()
                val fromBranch = branch
                run("Restoring…") {
                    val manifest = services.restoreState(url, fromBranch, chars)
                    restored = true
                    restoring = false
                    val at = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(manifest.createdAtMillis))
                    "Restored the state pushed from ${manifest.machine} on $at. Quit Aerie and open it again to finish."
                }
            },
            enabled = busy == null && repo.isNotBlank() && password.isNotEmpty() && branchValid,
        ) { Text("Restore with this password") }
    }

    busy?.let { Muted(it) }
    outcome?.let { (text, wrong) -> Text(text, color = if (wrong) AerieColors.error else AerieColors.text, fontSize = 12.sp) }
    if (restored) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("A restore waits for the next start.", color = AerieColors.needsInput, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Button(onClick = onQuit) { Text("Quit Aerie now") }
        }
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, color = AerieColors.textMuted, fontSize = 12.sp)
}

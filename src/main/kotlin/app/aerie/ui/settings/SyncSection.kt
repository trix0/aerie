package app.aerie.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.app.AerieServices
import app.aerie.sync.application.ConversationSync
import app.aerie.sync.application.OpenSyncRepository
import app.aerie.sync.application.RemoteBranches
import app.aerie.sync.application.SyncException
import app.aerie.sync.domain.SyncBranch
import app.aerie.sync.domain.SyncPart
import app.aerie.sync.domain.SyncSettings
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.primaryModifierLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/**
 * Settings › Sync, in steps. 1: the user's own git repository (and branch), Connect. Aerie reaches it and downloads the
 * snapshot it holds, showing where and when it was pushed from (git tells that, no password needed). 2: the password,
 * to restore that snapshot here, or to start syncing this computer to it (an empty branch: a new password). Once
 * connected: push, change the password, disconnect. The password is used once (to make the key or check it), never kept.
 */
@Composable
fun SyncSection(services: AerieServices, onPush: () -> Unit, onQuit: () -> Unit) {
    val settings by services.syncStore.settings.collectAsState()
    val pushing by services.pushState.pushing.collectAsState()
    val scope = rememberCoroutineScope()
    var repo by remember { mutableStateOf(settings.repoUrl.orEmpty()) }
    var branch by remember { mutableStateOf(settings.branch.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // text, went wrong
    var changing by remember { mutableStateOf(false) }
    var restored by remember { mutableStateOf(services.restorePending) }
    /** Step 1 done: the repository was reached and its snapshot (if any) downloaded. */
    var opened by remember { mutableStateOf<OpenSyncRepository.Opened?>(null) }
    var listed by remember { mutableStateOf<RemoteBranches?>(null) }
    var branchMenu by remember { mutableStateOf(false) }
    var loadingBranches by remember { mutableStateOf(false) }
    val connected = settings.connected && repo.trim() == settings.repoUrl.orEmpty()
    val branchValid = branch.isBlank() || SyncBranch.isValid(branch.trim())

    fun run(what: String, block: () -> String?) {
        busy = what
        outcome = null
        scope.launch {
            outcome = try {
                withContext(Dispatchers.IO) { block() }?.let { it to false }
            } catch (e: SyncException) {
                (e.message ?: "Sync failed") to true
            } catch (e: Exception) {
                "Sync failed: ${e.message ?: e.javaClass.simpleName}" to true
            }
            busy = null
        }
    }

    fun pickBranch(name: String) {
        branch = name
        outcome = null
        if (connected) services.updateSync.setBranch(name) else opened = null
    }

    Muted(
        "Push an encrypted copy of Aerie's state to your own private git repository with ${primaryModifierLabel}S, " +
            "and restore it on another computer with the same password. Git uses your usual login for it.",
    )

    // Step 1: where.
    OutlinedTextField(
        repo,
        { repo = it; opened = null; listed = null; outcome = null },
        Modifier.fillMaxWidth(), singleLine = true, enabled = busy == null,
        label = { Text("Repository") }, placeholder = { Text("https://github.com/you/aerie-state.git") },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            branch,
            { value ->
                branch = value
                outcome = null
                // While connected the branch applies at once; before, it is used by the next Connect.
                if (connected) {
                    if (value.isBlank() || SyncBranch.isValid(value.trim())) services.updateSync.setBranch(value)
                } else {
                    opened = null
                }
            },
            Modifier.weight(1f), singleLine = true, enabled = busy == null,
            label = { Text("Branch") }, placeholder = { Text("The repository's default branch") },
            isError = !branchValid,
            supportingText = if (branchValid) null else ({ Text("Use letters, digits, '.', '_', '-' and '/'.") }),
        )
        Box {
            OutlinedButton(
                onClick = {
                    val known = opened?.branches
                    if (known != null) {
                        listed = known
                        branchMenu = true
                        return@OutlinedButton
                    }
                    val url = repo.trim()
                    loadingBranches = true
                    scope.launch {
                        try {
                            listed = withContext(Dispatchers.IO) { services.listSyncBranches(url) }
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
                val found = listed
                DropdownMenuItem(
                    text = { Text((if (branch.isBlank()) "✓  " else "     ") + "Default" + (found?.default?.let { " ($it)" } ?: "")) },
                    onClick = { branchMenu = false; pickBranch("") },
                )
                found?.names?.forEach { name ->
                    DropdownMenuItem(
                        text = { Text((if (branch.trim() == name) "✓  " else "     ") + name) },
                        onClick = { branchMenu = false; pickBranch(name) },
                    )
                }
                if (found != null && found.names.isEmpty()) {
                    DropdownMenuItem(text = { Text("     No branches yet: type a name to create one", color = AerieColors.textMuted) }, onClick = {}, enabled = false)
                }
            }
        }
    }

    val step = opened
    when {
        connected -> ConnectedView(
            settings, services, pushing, busy, changing, password, repeat,
            onPush = onPush,
            onChanging = { changing = !changing; password = ""; repeat = "" },
            onPassword = { password = it }, onRepeat = { repeat = it },
            onChangePassword = {
                val chars = password.toCharArray()
                password = ""
                repeat = ""
                run("Pushing with the new password…") {
                    val pushed = services.changeSyncPassword(chars)
                    changing = false
                    "Password changed: ${pushed.files} files pushed with the new one."
                }
            },
            onDisconnect = { services.updateSync.disconnect(); opened = null; outcome = null },
        )

        step == null -> {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        val url = repo.trim()
                        val onBranch = branch
                        run("Connecting to the repository and downloading its snapshot…") {
                            val found = services.openSyncRepository(url, onBranch)
                            opened = found
                            null
                        }
                    },
                    enabled = busy == null && repo.isNotBlank() && branchValid,
                ) { Text("Connect") }
                Muted("Aerie checks that git can reach it and downloads the snapshot it holds. The password comes next.")
            }
        }

        else -> Step(done = true) {
            Text("✓ Connected to ${shortUrl(step.url)}", color = AerieColors.working, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Muted(
                when {
                    step.branch == null -> "The repository is empty: the first push creates its first branch."
                    step.branch in step.branches.names -> "Branch ${step.branch}" + if (step.chosenBranch == null) " (its default)" else ""
                    else -> "Branch ${step.branch} does not exist yet: the first push creates it."
                },
            )
            val snapshot = step.snapshot
            if (snapshot != null) {
                Text(
                    "↓ Snapshot downloaded: " + listOfNotNull(
                        snapshot.machine?.let { "pushed from $it" },
                        snapshot.pushedAtMillis?.let { "on " + formatDate(it) },
                        formatSize(snapshot.sealed.size),
                    ).joinToString(" · "),
                    color = AerieColors.text, fontSize = 13.sp,
                )
                Muted("It is encrypted: enter the password it was pushed with to restore it on this computer.")
                PasswordField(password, "Password") { password = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = {
                            val chars = password.toCharArray()
                            password = ""
                            run("Restoring…") {
                                val manifest = services.restoreState(step.url, step.chosenBranch, chars, snapshot)
                                restored = true
                                opened = null
                                "Restored the state pushed from ${manifest.machine} on ${formatDate(manifest.createdAtMillis)}. " +
                                    "Quit Aerie and open it again to finish."
                            }
                        },
                        enabled = busy == null && password.isNotEmpty(),
                    ) { Text("Restore it here") }
                    OutlinedButton(
                        onClick = {
                            val chars = password.toCharArray()
                            password = ""
                            run("Checking the password…") {
                                services.updateSync.setRepo(step.url)
                                services.updateSync.setBranch(step.chosenBranch)
                                services.connectSync(chars)
                                "Connected, keeping this computer's state. The next push (${primaryModifierLabel}S) replaces the snapshot."
                            }
                        },
                        enabled = busy == null && password.isNotEmpty(),
                    ) { Text("Keep this computer's state") }
                }
                Muted(
                    "Restoring replaces the parts held in the snapshot on this computer (projects, canvases, scrollback… " +
                        "whatever was ticked where it was pushed). Paths under the other computer's home folder are moved to " +
                        "this one's. Aerie applies it when it starts next.",
                )
            } else {
                Text("Nothing was pushed here yet.", color = AerieColors.text, fontSize = 13.sp)
                Muted(
                    "Choose a password to start syncing this computer to it. Without the password nobody can read the " +
                        "snapshot, you included: there is no way to recover it.",
                )
                Parts(settings, services)
                PasswordField(password, "New password") { password = it }
                PasswordField(repeat, "New password again", isError = repeat.isNotEmpty() && repeat != password) { repeat = it }
                Button(
                    onClick = {
                        val chars = password.toCharArray()
                        password = ""
                        repeat = ""
                        run("Connecting…") {
                            services.updateSync.setRepo(step.url)
                            services.updateSync.setBranch(step.chosenBranch)
                            services.connectSync(chars)
                            "Connected. Push with ${primaryModifierLabel}S."
                        }
                    },
                    enabled = busy == null && password.isNotEmpty() && password == repeat,
                ) { Text("Start syncing") }
            }
            TextButton(onClick = { opened = null; password = ""; repeat = ""; outcome = null }, enabled = busy == null) {
                Text("Use another repository")
            }
        }
    }

    busy?.let { Muted(it) }
    outcome?.let { (text, wrong) -> Text(text, color = if (wrong) AerieColors.error else AerieColors.text, fontSize = 12.sp) }
    if (restored) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("A restore waits for the next start.", color = AerieColors.needsInput, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Button(onClick = onQuit) { Text("Quit Aerie now") }
        }
    }

    ThisComputerSection(services)
}

@Composable
private fun ConnectedView(
    settings: SyncSettings,
    services: AerieServices,
    pushing: Boolean,
    busy: String?,
    changing: Boolean,
    password: String,
    repeat: String,
    onPush: () -> Unit,
    onChanging: () -> Unit,
    onPassword: (String) -> Unit,
    onRepeat: (String) -> Unit,
    onChangePassword: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Parts(settings, services)
    val last = settings.lastPushMillis?.let { "last pushed ${formatDate(it)}" } ?: "not pushed yet"
    Text(
        "✓ Connected" + (settings.branch?.let { " · branch $it" } ?: "") + " · $last",
        color = AerieColors.working, fontSize = 13.sp,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = onPush, enabled = !pushing && settings.parts.isNotEmpty()) {
            Text(if (pushing) "Pushing…" else "Push now  (${primaryModifierLabel}S)")
        }
        OutlinedButton(onClick = onChanging, enabled = busy == null) { Text("Change password…") }
        TextButton(onClick = onDisconnect) { Text("Disconnect") }
    }
    if (changing) {
        PasswordField(password, "New password", onChange = onPassword)
        PasswordField(repeat, "New password again", isError = repeat.isNotEmpty() && repeat != password, onChange = onRepeat)
        Muted(
            "The old password is not needed. Aerie pushes at once with the new one; other computers then need the new " +
                "password to push or restore. Copies already in the repository's history keep the old one.",
        )
        Button(onClick = onChangePassword, enabled = busy == null && !pushing && password.isNotEmpty() && password == repeat) {
            Text("Change and push")
        }
    }
}

/** The ticked parts of Aerie's state that are pushed. */
@Composable
private fun Parts(settings: SyncSettings, services: AerieServices) {
    Text("Sync", color = AerieColors.text, fontSize = 13.sp)
    Column {
        SyncPart.entries.forEach { part ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(part in settings.parts, { on -> services.updateSync.setPart(part, on) })
                Column {
                    Text(part.label, color = AerieColors.text, fontSize = 13.sp)
                    Text(part.detail, color = AerieColors.textMuted, fontSize = 11.sp)
                    if (part == SyncPart.Conversations) ConversationsFound(services)
                }
            }
        }
    }
}

/** How many of the workspaces' Claude conversations are on this computer, and their size (read off the UI thread). */
@Composable
private fun ConversationsFound(services: AerieServices) {
    val found by produceState<ConversationSync.Found?>(null) {
        value = withContext(Dispatchers.IO) { runCatching { services.conversationSync.found() }.getOrNull() }
    }
    val text = when (val f = found) {
        null -> "Looking for them…"
        else -> if (f.count == 0) {
            "None of your workspaces has a Claude conversation on this computer yet."
        } else {
            "${f.count} on this computer, ${formatSize(f.bytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())} " +
                "(about a quarter of that once compressed). The first push sends them whole, later ones only what was added."
        }
    }
    Text(text, color = AerieColors.textMuted, fontSize = 11.sp)
}

/** A framed step of the flow; [done] tints its edge green. */
@Composable
private fun Step(done: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .background(AerieColors.workspace, shape)
            .border(1.dp, if (done) AerieColors.working.copy(alpha = 0.5f) else AerieColors.workspaceBorder, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
private fun PasswordField(value: String, label: String, isError: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(label) }, visualTransformation = PasswordVisualTransformation(), isError = isError,
    )
}

@Composable
private fun Muted(text: String) {
    Text(text, color = AerieColors.textMuted, fontSize = 12.sp)
}

private fun formatDate(millis: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

private fun formatSize(bytes: Int): String = when {
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes bytes"
}

/** "https://github.com/me/state.git" → "github.com/me/state". */
private fun shortUrl(url: String): String =
    url.removePrefix("https://").removePrefix("http://").removePrefix("ssh://").removePrefix("git@").removeSuffix(".git").replaceFirst(':', '/')

package app.aerie.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.unit.dp
import app.aerie.app.AerieServices
import app.aerie.sync.application.ConversationSync
import app.aerie.sync.application.OpenSyncRepository
import app.aerie.sync.application.RemoteBranches
import app.aerie.sync.application.SyncException
import app.aerie.sync.domain.SyncBranch
import app.aerie.sync.domain.SyncPart
import app.aerie.sync.domain.SyncSettings
import app.aerie.ui.common.*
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

    HelpText("Push with ${primaryModifierLabel}S; restore on another computer with the same password. Git uses your usual login.")

    // Step 1: where.
    Group(title = "Repository", description = "A private git repository of your own, e.g. an empty one on GitHub.") {
        Field(
            repo, { repo = it; opened = null; listed = null; outcome = null }, "Address",
            placeholder = "https://github.com/you/aerie-state.git", enabled = busy == null, mono = true,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.Bottom) {
            Field(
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
                "Branch", Modifier.weight(1f),
                placeholder = "The repository's default branch", enabled = busy == null,
                error = if (branchValid) null else "Use letters, digits, '.', '_', '-' and '/'.",
            )
            Box(Modifier.padding(bottom = if (branchValid) 2.dp else 23.dp)) {
                SecondaryButton(
                    if (loadingBranches) "Loading…" else "Branches ▾",
                    {
                        val known = opened?.branches
                        if (known != null) {
                            listed = known
                            branchMenu = true
                        } else {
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
                        }
                    },
                    enabled = repo.isNotBlank() && !loadingBranches && busy == null,
                )
                DropdownMenu(branchMenu, { branchMenu = false }, Modifier.heightIn(max = 320.dp)) {
                    val found = listed
                    MenuChoice("Default" + (found?.default?.let { " ($it)" } ?: ""), branch.isBlank()) { branchMenu = false; pickBranch("") }
                    found?.names?.forEach { name -> MenuChoice(name, branch.trim() == name) { branchMenu = false; pickBranch(name) } }
                    if (found != null && found.names.isEmpty()) MenuChoice("No branches yet: type a name to create one", false, enabled = false) {}
                }
            }
        }
        if (!connected && opened == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton(
                    "Connect",
                    {
                        val url = repo.trim()
                        val onBranch = branch
                        run("Connecting to the repository and downloading its snapshot…") {
                            val found = services.openSyncRepository(url, onBranch)
                            opened = found
                            null
                        }
                    },
                    enabled = busy == null && repo.isNotBlank() && branchValid,
                )
                HelpText("Aerie checks that git can reach it and downloads what it holds. The password comes next.", Modifier.weight(1f))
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

        step != null -> {
            val branchText = when {
                step.branch == null -> "The repository is empty: the first push creates its first branch."
                step.branch in step.branches.names -> "Branch ${step.branch}" + if (step.chosenBranch == null) " (its default)." else "."
                else -> "Branch ${step.branch} does not exist yet: the first push creates it."
            }
            Notice(NoticeKind.Success, "Reached ${shortUrl(step.url)}. $branchText")
            val snapshot = step.snapshot
            if (snapshot != null) {
                Group(
                    title = "Restore what is there?",
                    description = "Snapshot " + listOfNotNull(
                        snapshot.machine?.let { "pushed from $it" },
                        snapshot.pushedAtMillis?.let { "on " + formatDate(it) },
                        formatSize(snapshot.sealed.size),
                    ).joinToString(" · ") + ". Enter the password it was pushed with.",
                ) {
                    Field(password, { password = it }, "Password", password = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
                        PrimaryButton(
                            "Restore it here",
                            {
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
                        )
                        SecondaryButton(
                            "Keep this computer's state",
                            {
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
                        )
                    }
                    HelpText(
                        "Restoring replaces the parts held in the snapshot (projects, canvases, scrollback… whatever was ticked " +
                            "where it was pushed). Paths under the other computer's home folder move to this one's. Aerie applies " +
                            "it when it starts next.",
                    )
                }
            } else {
                Group(
                    title = "Start syncing this computer",
                    description = "Nothing was pushed here yet. Choose a password: without it nobody can read the snapshot, you included, and it cannot be recovered.",
                ) {
                    Field(password, { password = it }, "New password", password = true)
                    Field(
                        repeat, { repeat = it }, "New password again", password = true,
                        error = if (repeat.isNotEmpty() && repeat != password) "The two passwords differ." else null,
                    )
                    PrimaryButton(
                        "Start syncing",
                        {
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
                    )
                }
                Parts(settings, services)
            }
            QuietButton("Use another repository", { opened = null; password = ""; repeat = ""; outcome = null }, enabled = busy == null)
        }
    }

    busy?.let { Notice(NoticeKind.Progress, it) }
    outcome?.let { (text, wrong) -> Notice(if (wrong) NoticeKind.Error else NoticeKind.Success, text) }
    if (restored) {
        Notice(NoticeKind.Warning, "A restore waits for the next start.", action = { PrimaryButton("Quit Aerie now", onQuit) })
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
    val last = settings.lastPushMillis?.let { "last pushed ${formatDate(it)}" } ?: "not pushed yet"
    Group(title = "Status") {
        Notice(NoticeKind.Success, "Connected" + (settings.branch?.let { " · branch $it" } ?: "") + " · $last")
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton(if (pushing) "Pushing…" else "Push now  (${primaryModifierLabel}S)", onPush, enabled = !pushing && settings.parts.isNotEmpty())
            SecondaryButton(if (changing) "Keep the password" else "Change password…", onChanging, enabled = busy == null)
            Spacer(Modifier.weight(1f))
            QuietButton("Disconnect", onDisconnect, color = AerieColors.error)
        }
        if (changing) {
            HorizontalLine()
            Field(password, onPassword, "New password", password = true)
            Field(
                repeat, onRepeat, "New password again", password = true,
                error = if (repeat.isNotEmpty() && repeat != password) "The two passwords differ." else null,
            )
            HelpText(
                "The old password is not needed. Aerie pushes at once with the new one; other computers then need the new " +
                    "password to push or restore. Copies already in the repository's history keep the old one.",
            )
            PrimaryButton("Change and push", onChangePassword, enabled = busy == null && !pushing && password.isNotEmpty() && password == repeat)
        }
    }
    Parts(settings, services)
}

/** The ticked parts of Aerie's state that are pushed. */
@Composable
private fun Parts(settings: SyncSettings, services: AerieServices) {
    Group(title = "What to sync", description = "Only ticked parts are pushed; a restore replaces just those on the other computer.") {
        SyncPart.entries.forEach { part ->
            CheckRow(part in settings.parts, { on -> services.updateSync.setPart(part, on) }, part.label, part.detail)
            if (part == SyncPart.Conversations) Row(Modifier.padding(start = 32.dp)) { ConversationsFound(services) }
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
    HelpText(text, color = AerieColors.accent)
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

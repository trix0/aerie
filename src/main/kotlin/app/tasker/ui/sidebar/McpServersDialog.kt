package app.tasker.ui.sidebar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.projects.domain.McpServer
import app.tasker.projects.domain.Project
import app.tasker.ui.common.DialogFrame
import app.tasker.ui.common.KeyValueLines
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.common.onPrimaryClick

/**
 * A project's MCP servers: a list on top, the picked one's fields below. Agents started in the project with a preset
 * that takes MCP servers (Claude Code) get them; changes reach agents started or restarted afterwards. Enter does not
 * save here, so the multi-line fields take lines.
 */
@Composable
fun McpServersDialog(
    project: Project,
    /** Adds [server], or replaces the one named `replacing`. Returns why not, or null when saved. */
    onSave: (server: McpServer, replacing: String?) -> String?,
    onRemove: (name: String) -> Unit,
    onShareTasker: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    var selected by remember { mutableStateOf(project.mcpServers.firstOrNull()?.name) }
    val server = selected?.let(project::mcpServer)

    DialogFrame("MCP servers for “${project.name}”", onClose, width = 580.dp) {
        Text(
            "Agents started here get these servers if their preset takes them (Claude Code does). " +
                "Running agents keep what they had until restarted.",
            color = TaskerColors.textMuted, fontSize = 12.sp,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(project.shareTasker, onShareTasker)
            Text("Also give them Tasker's own tools (read terminals, edit notes, …)", color = TaskerColors.text, fontSize = 13.sp)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(TaskerColors.board)) {
            project.mcpServers.forEach { s -> ServerRow(s, s.name == selected) { selected = s.name } }
            ServerRow(null, server == null) { selected = null }
        }
        // Keyed by the server so switching rows starts the fields over.
        key(server) {
            ServerForm(
                server = server,
                onSave = { draft ->
                    onSave(draft, server?.name).also { problem -> if (problem == null) selected = draft.name.trim() }
                },
                onRemove = { name -> onRemove(name); selected = null },
                onClose = onClose,
            )
        }
    }
}

@Composable
private fun ServerRow(server: McpServer?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) TaskerColors.accent.copy(alpha = 0.18f) else TaskerColors.board)
            .onPrimaryClick(onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (server == null) {
            Text("+ New server", color = TaskerColors.accent, fontSize = 13.sp)
        } else {
            Text(server.name, color = TaskerColors.text, fontSize = 13.sp, modifier = Modifier.width(140.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when (server) {
                    is McpServer.Stdio -> (listOf(server.command) + server.args).joinToString(" ")
                    is McpServer.Http -> server.url
                },
                color = TaskerColors.textMuted, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(if (server is McpServer.Http) "HTTP" else "command", color = TaskerColors.textMuted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ServerForm(server: McpServer?, onSave: (McpServer) -> String?, onRemove: (String) -> Unit, onClose: () -> Unit) {
    val stdio = server as? McpServer.Stdio
    val http = server as? McpServer.Http
    var isHttp by remember { mutableStateOf(http != null) }
    var name by remember { mutableStateOf(server?.name.orEmpty()) }
    var command by remember { mutableStateOf(stdio?.command.orEmpty()) }
    var args by remember { mutableStateOf(stdio?.args.orEmpty().joinToString("\n")) }
    var env by remember { mutableStateOf(KeyValueLines.format(stdio?.environment.orEmpty())) }
    var url by remember { mutableStateOf(http?.url.orEmpty()) }
    var headers by remember { mutableStateOf(KeyValueLines.format(http?.headers.orEmpty(), ": ")) }
    var problem by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KindChoice("Started by a command", !isHttp) { isHttp = false }
        KindChoice("Running at a URL", isHttp) { isHttp = true }
    }
    OutlinedTextField(
        name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true,
        supportingText = { Text("Letters, digits, - and _; agents see the tools under this name.") },
    )
    if (isHttp) {
        OutlinedTextField(
            url, { url = it }, Modifier.fillMaxWidth(), label = { Text("URL") }, singleLine = true,
            placeholder = { Text("https://example.com/mcp", color = TaskerColors.textMuted) },
        )
        OutlinedTextField(
            headers, { headers = it }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 4,
            label = { Text("Headers (one Name: value per line)") },
            placeholder = { Text("Authorization: Bearer …", color = TaskerColors.textMuted) },
        )
    } else {
        OutlinedTextField(
            command, { command = it }, Modifier.fillMaxWidth(), label = { Text("Command") }, singleLine = true,
            placeholder = { Text("e.g. npx", color = TaskerColors.textMuted) },
        )
        OutlinedTextField(
            args, { args = it }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 5,
            label = { Text("Arguments (one per line)") },
        )
        OutlinedTextField(
            env, { env = it }, Modifier.fillMaxWidth(), minLines = 1, maxLines = 4,
            label = { Text("Environment (one NAME=value per line)") },
        )
    }
    problem?.let { Text(it, color = TaskerColors.error, fontSize = 12.sp) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        if (server != null) {
            TextButton(onClick = { if (confirmRemove) onRemove(server.name) else confirmRemove = true }) {
                Text(if (confirmRemove) "Click again to remove" else "Remove", color = TaskerColors.error)
            }
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onClose) { Text("Close") }
        Spacer(Modifier.width(8.dp))
        Button(onClick = {
            val draft = if (isHttp) {
                McpServer.Http(name, url, KeyValueLines.parse(headers, ':'))
            } else {
                McpServer.Stdio(name, command, args.lines(), KeyValueLines.parse(env))
            }
            problem = onSave(draft)
        }) { Text(if (server == null) "Add" else "Save") }
    }
}

@Composable
private fun KindChoice(label: String, chosen: Boolean, onClick: () -> Unit) {
    Text(
        label,
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (chosen) TaskerColors.accent.copy(alpha = 0.25f) else TaskerColors.board)
            .onPrimaryClick(onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        color = if (chosen) TaskerColors.text else TaskerColors.textMuted,
        fontSize = 13.sp,
    )
}

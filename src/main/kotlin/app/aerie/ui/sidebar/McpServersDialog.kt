package app.aerie.ui.sidebar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.aerie.projects.domain.McpServer
import app.aerie.projects.domain.Project
import app.aerie.ui.common.*

/**
 * A project's MCP servers: the list on the left, the picked one's fields on the right. Agents started in the project
 * with a preset that takes MCP servers (Claude Code) get them; changes reach agents started or restarted afterwards.
 * Enter does not save here, so the multi-line fields take lines.
 */
@Composable
fun McpServersDialog(
    project: Project,
    /** Adds [server], or replaces the one named `replacing`. Returns why not, or null when saved. */
    onSave: (server: McpServer, replacing: String?) -> String?,
    onRemove: (name: String) -> Unit,
    onShareAerie: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    var selected by remember { mutableStateOf(project.mcpServers.firstOrNull()?.name) }
    val server = selected?.let(project::mcpServer)
    // Keyed by the server so switching rows starts the fields over.
    val form = remember(server) { ServerForm(server) }

    DialogFrame(
        "MCP servers", onClose, width = 860.dp, height = 600.dp, bodyPadding = PaddingValues(0.dp),
        subtitle = "For agents started in “${project.name}” whose preset takes them (Claude Code does). Running agents keep what they had until restarted.",
        footer = {
            if (server != null) {
                QuietButton(if (form.confirmRemove) "Click again to remove" else "Remove server", {
                    if (form.confirmRemove) { onRemove(server.name); selected = null } else form.confirmRemove = true
                }, color = AerieColors.error)
            }
            Spacer(Modifier.weight(1f))
            QuietButton("Close", onClose)
            PrimaryButton(if (server == null) "Add server" else "Save", {
                val draft = form.draft()
                form.problem = onSave(draft, server?.name)
                if (form.problem == null) selected = draft.name.trim()
            })
        },
    ) {
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            Column(
                Modifier.width(260.dp).fillMaxHeight().background(if (AerieColors.palette.dark) AerieColors.surfaceSunken else AerieColors.surfaceRaised)
                    .verticalScroll(rememberScrollState()).padding(Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.xxs),
            ) {
                project.mcpServers.forEach { s ->
                    SelectableRow(s.name == selected, { selected = s.name }) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                            Text(s.name, style = AerieType.label, color = AerieColors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                when (s) {
                                    is McpServer.Stdio -> (listOf(s.command) + s.args).joinToString(" ")
                                    is McpServer.Http -> s.url
                                },
                                style = AerieType.mono, color = AerieColors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(if (s is McpServer.Http) "URL" else "command", style = AerieType.caption, color = AerieColors.textMuted)
                    }
                }
                SelectableRow(server == null, { selected = null }) {
                    Text("+ New server", style = AerieType.label, color = AerieColors.accent)
                }
                if (project.mcpServers.isEmpty()) {
                    HelpText("No servers yet. Add one, e.g. a database or issue tracker your agents should reach.", Modifier.padding(Space.s))
                }
            }
            VerticalLine()
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = Space.xl, vertical = Space.l),
                verticalArrangement = Arrangement.spacedBy(Space.l),
            ) {
                Group {
                    CheckRow(
                        project.shareAerie, onShareAerie, "Also give them Aerie's own tools",
                        "Read terminals, edit notes, start workspaces… Applies to every agent of this project.",
                    )
                }
                SectionHeader(server?.name ?: "New server")
                Segmented(listOf(false, true), form.isHttp, { if (it) "Running at a URL" else "Started by a command" }, { form.isHttp = it })
                Field(form.name, { form.name = it }, "Name", help = "Letters, digits, - and _; agents see the tools under this name.")
                if (form.isHttp) {
                    Field(form.url, { form.url = it }, "URL", placeholder = "https://example.com/mcp", mono = true)
                    Field(
                        form.headers, { form.headers = it }, "Headers", singleLine = false, minLines = 2, maxLines = 4, mono = true,
                        placeholder = "Authorization: Bearer …", help = "One Name: value per line.",
                    )
                } else {
                    Field(form.command, { form.command = it }, "Command", placeholder = "e.g. npx", mono = true)
                    Field(form.args, { form.args = it }, "Arguments", singleLine = false, minLines = 2, maxLines = 5, mono = true, help = "One per line.")
                    Field(
                        form.env, { form.env = it }, "Environment", singleLine = false, minLines = 1, maxLines = 4, mono = true,
                        placeholder = "NAME=value", help = "One NAME=value per line.",
                    )
                }
                form.problem?.let { Notice(NoticeKind.Error, it) }
            }
        }
    }
}

/** The fields of the server being edited. */
private class ServerForm(server: McpServer?) {
    private val stdio = server as? McpServer.Stdio
    private val http = server as? McpServer.Http
    var isHttp by mutableStateOf(http != null)
    var name by mutableStateOf(server?.name.orEmpty())
    var command by mutableStateOf(stdio?.command.orEmpty())
    var args by mutableStateOf(stdio?.args.orEmpty().joinToString("\n"))
    var env by mutableStateOf(KeyValueLines.format(stdio?.environment.orEmpty()))
    var url by mutableStateOf(http?.url.orEmpty())
    var headers by mutableStateOf(KeyValueLines.format(http?.headers.orEmpty(), ": "))
    var problem by mutableStateOf<String?>(null)
    var confirmRemove by mutableStateOf(false)

    fun draft(): McpServer =
        if (isHttp) McpServer.Http(name, url, KeyValueLines.parse(headers, ':'))
        else McpServer.Stdio(name, command, args.lines(), KeyValueLines.parse(env))
}

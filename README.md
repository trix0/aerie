<p align="center">
  <img src="src/main/resources/icons/aerie.png" width="96" alt="Aerie logo">
</p>

<h1 align="center">Aerie</h1>

<p align="center">
  <b>Run many coding agents at once, and see them all.</b><br>
  Real terminals on an infinite canvas, grouped into boards, each on its own git branch,<br>
  with a live preview and a status you can read at a glance.
</p>

<p align="center">
  Windows · macOS · Open source (Apache-2.0)
</p>

![Aerie: boards of Claude Code workspaces, each showing its live terminal and status](.github/screenshots/canvas.png)

Aerie is a desktop app for working with several agents at the same time, such as Claude Code, Codex or any program
that runs in a terminal. Each task gets a **workspace**: a real terminal on its own git branch and worktree, so agents
never edit the same files. You arrange workspaces on a zoomable canvas in boards you name yourself, such as *Running*,
*Questions* and *Review*. Every card shows its terminal live, and Aerie tells you when one of them needs you.

## What it does

### See every agent at once, and know which one needs you

![A workspace waiting for an answer, one done and ready for review, and a note that follows them](.github/screenshots/boards.png)

- **Live previews.** Each card shows its terminal as it runs, with a status in words and colour: *Working*,
  *Needs input*, *Idle*, *Exited* or *Error*.
- **Notifications.** When an agent asks a question, its card and board turn amber, the sidebar counts it and the
  system shows a notification. **Ctrl/⌘+J** jumps to the next terminal that needs you, in any project.
- **Boards that sort themselves.** A board can collect the workspaces that need input, have finished or have
  stopped, such as a *Questions* column, and send them back to their own board once that's over.
- **Notes linked to the work.** Checklist items link to workspaces, show their live status and can tick themselves
  when the work is done.

### One task, one branch, one terminal

![New workspace: choose the agent, the task and the branch](.github/screenshots/new-workspace.png)

- Aerie creates a **branch and worktree** for each workspace from the base branch you choose, or uses a checkout you
  already have. Before it closes a workspace, Aerie lists any uncommitted files and unmerged commits.
- **Agent presets** start Claude Code, Codex, a plain shell or your own command, with arguments and environment
  variables. The task can be passed to the agent, so it starts working right away.
- Projects can share **MCP servers** with every agent started in them, run setup scripts for new workspaces and copy
  files such as `.env` into each worktree.
- When you restart Aerie, every terminal comes back, and Claude workspaces resume their conversation.

### A master agent that runs the canvas for you

![The master terminal, docked at the side, creating workspaces and keeping the note up to date](.github/screenshots/master.png)

Every project has a **master terminal**, a Claude Code docked at the side (**Ctrl/⌘+Shift+M**). It can use Aerie
itself: it creates workspaces, waits for them, reads their output, answers or moves them, keeps notes up to date and
cleans up finished branches. Ask it something like *"split the release checklist into workspaces and tell me when one
needs me"*.

Aerie runs a local **MCP server** with 94 tools, so any Claude Code can do everything you can do in the app (see
[Let Claude drive Aerie](#let-claude-drive-aerie)).

### Task boards

![A task board with numbered tasks, their live workspace status and closing notes](.github/screenshots/task-board.png)

A **task board** keeps numbered tasks (T-1, T-2, …) with notes, briefs and closing notes. **Open** on a task starts a
workspace for it, or brings back the one already working on it. Drag tasks to reorder them.

### Read what an agent did without scrolling the terminal

![Summary: the conversation, a short summary and an outline of each prompt](.github/screenshots/summary.png)

**Ctrl/⌘+Shift+Y** shows a Claude conversation as a readable transcript, with a short summary and an outline of what
happened after each prompt: files changed, commands run, failures and questions. Click a point in the outline to jump
to it. **Ctrl/⌘+Shift+F** searches the conversations of every workspace.

### And more

- **Pop-out windows.** Open a terminal or a whole project in its own window, for example on a second monitor.
- **A proper terminal.** Scrollback, selection and copy, clickable links, mouse support for programs like vim and
  htop, wide characters, and Shift+Enter for new lines in Claude Code.
- **Sync between computers.** Push an encrypted snapshot of your setup to a git repository you own (**Ctrl/⌘+S**)
  and restore it on another Mac or PC. Claude conversations can be synced too if you turn that on.
- **Share a setup with a colleague.** Export presets, MCP servers, project scripts and settings to one
  `.aerie-setup` file. Secrets are left out, and your colleague chooses what to import.
- **Your look.** Dark and light themes, terminal colours and fonts, interface size, and canvas backgrounds.
- **Keep working with the lid closed.** A toggle keeps a laptop awake while agents run.

## Install

Installers for Windows (`.msi`) and macOS (`.dmg`) are on the [Releases](../../releases) page. They are not signed
yet, so Windows SmartScreen and macOS Gatekeeper will ask you to confirm the first start.

**Build from source.** You need a JDK 17–24 to start Gradle. The build uses JetBrains Runtime 21 and downloads it if
it's missing.

```bash
./gradlew run          # macOS
gradlew.bat run        # Windows
./gradlew packageDmg   # or packageMsi on Windows
```

On Windows, one command installs JetBrains Runtime 21, builds Aerie and starts it:
`powershell -ExecutionPolicy Bypass -File .\install-aerie.ps1`

Requirements: macOS 12+ or Windows 10 1809+/11, and `git`. Agents such as
[Claude Code](https://docs.anthropic.com/en/docs/claude-code) must be installed separately.

## Get started

1. **Add a project:** pick a folder with a git repository. Aerie reads its base branch.
2. **Make a board:** right-click the canvas › **New board here**, and give it a name such as *Running*.
3. **Start a workspace:** use the terminal button in the board's header. Choose an agent, write the task and create
   it. The agent starts on its own branch.
4. **Keep an eye on it:** click a card to open its terminal large, and press **Ctrl/⌘+Enter** to go back. When a
   card turns amber, it's waiting for you.
5. **Hand over the busywork:** press **Ctrl/⌘+Shift+M** and ask the master terminal to plan and start the work.

Press **F1** in Aerie for every keyboard shortcut and mouse gesture.

## Let Claude drive Aerie

Agents in Aerie's terminals and the master terminal get Aerie's MCP tools automatically. To connect a Claude Code
started somewhere else, open **Settings › Claude Code outside Aerie**, copy the command and run it once:

```bash
claude mcp add --transport http --scope user aerie http://127.0.0.1:7357/mcp --header "Authorization: Bearer <token>"
```

Then just ask:

- *"Create an Implementing board with three Claude workspaces: fix the login bug, add tests for payments, update the docs."*
- *"Add a workspace to Running from the release branch that runs `npm run dev -- --port 3001`."*
- *"Which workspaces need my input, in any project? Read the one in Review and answer yes."*

The tools cover projects, presets, boards, workspaces (create, send input, read, wait, move, restart, close), notes,
task boards, MCP servers, summaries, setup sharing and clean-up of old branches. The server listens on 127.0.0.1 only
and needs a token kept in Aerie's data folder.

## Privacy

Aerie has no telemetry and doesn't send your data anywhere. It makes only two kinds of network connections: the MCP
server on your own computer, and pushes to the sync repository you set up, which receive only an encrypted (AES-GCM)
snapshot. Your sync password is never stored. Summaries are made by your own Claude Code, and only when you ask for
them.

## Contributing

Issues and pull requests are welcome. [CONTRIBUTING.md](CONTRIBUTING.md) explains how to build and test Aerie and how
the code is organised (Kotlin, Compose Multiplatform, pty4j and JediTerm).

## License

Aerie is open source under the [Apache License 2.0](LICENSE). Third-party components and their licenses are listed in
[NOTICE](NOTICE).

**Trademark:** the license covers the code, not the name. "Aerie", "Aerie Studio" and the Aerie logo identify the
official project. If you distribute a modified version, please give it a different name and icon.

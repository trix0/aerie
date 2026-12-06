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

## Features

**Workspaces and git**
- One workspace per task: a real terminal on its own git branch and worktree, so agents never edit the same files
- New branches from the base branch you choose, or use a checkout you already have
- Closing a workspace lists uncommitted files and unmerged commits before anything is deleted
- Agent presets for Claude Code, Codex, a plain shell or your own command, with arguments and environment variables
- The task can be passed to the agent, so it starts working right away
- Per-project MCP servers given to every agent, setup scripts for new workspaces, files such as `.env` copied into each worktree
- Terminals come back after a restart, and Claude workspaces resume their conversation
- Clean-up of leftover branches and worktree folders

**Canvas and boards**
- Infinite, zoomable canvas with a minimap
- Boards you name, colour, resize and snap together; workspaces move between them by dragging
- Live preview of every terminal on its card
- Workspaces can be collapsed to their title bar
- Boards that sort themselves: collect workspaces that need input, have finished or have stopped, and send them back afterwards
- Several projects (one repository each), switched from the sidebar
- Pop-out windows: a terminal or a whole project in its own window, e.g. on a second monitor

**Status and notifications**
- Status of every workspace in words and colour: Working, Needs input, Idle, Exited, Error
- System notification and amber card when an agent needs you; counts per board in the sidebar
- Ctrl/⌘+J jumps to the next terminal that needs input, in any project
- Keep a laptop awake with the lid closed while agents run

**Notes and tasks**
- Sticky notes with text and checklists; items link to workspaces, show their live status and tick themselves when done
- Task boards with numbered tasks (T-1, T-2, …), notes, briefs and closing notes
- Open a task to start its workspace, or bring back the one already working on it
- Drag tasks and text to reorder them

**Master terminal and automation**
- A master Claude Code docked at the side of each project that plans and runs the work through workspaces
- Local MCP server with 94 tools: anything you can do in the app, Claude can do too
- Works with Claude Code started outside Aerie, with one setup command

**Conversations**
- Summary view: a Claude conversation as a readable transcript, with a short summary and an outline of each prompt
- Search the conversations of every workspace, or of all projects

**Terminal**
- Real PTYs (ConPTY on Windows, forkpty on macOS)
- Scrollback, selection and copy, clickable links, Shift+Enter for new lines
- Mouse support for programs like vim and htop, wide characters (CJK, emoji)
- Custom buttons in the terminal that type a prompt or run a script

**Sync and sharing**
- Encrypted (AES-GCM) snapshot of your setup pushed to a git repository you own, restored on another Mac or PC
- Optional sync of Claude conversations
- Export a setup for a colleague: presets, MCP servers, project scripts and settings in one `.aerie-setup` file, secrets left out

**Look**
- Dark and light themes, terminal colours and fonts, interface size, canvas backgrounds

## Screenshots

**See which agent needs you.** A workspace waiting for an answer, one ready for review, and a note that follows them.

![A workspace waiting for an answer, one done and ready for review, and a note that follows them](.github/screenshots/boards.png)

**The master terminal** creates workspaces and keeps the note up to date.

![The master terminal, docked at the side, creating workspaces and keeping the note up to date](.github/screenshots/master.png)

**Task boards** with numbered tasks and the live status of their workspaces.

![A task board with numbered tasks, their live workspace status and closing notes](.github/screenshots/task-board.png)

**Summary view:** the conversation, a short summary and an outline of each prompt.

![Summary: the conversation, a short summary and an outline of each prompt](.github/screenshots/summary.png)

**New workspace:** choose the agent, the task and the branch.

![New workspace: choose the agent, the task and the branch](.github/screenshots/new-workspace.png)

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

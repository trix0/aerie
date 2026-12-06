# Aerie

A canvas of titled areas holding real terminals, with a live preview of each terminal and a status per card
(Working / Needs input / Idle / Exited / Error). Built with Kotlin + Compose Multiplatform for desktop,
pty4j (real PTYs: ConPTY on Windows, forkpty on macOS) and JediTerm's VT emulator running headless.

## Run

**Windows, one step:** `powershell -ExecutionPolicy Bypass -File .\install-aerie.ps1` installs JetBrains
Runtime 21, sets JAVA_HOME, builds and starts Aerie.

Requirements: macOS 12+ or Windows 10 1809+/11, and a JDK 17–24 to start Gradle (JetBrains Runtime 21
recommended). The build itself uses JetBrains Runtime 21, downloaded automatically if missing.

```bash
./gradlew run          # macOS
gradlew.bat run        # Windows
./gradlew test         # unit tests
./gradlew packageDmg   # or packageMsi on Windows (unsigned)
```

Or open the folder in IntelliJ IDEA and run `app.aerie.app.MainKt`.

## Try it

1. Right-click empty canvas → **New board here**; type its title (e.g. *Running*) and press Enter.
   Boards auto-arrange their terminals in rows (toggle with **Auto-arrange** in the header, or right-click a board).
   Resize a board from any edge or corner; boards snap to each other while you move or resize them.
   Right-click a board or terminal to pick a colour; **−** on a terminal collapses it to its title bar.
   Zoom with the buttons on the left (**[ ]** fits everything); the minimap bottom-right jumps around the canvas.
2. **+ Terminal** → pick *Shell* or *Claude Code*, set a working directory, Create.
3. The card shows a live preview. Click it to maximise and type; **⌘Enter / Ctrl+Enter** goes back.
4. Run something that asks a question, e.g. on macOS `sleep 5; read -p "Do you want to proceed? (y/n) " a`,
   on Windows (PowerShell) `Start-Sleep 5; Read-Host "Do you want to proceed? (y/n)"`.
   The card turns amber, the area header shows "1 needs input" and you get an OS notification.
5. Drag a card by its title bar into another area — the process keeps running.
6. Double-click a title to rename. Drag empty canvas or scroll to pan; ⌘/Ctrl + scroll to zoom.
   ⌘J / Ctrl+J opens the next terminal waiting for you, in any project (on the canvas).
7. Click **>_** under the zoom buttons (or ⌘⇧M / Ctrl+Shift+M) to show the project's **master terminal**: a
   Claude Code docked on the right that has Aerie's tools and is told to run the project's work through workspaces.
   Ask it e.g. "split the payments refactor into three workspaces and keep the note's checklist up to date". Click
   into it to type; click anywhere else to give the keyboard back. Hiding keeps it running; **Restart** starts it
   again. Its preset is chosen in ⚙ Project settings ("The master terminal runs").
8. Right-click a board → **Auto-sort into this board…** to have workspaces that need input, finished their work or
   stopped move into it by themselves (e.g. a *Questions* or *Review* column). With "Send them back afterwards" they
   return to their own board once that is over.

The board auto-saves to `~/Library/Application Support/Aerie/boards/default.json` (macOS) or
`%APPDATA%\Aerie\boards\default.json` (Windows). On restart every card's command is launched again.

## Let Claude drive Aerie (MCP API)

Aerie runs a local MCP server (127.0.0.1 only, token protected). Agents in Aerie's own terminals and the master get it
automatically. For a Claude Code started outside Aerie, open **Settings › Claude Code outside Aerie** and copy
the setup command, paste it into any terminal and run it once:

```
claude mcp add --transport http --scope user aerie http://127.0.0.1:7357/mcp --header "Authorization: Bearer <token>"
```

Then, in Claude Code (inside or outside Aerie), just ask, e.g.:

- "Create an Implementing board with three Claude workspaces: fix the login bug, add tests for payments, update docs"
- "Add a workspace to Running from the release branch that runs `npm run dev -- --port 3001`, with env PORT=3001"
- "Which workspaces need my input, in any project? Read the one in Review and answer yes"

Tools:
- Projects: list_projects, add_project, open_project, list_branches.
- Agent presets: list_presets, create_preset, update_preset, delete_preset, set_default_preset.
- Project MCP servers: list_mcp_servers, add_mcp_server, update_mcp_server, remove_mcp_server, share_aerie_tools.
- Canvas: get_canvas, create_board, rename_board, delete_board, arrange_board, set_board_auto_sort
  (a board pulls in workspaces that need input, finished or stopped, and sends them back afterwards), set_canvas_background.
- Notes: create_note, update_note, delete_note, add_note_item, update_note_item, remove_note_item, link_note_item.
- Workspaces: create_workspace (title, preset or command + args, task, base branch, branch name, env vars),
  send_input (text and keys like down/enter/ctrl+c), read_terminal, wait_for_terminal, move_workspace, set_color,
  collapse_workspace, rename_workspace, restart_terminal, retry_workspace_setup, close_workspace (refuses while
  work would be lost unless `discard_work`).
- Cleanup: list_leftovers, remove_leftover (unused `aerie/` branches and worktree folders; same refusal).
- Master terminal: restart_master_terminal, set_master_preset.

Most take an optional `project` (default: the active one). Projects, boards and workspaces can be named by id or
title.
The URL and token are also in `api.json` in the Aerie data folder; every Aerie terminal gets `AERIE_API_URL`.

## Code layout (DDD, use cases, feature folders)

```
src/main/kotlin/app/aerie/
  projects/       projects (one repo + one canvas each), MCP servers  domain · application · infrastructure (JSON files)
  canvas/         boards, workspaces, notes, viewport                domain · application (use cases) · infrastructure
  sessions/       PTY processes + screen snapshots                   domain · application · infrastructure (pty4j + JediTerm)
  git/            worktrees, branches, leftovers                     domain · application (port) · infrastructure (git CLI)
  workspaces/     create / close / retry workspaces, cleanup         application
  agents/         agent presets                                      domain · application · infrastructure
  master/         the master terminal of each project                domain · application
  monitoring/     status detection                                   domain (pure detector, rules) · application
  automation/     API for Claude                                     application (AerieAutomation) · api (MCP over HTTP) · infrastructure
  notifications/  alerts, badge                                      domain (AlertPolicy) · application (NotifyUser) · infrastructure
  shared/         ids, geometry, event bus, JSON (small shared kernel)
  ui/             Compose: canvas, boards, workspaces, notes, master panel, terminal renderer
  app/            composition root (AerieServices) and main()
```

Features talk through domain events (`WorkspaceAdded`, `StatusChanged`, …) published on the `EventBus`;
e.g. Sessions starts a process when it sees `WorkspaceAdded`. Domain code has no framework imports.

## Terminal notes and known gaps

- Open terminals (maximised, master): the mouse wheel scrolls back (10,000 lines; on vim/less it sends arrow keys),
  drag selects, Ctrl+C copies a selection (Ctrl+Shift+C always; Cmd+C on macOS), right-click copies or pastes, Ctrl+V
  pastes (multi-line pastes are marked as pastes for programs that ask, like Claude Code). Shift+Enter is a new line.
- After Restart or relaunching Aerie, Claude workspaces (created from now on) and the master continue their
  conversation; every terminal shows its earlier output, dimmed, above the new session.
- Arrow keys use normal-mode sequences (works for shells, Claude Code, vim in practice).
- No Claude Code hooks / `aerie` CLI yet — status comes from screen rules, bell and output activity.
- Clicking a notification does not jump to the card yet; use ⌘J / Ctrl+J.
- Wide characters (CJK, some emoji) may misalign in the preview.

## Contributing

Issues and pull requests are welcome; see [CONTRIBUTING.md](CONTRIBUTING.md) for how to build, test and how the code
is organised.

## License

Aerie is open source under the [Apache License 2.0](LICENSE). Third-party components and their licenses are listed in
[NOTICE](NOTICE).

**Trademark:** the license covers the code, not the name. "Aerie", "Aerie Studio" and the Aerie logo identify the
official project; if you distribute a modified version, please give it a different name and icon.

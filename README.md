# Tasker — prototype

A canvas of titled areas holding real terminals, with a live preview of each terminal and a status per card
(Working / Needs input / Idle / Exited / Error). Built with Kotlin + Compose Multiplatform for desktop,
pty4j (real PTYs: ConPTY on Windows, forkpty on macOS) and JediTerm's VT emulator running headless.

## Run

**Windows, one step:** `powershell -ExecutionPolicy Bypass -File .\install-tasker.ps1` installs JetBrains
Runtime 21, sets JAVA_HOME, builds and starts Tasker.

Requirements: macOS 12+ or Windows 10 1809+/11, and a JDK 17–24 to start Gradle (JetBrains Runtime 21
recommended). The build itself uses JetBrains Runtime 21, downloaded automatically if missing.

```bash
./gradlew run          # macOS
gradlew.bat run        # Windows
./gradlew test         # unit tests
./gradlew packageDmg   # or packageMsi on Windows (unsigned)
```

Or open the folder in IntelliJ IDEA and run `app.tasker.app.MainKt`.

## Try it

1. Right-click empty canvas → **New area here**; type its title (e.g. *Implementing*) and press Enter.
   Areas auto-arrange their terminals in rows (toggle with **Auto-arrange** in the header, or right-click an area).
2. **+ Terminal** → pick *Shell* or *Claude Code*, set a working directory, Create.
3. The card shows a live preview. Click it to maximise and type; **⌘Enter / Ctrl+Enter** goes back.
4. Run something that asks a question, e.g. `sleep 5; read -p "Do you want to proceed? (y/n) " a`.
   The card turns amber, the area header shows "1 needs input" and you get an OS notification.
5. Drag a card by its title bar into another area — the process keeps running.
6. Double-click a title to rename. Drag empty canvas or scroll to pan; ⌘/Ctrl + scroll to zoom.
   ⌘J / Ctrl+J opens the next terminal waiting for you.

The board auto-saves to `~/Library/Application Support/Tasker/boards/default.json` (macOS) or
`%APPDATA%\Tasker\boards\default.json` (Windows). On restart every card's command is launched again.

## Code layout (DDD, use cases, feature folders)

```
src/main/kotlin/app/tasker/
  board/          areas, cards, viewport            domain · application (use cases) · infrastructure (JSON file)
  sessions/       PTY processes + screen snapshots  domain · application · infrastructure (pty4j + JediTerm)
  monitoring/     status detection                  domain (pure detector, rules) · application (MonitorSessions)
  notifications/  alerts, badge                     domain (AlertPolicy) · application (NotifyUser) · infrastructure
  shared/         ids, geometry, event bus (small shared kernel)
  ui/             Compose: board canvas, area, card, terminal renderer, focused terminal
  app/            composition root (TaskerServices) and main()
```

Features talk through domain events (`TerminalAdded`, `StatusChanged`, …) published on the `EventBus`;
e.g. Sessions starts a process when it sees `TerminalAdded`. Domain code has no framework imports.

## What was verified, and what wasn't

Verified headlessly on Linux (real PTY): shell start, truecolor/256-color parsing, bell, resize, alternate
screen, exit codes, Working → Needs input → Working → Idle, moving a card between areas without touching the
session, board save/load, and the 21 unit tests.

Not yet run: the Compose UI (written against Compose Multiplatform 1.8.2 but not compiled in the sandbox),
macOS/Windows notifications and ConPTY. Expect small fixes on first build.

## Known gaps (on purpose, for the spike)

- No scrollback view or text selection/copy in the focused terminal yet (paste works: ⌘V / Ctrl+Shift+V).
- Arrow keys use normal-mode sequences (works for shells, Claude Code, vim in practice).
- No Claude Code hooks / `tasker` CLI yet — status comes from screen rules, bell and output activity.
- Clicking a notification does not jump to the card yet; use ⌘J / Ctrl+J.
- Wide characters (CJK, some emoji) may misalign in the preview.

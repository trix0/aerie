# Contributing to Aerie

Thanks for helping. Bug reports, ideas and pull requests are all welcome. For anything larger than a small fix,
please open an issue first so we can agree on the approach before you spend time on it.

## Build and test

You need a JDK 17–24 to start Gradle. The build itself runs on JetBrains Runtime 21, which Gradle downloads.

```bash
./gradlew run          # start Aerie (gradlew.bat on Windows)
./gradlew test         # unit tests: keep them passing
./gradlew packageDmg   # or packageMsi on Windows
```

Run `test` after changes to domain or application code, and at least `compileKotlin` after UI changes.

To try Aerie without touching your own data, start it with `APPDATA` (Windows) pointing at a scratch folder.
`gradlew run` runs Aerie from `build/libs`, so running `test` while that Aerie is open rewrites the jar under it:
close it first, or build a copy of the repository in another folder.

## How the code is organised

Feature folders under `src/main/kotlin/app/aerie/`, each split into `domain`, `application` and `infrastructure`
(see the code layout in the README).

- **The domain is plain Kotlin.** No Compose, coroutines, files, OS calls, pty4j or JediTerm in `*/domain`.
  `Canvas` is the aggregate root: every change to boards or workspaces goes through a method on it that returns
  `CanvasChange(canvas, events)`.
- **One use case per file** in `*/application` (`CreateBoard`, `MoveWorkspace`, …). The UI and the MCP API call
  use cases; they never write to the store or the domain directly.
- **Features talk through domain events** on the `EventBus`, or through another feature's public application API.
  No reaching into another feature's internals.
- **Adapters are wired only in `app/AerieServices.kt`.**
- **Every new user capability gets an MCP tool** in `automation/api/McpTools.kt` (through `AerieAutomation`), so
  Claude can do everything a user can.
- **Domain logic gets unit tests** in `src/test/kotlin` (kotlin.test).

Naming: the `Canvas` is the whole zoomable surface, a `Board` is a named group on it, a `Workspace` is one task (one
terminal; in git projects on its own branch and worktree), a `Project` is one repository with its own canvas.

## UI

- Dialogs, panels and menus are built from the components in `ui/common` (`DialogFrame`, `Group`, `Field`, `Picker`,
  `CheckRow`, `Notice`, the buttons, `NavLayout`). Don't style Material components one by one.
- `AERIE_PREVIEWS=1 ./gradlew test --tests app.aerie.ui.DialogPreviews` draws every dialog, dark and light, into
  `build/dialog-previews/`.
- `AERIE_SHOWCASE=1 ./gradlew test --tests app.aerie.ui.ShowcasePreviews` draws the README's screenshots (a made-up
  project) into `build/showcase/`; copy them to `.github/screenshots/` when the UI changes.
- UI text is in English. A status is always shown with text or an icon, never by colour alone.

## Privacy

Aerie makes no network calls of its own besides the local MCP server (127.0.0.1, token protected) and the user's own
sync repository (only ever an encrypted snapshot, pushed through their git). Please don't add telemetry, analytics or
other network calls.

## Clean-room rule

Other products may be used as a reference for what a user sees and does, never for code. Don't read, copy or port
another product's source code into Aerie; logic, names, layouts, icons and visuals are Aerie's own.

## Pull requests

- Keep each pull request to one change, with a clear title and a short description of what and why.
- Make sure `./gradlew test` passes.
- By sending a pull request you agree that your contribution is licensed under the Apache License 2.0, like the rest
  of Aerie.

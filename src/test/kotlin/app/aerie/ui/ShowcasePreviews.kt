package app.aerie.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.aerie.canvas.domain.*
import app.aerie.monitoring.domain.SessionStatus
import app.aerie.monitoring.domain.StatusInfo
import app.aerie.projects.domain.Project
import app.aerie.sessions.application.SessionHandle
import app.aerie.sessions.domain.LaunchSpec
import app.aerie.sessions.domain.ScreenLine
import app.aerie.sessions.domain.ScreenSnapshot
import app.aerie.sessions.domain.StyledRun
import app.aerie.sessions.domain.TerminalPalette
import app.aerie.sessions.domain.TerminalSize
import app.aerie.shared.kernel.*
import app.aerie.tasks.domain.TaskEdit
import app.aerie.tasks.domain.TaskList
import app.aerie.tasks.domain.TaskState
import app.aerie.ui.canvas.*
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.AerieTheme
import app.aerie.ui.common.UiPalette
import app.aerie.ui.sidebar.Sidebar
import app.aerie.ui.windows.AerieWindows
import app.aerie.ui.windows.LocalAerieWindows
import app.aerie.windows.application.CloseTerminalWindow
import app.aerie.windows.application.OpenTerminalWindow
import app.aerie.windows.application.TerminalWindows
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * Draws the screenshots in the README off-screen (dark theme): a made-up project with boards of workspaces in every
 * status, a note and a task board. Only when AERIE_SHOWCASE is set:
 * `AERIE_SHOWCASE=1 gradlew test --tests app.aerie.ui.ShowcasePreviews`; the pictures land in `build/showcase/`.
 */
class ShowcasePreviews {
    private val out = File("build/showcase")
    private val now = System.currentTimeMillis()
    private val p = TerminalPalette.Dark

    // Terminal colours.
    private val fg = p.foreground
    private val dim = p.base16[8]
    private val green = p.base16[2]
    private val yellow = p.base16[3]
    private val blue = p.base16[4]
    private val magenta = p.base16[5]
    private val cyan = p.base16[6]
    private val red = p.base16[1]
    private val orange = TerminalPalette.argb(0xD7, 0x87, 0x5F)

    private class Seg(val text: String, val color: Int, val bold: Boolean = false)

    private fun s(text: String, color: Int = fg, bold: Boolean = false) = Seg(text, color, bold)

    private fun screen(rows: List<List<Seg>>, size: TerminalSize = TerminalSize.PREVIEW, cursorRow: Int = -1): ScreenSnapshot {
        val lines = rows.map { segs -> ScreenLine(segs.map { StyledRun(it.text, it.color, p.background, bold = it.bold) }) }
        val padded = (lines + List((size.rows - lines.size).coerceAtLeast(0)) { ScreenLine(emptyList()) }).take(size.rows)
        val row = if (cursorRow >= 0) cursorRow else rows.size - 1
        return ScreenSnapshot(size, padded, rows.getOrNull(row)?.sumOf { it.text.length } ?: 0, row, true, 1)
    }

    private fun handle(id: TerminalId, snapshot: ScreenSnapshot): SessionHandle =
        SessionHandle(id, LaunchSpec("claude", "~", snapshot.size)).also {
            it.screenState.value = snapshot
            it.viewState.value = snapshot
        }

    private fun tool(name: String, arg: String) = listOf(s("● ", green), s(name, fg, bold = true), s("($arg)", fg))
    private fun result(text: String) = listOf(s("  ⎿  ", dim), s(text, dim))
    private fun said(text: String) = listOf(s("● ", fg), s(text, fg))
    private fun more(text: String) = listOf(s("  $text", fg))
    private fun you(text: String) = listOf(s("> ", dim), s(text, dim))

    private fun diff(start: Int, vararg rows: String): List<List<Seg>> = rows.mapIndexed { i, row ->
        val color = when (row.firstOrNull()) { '+' -> green; '-' -> red; else -> dim }
        listOf(s("      ${(start + i).toString().padStart(3)} ", dim), s(row, color))
    }

    private val refunds = screen(
        listOf(
            you("Partial refunds return 500. Find out why and fix it."),
            listOf(),
            tool("Read", "src/refunds/RefundService.kt"),
            result("Read 182 lines"),
            listOf(),
            said("The amount check compares the refund with the original total, not"),
            more("with what is left after earlier refunds. Fixing that, plus a test."),
            listOf(),
            tool("Update", "src/refunds/RefundService.kt"),
            result("Updated with 6 additions and 2 removals"),
        ) + diff(
            41,
            "   fun refund(order: Order, amount: Money): Refund {",
            "-      require(amount <= order.total) { \"Refund larger than the order\" }",
            "-      return gateway.refund(order.paymentId, amount)",
            "+      val left = order.total - refunds.sumFor(order.id)",
            "+      if (amount > left) throw RefundTooLarge(amount, left)",
            "+      val refund = gateway.refund(order.paymentId, amount)",
            "+      refunds.save(refund)",
            "+      return refund",
            "   }",
        ) + listOf(
            listOf(),
            tool("Write", "src/refunds/RefundServiceTest.kt"),
            result("Wrote 64 lines"),
            listOf(),
            tool("Bash", "./gradlew test --tests RefundServiceTest"),
            result("Running…"),
            listOf(),
            listOf(s("✶ ", orange), s("Running the tests… ", orange), s("(52s · esc to interrupt)", dim)),
            listOf(),
            listOf(s("─".repeat(108), dim)),
            listOf(s("> ", fg)),
            listOf(s("─".repeat(108), dim)),
        ),
    )

    private val checkout = screen(
        listOf(
            you("Totals are off by a cent on big carts. Round once, at the end."),
            listOf(),
            tool("Grep", "\"roundToCents\" in src/"),
            result("Found 7 matches in 3 files"),
            listOf(),
            tool("Update", "src/checkout/CartTotals.kt"),
            result("Updated with 3 additions and 5 removals"),
        ) + diff(
            18,
            "   fun total(lines: List<CartLine>): Money {",
            "-      var sum = Money.ZERO",
            "-      for (line in lines) {",
            "-          sum += (line.price * line.quantity).roundToCents()",
            "-      }",
            "-      return sum",
            "+      val exact = lines.sumOf { it.price * it.quantity }",
            "+      return exact.roundToCents()",
            "   }",
        ) + listOf(
            listOf(),
            tool("Bash", "./gradlew test"),
            result("BUILD SUCCESSFUL in 41s · 312 tests passed"),
            listOf(),
            said("Totals now round once on the whole cart. Updating the receipts"),
            more("so they show the same number…"),
            listOf(),
            tool("Update", "src/receipts/ReceiptLines.kt"),
            listOf(),
            listOf(s("✻ ", orange), s("Editing… ", orange), s("(1m 12s · esc to interrupt)", dim)),
            listOf(),
            listOf(s("─".repeat(108), dim)),
            listOf(s("> ", fg)),
            listOf(s("─".repeat(108), dim)),
        ),
    )

    private val sdk = screen(
        listOf(
            you("Upgrade the payment SDK to version 5"),
            listOf(),
            tool("Read", "package.json"),
            result("Read 58 lines"),
            listOf(),
            tool("Grep", "\"createCharge|refundCharge\" in src/"),
            result("Found 3 matches in 3 files"),
            listOf(),
            tool("WebFetch", "payments.example.com/docs/sdk/v5/migration"),
            result("Received 18.2KB"),
            listOf(),
            said("Version 5 renames createCharge to charges.create. I'll install it"),
            more("first, then update the three call sites."),
            listOf(),
            listOf(s("╭" + "─".repeat(78) + "╮", blue)),
            listOf(s("│ ", blue), s("Bash command", fg, bold = true), s(" ".repeat(64) + "│", blue)),
            listOf(s("│ ", blue), s("".padEnd(77), fg), s("│", blue)),
            listOf(s("│   ", blue), s("npm install @payments/sdk@5".padEnd(75), fg), s("│", blue)),
            listOf(s("│   ", blue), s("Install version 5 of the payment SDK".padEnd(75), dim), s("│", blue)),
            listOf(s("│ ", blue), s("".padEnd(77), fg), s("│", blue)),
            listOf(s("│ ", blue), s("Do you want to proceed?".padEnd(77), fg), s("│", blue)),
            listOf(s("│ ", blue), s("❯ 1. Yes".padEnd(77), cyan), s("│", blue)),
            listOf(s("│ ", blue), s("  2. Yes, and don't ask again for npm install".padEnd(77), fg), s("│", blue)),
            listOf(s("│ ", blue), s("  3. No, and tell Claude what to do differently (esc)".padEnd(77), fg), s("│", blue)),
            listOf(s("╰" + "─".repeat(78) + "╯", blue)),
        ),
    )

    private val login = screen(
        listOf(
            you("LoginTest fails about once in ten runs. Find out why."),
            listOf(),
            tool("Bash", "for i in $(seq 50); do ./gradlew test --tests LoginTest -q; done"),
            result("5 of 50 runs failed: expected session to expire, it did not"),
            listOf(),
            said("The fixture reads the real clock; a run that crosses a second"),
            more("boundary sees the token as still valid. It now uses a fixed clock."),
            listOf(),
            tool("Update", "src/test/auth/LoginFixture.kt"),
            result("Updated with 4 additions and 1 removal"),
        ) + diff(
            12,
            "   class LoginFixture {",
            "-      val clock = Clock.systemUTC()",
            "+      // A fixed clock: runs that cross a second boundary",
            "+      // saw the token as still valid.",
            "+      val clock = Clock.fixed(Instant.parse(\"2026-01-01T09:00:00Z\"), UTC)",
            "+      fun later(seconds: Long) = Clock.offset(clock, ofSeconds(seconds))",
            "   }",
        ) + listOf(
            listOf(),
            tool("Bash", "git commit -am \"LoginTest: use a fixed clock\""),
            result("[aerie/flaky-login 3e1f2a9] LoginTest: use a fixed clock"),
            listOf(),
            said("Done: 200 runs in a row passed. Committed on aerie/flaky-login,"),
            more("ready for your review."),
            listOf(),
            listOf(s("─".repeat(108), dim)),
            listOf(s("> ", fg)),
            listOf(s("─".repeat(108), dim)),
        ),
    )

    private val devServer = screen(
        listOf(
            listOf(s("PS ", blue), s("C:\\dev\\shop-web> ", blue), s("npm run dev -- --port 3001")),
            listOf(),
            listOf(s("> shop-web@2.4.0 dev")),
            listOf(s("> vite --port 3001")),
            listOf(),
            listOf(s("  VITE v6.2.1", green, bold = true), s("  ready in 812 ms", dim)),
            listOf(),
            listOf(s("  ➜  ", green), s("Local:   ", fg, bold = true), s("http://localhost:3001/", cyan)),
            listOf(s("  ➜  ", dim), s("Network: use --host to expose", dim)),
            listOf(),
            listOf(s("14:02:11 ", dim), s("[vite] ", cyan), s("hmr update ", green), s("/src/checkout/Totals.tsx", dim)),
            listOf(s("14:02:39 ", dim), s("[vite] ", cyan), s("hmr update ", green), s("/src/checkout/Totals.tsx", dim)),
            listOf(s("14:03:05 ", dim), s("[vite] ", cyan), s("page reload ", green), s("src/main.tsx", dim)),
            listOf(s("14:05:47 ", dim), s("[vite] ", cyan), s("hmr update ", green), s("/src/refunds/RefundDialog.tsx", dim)),
            listOf(s("14:06:02 ", dim), s("[vite] ", cyan), s("hmr update ", green), s("/src/refunds/RefundDialog.tsx, /src/refunds/refunds.css", dim)),
            listOf(s("14:08:30 ", dim), s("[vite] ", cyan), s("hmr update ", green), s("/src/checkout/Receipt.tsx", dim)),
            listOf(s("14:09:12 ", dim), s("[vite] ", cyan), s("✨ new dependencies optimized: ", yellow), s("decimal.js", dim)),
            listOf(s("14:09:12 ", dim), s("[vite] ", cyan), s("page reload ", green), s("src/checkout/money.ts", dim)),
            listOf(s("14:11:40 ", dim), s("[vite] ", cyan), s("hmr update ", green), s("/src/checkout/Totals.tsx", dim)),
            listOf(s("14:12:03 ", dim), s("[vite] ", cyan), s("hmr update ", green), s("/src/checkout/Totals.tsx", dim)),
        ),
    )

    private val release = screen(
        listOf(
            listOf(s("$ ", green), s("./release.sh 2.4.0")),
            listOf(s("▸ Building shop-web…", magenta)),
            listOf(s("  dist/assets/index-4f1c.js   212.4 kB │ gzip: 68.1 kB", dim)),
            listOf(s("▸ Uploading to staging…", magenta)),
            listOf(s("  ✓ 38 files", green)),
            listOf(s("▸ Smoke tests…", magenta)),
            listOf(s("  ✓ checkout  ✓ refunds  ✓ login", green)),
            listOf(),
            listOf(s("Released 2.4.0 to staging.", green, bold = true)),
            listOf(s("$ ", green)),
        ),
    )

    private val masterScreen = screen(
        listOf(
            you("What is still open for 2.4?"),
            listOf(),
            tool("aerie - get_canvas", "project: \"shop\""),
            result("3 boards, 1 note (6 tasks, 1 done), no workspaces"),
            listOf(),
            said("Five tasks are open: partial refunds, checkout rounding, the"),
            more("payment SDK, the flaky login test and the release notes."),
            more("None of them has a workspace yet."),
            listOf(),
            you("Split the release checklist into workspaces and keep the note up to date"),
            listOf(),
            tool("aerie - create_workspace", "title: \"Partial refunds return 500\", board: \"Running\""),
            result("Created refund-partial on aerie/refund-partial"),
            listOf(),
            tool("aerie - create_workspace", "title: \"Round checkout totals once\", board: \"Running\""),
            result("Created checkout-rounding on aerie/checkout-rounding"),
            listOf(),
            tool("aerie - create_workspace", "title: \"Upgrade the payment SDK\", board: \"Running\""),
            result("Created sdk-5 on aerie/payments-sdk-5"),
            listOf(),
            tool("aerie - link_note_item", "note: \"Release 2.4\", item: \"Payment SDK 5\""),
            result("Linked"),
            listOf(),
            tool("aerie - wait_for_terminal", "workspace: \"Upgrade the payment SDK\""),
            result("Needs input: asks to run npm install @payments/sdk@5"),
            listOf(),
            said("The SDK workspace is waiting for you (it wants to run npm"),
            more("install); it moved to Questions. Flaky login is done and in"),
            more("Review. Refunds and checkout are still working."),
            listOf(),
            listOf(s("─".repeat(70), dim)),
            listOf(s("> ", fg)),
            listOf(s("─".repeat(70), dim)),
        ),
        size = TerminalSize(72, 40),
    )

    private fun ws(id: String, title: String, x: Float, y: Float, branch: String?, tint: Tint? = null) = Workspace(
        TerminalId(id), title, WorldPoint(x, y), WorldSize(520f, 350f), TerminalConfig("claude", "~/dev/shop"),
        tint = tint,
        code = branch?.let { WorkspaceCode("C:\\dev\\shop", "aerie/$it", "main", "C:\\dev\\shop-$it") },
    )

    private val top = Board.CONTENT_TOP
    private val pad = Board.PADDING
    private val wRefunds = ws("t_refunds", "Partial refunds return 500", pad, top, "refund-partial")
    private val wCheckout = ws("t_checkout", "Round checkout totals once", pad + 536f, top, "checkout-rounding")
    private val wDev = ws("t_dev", "Dev server :3001", pad + 1072f, top, null).let { it.copy(config = it.config.copy(command = "")) }
    private val wSdk = ws("t_sdk", "Upgrade the payment SDK", pad, top, "payments-sdk-5")
    private val wLogin = ws("t_login", "Flaky login test", pad, top, "flaky-login")
    private val wRelease = ws("t_release", "Release 2.4 to staging", pad + 536f, top, null).let { it.copy(config = it.config.copy(command = "")) }

    private val running = Board(BoardId("b_run"), "Running", WorldRect(0f, 0f, 1624f, 430f), listOf(wRefunds, wCheckout, wDev), tint = Tint.Blue)
    private val questions = Board(BoardId("b_q"), "Questions", WorldRect(0f, 470f, 552f, 430f), listOf(wSdk), tint = Tint.Orange)
    private val review = Board(BoardId("b_rev"), "Review", WorldRect(592f, 470f, 552f, 430f), listOf(wLogin), tint = Tint.Green)

    private val statuses = mapOf(
        wRefunds.id to StatusInfo(SessionStatus.Working, now - 52_000),
        wCheckout.id to StatusInfo(SessionStatus.Working, now - 72_000),
        wDev.id to StatusInfo(SessionStatus.Working, now - 40 * 60_000),
        wSdk.id to StatusInfo(SessionStatus.NeedsInput, now - 95_000),
        wLogin.id to StatusInfo(SessionStatus.Idle, now - 6 * 60_000),
        wRelease.id to StatusInfo(SessionStatus.Exited, now - 12 * 60_000, exitCode = 0),
        TerminalId("m_shop") to StatusInfo(SessionStatus.Idle, now - 30_000),
    )

    private val handles by lazy {
        mapOf(
            wRefunds.id to handle(wRefunds.id, refunds),
            wCheckout.id to handle(wCheckout.id, checkout),
            wDev.id to handle(wDev.id, devServer),
            wSdk.id to handle(wSdk.id, sdk),
            wLogin.id to handle(wLogin.id, login),
            wRelease.id to handle(wRelease.id, release),
        )
    }

    private val note = Note(
        NoteId("n_rel"), WorldRect(1184f, 470f, 440f, 430f),
        listOf(
            NoteText(NoteItemId("n_t1"), "Ship 2.4 by Friday. Staging first."),
            ChecklistItem(NoteItemId("n_i1"), "Partial refunds", workspace = wRefunds.id),
            ChecklistItem(NoteItemId("n_i2"), "Checkout rounding", workspace = wCheckout.id),
            ChecklistItem(NoteItemId("n_i3"), "Payment SDK 5", workspace = wSdk.id),
            ChecklistItem(NoteItemId("n_i4"), "Flaky login test", workspace = wLogin.id),
            ChecklistItem(NoteItemId("n_i5"), "Release notes"),
            ChecklistItem(NoteItemId("n_i6"), "Tell support about the new refund flow", done = true),
        ),
        title = "Release 2.4",
    )

    private val project = Project(ProjectId("p_shop"), "shop", repoPath = "C:\\dev\\shop", baseBranch = "main")
    private val canvas = Canvas(listOf(running, questions, review), notes = listOf(note))

    private val windows by lazy {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        val projects = app.aerie.projects.application.ProjectStore(object : app.aerie.projects.application.ProjectRepository {
            override fun load(): app.aerie.projects.domain.ProjectList? = null
            override fun save(projects: app.aerie.projects.domain.ProjectList) {}
            override fun canvasOf(id: ProjectId) = object : app.aerie.canvas.application.CanvasRepository {
                override fun load(): Canvas? = null
                override fun save(canvas: Canvas) {}
            }
        }, app.aerie.shared.events.EventBus(), scope)
        val terminals = TerminalWindows()
        AerieWindows(terminals, OpenTerminalWindow(projects, terminals), CloseTerminalWindow(terminals))
    }

    private val boardActions = BoardActions(
        {}, { _, _, _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {}, {}, {}, {},
    )
    private val noteActions = NoteActions(
        {}, { _, _, _, _ -> }, {}, {}, {}, {}, { _, _ -> }, { _, _, _, _ -> null }, { _, _ -> null }, { _, _ -> null },
        { null }, { null }, { _, _ -> }, { _, _ -> }, {}, {}, {}, {}, {},
    )

    @Composable
    private fun CanvasContent(viewport: Viewport, width: Float, height: Float, controls: Boolean = true) {
        val all = canvas.boards.flatMap { it.workspaces }.associateBy { it.id }
        Box(Modifier.fillMaxSize().background(AerieColors.canvas)) {
            for (board in canvas.boards) {
                WorldItem(board.bounds, viewport) {
                    BoardView(
                        board, statuses, handles, now, startEditing = false, defaultAgent = "Claude Code", deleting = emptySet(),
                        drop = BoardDrop.None, holdsDragged = false, selected = null, actions = boardActions,
                    )
                }
            }
            WorldItem(note.bounds, viewport, Modifier.zIndex(1f)) { NoteView(note, all, statuses, noteActions) }
            if (controls) {
                ZoomControls(Modifier.align(Alignment.TopStart).padding(12.dp), {}, {}, {})
                ToolControls(Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 140.dp), masterShown = !showMinimap, masterStatus = SessionStatus.Idle, onToggleMaster = {})
            }
            if (controls && showMinimap) Minimap(
                Modifier.align(Alignment.BottomEnd).padding(16.dp), canvas.boards, setOf(questions.id), listOf(note.bounds),
                visible = viewport.toWorld(0f, 0f).let { WorldRect(it.x, it.y, width / viewport.zoom, height / viewport.zoom) }, onCenterOn = {},
            )
        }
    }

    private var showMinimap = true

    @Composable
    private fun AppSidebar() {
        Box(Modifier.fillMaxHeight()) {
            Sidebar(project, canvas, statuses, collapsed = false, notice = null, {}, {}, {}, {}, {})
        }
    }

    @Test fun `draw the README screenshots`() {
        if (System.getenv("AERIE_SHOWCASE") == null) return
        out.mkdirs()
        AerieColors.palette = UiPalette.Dark
        // The whole window: sidebar, boards with workspaces in every status, a note linked to them.
        shot("canvas", 1920, 1080) {
            Row(Modifier.fillMaxSize()) {
                AppSidebar()
                CanvasContent(Viewport(64f, 50f, 0.95f), 1672f, 1080f)
            }
        }
        // Closer: a workspace waiting for an answer, one done, one whose process exited.
        shot("boards", 1664, 480) {
            CanvasContent(Viewport(20f, -450f, 1f), 1664f, 480f, controls = false)
        }
        // The master terminal docked at the side, driving the canvas through Aerie's MCP tools.
        showMinimap = false
        val master = handle(TerminalId("m_shop"), masterScreen)
        shot("master", 1920, 760) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) { CanvasContent(Viewport(96f, 40f, 0.72f), 1300f, 760f) }
                app.aerie.ui.master.MasterPanel(
                    "shop", "Claude Code", master, statuses[master.id], 620.dp, hasKeyboard = false,
                    onTakeKeyboard = {}, onSend = {}, onPaste = {}, onResize = {}, onScroll = {}, onLive = {}, onMouse = {},
                    onWidthChange = {}, onRestart = {}, onHide = {}, onPopOut = {}, onUndock = {},
                )
            }
        }
        showMinimap = true
        taskBoard()
    }

    private fun taskBoard() {
        var list = TaskList().addText("x_1", "This sprint: checkout and the refund API.")
        fun add(title: String, edit: TaskEdit = TaskEdit()) { list = list.add(title, now - 3 * 86_400_000L, edit = edit).first }
        add("Partial refunds return 500", TaskEdit(verdict = "Checked against the original total, not what is left"))
        add("Round checkout totals once")
        add("Flaky login test")
        add("Upgrade the payment SDK")
        list = list.addText("x_2", "Later")
        add("Dark mode for receipts")
        add("Export orders as CSV")
        list = list.close(3, TaskState.Done, "The fixture read the real clock; it uses a fixed one now.", now - 86_400_000L)
        val taskBoard = Board(BoardId("b_t"), "Shop tasks", WorldRect(0f, 0f, 700f, 330f), tasks = TaskBoardSpec("T"))
        shot("task-board", 760, 390) {
            Box(Modifier.padding(30.dp).size(700.dp, 330.dp)) {
                TaskBoardView(
                    taskBoard, list, null,
                    workspaceOf = { t ->
                        when (t.number) {
                            1 -> app.aerie.tasks.application.TaskWorkspace.OnCanvas(running, wRefunds, SessionStatus.Working, live = true)
                            4 -> app.aerie.tasks.application.TaskWorkspace.OnCanvas(questions, wSdk, SessionStatus.NeedsInput, live = true)
                            else -> null
                        }
                    },
                    now = now, startEditing = false,
                    actions = TaskBoardActions(
                        {}, { _, _, _, _ -> }, {}, {}, {}, {}, {}, {}, { null }, {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}, { _, _ -> },
                    ),
                )
            }
        }
    }

    private fun shot(name: String, width: Int, height: Int, scale: Float = 2f, content: @Composable () -> Unit) {
        ImageComposeScene((width * scale).toInt(), (height * scale).toInt(), Density(scale)) {
            CompositionLocalProvider(LocalAerieWindows provides windows) {
                AerieTheme { Box(Modifier.fillMaxSize().background(AerieColors.canvas)) { content() } }
            }
        }.let { scene ->
            try {
                scene.render(0)
                Thread.sleep(300)
                scene.render(500_000_000)
                val image = scene.render(1_000_000_000)
                File(out, "$name.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
            } finally {
                scene.close()
            }
        }
    }
}

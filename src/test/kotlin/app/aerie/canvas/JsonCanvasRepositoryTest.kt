package app.aerie.canvas

import app.aerie.canvas.domain.BoardRule
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.CanvasBackground
import app.aerie.canvas.domain.CodeOwner
import app.aerie.canvas.domain.Collect
import app.aerie.canvas.domain.TerminalConfig
import app.aerie.canvas.domain.Tint
import app.aerie.canvas.domain.WorkspaceCode
import app.aerie.canvas.infrastructure.JsonCanvasRepository
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class JsonCanvasRepositoryTest {
    private val dir = Files.createTempDirectory("aerie-canvas").toFile()

    @AfterTest fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test fun `automatic boards, where a workspace came from and the background round-trip`() {
        val running = BoardId("a_running")
        val questions = BoardId("a_questions")
        val term = TerminalId("t_1")
        val canvas = Canvas()
            .createBoard(running, "Running", WorldPoint(0f, 0f)).canvas
            .createBoard(questions, "Questions", WorldPoint(1200f, 0f)).canvas
            .addWorkspace(running, term, "Refund API", TerminalConfig("claude", "~/repo")).canvas
            .setBoardRule(questions, BoardRule(Collect.NeedsInput, sendBack = false)).canvas
            .collect(term, Collect.NeedsInput).canvas
            .setBackground(CanvasBackground(CanvasBackground.Pattern.Grid, Tint.Teal, "bg_0123abcd.png")).canvas

        val file = File(dir, "canvas.json")
        JsonCanvasRepository(file).save(canvas)
        val loaded = JsonCanvasRepository(file).load()!!

        assertEquals(BoardRule(Collect.NeedsInput, sendBack = false), loaded.board(questions)!!.rule)
        assertEquals(running, loaded.findWorkspace(term)!!.second.cameFrom)
        assertEquals(CanvasBackground(CanvasBackground.Pattern.Grid, Tint.Teal, "bg_0123abcd.png"), loaded.background)
    }

    @Test fun `who owns a workspace's code round-trips, and an unknown owner counts as external`() {
        val running = BoardId("a_running")
        val ours = TerminalId("t_ours")
        val theirs = TerminalId("t_theirs")
        val code = WorkspaceCode("/repo", "aerie/a", "main", "/repo.aerie-worktrees/a")
        val canvas = Canvas()
            .createBoard(running, "Running", WorldPoint(0f, 0f)).canvas
            .addWorkspace(running, ours, "Ours", TerminalConfig("claude", "~"), code = code).canvas
            .addWorkspace(running, theirs, "Theirs", TerminalConfig("claude", "~"), code = code.copy(branch = "ws/b", owner = CodeOwner.External, slug = "b")).canvas

        val file = File(dir, "canvas.json")
        JsonCanvasRepository(file).save(canvas)
        val loaded = JsonCanvasRepository(file).load()!!
        assertEquals(CodeOwner.Aerie, loaded.findWorkspace(ours)!!.second.code!!.owner)
        assertEquals(CodeOwner.External, loaded.findWorkspace(theirs)!!.second.code!!.owner)
        assertEquals("b", loaded.findWorkspace(theirs)!!.second.code!!.slug)
        assertNull(loaded.findWorkspace(ours)!!.second.code!!.slug)

        file.writeText(file.readText().replace("\"owner\": \"aerie\"", "\"owner\": \"someone\""))
        assertEquals(CodeOwner.External, JsonCanvasRepository(file).load()!!.findWorkspace(ours)!!.second.code!!.owner)
    }
}

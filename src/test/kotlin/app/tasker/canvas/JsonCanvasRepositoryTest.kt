package app.tasker.canvas

import app.tasker.canvas.domain.BoardRule
import app.tasker.canvas.domain.Canvas
import app.tasker.canvas.domain.CanvasBackground
import app.tasker.canvas.domain.Collect
import app.tasker.canvas.domain.TerminalConfig
import app.tasker.canvas.domain.Tint
import app.tasker.canvas.infrastructure.JsonCanvasRepository
import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class JsonCanvasRepositoryTest {
    private val dir = Files.createTempDirectory("tasker-canvas").toFile()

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
}

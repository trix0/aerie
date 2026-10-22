package app.aerie.canvas

import app.aerie.canvas.application.AutoBoards
import app.aerie.canvas.domain.BoardRule
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.Collect
import app.aerie.canvas.domain.TerminalConfig
import app.aerie.monitoring.domain.SessionStatus.Error
import app.aerie.monitoring.domain.SessionStatus.Idle
import app.aerie.monitoring.domain.SessionStatus.NeedsInput
import app.aerie.monitoring.domain.SessionStatus.Starting
import app.aerie.monitoring.domain.SessionStatus.Working
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AutoBoardsTest {
    private val running = BoardId("a_running")
    private val questions = BoardId("a_questions")
    private val review = BoardId("a_review")
    private val term = TerminalId("t_1")

    private fun canvas(sendBack: Boolean = true) = Canvas()
        .createBoard(running, "Running", WorldPoint(0f, 0f)).canvas
        .createBoard(questions, "Questions", WorldPoint(1200f, 0f)).canvas
        .createBoard(review, "Review", WorldPoint(2400f, 0f)).canvas
        .addWorkspace(running, term, "Refund API", TerminalConfig("claude", "~/repo")).canvas
        .setBoardRule(questions, BoardRule(Collect.NeedsInput, sendBack)).canvas
        .setBoardRule(review, BoardRule(Collect.Finished)).canvas

    private fun Canvas.boardOf(id: TerminalId = term) = findWorkspace(id)!!.first.id
    private fun Canvas.react(from: app.aerie.monitoring.domain.SessionStatus?, to: app.aerie.monitoring.domain.SessionStatus) =
        AutoBoards.react(this, term, from, to).canvas

    @Test fun `a workspace needing input moves to the collecting board and back once answered`() {
        val asked = canvas().react(Working, NeedsInput)
        assertEquals(questions, asked.boardOf())
        assertEquals(running, asked.findWorkspace(term)!!.second.cameFrom)

        val answered = asked.react(NeedsInput, Working)
        assertEquals(running, answered.boardOf())
        assertNull(answered.findWorkspace(term)!!.second.cameFrom)
    }

    @Test fun `finished work goes to review, and new work sends it back`() {
        val done = canvas().react(Working, Idle)
        assertEquals(review, done.boardOf())
        assertEquals(running, done.react(Idle, Working).boardOf())
        assertEquals(running, canvas().react(NeedsInput, Idle).boardOf(), "answering is not finishing")
    }

    @Test fun `moving on from one automatic board to the next keeps the user's board`() {
        val inReview = canvas().react(Working, NeedsInput).react(NeedsInput, Working).react(Working, Idle)
        val asked = inReview.react(Idle, NeedsInput)
        assertEquals(questions, asked.boardOf())
        assertEquals(running, asked.findWorkspace(term)!!.second.cameFrom)
    }

    @Test fun `without send back, or once the user moved it, a workspace stays`() {
        assertEquals(questions, canvas(sendBack = false).react(Working, NeedsInput).react(NeedsInput, Working).boardOf())

        val asked = canvas().react(Working, NeedsInput)
        val placed = asked.moveWorkspace(term, review, WorldPoint(2450f, 100f)).canvas
        assertNull(placed.findWorkspace(term)!!.second.cameFrom, "the user's move wins")
    }

    @Test fun `nothing moves without a collecting board, and a deleted origin keeps it where it is`() {
        val plain = Canvas().createBoard(running, "Running", WorldPoint(0f, 0f)).canvas
            .addWorkspace(running, term, "x", TerminalConfig("", "~")).canvas
        assertEquals(running, plain.react(Working, Error).boardOf())

        val asked = canvas().react(Working, NeedsInput).removeBoard(running).canvas
        assertEquals(questions, asked.react(NeedsInput, Starting).boardOf())
    }

    @Test fun `statuses map to what boards collect`() {
        assertEquals(Collect.NeedsInput, AutoBoards.reached(Working, NeedsInput))
        assertEquals(Collect.Finished, AutoBoards.reached(Working, Idle))
        assertNull(AutoBoards.reached(Starting, Idle))
        assertEquals(Collect.Stopped, AutoBoards.reached(Working, Error))
    }
}

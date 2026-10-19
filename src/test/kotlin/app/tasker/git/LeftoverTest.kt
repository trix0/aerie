package app.tasker.git

import app.tasker.git.domain.Leftover
import kotlin.test.Test
import kotlin.test.assertEquals

class LeftoverTest {
    @Test fun `unused tasker branches and folders are paired by name`() {
        val found = Leftover.find(
            branches = listOf("main", "tasker/a", "tasker/b", "tasker/c", "feature/x"),
            folders = listOf("a", "c", "d"),
            usedBranches = setOf("tasker/c"),
            usedFolders = setOf("c"),
        )
        assertEquals(listOf(Leftover("a", "tasker/a", "a"), Leftover("b", "tasker/b", null), Leftover("d", null, "d")), found)
    }

    @Test fun `a free folder named like a used branch belongs to that workspace`() {
        assertEquals(emptyList(), Leftover.find(listOf("tasker/a"), listOf("a"), usedBranches = setOf("tasker/a"), usedFolders = setOf("a-2")))
        assertEquals(emptyList(), Leftover.find(listOf("tasker/a"), emptyList(), usedBranches = setOf("tasker/b"), usedFolders = setOf("a")))
    }
}

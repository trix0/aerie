package app.tasker.git

import app.tasker.git.domain.Leftover
import kotlin.test.Test
import kotlin.test.assertEquals

class LeftoverTest {
    @Test fun `unused aerie branches and folders are paired by name`() {
        val found = Leftover.find(
            branches = listOf("main", "aerie/a", "aerie/b", "aerie/c", "feature/x"),
            folders = listOf("a", "c", "d"),
            usedBranches = setOf("aerie/c"),
            usedFolders = setOf("c"),
        )
        assertEquals(listOf(Leftover("a", "aerie/a", "a"), Leftover("b", "aerie/b", null), Leftover("d", null, "d")), found)
    }

    @Test fun `a free folder named like a used branch belongs to that workspace`() {
        assertEquals(emptyList(), Leftover.find(listOf("aerie/a"), listOf("a"), usedBranches = setOf("aerie/a"), usedFolders = setOf("a-2")))
        assertEquals(emptyList(), Leftover.find(listOf("aerie/a"), emptyList(), usedBranches = setOf("aerie/b"), usedFolders = setOf("a")))
    }
}

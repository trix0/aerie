package app.tasker.git

import app.tasker.git.domain.WorkspaceNaming
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WorkspaceNamingTest {
    @Test fun `titles become short plain names`() {
        assertEquals("fix-the-login-bug", WorkspaceNaming.slug("  Fix the Login bug! "))
        assertEquals("cafe-menu", WorkspaceNaming.slug("Café menu"))
        assertEquals("workspace", WorkspaceNaming.slug("✨ / ✨"))
    }

    @Test fun `long titles are cut without a trailing dash`() {
        val slug = WorkspaceNaming.slug("a".repeat(39) + " and more words")
        assertTrue(slug.length <= 40)
        assertTrue(!slug.endsWith("-"))
    }

    @Test fun `a taken branch or folder gets a number`() {
        assertEquals("refund-api", WorkspaceNaming.pick("Refund API", emptySet(), emptySet()))
        assertEquals("refund-api-2", WorkspaceNaming.pick("Refund API", setOf("tasker/refund-api"), emptySet()))
        assertEquals("refund-api-3", WorkspaceNaming.pick("Refund API", setOf("tasker/refund-api"), setOf("Refund-API-2")))
    }

    @Test fun `branches live under the tasker prefix`() = assertEquals("tasker/x", WorkspaceNaming.branchFor("x"))
}

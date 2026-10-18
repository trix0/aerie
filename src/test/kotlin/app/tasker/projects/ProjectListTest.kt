package app.tasker.projects

import app.tasker.projects.domain.Project
import app.tasker.projects.domain.ProjectList
import app.tasker.shared.kernel.PresetId
import app.tasker.shared.kernel.ProjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame

class ProjectListTest {
    private val a = ProjectId("p_a")
    private val b = ProjectId("p_b")
    private val c = ProjectId("p_c")
    private val three = ProjectList(listOf(Project(a, "A"), Project(b, "B", "/r/b", "trunk"), Project(c, "C")), b)

    @Test fun `starts with one plain Default project`() {
        val list = ProjectList.initial(a)
        assertEquals(listOf(Project(a, "Default")), list.projects)
        assertEquals(a, list.activeId)
    }

    @Test fun `the active project must be in the list`() {
        assertFailsWith<IllegalArgumentException> { ProjectList(listOf(Project(a, "A")), b) }
    }

    @Test fun `adding a project makes it active`() {
        val list = ProjectList.initial(a).add(Project(b, "B"))
        assertEquals(b, list.activeId)
        assertEquals(2, list.projects.size)
        assertFailsWith<IllegalArgumentException> { list.add(Project(b, "again")) }
    }

    @Test fun `switching to an unknown project changes nothing`() {
        assertSame(three, three.switchTo(ProjectId("p_nope")))
        assertEquals(c, three.switchTo(c).activeId)
    }

    @Test fun `update trims values, ignores blank names and clears a blank base branch`() {
        val list = three.update(b, name = "  ", baseBranch = " ", defaultPresetId = PresetId("ps_claude"))
        assertEquals(Project(b, "B", "/r/b", null, PresetId("ps_claude")), list.find(b))
        assertEquals("develop", three.update(b, baseBranch = "develop").find(b)!!.baseBranch)
        assertEquals("trunk", three.update(b, name = "Shop").find(b)!!.baseBranch)
        assertEquals("Shop", three.update(b, name = " Shop ").find(b)!!.name)
    }

    @Test fun `removing the active project activates the one before it`() {
        val list = three.remove(b)
        assertEquals(listOf(a, c), list.projects.map { it.id })
        assertEquals(a, list.activeId)
        assertEquals(c, ProjectList(three.projects, a).remove(a).let { it.remove(b) }.activeId)
    }

    @Test fun `removing another project keeps the active one`() {
        assertEquals(b, three.remove(c).activeId)
        assertNull(three.remove(c).find(c))
    }

    @Test fun `the last project cannot be removed`() {
        val one = ProjectList.initial(a)
        assertFalse(one.canRemove(a))
        assertSame(one, one.remove(a))
    }
}

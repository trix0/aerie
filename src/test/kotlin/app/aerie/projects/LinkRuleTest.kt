package app.aerie.projects

import app.aerie.projects.domain.LinkRule
import app.aerie.ui.terminal.linkAt
import app.aerie.ui.terminal.linksIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LinkRuleTest {
    private val jira = LinkRule("INT-{number}", "https://jira.example.com/browse/")

    @Test fun `a Jira key becomes a link to the issue`() {
        val found = jira.find("Fixed in INT-14074, see also INT-2.")
        assertEquals(listOf("https://jira.example.com/browse/INT-14074", "https://jira.example.com/browse/INT-2"), found.map { it.second })
        assertEquals(9..17, found.first().first)
    }

    @Test fun `only whole words match`() {
        assertEquals(emptyList(), jira.find("XINT-14074 INT-12a INT-").map { it.second })
    }

    @Test fun `match placeholder, regex and word patterns`() {
        assertEquals("https://x.io/i/INT-5?x=1", LinkRule("INT-{number}", "https://x.io/i/{match}?x=1").find("INT-5").single().second)
        assertEquals("https://gh/PR-12", LinkRule("/PR-\\d+/", "https://gh/").find("PR-12 merged").single().second)
        assertEquals("https://w/feat-a_b", LinkRule("{word}", "https://w/").find("feat-a_b").single().second)
    }

    @Test fun `the link can put the match, or just its parts, anywhere`() {
        assertEquals("https://jira.com/browse/INT-7/select", LinkRule("INT-{number}", "https://jira.com/browse/{match}/select").find("INT-7").single().second)
        assertEquals("https://gh/o/r/issues/42", LinkRule("#{number}", "https://gh/o/r/issues/{number}").find("see #42").single().second)
        assertEquals("https://x/ab/12", LinkRule("{word}:{number}", "https://x/{word}/{number}").find("ab:12").single().second)
        assertEquals("https://x/12?k=PR", LinkRule("/(PR)-(\\d+)/", "https://x/{2}?k={1}").find("PR-12").single().second)
        assertEquals("https://x/INT-7/select", LinkRule("INT-{number}", "https://x/{match}/select").linkFor("INT-7"))
    }

    @Test fun `unusable rules say why and find nothing`() {
        assertNotNull(LinkRule("/[/", "https://x").problem)
        assertNotNull(LinkRule("INT-{number}", "").problem)
        assertNotNull(LinkRule("/x*/", "https://x").problem) // also matches empty text
        assertNull(jira.problem)
        assertEquals(emptyList(), LinkRule("/[/", "https://x").find("[").map { it.second })
    }

    @Test fun `terminal lines get rule links next to web links, not inside them`() {
        val line = "INT-7 at https://jira.example.com/browse/INT-7 done"
        val links = linksIn(line, listOf(jira))
        assertEquals(listOf("https://jira.example.com/browse/INT-7", "https://jira.example.com/browse/INT-7"), links.map { it.url })
        assertEquals(2, links.size)
        assertEquals("https://jira.example.com/browse/INT-7", linkAt(line, 2, listOf(jira)))
        assertNull(linkAt("INT-7", 2))
    }
}

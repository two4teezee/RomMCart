package dev.rommcart.desktop.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Covers the note renderer's block parser — the part that's pure logic and easy to regress. */
class MarkdownTest {

    private val doc = """
        # Heading one
        ## Heading two

        Plain paragraph with **bold**.
        Second line of same paragraph.

        > A quote
        > spanning lines

        - bullet one
        - [x] done task
        - [ ] open task

        1. first
        2. second

        ```
        fenced code
        ```

        | Col A | Col B |
        | --- | --- |
        | 1 | 2 |

        ---

        Trailing paragraph.
    """.trimIndent()

    @Test
    fun headingsCarryLevelAndText() {
        val headings = parseMarkdown(doc).filterIsInstance<MdHeading>()
        assertEquals(2, headings.size)
        assertEquals(1, headings[0].level)
        assertEquals("Heading one", headings[0].text)
        assertEquals(2, headings[1].level)
        assertEquals("Heading two", headings[1].text)
    }

    @Test
    fun paragraphKeepsItsLineBreaks() {
        val paragraphs = parseMarkdown(doc).filterIsInstance<MdParagraph>()
        assertTrue(paragraphs.any { it.text == "Plain paragraph with **bold**.\nSecond line of same paragraph." })
    }

    @Test
    fun consecutiveQuoteLinesMergeIntoOneBlock() {
        assertEquals("A quote\nspanning lines", parseMarkdown(doc).filterIsInstance<MdQuote>().single().text)
    }

    @Test
    fun taskListsRecordCheckedState() {
        val bullets = parseMarkdown(doc).filterIsInstance<MdList>().first().entries
        assertEquals(3, bullets.size)
        assertEquals(null, bullets[0].checked)
        assertEquals(true, bullets[1].checked)
        assertEquals("done task", bullets[1].text)
        assertEquals(false, bullets[2].checked)
        assertEquals("open task", bullets[2].text)
    }

    @Test
    fun orderedListsKeepTheirNumbering() {
        val ordered = parseMarkdown(doc).filterIsInstance<MdList>()[1].entries
        assertEquals("1.", ordered[0].marker)
        assertEquals("first", ordered[0].text)
        assertEquals("2.", ordered[1].marker)
    }

    @Test
    fun fencedCodeIsVerbatim() {
        assertEquals("fenced code", parseMarkdown(doc).filterIsInstance<MdCodeBlock>().single().code)
    }

    @Test
    fun tableSplitsIntoRows() {
        val table = parseMarkdown(doc).filterIsInstance<MdTable>().single()
        assertEquals(listOf("Col A", "Col B"), table.rows[0])
        assertEquals(listOf("1", "2"), table.rows[1])
    }

    @Test
    fun aBulletIsNotMistakenForAHorizontalRule() {
        assertTrue(parseMarkdown("- item").filterIsInstance<MdList>().isNotEmpty())
        assertTrue(parseMarkdown("---").filterIsInstance<MdRule>().isNotEmpty())
    }

    @Test
    fun unterminatedCodeFenceStillClosesAtEndOfInput() {
        assertEquals("dangling", parseMarkdown("```\ndangling").filterIsInstance<MdCodeBlock>().single().code)
    }

    @Test
    fun plainTextSurvivesAsAParagraph() {
        assertEquals("just words", parseMarkdown("just words").filterIsInstance<MdParagraph>().single().text)
    }
}

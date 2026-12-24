package com.traininghub.app

import com.traininghub.app.ui.components.MarkdownBlock
import com.traininghub.app.ui.components.MarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `parses Gemini coach headings, dividers, bullets, and inline bold`() {
        val sample = """
            Here is the breakdown of your latest session on **December 22** (16 min, 6 intervals):

            ---

            ### 1. Sprint Cadence (80 RPM avg / 78 RPM min)
            * **On Target:** You hit your **80 RPM baseline target** right on the nose.
            * **Interval Consistency:** Floor was **78 RPM**.
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(sample)
        assertEquals(5, blocks.size)
        assertTrue(blocks[0] is MarkdownBlock.Paragraph)
        assertTrue(blocks[1] is MarkdownBlock.Divider)
        assertEquals(MarkdownBlock.Heading(3, "1. Sprint Cadence (80 RPM avg / 78 RPM min)"), blocks[2])
        assertTrue(blocks[3] is MarkdownBlock.BulletItem)
        assertTrue(blocks[4] is MarkdownBlock.BulletItem)

        val inline = MarkdownParser.parseInline("**On Target:** You hit **80 RPM**.")
        assertEquals("On Target: You hit 80 RPM.", inline.text)
        assertEquals(2, inline.spanStyles.size)
    }

    @Test
    fun `parses markdown table blocks`() {
        val md = """
            | Lift | Best | Latest |
            | --- | --- | --- |
            | Bench | 258 lb | 251 lb |
            | Deadlift | 340 lb | 336 lb |
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(md)
        assertEquals(1, blocks.size)
        val table = blocks.first() as MarkdownBlock.Table
        assertEquals(listOf("Lift", "Best", "Latest"), table.headers)
        assertEquals(2, table.rows.size)
        assertEquals("340 lb", table.rows[1][1])
    }
}

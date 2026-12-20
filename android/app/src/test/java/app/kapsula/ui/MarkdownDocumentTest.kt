package app.kapsula.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownDocumentTest {

    @Test
    fun parsesCanonicalMarkdownIntoVisualBlocks() {
        val md = """
            # Weekly Plan

            Intro **bold** paragraph.

            - [ ] Test UI
            - [x] Configure sync
            - Bullet item
            1. First step
            2. Second step
            > Quoted line

            | Module | Status |
            | --- | --- |
            | Server | Ready |
            | Android | Tested |

            ```kotlin
            val x = 1
            ```
        """.trimIndent()

        val blocks = MarkdownDocument.parse(md)
        val kinds = blocks.map { it.kind }
        assertTrue(BlockKind.HEADING_1 in kinds)
        assertTrue(BlockKind.PARAGRAPH in kinds)
        assertTrue(BlockKind.CHECKLIST in kinds)
        assertTrue(BlockKind.BULLET in kinds)
        assertTrue(BlockKind.NUMBERED in kinds)
        assertTrue(BlockKind.QUOTE in kinds)
        assertTrue(BlockKind.TABLE in kinds)
        assertTrue(BlockKind.CODE in kinds)

        val checklist = blocks.first { it.kind == BlockKind.CHECKLIST }.listItems()
        assertEquals(2, checklist.size)
        assertFalse(checklist[0].checked)
        assertEquals("Test UI", checklist[0].text)
        assertTrue(checklist[1].checked)
        assertEquals("Configure sync", checklist[1].text)

        val numbered = blocks.first { it.kind == BlockKind.NUMBERED }.listItems()
        assertEquals(listOf("First step", "Second step"), numbered.map { it.text })

        val table = blocks.first { it.kind == BlockKind.TABLE }.table!!
        assertEquals(listOf("Module", "Status"), table.header)
        assertEquals(listOf(listOf("Server", "Ready"), listOf("Android", "Tested")), table.rows)

        val code = blocks.first { it.kind == BlockKind.CODE }
        assertEquals("kotlin", code.language)
        assertEquals("val x = 1", code.code)
    }

    @Test
    fun serializesVisualBlocksIntoStandardCommonMark() {
        val md = "# Title\n\nParagraph\n- item\n- [ ] todo\n- [x] done\n1. one\n> quote\n\n| A | B |\n| --- | --- |\n| 1 | 2 |\n\n```\ncode\n```"
        val blocks = MarkdownDocument.parse(md)
        val out = MarkdownDocument.serialize(blocks)
        assertTrue(out.contains("# Title"))
        assertTrue(out.contains("- item"))
        assertTrue(out.contains("- [ ] todo\n- [x] done"))
        assertTrue(out.contains("1. one"))
        assertTrue(out.contains("> quote"))
        assertTrue(out.contains("| A | B |"))
        assertTrue(out.contains("```\ncode\n```"))
        assertFalse(out.contains("•"))
        assertFalse(out.contains("☐"))
        assertFalse(out.contains("☑"))
        // Distinct blocks are separated by a blank line.
        assertTrue(out.contains("# Title\n\nParagraph"))
        // Round-trip must be stable.
        assertEquals(out, MarkdownDocument.serialize(MarkdownDocument.parse(out)))
    }

    @Test
    fun legacyPictogramMarkersAreAcceptedAndNormalizedToStandardMarkdown() {
        val legacy = "• First\n☐ Task\n☑ Done\n- [ ] Standard\n- [x] Standard done"
        val blocks = MarkdownDocument.parse(legacy)
        assertEquals(2, blocks.size)
        assertEquals(BlockKind.BULLET, blocks[0].kind)
        assertEquals(BlockKind.CHECKLIST, blocks[1].kind)
        assertEquals(4, blocks[1].listItems().size)
        val out = MarkdownDocument.serialize(blocks)
        assertEquals("- First\n\n- [ ] Task\n- [x] Done\n- [ ] Standard\n- [x] Standard done", out)
        assertFalse(out.contains("•"))
        assertFalse(out.contains("☐"))
        assertFalse(out.contains("☑"))
    }

    @Test
    fun parsesEncryptedAttachmentImageBlocksAndRoundTrips() {
        val md = "Before\n\n![photo.jpg](kapsula-attachment://abc-123)\n\nAfter"
        val blocks = MarkdownDocument.parse(md)
        val image = blocks.first { it.kind == BlockKind.IMAGE }
        assertEquals("photo.jpg", image.imageAlt)
        assertEquals("abc-123", image.imageId)
        val out = MarkdownDocument.serialize(blocks)
        assertEquals(md, out)
    }

    @Test
    fun tableEditingAddsUpdatesRemovesRowsAndColumns() {
        val table = MdTable(
            header = listOf("Name", "Value"),
            rows = listOf(listOf("A", "1"))
        )
        val withRow = table.addRow()
        assertEquals(2, withRow.rows.size)
        assertEquals(listOf("", ""), withRow.rows[1])

        // Display row 2 is the newly appended data row.
        val withCell = withRow.withCell(2, 0, "B").withCell(2, 1, "2")
        assertEquals("B", withCell.cell(2, 0))
        assertEquals("2", withCell.cell(2, 1))

        val withCol = withCell.addColumn().withCell(0, 2, "Note")
        assertEquals(3, withCol.columns)
        assertEquals("Note", withCol.header[2])

        val removedCol = withCol.removeColumn(2)
        assertEquals(2, removedCol.columns)

        val removedRow = withCell.removeRow(2)
        assertEquals(1, removedRow.rows.size)
        assertEquals(listOf(listOf("A", "1")), removedRow.rows)

        val rendered = MarkdownDocument.renderTable(withCell)
        assertEquals("| Name | Value |\n| --- | --- |\n| A | 1 |\n| B | 2 |", rendered)
    }

    @Test
    fun tableInsertsRowBelowAndColumnRightAtCursorPosition() {
        val table = MdTable(
            header = listOf("H1", "H2"),
            rows = listOf(
                listOf("r1c1", "r1c2"),
                listOf("r2c1", "r2c2")
            )
        )

        // Add row below header (row = 0) inserts at data row index 0.
        val afterHeader = table.addRowAfter(0)
        assertEquals(3, afterHeader.rows.size)
        assertEquals(listOf("", ""), afterHeader.rows[0])
        assertEquals(listOf("r1c1", "r1c2"), afterHeader.rows[1])

        // Add row below data row 1 inserts between row 1 and row 2.
        val afterRow1 = table.addRowAfter(1)
        assertEquals(listOf("r1c1", "r1c2"), afterRow1.rows[0])
        assertEquals(listOf("", ""), afterRow1.rows[1])
        assertEquals(listOf("r2c1", "r2c2"), afterRow1.rows[2])

        // Add column to the right of col 0 inserts at col index 1.
        val afterCol0 = table.addColumnAfter(0)
        assertEquals(listOf("H1", "", "H2"), afterCol0.header)
        assertEquals(listOf("r1c1", "", "r1c2"), afterCol0.rows[0])
        assertEquals(listOf("r2c1", "", "r2c2"), afterCol0.rows[1])
    }

    @Test
    fun blockKeyIsStableForIdenticalContentAndChangesWhenEdited() {
        val a = MdBlock(BlockKind.PARAGRAPH, text = "Locked line")
        val b = MdBlock(BlockKind.PARAGRAPH, text = "Locked line")
        val c = MdBlock(BlockKind.PARAGRAPH, text = "Changed line")
        assertEquals(MarkdownDocument.blockKey(a), MarkdownDocument.blockKey(b))
        assertNotNull(MarkdownDocument.blockKey(a))
        assertTrue(MarkdownDocument.blockKey(a) != MarkdownDocument.blockKey(c))
    }

    @Test
    fun malformedTableWithoutSeparatorStaysPlainParagraph() {
        val md = "| Not a table |\n| Another line |"
        val blocks = MarkdownDocument.parse(md)
        assertTrue(blocks.all { it.kind != BlockKind.TABLE })
        assertNull(blocks.firstOrNull { it.kind == BlockKind.TABLE })
    }

    @Test
    fun parsesAndSerializesHeadingsH4ToH6() {
        val md = "#### Level 4\n\n##### Level 5\n\n###### Level 6"
        val blocks = MarkdownDocument.parse(md)
        assertEquals(
            listOf(BlockKind.HEADING_4, BlockKind.HEADING_5, BlockKind.HEADING_6),
            blocks.map { it.kind }
        )
        assertEquals(listOf("Level 4", "Level 5", "Level 6"), blocks.map { it.text })
        assertTrue(blocks.all { it.isPlainText })
        assertEquals(md, MarkdownDocument.serialize(blocks))
    }

    @Test
    fun parsesAndSerializesReferenceLinkDefinitions() {
        val md = """
            Read the [guide][1] and [spec][spec-ref].

            ```
            [ignored]: https://not-a-link.invalid
            ```

            [1]: https://example.com/guide
            [spec-ref]: https://example.com/spec "Spec Title"
        """.trimIndent()

        val parsed = MarkdownDocument.parseWithRefs(md)
        assertEquals(2, parsed.blocks.size)
        assertEquals(BlockKind.PARAGRAPH, parsed.blocks[0].kind)
        assertEquals(BlockKind.CODE, parsed.blocks[1].kind)
        assertEquals(2, parsed.linkDefs.size)
        assertEquals("1", parsed.linkDefs[0].id)
        assertEquals("https://example.com/guide", parsed.linkDefs[0].url)
        assertEquals("spec-ref", parsed.linkDefs[1].id)
        assertEquals("Spec Title", parsed.linkDefs[1].title)

        val serialized = MarkdownDocument.serialize(parsed.blocks, parsed.linkDefs)
        assertEquals(md, serialized)
        assertEquals("2", MarkdownDocument.nextLinkDefId(listOf(MdLinkDef("1", "https://a.test"))))
    }

    @Test
    fun parsesAndSerializesNestedBulletAndNumberedLists() {
        val md = """
            - Top A
              - Sub A1
                - Sub A1a
            - Top B

            1) First
              1) Nested 1
              2) Nested 2
            2) Second
        """.trimIndent()

        val blocks = MarkdownDocument.parse(md)
        assertEquals(2, blocks.size)
        val bullet = blocks[0]
        assertEquals(BlockKind.BULLET, bullet.kind)
        assertEquals(listOf(0, 1, 2, 0), bullet.listItems().map { it.level })

        val numbered = blocks[1]
        assertEquals(BlockKind.NUMBERED, numbered.kind)
        assertEquals(NumberedListStyle.DECIMAL_PAREN, numbered.numberStyle)
        assertEquals(listOf(0, 1, 1, 0), numbered.listItems().map { it.level })
        assertEquals(listOf(1, 1, 2, 2), MarkdownDocument.computeListItemNumbers(numbered.listItems(), numbered.number))

        assertEquals(md, MarkdownDocument.serialize(blocks))
    }

    @Test
    fun indentOutdentToggleStyleAndEnterPreserveNestedLevels() {
        val initial = listOf(
            MdBlock(
                kind = BlockKind.NUMBERED,
                items = listOf(
                    MdListItem(id = "i0", text = "One", level = 0),
                    MdListItem(id = "i1", text = "Two", level = 0)
                )
            )
        )
        val indented = MarkdownDocument.indentListItem(initial, 0, 1)!!
        assertEquals(1, indented[0].listItems()[1].level)

        val styled = MarkdownDocument.toggleNumberedListStyle(indented, 0)!!
        assertEquals(NumberedListStyle.DECIMAL_PAREN, styled[0].numberStyle)

        val split = MarkdownDocument.splitListItemOnEnter(styled, 0, 1, "Two\nThree")!!
        assertEquals(3, split.blocks[0].listItems().size)
        assertEquals(1, split.blocks[0].listItems()[2].level)

        // Pressing Enter on an empty indented item outdents it instead of exiting the list
        val emptyIndented = listOf(
            MdBlock(
                kind = BlockKind.BULLET,
                items = listOf(
                    MdListItem(id = "b0", text = "Parent", level = 0),
                    MdListItem(id = "b1", text = "", level = 1)
                )
            )
        )
        val outdentedOnEnter = MarkdownDocument.splitListItemOnEnter(emptyIndented, 0, 1, "\n")!!
        assertEquals(BlockKind.BULLET, outdentedOnEnter.blocks[0].kind)
        assertEquals(0, outdentedOnEnter.blocks[0].listItems()[1].level)

        val outdented = MarkdownDocument.outdentListItem(indented, 0, 1)!!
        assertEquals(0, outdented[0].listItems()[1].level)
    }
}

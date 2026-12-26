package com.xnotes.core.text

import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.model.Document
import com.xnotes.core.model.Page
import com.xnotes.core.model.PagePattern
import com.xnotes.core.model.PageStyle
import com.xnotes.core.model.StickyNoteItem
import com.xnotes.core.model.TextItem
import com.xnotes.core.infinite.InfiniteDocument
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteTextTest {
    @Test fun extractsFlowTextBoxesStickyNotesAndMath() {
        val doc = Document()
        doc.flow.paragraphs.add(com.xnotes.core.text.Paragraph(mutableListOf(com.xnotes.core.text.Run("Flow paragraph"))))
        val page = Page(100.0, 100.0)
        page.items.add(TextItem(Pt(1.0, 1.0), 50.0, text = "text box", measurer = FakeTextMeasurer()))
        page.items.add(TextItem(Pt(1.0, 20.0), 50.0, text = "x^2", measurer = FakeTextMeasurer(), math = true))
        page.items.add(StickyNoteItem(com.xnotes.core.geometry.Rect(0.0, 0.0, 80.0, 80.0), text = "sticky words", measurer = FakeTextMeasurer()))
        doc.pages.add(page)
        val text = NoteText.fromDocument(doc)
        assertTrue(text.contains("Flow paragraph"))
        assertTrue(text.contains("text box"))
        assertTrue(text.contains("\$x^2\$"))
        assertTrue(text.contains("sticky words"))
    }

    @Test fun extractsCanvasText() {
        val doc = InfiniteDocument()
        val item = TextItem(Pt(1.0, 1.0), 50.0, text = "canvas label", measurer = FakeTextMeasurer())
        doc.add(item)
        assertTrue(NoteText.fromInfinite(doc).contains("canvas label"))
        assertFalse(NoteText.fromDocument(Document()).isNotBlank())
    }
}

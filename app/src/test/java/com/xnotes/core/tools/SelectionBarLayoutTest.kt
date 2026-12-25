package com.xnotes.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionBarLayoutTest {

    @Test fun aStoredBoxStyleBecomesChangeStyleInItsPlace() {
        val layout = SelectionBarLayout.fromRaw(listOf(listOf("delete" to true, "box_style" to true), listOf("change_style" to true)))
        assertEquals(listOf(SelectionAction.DELETE, SelectionAction.CHANGE_STYLE), layout.bar.take(2).map { it.action })
        assertEquals(1, (layout.bar + layout.more).count { it.action == SelectionAction.CHANGE_STYLE })
    }

    @Test fun movingAndTogglingKeepEveryActionOnce() {
        val moved = SelectionBarLayout.DEFAULT.moveItem(SelectionBarLayout.MORE, 0, SelectionBarLayout.BAR, 0)
        assertEquals(SelectionAction.AUDIO_RENAME, moved.bar.first().action)
        assertTrue(moved.more.none { it.action == SelectionAction.AUDIO_RENAME })
        assertEquals(SelectionAction.entries.size, (moved.bar + moved.more).size)
        val hidden = moved.toggleVisible(0, 0)
        assertEquals(false, hidden.bar.first().visible)
    }

    @Test fun unknownAndDuplicateIdsAreDroppedAndMissingActionsJoinTheirDefaults() {
        val raw = listOf(
            listOf("delete" to true, "nope" to true, "delete" to false),
            listOf("caption" to true, "caption" to false),
        )
        val layout = SelectionBarLayout.fromRaw(raw)
        assertEquals(1, (layout.bar + layout.more).count { it.action == SelectionAction.DELETE })
        assertEquals(1, (layout.bar + layout.more).count { it.action == SelectionAction.CAPTION })
        assertEquals(true, layout.more.single { it.action == SelectionAction.CAPTION }.visible)
        assertTrue((layout.bar + layout.more).any { it.action == SelectionAction.SEND_MATH_STUDIO })
    }
}

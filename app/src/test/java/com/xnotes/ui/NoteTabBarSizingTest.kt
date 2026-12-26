package com.xnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class NoteTabBarSizingTest {
    @Test fun dividesAvailableSpaceUntilMinimumWidth() {
        assertEquals(1, visibleTabSlots(800f, 1))
        assertEquals(2, visibleTabSlots(800f, 2))
        assertEquals(3, visibleTabSlots(800f, 3))
        assertEquals(5, visibleTabSlots(800f, 6))
    }

    @Test fun narrowScreenPreservesTapTargetsInsteadOfCompressingTabs() {
        assertEquals(2, visibleTabSlots(360f, 5))
        assertEquals(1, visibleTabSlots(280f, 1))
        assertEquals(1, visibleTabSlots(120f, 4))
    }

    @Test fun closingThirdOfFourMovesIndicatorToTheSurvivingTab() {
        val fourTabs = tabHighlightBounds(200f, 2)
        val afterClose = tabHighlightBounds(800f / 3f, 1)
        assertEquals(402f, fourTabs.first, 0.01f)
        assertEquals(800f / 3f + 2f, afterClose.first, 0.01f)
        assertEquals(800f / 3f - 4f, afterClose.second, 0.01f)
    }

    @Test fun selectedTabMergesTowardItsNeighbour() {
        assertEquals(TopBarMerge.RIGHT, topBarTabMerge(0, 3))
        assertEquals(TopBarMerge.LEFT, topBarTabMerge(1, 3))
        assertEquals(TopBarMerge.LEFT, topBarTabMerge(2, 3))
        assertEquals(TopBarMerge.NONE, topBarTabMerge(0, 1))
        assertEquals(TopBarMerge.NONE, topBarTabMerge(-1, 3))
        val first = tabSelectionBounds(200f, 0, 3)
        assertEquals(2f, first.x, 0.01f)
        assertEquals(200f, first.width, 0.01f)
        val middle = tabSelectionBounds(200f, 1, 3)
        assertEquals(198f, middle.x, 0.01f)
        assertEquals(200f, middle.width, 0.01f)
        assertEquals(TopBarMerge.LEFT, middle.merge)
    }
}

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

    @Test fun onlyTabsAtTheViewportEdgesCanJoinTheTray() {
        assertEquals(true to false, tabTouchesEdges(0, 3, 3))
        assertEquals(false to false, tabTouchesEdges(1, 3, 3))
        assertEquals(false to true, tabTouchesEdges(2, 3, 3))
        assertEquals(true to false, tabTouchesEdges(0, 6, 5))
        assertEquals(false to false, tabTouchesEdges(5, 6, 5))
        assertEquals(false to false, tabTouchesEdges(-1, 3, 3))
        assertEquals(true to true, tabTouchesEdges(0, 1, 1))
    }

    @Test fun joinedTabReachesAcrossTheInsetToTheTrayBoundary() {
        val alone = tabSelectionBounds(300f, 0, connectLeft = false, connectRight = false)
        assertEquals(2f, alone.x, 0.01f)
        assertEquals(296f, alone.width, 0.01f)
        val right = tabSelectionBounds(300f, 0, connectLeft = false, connectRight = true)
        assertEquals(2f, right.x, 0.01f)
        assertEquals(298f, right.width, 0.01f)
        val both = tabSelectionBounds(300f, 0, connectLeft = true, connectRight = true)
        assertEquals(0f, both.x, 0.01f)
        assertEquals(300f, both.width, 0.01f)
        val middle = tabSelectionBounds(300f, 1, connectLeft = false, connectRight = false)
        assertEquals(302f, middle.x, 0.01f)
        assertEquals(296f, middle.width, 0.01f)
    }
}

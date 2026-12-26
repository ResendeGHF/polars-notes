package com.xnotes.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanUiTest {
    @Test fun scanWorkspaceStacksOnPortraitPhones() {
        assertFalse(scanWide(360.dp, 800.dp))
        assertFalse(scanWide(320.dp, 640.dp))
    }

    @Test fun scanWorkspaceUsesSideBySideOnTabletsAndLandscapePhones() {
        assertTrue(scanWide(1024.dp, 768.dp))
        assertTrue(scanWide(768.dp, 1024.dp))
        assertTrue(scanWide(800.dp, 360.dp))
    }

    @Test fun veryNarrowShortWindowsStayStacked() {
        assertFalse(scanWide(480.dp, 360.dp))
    }
}

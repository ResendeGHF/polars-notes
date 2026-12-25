package com.xnotes.ui

import androidx.compose.ui.geometry.Rect
import com.xnotes.core.tools.ToolbarPaneInsets
import com.xnotes.settings.ToolbarLook
import org.junit.Assert.assertEquals
import org.junit.Test

class SharedToolbarOcclusionTest {
    @Test fun aGlassBandDockedOverThePageReservesItsBand() {
        val occlusion = SharedToolbarOcclusion()
        occlusion.bar = Rect(0f, 50f, 500f, 106f)
        assertEquals(
            ToolbarPaneInsets(top = 56.0),
            occlusion.insets(Rect(0f, 50f, 500f, 800f), ToolbarLook()),
        )
    }

    @Test fun aDockedBarOutsideThePageReservesNothing() {
        val occlusion = SharedToolbarOcclusion()
        occlusion.bar = Rect(0f, 0f, 500f, 42f)
        assertEquals(
            ToolbarPaneInsets(),
            occlusion.insets(Rect(0f, 42f, 500f, 800f), ToolbarLook()),
        )
    }
}

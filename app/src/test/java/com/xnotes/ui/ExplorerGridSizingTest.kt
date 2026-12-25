package com.xnotes.ui

import androidx.compose.ui.unit.dp
import com.xnotes.settings.TileSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The fixed grid tile width stays constant across the sidebar fold without spreading tiles apart. */
class ExplorerGridSizingTest {

    @Test fun collapsedSidebarFitsAnotherColumnAtTheSameTileWidth() {
        val screen = 960
        val columns = gridColumns(screen, TileSize.M)
        val expanded = 664.dp
        val collapsed = 848.dp
        val tile = gridTileWidth(expanded, collapsed, columns)
        assertEquals(4, columns)
        assertEquals(4, gridFitColumns(expanded, tile))
        assertEquals(5, gridFitColumns(collapsed, tile))
        val leftover = collapsed - (tile * 5 + 12.dp * 4)
        assertTrue("collapsed grid should leave no wide gaps", leftover < 24.dp)
        assertEquals(tile, gridTileWidth(expanded, collapsed, columns))
    }

    @Test fun compactDrawerKeepsTheBaseCellWidth() {
        val columns = gridColumns(720, TileSize.M)
        val width = 688.dp
        val tile = gridTileWidth(width, width, columns)
        assertEquals(gridCellWidth(width, columns), tile)
        assertEquals(columns, gridFitColumns(width, tile))
    }

    @Test fun smallerTilesStillKeepTheGapFixed() {
        val columns = gridColumns(800, TileSize.S)
        val expanded = 504.dp
        val collapsed = 688.dp
        val tile = gridTileWidth(expanded, collapsed, columns)
        assertEquals(columns, gridFitColumns(expanded, tile))
        assertTrue(gridFitColumns(collapsed, tile) >= columns)
        assertTrue(tile > 0.dp)
    }
}

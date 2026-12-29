package com.xnotes.ui

import com.xnotes.core.model.ImageData
import com.xnotes.core.model.PaintLayer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PaintSaveCleanupTest {

    private fun layer(id: Int, file: File) = PaintLayer(id, "Layer $id", image = ImageData(file, 10, 10))

    @Test fun racedSaveDeletesOnlyNewLayerFiles() {
        val dir = Files.createTempDirectory("xnotes-paint-cleanup").toFile()
        val reused = File(dir, "reused.png").apply { writeBytes(byteArrayOf(1)) }
        val existing = File(dir, "existing.png").apply { writeBytes(byteArrayOf(2)) }
        val fresh = File(dir, "fresh.png").apply { writeBytes(byteArrayOf(3)) }
        val previous = listOf(layer(1, reused), layer(2, existing))
        val created = listOf(layer(1, reused), layer(2, fresh))

        deleteNewPaintFiles(created, previous)

        // Unchanged layers reuse their previous file, which must survive a discarded save.
        assertTrue(reused.exists())
        assertTrue(existing.exists())
        // Only the new temp file created by the raced save is discarded.
        assertFalse(fresh.exists())
    }
}

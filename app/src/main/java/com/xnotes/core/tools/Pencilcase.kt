package com.xnotes.core.tools

import com.xnotes.canvas.TableToolDefaults
import com.xnotes.core.model.Rgba

/** A tool saved in the pencilcase: what it is, how it is set up and the ink it draws in. */
data class PencilcaseItem(
    val tool: Tool,
    val config: ToolConfig = ToolDefaults.configFor(tool),
    val shape: ShapeConfig = ShapeConfig(),
    val color: Rgba = InkPalette.DEFAULT,
    /** The table tool's size; its line colour is [color]. */
    val table: TableToolDefaults = DEFAULT_TABLE,
    /** What the user called it, shown on hover instead of the tool's name. */
    val name: String? = null,
) {
    /** What the item draws in: the tool's own colour when it has one, else the saved ink. */
    val shownColor: Rgba get() = config.colorOverride ?: color

    companion object {
        private val PENS = listOf(Tool.PEN, Tool.DASHED, Tool.CALLIGRAPHY, Tool.SPEED, Tool.TAPER, Tool.HIGHLIGHTER)

        /** Tools that can go in the pencilcase. */
        val TOOLS: Set<Tool> = (PENS + listOf(Tool.ERASER, Tool.TAPE, Tool.SHAPE, Tool.TABLE, Tool.MARKUP)).toSet()

        /** The fork's table tool has no persisted style beyond size; its colour is the saved ink. */
        val DEFAULT_TABLE = TableToolDefaults(cols = 3, rows = 3, width = 2.0)

        /** Keeps only what [tool] uses and settings store, so the same tool saved twice compares equal. */
        fun of(tool: Tool, config: ToolConfig, shape: ShapeConfig, color: Rgba, table: TableToolDefaults = DEFAULT_TABLE) = PencilcaseItem(
            tool,
            config = if (tool == Tool.SHAPE || tool == Tool.TABLE) ToolDefaults.configFor(tool) else config.copy(rgba = InkPalette.DEFAULT),
            shape = if (tool == Tool.SHAPE) shape else ShapeConfig(),
            color = if (tool == Tool.ERASER) InkPalette.DEFAULT else color,
            table = if (tool == Tool.TABLE) table else DEFAULT_TABLE,
        )
    }
}

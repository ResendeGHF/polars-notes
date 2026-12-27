# Tables and data

Polars has two table systems that share styling and data workflows:

1. **Native canvas/page tables (`TableItem`)** drawn directly on a paged page with the **Table** tool. They are movable/resizable objects with editable cells, row/column operations, OCR conversion, and data/maths hand-offs.
2. **Flow-text tables (`FlowTable`)** embedded inside typed flow text or rich text boxes. They reflow with paragraphs, participate in text selection/caret/IME/undo, and are inserted via the text format bar or `/table`.

Both use the same theme-derived solid surface language and numeric presentation rules. This page explains the controls, data flow, and technical details.

## Native table tool

### Settings popup

Tap **Table** on the note toolbar. Tapping the armed Table button again opens the real `TableConfigPopup`:

- **Columns** and **Rows** steppers choose the grid created by the next drag (clamped 1–64 rows/columns in the native model; flow tables default 3×3 with a 60×12 insert limit).
- **Colour** defaults to following the toolbar ink colour or can be pinned to an explicit colour.
- **Width**, **corner style/radius**, **lines**, **fill**, border/dash/gap, and glow/neon options style the table. Fill/border can be applied to just picked rows or columns from the table bars; cell-level fill/border overrides are supported when rows/columns are picked.
- **Done/outside tap** closes the popup and arms the Table tool.

### Creating and editing

- Drag a rectangle on the page with Table armed. The table is created at release with the chosen rows/columns; a preview follows the drag.
- **Inline cell editing:** tap (or double-tap/long-press as supported) a cell to open the in-place cell editor at that grid location. The editor uses the same font size/padding as the rendered cell, commits on outside tap/another cell tap, and records one undo step when the text changes. Ink on a cell can be converted/converted with the cell sheet.
- **Selection bars:** select a table to reveal quick actions: **Edit table cells**, **Send to Data lab**, **Send table to Matrix**, **Read table cells** (when handwritten ink is present), plus colour/fill/border/glow/width/layout controls. Table bars let you pick a whole row or column to style, insert/delete rows/columns, and drag handles to reorder/resize. Dragging column/row dividers adjusts widths/heights; dragging the corner/edges resizes the table.
- **Row/column operations:** add/remove rows and columns, insert above/below/left/right, reorder by drag, and resize. Limits prevent runaway grids (native `MAX_LINES = 64` per dimension; minimum cell size 12 page px).
- **Lock/copy/delete:** tables behave like other items for move, copy/cut/paste, lock, duplicate, delete, link, and group operations. They can be included in selection transforms; rotation/resize transforms keep text upright and readable.

### Look and rendering

Native tables and flow tables derive their default look from `TableVisualLook`:

- `surface` = opaque theme background/solid card;
- `headerFill` = solid mix of surface toward the accent (stronger in dark themes);
- `bandFill` = solid lightened surface for alternating body rows;
- `separator` = solid accent/surface mix for inner grid lines;
- `outerBorder` = solid accent-derived frame/margin edge;
- `accent` = theme accent used as the tint base.

Every fill is **opaque**; alternating rows are solid surface tones, not transparent bands over paper/ink. An explicit table **Tint** rebuilds the same solid family from the chosen tint via `TableVisualLook.withTint(tint)` (header and accent lines shift; fills stay opaque). User-chosen line colour, fill, border, per-cell styles and neon/glow still take precedence where set. Native cell grid lines use the separator shade (78% of stroke width, at least 1 px) with an accent outer frame by default.

### Numeric presentation and overflow

Native table cells use one consistent **right alignment** for every row (header included). Rendering in a cell:

1. Measure text at the cell's base font size, capped by cell height.
2. If the text is wider than the inner cell width (minus padding), shrink the font down to a minimum of 7 page px to fit long decimals/numbers.
3. If it still does not fit, replace the visible text with spreadsheet-style `#` marks filling the available width instead of clipping digits, wrapping, or showing `...`/partial glyphs. The real stored value remains unchanged in the model and is shown in the editor/copy output.

Text metrics are measured with the same `TextMeasurer` used for drawing, so measurement and painting agree across zooms/exports. Flow tables use the same numeric/alignment policy where applicable and share `TableStyle` (borders, padding, line width, header, banded rows, tint).

## Flow-text tables

### Inserting

- In rich text, use the format bar's **Table** action or type `/table` (optionally `/table 3x4` or `/table 3×4`) at a word start.
- The `TableDialog` sheet shows a live preview, row/column steppers, and style controls:
  - **Borders:** All, Outer, Horizontal, None.
  - **Padding:** 0–24 pt (default 4 pt).
  - **Line width:** 0.25–6 pt (default 0.75 pt).
  - **Line colour:** Auto (theme separator) or explicit colour.
  - **Header row** and **Banded rows** switches; when either is on, a **Tint** colour picker is offered.
  - **Default for new tables** saves the current size/style as the default for future inserts; **Reset** restores factory defaults.
- Tables cannot be nested inside tables; inserting inside another table is prevented. Tables inside text boxes are supported where flow layout allows; page breaks skip table cells.

### Editing and structure

- Place the caret in a cell and type; Tab/Shift+Tab or arrow navigation moves between cells; Enter creates a newline in a cell or a new row depending on context. Backspace/Delete edits text; table actions handle row/column/table deletion.
- Selecting a table or placing the caret inside it opens table edit chrome/context menu with **Edit table** (row/column add/delete/reorder and resize handles), **Style** (reopen `TableDialog` on this table), delete, and related actions. Resize handles change column width fractions (minimum 2% per column, table width 10%–100% of text column) and row minimum heights.
- All table mutations are recorded as one `FlowTableEdit` undo step; previewing a style while the dialog is open is committed as one undo step when the dialog closes.
- Flow table cell text is ordinary flow paragraph content tagged with cell positions (`cellStart`/`CellIndex`), so rich line layout, selection, IME composition, undo/redo, Markdown/LaTeX/code styling, and PDF/export rendering work through the shared flow engine.

## Table-cell handwriting and OCR

Native tables can read handwritten values:

- Select a table (or draw/write values in its cells) and use **Read table cells** (selection bar/table menu) or **Send table to Matrix Calculator** when cells still contain handwriting. Polars locates ink overlapping each cell, consumes only the recognized ink, and applies the resulting values atomically as one undoable edit.
- **Recognition mode:** table cells use fast plain-text recognition rather than the general formula transcriber. Values are parsed numeric-first; common fractions (`1/2`, `a/b`, stacked numeric fractions normalised) flatten to `a/b`; decimals, signs, scientific notation, and plain text are preserved. Empty/unreadable cells remain untouched or are reported.
- **Placement/match:** strokes are matched to the nearest cell/grid using cell bounds and stroke centroid/coverage; multi-stroke entries inside one cell are combined; stray scribbles outside cells are ignored. Cache keys include table/version and recognized ink revision so a table edit invalidates stale conversions.
- **OCR language/model:** table cell recognition uses the configured **Handwriting recognition language** (`Preferences → OCR`, default `pt-BR`) with ML Kit Digital Ink in plain-text mode rather than the formula model. It runs locally/offline once that language model is downloaded; model download follows the standard ML Kit behavior described in [Study, OCR, handwriting, and AI](study-ai.md). Cells with ink inside a table are also scheduled automatically about 900 ms after pen-up (unless a cell edit is active or the stroke is still moving) and the consumed strokes are replaced only if they are still present when OCR finishes.

## Cell editor sheet and data hand-off

**Edit table cells** opens a large Sponka-style sheet for the selected native table:

- Card fields for each cell with row/column steppers, add/remove row/column controls, and expressive cell entry; large tables are virtualized/scrollable.
- **Copy out:** copy the grid as **CSV**, **LaTeX** (`\begin{matrix}…\end{matrix}`/tabular form), or **Markdown** table text; numeric/CSV copy goes to the clipboard for spreadsheets or scripts.
- **Send to Data lab:** converts the table grid into the Data lab as numeric series/table layout. Rows/columns become series according to the Data lab parser (pairs, x/y/yerr/xerr or table layout); blank/non-numeric cells are skipped or preserved for TABLE mode. The Data lab can then plot, fit, smooth, and export a chart.
- **Send table to Matrix:** reads the table (converting handwritten cells automatically if needed), parses numeric cells into a matrix, and imports it into Math Studio's Matrix pane as a new named matrix for expressions (`det`, `inv`, products, decompositions). An empty/invalid grid reports an inline error.
- **Send to Matrix from flow table?** Flow tables can be selected/copied as CSV and pasted/imported into Matrix/Data lab; the native table selection actions are the one-tap path.

### Python, NumPy, and Polars tables

Python Notebook outputs of type `table` (including nested lists/arrays, NumPy arrays/matrices/tensors, and bundled Polars `DataFrame`s) can be placed natively on the note/canvas through **Place on canvas**/output actions:

- They become a real `TableItem` grid with headers/values (or a native table for vector/matrix/tensor outputs), not a screenshot.
- Output total rows may be capped for preview/storage (preview rows plus `total_rows` metadata); placing preserves the displayed rows/cells and respects table limits.
- Markdown output becomes a rich text box; Markdown tables inside it become flow tables; LaTeX becomes formula boxes; text becomes editable text boxes; images become resizable `ImageItem`s. See [Python Notebook](python-notebook.md).

## Data lab relationship

The Data lab is the charting/analysis sibling of tables:

- Import CSV/TSV/pasted text with PAIRS, XYERR, or TABLE interpretation; replace all series or append; multiple series, error bars, line/marker styles, fill, tangents, spline, smoothing, and fits (linear, polynomial, exponential, logarithmic, power, Gaussian) with equations and R².
- **Send to Data lab** from a table preserves numeric cells; non-numeric cells are skipped in numeric modes. Use TABLE mode to keep columns as labelled data.
- **Insert graph** exports the rendered chart as PNG to the active note/canvas; chart data series stay in Math Studio's Data lab snapshot.
- See [Math Studio and Calculator](math-studio.md#data-lab-tab) for syntax, scale, tick, palette, and fit details.

## Persistence and exports

- Native tables are `table` items in `.pnote`/`.pcanva` manifests: geometry, row/column counts, cell text, column widths/row heights, look/style (stroke/glow/fill/dashes), per-cell styles, and optional OCR/trim metadata survive save/load, companion sync, clipboard, undo, and PDF/image export. Tables inside encrypted folders are encrypted with the note.
- Flow tables are part of the document's flow model (`paragraphs`/`FlowTable` snapshots): widths, row minimum heights, `TableStyle` (padding, line colour/width, borders, header, banded, tint), and table width fraction. Style/tint are saved in the note and used by PDF export, text-to-handwriting conversion, and search/selection.
- **Limits:** native tables max 64 rows × 64 columns; flow insert defaults expose up to 60 rows × 12 columns; OCR/import/format copy caps rows/columns to prevent pathological payloads. Extremely long cell values are stored verbatim but display with shrink/`#` overflow; widen the column or use the cell sheet to inspect/copy the full value.

## Troubleshooting

- **Numbers show `#`:** the column is too narrow even at the 7 px fit minimum. Widen the column, reduce padding/font, or open **Edit table cells** to see/copy the full value. This is intentional spreadsheet overflow behaviour, not data loss.
- **Handwriting not recognized:** ensure ink is inside the cells and use **Read table cells** with the table selected. Very faint/overlapping strokes or non-numeric scribbles may be skipped; switch the OCR language in Preferences → OCR if needed. You can always type or paste values in the cell editor.
- **Send table to Matrix disabled:** select the table (or ink convertible to cells) first. Ensure cells contain numeric values; text-only grids fail matrix conversion.
- **Flow table not created:** `/table` works only at a word start with slash commands enabled and outside a text box if the box does not allow tables; use the format bar table action or a note text box.
- **Alternating rows look solid, not transparent:** that is the intended Sponka-style theme surface. Change the table tint/line/fill style in the table dialog; themes derive opaque shades automatically.
- **Table text clipped after export:** exports use the same shrink/`#` layout; widen columns or reduce text before exporting images/PDFs.

## Related pages

- [Notes, drawing, and pages](notes-and-drawing.md) — table tool context, selection, formatting bar, PDF export.
- [Math Studio and Calculator](math-studio.md) — Matrix and Data lab expression syntax and workflows.
- [Python Notebook](python-notebook.md) — generating native tables and images from Python/Polars/NumPy.
- [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md) — `math_matrix_insert_result`, `math_data_*`, and `math_python_run_cell` with `place_tables=true`.

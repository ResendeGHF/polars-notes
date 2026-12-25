# Home, files, imports, and exports

## Home and the sidebar

Home is the file browser and the root of the app. The sidebar jumps to collections and tools:

- **Home** — the notes folder.
- **Recent** — recently opened notes and canvases.
- **Templates** — saved note and page templates, including templates created from images or imported `.xtemplate` files.
- **Pinned** — folders pinned to the sidebar.
- **Colours** — folders/files grouped by colour labels.
- **Files** — the full storage tree.
- **Sync** — Google Drive sync status and controls.
- **Trash** — deleted items kept for the retention period you choose.
- **About** — app identity, **Interactive tutorial**, **Wiki**, updates, licenses, and project links.

Sidebar sections can be hidden in Preferences → Home and files. Home can open to the top folder, the last folder used, or the Recent and Pinned shelves.

## Explorer and organising

- **Layouts:** list, grid, gallery, column, and timeline layouts. Choose which layouts appear in the switcher and optionally remember a separate view per folder.
- **Sorting and display:** sort by name, modified, created, or size; toggle folder counts, extensions, dot files/folders, and date style.
- **Create:** New note, New canvas, New folder, encrypted folder, template, and file imports from the New button or Explorer menu.
- **Selection actions:** move, copy, cut, duplicate, merge notes, rename, delete, pin, colour-label, share, save a copy, export, and convert supported reader files to notes.
- **Search:** the quick filter and search panel find files by name, metadata, note text, abstracts, keywords, and tags. Explorer name/keyword search uses a local normalized inverted index (updated incrementally from folder metadata), so it answers quickly even in very large libraries. Search results can open directly or filter the explorer.
- **Trash:** deleted items stay for the chosen number of days (or forever); restore them or empty Trash permanently. Tabs of deleted files are closed automatically.
- **Colour names:** Preferences → Home and files lets you name each colour code so labels read as meaningful names.

## Creating and importing

- **New note:** choose a template, page style/size/orientation, colour, and optional AI-generated template.
- **New canvas:** choose a background pattern/size/colour; canvases are endless.
- **Import into an existing note:** append images, PDFs, files, or scanned pages.
- **Import files:** PDF, images, TXT, Markdown, Office formats (DOCX, PPTX, XLSX), CSV, HTML, EPUB, RTF, Samsung Notes `.sdocx`, and bundled templates.
- **PDF import policy:** Keep as PDF, convert to editable note, or ask each time (Preferences → Home and files).
- **Automatic `.sdocx` import:** when enabled, scans the notes folder recursively on app open/folder change, converts each Samsung Notes file to `.pnote`, and deletes the source only after the new note is written successfully.
- **Reading files:** open MD/DOCX/PPTX/XLSX/CSV/PDF in the read-only reader, then convert to a Polars note or print/export as PDF.

## Insert tools on a note or canvas

- **Camera / Image:** take a photo or choose images from storage.
- **Scan pages:** multi-page document scanning with automatic or draggable four-corner crop, Original/Grey/Ink/Enhanced filters, rotation, brightness/contrast, reorder/delete, and cascading insertion into pages or canvases. Trace from camera can save a filtered scan or hand it to Trace scan into strokes.
- **Image page:** place images across pages; insert stickers from your sticker library.
- **Audio:** record or attach audio files; transcriptions/links can be inserted on pages.
- **Note links:** create button cards from a page point to other notes/canvases or pages of this note; links open in a new tab or split pane and appear in the Graph. Links stay in the note, and the graph cache self-heals from opened notes and Graph rescans after reinstall or backup restore.
- **Clickable links:** link selected flow text, text boxes/items, or PDF text to a website or to a location in the current paged note; coordinate links use the page marker picker with pan/zoom/scroll navigation, red X cancel, and green check confirm.
- **Sticky notes:** insert movable post-it notes with typed text and freehand ink clipped to the paper; collapse to an icon, recolour, resize, and edit.
- **Text to handwriting:** convert typed text, a selected text box, TXT/Markdown/LaTeX files, or PDF pages into editable handwritten strokes/objects on fresh pages.
- **Math Studio instance:** insert a movable independent math workspace icon onto a page or canvas.
- **Scan pages and Trace camera** are documented in detail in [Study, OCR, handwriting, and AI](study-ai.md).

## Exports and sharing

- Export notes/canvases as **PDF**, **images**, **Markdown**, **LaTeX**, **`.sdocx`**, or **OpenPGP-encrypted `.pnote`** copies.
- PDF export optionally adds bookmarks from headings and can include linked notes.
- Share files with Android's share sheet; the desktop companion can share selected files over the local network.
- **Settings backup:** Preferences → About/backups can export/import a zip containing settings, preferences, imported fonts, templates, stickers, code themes, and other allowlisted appearance assets. Notes, encrypted folders, device-local state, and API keys/secrets are not included.

## Scan pages

- Open from **Insert → Scan pages** or the long-press context menu.
- Add pages from camera or gallery, auto-detect or drag four corners, tune with filters and brightness/contrast, rotate in quarter turns, reorder/delete, and insert all pages at once into a paged note or canvas.
- Each page uses a live preview; inserted pages cascade from the target page/canvas point.

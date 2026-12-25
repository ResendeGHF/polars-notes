# Preferences reference

Preferences changes apply immediately and save automatically. Use the search field at the top to find settings by name or description; each category page also has **Reset this page**.

## Appearance

- **App icon:** choose among the built-in launcher icons: **Classic** (polygon bear) plus **Blue**, **Green**, **Inverse**, **Orange**, **Pink**, **Purple**, **Red**, **Solid**, and **Yellow** atom icons. Each switches the real app-drawer alias. Android only allows built-in launcher icons to replace the app-drawer icon, so importing custom icons is not offered. More built-in options can be added in future updates.
- **Theme:** System, Dark, Light, or OLED black.
- **System colours / Colours:** use Android 12+ wallpaper colours or pick a custom accent and surface seed; Material styles Soft (Tonal Spot), Vivid (Vibrant), Original (Fidelity), Playful (Expressive), Fresh (Fruit Salad), Clean (Rainbow), Muted (Neutral), Grayscale (Monochrome).
- **Contrast:** reduced to high Material contrast.
- **Shape:** Sharp, Rounded, or Soft corners.
- **Liquid glass:** Android 12+ experimental blur behind chrome with tint Intensity (Home/canvas stay solid).

## Toolbar

- **Style:** Docked or Floating; position Top, Bottom, Left, or Right; size Compact, Regular, or Comfortable.
- **Workspaces:** The Toolbar page previews the current Polars Notes or Canvas toolbar. Configure toolbars opens a two-pane studio with a live device preview, Bar / Size & position / Elements tabs, searchable tool categories with descriptions, drag-and-drop sections and lanes, saved Polars workspaces, built-in templates, and shapes/connectors visibility.
- **Colours and shapes:** choose toolbar colour count and hide unused shapes/connectors.
- **Split toolbars:** share one split toolbar between notes and canvases or keep separate layouts; choose mixed/shared style.

## Pen and stylus

- **Side buttons 1 and 2:** action held (Eraser, Pan, Select, None) and click action (Undo, Redo, toggles, Previous page, Tool settings, Hide tabs, Debug, None).
- **Hover:** use an assigned Eraser/Pan button while hovering on supported pens.
- **Double-tap:** map stylus barrel double-tap to an action.
- **Shapes and rotation:** Snap held strokes to shapes; Snap rotation with a Step of Off, 1°, 15°, 30°, 45°, 90°, or 180° (also in the Select/Lasso modal).
- **Stylus calibration:** guided crosshair calibration plus X/Y offset fields/reset.
- **Stylus offset** corrects parallax between nib and drawn ink.

## Touch and keys

- **Draw with finger:** off means a finger pans and two fingers zoom/pinch; on allows finger drawing.
- **Momentum/scroll:** keep scrolling after flick.
- **Zoom lock pan:** single finger, double finger, or none while zoom is locked.
- **Multi-finger taps:** assign actions to two-, three-, and four-finger taps.
- **Volume keys turn pages.**
- **Palm rejection** and finger/eraser behaviour as exposed here.

## Notes

- **Start in fullscreen**, **Keep screen on**, **Open files in tabs**.
- **Page margin** (0 fits edge-to-edge) and **Hide page borders**.
- **Zoom limits:** min/max zoom percent for notes and separately for canvases.
- **Performance:** cache memory budget, tab memory budget (0 = automatic), front-buffering toggle for slower devices.

## New notes

- **Filename template:** date/time tokens `YYYY`, `MM`, `DD`, `HH`, `mm`, `ss` and `#` for the next free number; live preview.
- **Default page size/orientation** or custom width/height in millimetres, **page colour**, page template/pattern.
- **Invert colours by default** for new notes/canvases only; existing files unchanged.
- Defaults apply only to newly created notes.

## Text

- **Markdown shortcuts** (`#`, `-`, `**bold**`) and **Slash commands** at word start.
- **Detect equations** (`$...$`, `$$...$$`) and **Translate callout titles** (off keeps Note, Tip, Important, Warning, and Caution in English).
- **Default code language** and imported Helix `.toml` code theme.
- **Fonts:** import `.ttf`/`.otf` files into font pickers; remove custom fonts. Bundled families plus Sans/Serif/Mono/Hand generic tokens are available.

## Home and files

- Home opens to top folder, last folder, or Recent/Pinned shelves; choose default explorer layout and switcher layouts.
- Explorer: sidebar sections, per-folder views, folder counts, file extensions, hidden dot files/folders, date style, tap opens vs previews.
- **Colour names:** assign readable names to colour codes.
- **Trash retention days** (0 deletes immediately, `TRASH_FOREVER` keeps until emptied); **Import PDFs as** Ask/PDF/Note; auto-import `.sdocx` (off by default; deletes source only after successful write).
- **PDF heading bookmarks** on export.
- **Take photo / Scan pages / Read-only reader** settings related to imports.

## Sync

- **Sync downloads:** when opened or automatically; **sync interval** minutes (0 manual only); **Wi‑Fi only**.
- Drive folder connect/disconnect and status; encrypted-folder handling; sync log; desktop companion pairing.

## OCR

- **Handwriting language** selector and model download/delete.
- **Math formula model** install/remove.
- **LLM profiles:** named provider/model/endpoint/API key profiles, Light and Reasoning default pickers.
- **LLM optimizations:** RAG on/off, chunk size, top-K, embed-on-save, lazy note tools, chat window, rolling summary, send active selection, image extraction once, strip history images, max image edge, low detail, prompt caching, background model role, trim formatting, max output tokens, chat width.

## Security

- Encrypted folders/vaults, OpenPGP key management (generate/import/export/delete keys), encrypted note import/export, app lock/biometric options as available.

## Device

- Device/storage information, debug HUD, recording/sharing services, reset this page, reset everything. Reset everything returns preferences to defaults while keeping notes, imported fonts/code theme, and personal files.

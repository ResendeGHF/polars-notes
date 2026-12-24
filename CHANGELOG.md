# Changelog

## 1.0.03 — 2026-12-24

Version code: `108`

### Built-in app icons

- Added nine built-in atom launcher icons — **Blue**, **Green**, **Inverse**, **Orange**, **Pink**, **Purple**, **Red**, **Solid**, and **Yellow** — alongside **Classic** (polygon bear).
- Added `scripts/convert_icon_zips.py` to convert `assets/icons/*.zip` web favicon packs into Android adaptive, legacy, foreground, and monochrome resources using `rsvg-convert`.
- Removed custom icon import entirely, since Android only permits manifest activity aliases to replace the app-drawer icon.
- Removed all old X-shaped xnotes launcher icon assets, unused logo/loader assets, and retired picker entries; legacy launcher aliases remain as migration shims drawing Classic.

### Tutorial and in-app Wiki

- Rebuilt the interactive tutorial as a modal, UI-highlighting guided walkthrough covering Home and note tiles, note tile `⋮` and long-press menus, the practice note and its toolbar, the page long-press menu, the Preferences sheet and categories, and About → Wiki.
- The tutorial now starts immediately after first-run setup or skip, restores temporary preferences, and discards the practice note when finished.
- Expanded the About → Wiki Markdown documentation, including complete Math Studio command/method references, feature guides, and Preferences documentation in English and Brazilian Portuguese.

### Fixes and settings

- Added all user-exportable preferences to settings backups while keeping notes, device-local state, credentials, and API keys excluded.
- Applied the saved defaults: dark theme, accent `#008DB7`, surface `#57718E`, Vibrant style, Soft corners, and seven default swatches.
- Disabled default colour inversion in dark mode.
- Improved LLM to Abstract with bounded representative page sampling, visible instructor/author name extraction, book/topic keywords, and interface-language output.
- Fixed Trace scan AI Tune recipe application, resilient parsing, and background model-role fallback.
- Fixed hold-to-snap straight-line start points during dwell drag on paged and infinite canvases.

### Documentation and tooling

- Documented fork-specific features, storage/security policies, release signing, and versioned update checks.
- Bumped version to `1.0.03` (version code `108`).

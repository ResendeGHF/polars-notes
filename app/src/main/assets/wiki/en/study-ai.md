# Study, OCR, handwriting, and AI

Every tool on this page is optional and only runs when you invoke it. API keys stay in a private key store and are never included in settings backups.

## Handwriting recognition (Convert to text)

- **ML Kit Digital Ink** recognizes selected handwriting into editable text completely on-device.
- Language is chosen in **Preferences → OCR** (default `pt-BR`); the model is fetched the first time it is needed.
- Select handwriting, then choose **Convert to text**; the result becomes editable text so you can correct mistakes.

## Handwriting to mathematics

- Optional on-device formula model (`pix2text-mfr 1.5`, downloaded once from a pinned Hugging Face revision as three SHA-256-verified files) converts selected handwriting to LaTeX, including stacked fractions, integrals, sums, roots, derivatives, multi-variable expressions, and Greek notation.
- ONNX Runtime is bundled; inference works offline after download.
- Without the model, a built-in structural fallback provides basic formula recognition. Install/remove the model in **Preferences → OCR**.

## AI profiles and providers

- Save any number of named profiles under **Preferences → OCR**.
- Supported providers: **Gemini**, **OpenAI**, **Claude (Anthropic)**, and **Custom** OpenAI-compatible endpoints (Ollama, LM Studio, llama.cpp, self-hosted servers).
- Each profile stores provider, model name, optional base URL, and a separately stored API key.
- Two role pickers:
  - **Light default** — quick tasks: chat summaries, image text extraction, AI chat naming, **LLM to Abstract**, background lightweight model work.
  - **Reasoning default** — **Convert handwritten to LaTeX/Markdown**, chatbot default model.
- Built-in default IDs use current GA free-tier-friendly models: Gemini `gemini-3.5-flash-lite`, OpenAI `gpt-6-luna`, Claude `claude-sonnet-5-5`. Retired/quota-heavy saved IDs are upgraded on load; custom model IDs are preserved.
- **Background task model** preference chooses whether lightweight background tasks prefer Light or Reasoning; if the preferred role is unavailable/unconfigured, Polars falls back to the other usable role.

## Chatbot panel

- Floating draggable/resizable chat pane (28%–100% width and 35%–100% height, persisted with edge/corner drag handles) that opens on a separate chat list for each note or canvas, with multiple named chats per session kept across tab switches and replies/AI naming continuing in the background.
- Attach pages with specs such as `1-10`, `1,3,5`, current page, or selected pages (up to 10,000; more than five pages are sent as one PDF instead of individual images).
- Replies use **the language of your latest prompt**, regardless of note or interface language; notes, highlights, and page attachments provide context.
- **Name with AI** asks the background (or selected) model for a short chat title from the chat context.
- **Optimizations:**
  - **Use RAG retrieval** with configurable **RAG chunk size** and **top-K chunks**; **embed notes on save** builds local deterministic 64-dimension embeddings.
  - **Lazy note tools:** send note metadata and a `read_note` tool instead of preloading whole notes.
  - **Chat window** keeps recent messages verbatim; **rolling summary** summarizes older turns with the background model.
  - **Send only active selection:** while editing, attach selected paragraph/highlight/text instead of the whole note.
  - **Extract images to text once:** each page image is converted once by the background vision model and cached as OCR text/visual description; later turns send text.
  - **Strip images from chat history:** older turns replace images with a short placeholder.
  - **Max image edge (256–2048 px)**, **low-detail image tiles**, **prompt caching**, **trim formatting bloat**, **max output tokens (128–8192)**, and **chat pane width and height**.

## LLM to Abstract

- Generates an abstract and keywords using the **Light default** model.
- Samples at most **four representative pages** (first two opening pages for cover/title/course/instructor details, a middle page, and the last page for longer works) at a bounded **768 px** edge, rendered directly in one request rather than looping or rendering the whole book.
- Prompt asks for plain abstract text (max 600 chars) and up to 12 keywords, includes visible professor/instructor/lecturer/author names with roles plus specific book/lecture topics, and never invents names.
- Output is normalized, bounded, and written in the **app interface language** regardless of note language; names/proper nouns/maths stay intact.
- Result opens in the shared metadata editor for review before saving. Trigger from selection bar/per-note menus.

## Convert handwritten to LaTeX

- From a note's explorer overflow menu: whole paged note → temporary PDF → rasterized pages (long edge up to 1600 px) → configured **Reasoning default** vision model.
- Prompt: plain LaTeX body only; handwriting becomes paragraphs, inline maths `$...$`, display maths `\[...\]`, drawings ignored, only basic LaTeX commands; never invent unreadable content.
- Output is sanitized: code fences, echoed preamble/documentclass/usepackage stripped; `\text{...}` rewritten to `\mathrm{...}`; assembled as a bare `\documentclass{article}` document with `\newpage` between non-empty pages.
- Saved through Android's create-document picker as `<name>.tex`, with progress and cancel support. Requires configured Reasoning model; does not run on infinite canvases.

## Convert handwritten to Markdown

- Same whole-note PDF/vision pipeline and Reasoning default model.
- Prompt requests Markdown headings, lists, and tables where layout clearly shows them, with `$...$` inline and `\[...\]` display maths; drawings ignored; no LaTeX preamble.
- Code fences stripped, empty pages skipped, pages joined with invisible `<!-- Page N -->` markers.
- Saved as `<name>.md` through the create-document picker with progress/cancel; paged notes only.

## Trace scan into strokes

Converts a photo, scan image, or PDF of handwritten or printed paper into a new editable `.pnote` of real pressure-sensitive strokes, discarding the scanned background.

- **Source:** image or multi-page PDF; live black-on-white edges preview.
- **Geometry:** page selector, crop margins, quarter-turn rotation, ±15° fine rotation.
- **Filters:** brightness/contrast, auto/Sauvola local or manual threshold, auto-enhance, light-on-dark invert, speckle cleanup (denoise), ruled-line/furniture removal, handwriting vs printed-text mode.
- **Output styling:** ink colour (5 presets), ink width, note naming.
- **Per-page recipes:** multi-page PDFs support per-page custom settings or one recipe applied to every page.
- **AI Tune:** asks the configured background vision model for per-page trace parameters, showing the photo beside current edges; the answer is normalized to an explicit manual-threshold, no-auto-enhance recipe and applied as the page's custom recipe. Errors/provider messages appear inline.
- **Trace from camera:** take a photo, drag four corners to de-warp, filter/brighten/contrast, invert/enhance, save as filtered scan note or hand to Trace scan into strokes.
- Each traced page becomes one note page sized to aspect ratio; pressure comes from stroke radius, single-point dots preserved; background removed.

## Text to handwriting

- Open from **Insert → Text to handwriting** on paged notes.
- Inputs: typed text, selected text box, imported `.txt`/Markdown/LaTeX file, or PDF (up to 100 pages).
- Markdown/LaTeX preserve headings, lists, tables, inline/display maths as editable maths/text/table objects; body text becomes solid glyph-outline handwriting shapes flowing onto fresh appended pages.
- Choose hand size 12–32 pt; optionally replace the selected text box; an entire conversion is one undoable edit.
- PDFs: text-layer pages are structured into handwriting/maths/table objects; image-only pages are traced into pen strokes; unreadable pages are reported.

## Scan pages

- Multi-page document scanning under **Insert → Scan pages** or long-press.
- Camera/gallery capture, auto-detected or draggable four-corner crop with magnifier, Original/Grey/Ink/Enhanced filters, brightness/contrast, quarter-turn rotation, reorder/delete, live preview, then insert all pages into paged notes or canvases cascading from the target point.

## AI provider request behaviour

- Gemini uses `x-goog-api-key` header; OpenAI uses `/v1/chat/completions` with `max_completion_tokens` and reasoning effort; Anthropic uses `/v1/messages`; custom endpoints use the OpenAI-compatible chat-completions format.
- Empty/length-truncated replies surface a readable error instead of silent blanks.
- One image per request is used for lightweight vision tasks to avoid quota-heavy batching. Images are bounded by the max-edge preference.

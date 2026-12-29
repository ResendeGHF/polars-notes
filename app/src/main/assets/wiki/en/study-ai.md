# Study, OCR, handwriting, and AI

Every feature on this page is optional and runs only when you invoke it. OCR/ML processing is local; AI features contact only the provider/endpoint you configure. API keys stay in private storage and are never included in settings backups. For the complete chatbot, secure Math Studio tool catalog, and VLM policy reference, see [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md). For Python runtime details see [Python Notebook](python-notebook.md).

## Handwriting recognition (Convert to text)

- **Engine:** ML Kit Digital Ink Recognition processes selected strokes directly (vector ink → ML Kit `Ink`), completely on-device once the language model is downloaded.
- **Language:** choose the BCP-47 language in **Preferences → OCR** (default `pt-BR`; offered languages include `pt-BR`, `pt`, `cs`, `sk`, `en`, `de`, `fr`, `es`, `it`, `nl`, `pl`, `da`, `sv`, `fi`, `hu`, `ro`, `el`, `tr`, `ru`, `uk`, `ja`, `ko` filtered to those ML Kit supports). The model downloads on first use or via the Download control; downloaded models can be deleted.
- **Usage:** select handwriting with Select/Lasso, then choose **Convert to text** from the selection bar/actions. The recognized text becomes editable text (or fills the target text/cell context). Correct any mistakes normally.
- **Table cells:** table-cell recognition uses the same configured language/model in plain-text numeric-first mode with fractions normalised to `a/b`; see [Tables and data](tables-and-data.md).
- **Privacy/trade-offs:** strokes are processed locally by the ML Kit SDK; model downloads/diagnostics may contact Google under ML Kit terms (disclosed in `PRIVACY.md`/`SECURITY.md`). Recognition quality depends on model, language, handwriting neatness, and stroke grouping.

## Handwriting to mathematics

- **Recognizer choice:** **Preferences → OCR → Handwritten math** offers **TexTeller 3.0** (default), **pix2text-mfr 1.5**, **PP-FormulaNet-L 1.0**, and **Custom LLM API**. The choice is saved as a preference; model definitions/URLs/model/prompt are ordinary preferences and contain no key.
- **On-device models:** converted ONNX models downloaded only when you choose Download for the selected model, from pinned `NeDDy3z/Sponka-Math-Models` GitHub Releases:
  - **TexTeller 3.0** — default; 448×448 grayscale ViT encoder-decoder, 3 files (`encoder_model.onnx`, `decoder_model.onnx`, `tokenizer.json`, 318,241,812 bytes total), Apache-2.0, upstream `OleehyO/TexTeller`.
  - **pix2text-mfr 1.5** — 384×384 RGB encoder-decoder, 3 files (119,650,191 bytes total), MIT, upstream `breezedeus/Pix2Text`.
  - **PP-FormulaNet-L 1.0** — 768×768 grayscale end-to-end model, 2 files (`model.onnx`, `tokenizer.json`, 370,140,165 bytes total), Apache-2.0, upstream `PaddlePaddle/PaddleOCR`.
  - Every file is pinned by exact byte size and SHA-256 and checked before use; downloads support resume. Installed files live in app-private `addons/math-ocr/models/<id>/` (excluded from backup/settings backups and deleted only when you remove that model). ONNX Runtime ships in the APK; inference works offline after download. Previously downloaded single-model pix2text files are migrated into its model folder.
- **Custom LLM API (optional, off-device):** choose any OpenAI-compatible chat-completions endpoint, model, optional prompt, and API key (key optional for most self-hosted servers). Press **Test** to send a generated sample formula. API keys are stored encrypted with AndroidKeyStore AES-256-GCM (`SecureBlob` in `math_llm_secure.xml`) and excluded from backups; URL/model/prompt live in ordinary preferences. When this option is selected and you invoke conversion, Polars renders the selected strokes to a PNG and sends that image, prompt, model name, and API key directly to the configured endpoint (no Polars relay). A plain `http://` address outside the local network is unencrypted and shows a warning. Only use it where the provider may see the handwriting.
- **What the recognizers handle:** stacked fractions, integrals, sums/products, roots, derivatives, multi-variable expressions, Greek symbols, matrices/vectors where recognized, and general handwritten maths; output is LaTeX that can be inserted/edited.
- **Fallback:** if the selected on-device model is not installed (or Custom LLM URL/model is blank), a built-in structural recognizer handles basic formulas.
- **Install/remove:** **Preferences → OCR → Handwritten math** (selector, Download/Delete/Retry, model description/license/size/RAM/site, or custom API fields). Removing a model restores fallback; downloaded model files never leave the device after download unless you choose Custom LLM API.
- **Routing results:** recognized equations can be inserted into notes or sent to Math Studio destinations (Solver/Symbolic/2D/3D/Data lab/Matrix depending on content). The same placement rules are described in [Math Studio and Calculator](math-studio.md).
- **Limitations and privacy:** small strokes, overwritten symbols, multi-column layouts, or unusual notation may misrecognize; use the formula editor/maths keyboard to correct. ONNX Runtime's bundled telemetry caveat (telemetry is opted out in app startup, but the provider remains bundled) is documented in `PRIVACY.md`/`SECURITY.md`; model downloads contact GitHub Releases, and the custom LLM option contacts the endpoint you configure.

## Speech to text (dictation and audio transcripts)

- **Engine and locality:** optional **Whisper Tiny** runs completely on-device through the ONNX Runtime bundled in the APK. The quantized ONNX encoder/decoder and vocabulary are requested only when you press Download (about 42 MB, three files) from a pinned Hugging Face revision of `Xenova/whisper-tiny` with exact byte-size and SHA-256 checks; once installed it works offline. Audio, recordings, and transcript text are never sent to Hugging Face, OpenAI, the Polars project, or any other party. ONNX Runtime telemetry is opted out at app startup (`OrtEnvironment.setTelemetry(false)`), though the bundled provider remains in the APK.
- **Dictation into text fields:** tap the microphone in the text format bar (paged note Markdown flow and rich text boxes), the text style bar for an open canvas/note text box or label, or beside the LLM chat prompt. Recording runs on 16 kHz mono PCM in one private temporary file under `cache/dictation/`; tap the microphone/Stop to finish, or Cancel from the floating dictation status strip. The temporary file is deleted immediately after local conversion, cancellation, failure, or when the app stops, and any leftover file is purged on next launch. Recognised plain text is inserted into the active field with sensible spacing; language is auto-detected.
- **Record audio and transcription:** the existing **Record audio** class-recording feature is unchanged: finished recordings stay permanently in the note beside its assets, keep their `.m4a` encoding, waveform/playback controls, and ink timestamp sync, and are never modified or deleted by transcription. Attached audio files are also preserved. Select an audio pill and choose **Transcribe** from its selection menu/actions, or use the transcribe button in the player panel.
- **Floating transcript pane:** the draggable/resizable **Transcript** pane floats like the LLM chat pane and keeps its own saved size/position. It shows progress on-device and then renders the transcript as Markdown (script-less, network-blocked WebView). Actions: **Copy transcript**, **Place in canvas as Markdown**, and **Transcribe again**. In a paged note, Place appends native rich Markdown flow text on new page(s), adding as many pages as needed for the whole transcript; on an infinite canvas it places a native rich-text Markdown item at the view centre. Placement is undoable. A completed transcript is saved on the audio item in the note/canvas manifest (and in a session cache), so reopening the pane shows it immediately without the model; the preserved audio can be transcribed again at any time. Long recordings are chunked with silence trimming, speech/no-speech and confidence checks, compression and duplicate-chunk filters to suppress Whisper Tiny hallucinations, with percentage progress shown while transcribing.
- **Install/remove:** **Preferences → OCR → Speech to text** downloads, retries, cancels, or deletes the optional model with progress and size; a download prompt also appears when you invoke dictation/transcription without the model. Deleting the model does not affect notes, recordings, or transcript text already placed in a canvas.

## Writing to code

Python Notebook cells support **handwriting-to-code** via the cell action: draw code with stylus/finger on the practice pad and ML Kit converts it into editable Python inserted at the cell caret. Review/correct indentation and symbols before running; use the normal code editor for fixes.

## AI profiles and providers

- **Named profiles:** **Preferences → OCR → AI models**. Add/edit/delete profiles with provider, model, optional base URL, and API key. Supported providers: **Gemini**, **OpenAI** (OpenAI-compatible), **Claude (Anthropic)**, and **Custom** OpenAI-compatible endpoints (Ollama, LM Studio, llama.cpp, self-hosted).
- **Role defaults:** **Light default** (quick/background tasks: summaries, image text extraction, AI chat naming, LLM to Abstract, background role) and **Reasoning default** (handwritten-to-LaTeX/Markdown, chatbot default). **Background task model role** chooses Light or Reasoning preference for background jobs with fallback to the other usable profile.
- **Built-in model IDs:** current GA/free-tier-friendly defaults Gemini `gemini-3.5-flash-lite`, OpenAI `gpt-6-luna`, Claude `claude-sonnet-5-5`; retired/quota-heavy saved IDs migrate on load, custom IDs preserved.
- **Key storage:** LLM profile API keys are stored per profile in app-private SharedPreferences (`latex_ai.xml`), never in profile JSON in `config/` exports, settings backups, or Android backup/device transfer. Deleting a profile removes its key. The separate custom handwritten-math API key is stored encrypted via AndroidKeyStore AES-256-GCM (`SecureBlob`, `math_llm_secure.xml`), also excluded from backups; clearing the key field removes it.
- **Provider protocol details:** Gemini `x-goog-api-key`; OpenAI `/v1/chat/completions` with `max_completion_tokens` and reasoning effort (low/disabled thinking for thinking-by-default models); Anthropic `/v1/messages` with version-normalized URLs and preserved thinking blocks across tool rounds; custom endpoints use OpenAI chat-completions. Error/empty/truncated replies surface readable errors instead of silent blanks. One image per request for lightweight vision tasks, bounded by max edge/detail settings. See [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md) for full chat/tools details.

## Chatbot overview

- Floating, draggable/resizable chat pane with per-document multiple named chats kept for the app session, background replies/naming across tab switches, automatic initial names, rename, **Name with AI**, delete, and same-language replies.
- Page attachment specs (`1-10`, `1,3,5`, empty, current page default), up to 10,000 pages; more than 5 pages sent as one PDF instead of many images. On canvases, pages are replaced by active selection/context.
- Rich Markdown/LaTeX/code rendering; code blocks have language label, syntax colors, copy button, horizontal/vertical scroll capped so they do not cover prose; equations size to body text and available width.
- **Token-saving options** under Preferences → OCR: RAG retrieval (chunk size, top-K, embed-on-save), lazy note metadata + `read_note`, active-selection-only sending, verbatim chat window + rolling summary, image extraction once + cached text/description, strip old history images, max image edge, low-detail tiles, prompt caching, background role, formatting trim, max output tokens, chat pane size.
- **Secure Math Studio tools:** 39 tools controlled by Allow/Ask/Deny per tool in **Preferences → VLM policies**; default Ask shows arguments and Python code; LLM work defaults to a new named Math Studio instance saved with the note. Full catalog and workflows: [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md).

## LLM to Abstract

- Uses the **Light default** model. Samples at most **four representative pages** (both opening pages for cover/title/course/instructor details, a middle page, and the last page for longer works) rendered at a bounded **768 px** edge, directly in one request instead of looping/rendering the whole book.
- Prompt asks for plain abstract text (max 600 chars) and up to 12 keywords, extracts visible professor/instructor/lecturer/author names with roles plus specific book/lecture topics, never invents names; output is normalized/bounded and written in the app interface language regardless of note language (proper nouns/maths preserved).
- Result opens in the shared metadata editor for review before saving to `.xnote/metadata.json`; trigger from selection bar/explorer overflow. Requires a configured vision-capable Light/default model; failures show an error.

## Convert handwritten to LaTeX

- From a note's explorer overflow menu (paged notes only): renders the whole note to a temporary PDF, rasterizes each page (long edge up to 1600 px), and asks the configured **Reasoning default** vision model to transcribe plain LaTeX body text.
- Prompt rules: drawings/graphs/doodles/crossings-out ignored; body text plain; inline maths `$...$`; display maths `\[...\]`; basic LaTeX only; never invent unreadable content.
- Output sanitization: strips code fences, echoed preamble/documentclass/usepackage, non-article wrappers; rewrites `\text{...}` to `\mathrm{...}`; assembles a bare `\documentclass{article}` document with `\newpage` between non-empty pages.
- Saved through Android's create-document picker as `<name>.tex` with progress/cancel. Requires a configured Reasoning model; respects language request/app language rules.

## Convert handwritten to Markdown

- Same whole-note PDF/vision pipeline and Reasoning default model (paged notes only).
- Prompt requests Markdown headings, lists, and tables where layout clearly shows them, with `$...$` inline and `\[...\]` display maths; drawings ignored; no LaTeX preamble.
- Sanitizer strips code fences, skips empty pages, joins pages with invisible `<!-- Page N -->` markers. Saved as `<name>.md` via create-document picker with progress/cancel.

## Trace scan into strokes

Converts a photo, scan image, or PDF of handwritten/printed paper into a new editable `.pnote` of real pressure-sensitive strokes, discarding the scanned background.

- **Source and geometry:** image or multi-page PDF; page selector; live black-on-white edge preview; crop margins; quarter-turn rotation; ±15° fine rotation.
- **Filters:** brightness/contrast; auto/Sauvola local or manual threshold; auto-enhance; light-on-dark inversion; speckle/denoise cleanup; ruled-line/furniture removal; handwriting vs printed-text content mode.
- **Output:** ink colour presets (5), ink width, note naming; each traced page becomes one note page sized to source aspect ratio; pressure from stroke radius, single-point dots preserved, no background left behind.
- **Multi-page recipes:** per-page custom settings or one recipe applied to every page.
- **AI Tune:** asks the configured background vision model for per-page trace parameters, shows photo beside current edges; answer normalized to an explicit manual-threshold/no-auto-enhance recipe and applied as the page's custom recipe. Provider/format errors appear inline; no note files are modified unless you apply/save.
- **Trace from camera:** capture photo → drag four corners to de-warp → filter/brighten/contrast/invert/enhance → save as filtered scan note or hand to Trace scan into strokes.

## Text to handwriting

- Open from **Insert → Text to handwriting** on paged notes. Inputs: typed text, selected text box, imported `.txt`/Markdown/LaTeX file, or PDF (up to 100 pages).
- Markdown/LaTeX preserve headings, lists, inline/display maths (as editable maths), tables (as editable tables), and code blocks; body text becomes solid vector glyph shapes from the handwriting font outline flowing onto appended fresh pages.
- Choose hand size 12–32 pt; optionally replace the selected text box; entire conversion is one undoable edit.
- PDFs: text-layer pages are structured into handwriting/maths/table objects; image-only pages are traced into pen strokes; unreadable pages are reported.

## Scan pages

- Multi-page document scanning under **Insert → Scan pages** or long-press: camera/gallery capture, auto-detected or draggable four-corner crop with magnifier, Original/Grey/Ink/Enhanced filters, brightness/contrast, quarter-turn rotation, reorder/delete, live preview, insertion into paged notes or canvases cascading from the target point.
- See [Home, files, imports, and exports](home-and-files.md) and [Notes, drawing, and pages](notes-and-drawing.md) for insertion behaviour.

## AI request behaviour and safety

- Requests go directly from the device to the selected provider; no Polars relay. HTTPS is normal; a user-supplied custom `http://` endpoint is unencrypted.
- Sent data depends on the feature: prompts, chat history/summary, selected note text/chunks/metadata, rendered page images/PDFs, attachment text, API key auth header, standard request metadata; with tools, tool names/arguments/results including approved Python output previews.
- Local caches/indexes (`llm_rag.db`, RAG embeddings, image OCR summaries) are app-private and excluded from backup. Encrypted-vault notes are excluded from RAG/indexes.
- Model-proposed Math Studio actions pass the per-tool VLM policy gate (default Ask). Deny/dismiss blocks execution; approved Python executes locally under the Python runtime's path guard (not an OS jail)—only approve code you trust.
- **Troubleshooting:** no model configured → add profile under Preferences → OCR; provider errors/quota → check key/model/base URL and try another profile; empty reply → retry or increase output tokens; tools unsupported → older/custom endpoint may reject tool schemas and the client falls back to no-tool answers; images skipped → model may not support vision or max-edge constraints; AI Tune/LaTeX/Markdown conversion requires a vision-capable profile with sufficient output token budget; huge notes may hit caps—split pages/notes.

## Related pages

- [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md)
- [Python Notebook](python-notebook.md)
- [Math Studio and Calculator](math-studio.md)
- [Tables and data](tables-and-data.md)
- [Preferences reference](preferences.md)
- [Sync, security, backups, and updates](sync-security.md)

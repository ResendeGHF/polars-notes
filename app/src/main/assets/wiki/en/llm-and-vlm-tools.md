# LLM chat and VLM Math Studio tools

Polars includes an optional AI layer: a floating chat assistant, LLM-to-Abstract, handwriting-to-LaTeX/Markdown, Trace AI Tune, AI naming, and a secure tool bridge that lets the selected model operate Math Studio and the Python Notebook. AI features are user-invoked: Polars contacts a provider only when you use one of them. Provider profiles, keys, and data flows are covered here; OCR/handwriting model details are in [Study, OCR, handwriting, and AI](study-ai.md).

## Provider profiles and roles

- Configure named profiles under **Preferences → OCR → AI models**. Supported providers: **Gemini**, **OpenAI-compatible**, **Claude (Anthropic)**, and **Custom** OpenAI-compatible endpoints (Ollama, LM Studio, llama.cpp, self-hosted).
- Each profile stores provider, model name, optional base URL, and an API key. Keys live separately in private SharedPreferences (`latex_ai.xml`), never in settings backups or profile JSON exports.
- Two role defaults: **Light default** (chat summaries, page-image text extraction, AI chat naming, LLM to Abstract, lightweight background work) and **Reasoning default** (handwritten-to-LaTeX/Markdown conversion and chatbot default). **Background task model role** decides which role background jobs prefer, with fallback to the other configured role.
- Built-in default model IDs are current GA/free-tier-friendly models (Gemini `gemini-3.5-flash-lite`, OpenAI `gpt-6-luna`, Claude `claude-sonnet-5-5`); retired/quota-heavy saved IDs migrate on load while custom model IDs stay unchanged.
- **Request formats:** Gemini uses the `x-goog-api-key` header and Gemini generateContent shape; OpenAI uses `/v1/chat/completions`, `max_completion_tokens`, current reasoning effort options, and low/disabled thinking when configured; Anthropic uses `/v1/messages` with version-normalised endpoints and preserves thinking blocks across tool rounds; custom endpoints use the OpenAI-compatible chat-completions shape. Empty/length-truncated replies surface a readable error. One image per request is used for lightweight vision tasks, with images bounded by max-edge/detail preferences.

## Floating chat pane

- Open from the toolbar **AI chat** button. It is a draggable, resizable floating pane over the editor (28%–100% width; 35%–100% height; geometry persisted). Drag the header/edges/corners; resize handles are visible and usable.
- **Per-document chat list:** each note or canvas has its own list of chats for the app session. Start a new chat, open an existing one, rename, **Name with AI**, or delete after confirmation. Chats are held in memory for the session and are not written into the note file or sent to Polars.
- **Multiple named chats:** messages, draft, page selection, and rolling summary belong to each chat. Replies and AI naming continue in the background while you switch tabs; the close button only hides the pane.
- **Automatic naming:** a new chat gets a note-based initial name and can be refined from the first prompt; **Name with AI** asks the background (or selected) model for a short title from bounded conversation context.
- **Replies use your latest prompt's language**, even when notes/attachments are in another language. Answer formatting supports Markdown, LaTeX maths, and fenced code.
- **Page attachments:** the Pages field accepts specs like `1-3`, `1,3,5`, current page default, or empty. Up to 10,000 pages can be selected; more than five pages are combined into one PDF instead of individual images. On canvases there are no pages, so selection/note tools/context are used.

### Token-saving context pipeline

All options are in Preferences → OCR (LLM optimizations):

- **Local RAG:** notes are chunked by headings/paragraphs and embedded as deterministic normalised 64-dimensional hashed bag-of-words vectors in app-private SQLite (`llm_rag.db`). Retrieval combines cosine similarity and token overlap and sends only the top-K chunks (chunk size 200–4000, top-K 1–10; embed-on-save optional). Encrypted-vault notes are excluded from indexing.
- **Lazy note tools:** instead of preloading full notes, send titles/metadata and expose a `read_note` tool; the model calls it only when needed. `read_note` returns bounded plain text (formatting trimmed if enabled).
- **Active selection:** while editing, send only the selected paragraph/highlight/text instead of the whole note (when enabled).
- **History window and rolling summary:** keep recent N messages verbatim (2–20, default 6); older turns fold into a compact rolling summary via the background model with a local fallback.
- **Image savings:** extract each page/photo image once to cached text/visual description with the background vision model and reuse it later; strip image payloads from older history turns; cap max image edge (256–2048 px, default 1024); optional low-detail image tiles.
- **Prompt caching:** static system instructions stay first and identical so providers that cache prefixes can reuse them (including Anthropic cache breakpoints).
- **Formatting and output caps:** trim HTML/Markdown bloat before adding note text, cap generated output tokens (128–8192, default 4096), and configure pane width/height fractions.

### Rich response rendering

Chat messages are split into **prose** and **fenced code blocks**:

- **Prose:** rendered in a script-less, file/content/network-disabled Android WebView whose height is measured in CSS pixels and re-polled after load/HTML updates/width changes. This prevents responses from collapsing to one line or hiding text until resize. Navigation is blocked.
- **Equations:** LaTeX `$...$`, `$$...$$`, `\(...\)`, and `\[...\]` are supported. Formulas are typeset to bitmaps/HTML sized from the current display density so their CSS size matches the body text instead of ballooning or shrinking; wide display equations scale proportionally to fit the bubble width.
- **Code blocks:** each fenced block shows a language indicator, syntax-coloured monospace code, a copy button, horizontal scrolling for long lines, and an internal vertical scroll capped at 360 dp so very long code cannot cover the rest of the response. Tilde fences and unclosed fences are supported.
- **Status/errors:** busy indicator, readable error card, copy-prompt/response actions, empty-reply fallback.

## Secure VLM tool bridge

### Policy broker (`VlmPolicyBroker`)

- Every tool in `MathStudioCatalog` receives a per-tool policy under **Preferences → VLM policies** (its own Preferences category, grouped by pane). Choices: **Allow** (run without asking), **Ask** (default; show exact confirmation), **Deny** (block).
- Default when no saved value exists is **Ask**. Policies are stored in ordinary app preferences (`Preferences.vlmToolPolicies`, under `config/`) and contain no secret keys; they are included in settings backups and the Android backup `config/` allowlist.
- **Ask flow:** `authorize()`/`request()` builds a `VlmApprovalRequest` containing pane, tool name, title, description, bounded JSON argument summary (excluding `code`; up to 4,000 chars), and—when present—the raw `code` argument (up to 20,000 chars) with language `python`/`markdown`/`text`. Requests are queued and block the model's tool thread until the user explicitly presses Allow or Deny; there is no timeout and no lifecycle/outside dismissal. The model receives `{ "ok": false, "denied": true, ... }` on denial.
- **Approval dialog:** mounted at the activity root, so it appears on screen even when the floating chat pane is hidden or a background tab is performing work. Wide responsive sheet (up to 860 dp, `DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false)`), pane chip, tool id, description, arguments card, and Python code in a separate syntax-highlighted, selectable, copyable `ChatCodeBlock`. Only the explicit Deny or Allow buttons can answer it; outside taps, Back and pane visibility changes do nothing.
- **Result handling:** denied/unknown tools never execute; failures return a JSON `{ok:false,error:...}` tool result to the model. Tool results are truncated to ~14,000 characters for the provider round trip.

### Instance persistence and routing

- **Default behaviour:** the first Math Studio action in a chat request creates a **new Math Studio instance** with a task-specific descriptive name (from the model's `instance_name`/`instance_title` or a tool-derived fallback such as `Calculation: 2 + 3 * 4`, `2D Graph: sin(x)`, `Python Plot`) and places its 48 px button on the active page/canvas near the view centre, avoiding overlap with existing buttons. The button colour cycles through the six-colour palette or follows optional `color` (blue/green/red/yellow/purple/orange or 0–5).
- All state changes for that request run against the instance's restored workspace, are captured through `MathStudioData.capture`, and stored in the instance item's `studioJson` (plus the note/canvas autosave). Python uses the same per-instance session key/namespace/sandbox as a user-opened instance.
- **Related calls reuse the current instance**: the first mutating Math tool creates/uses one, and later calls in the same assistant turn without an explicit target go to that same instance. An explicit `math_studio_create_instance` always creates another named instance.
- **Targeting:** every action tool accepts optional `instance_id` (workspace id returned by create/list) and `instance_name` (existing name, or new descriptive name when creating on demand). `instance_id="note"` (aliases `main`, `studio`, regular/default) targets the note's main Math Studio workspace instead. A named target that does not exist fails with a helpful error (except `instance_name` on an auto-creating tool, which names the new instance).
- **Live vs snapshot:** if Math Studio (main or matching instance) is open for the target, the tool runs on the live Compose state and persists through its normal callback; otherwise it restores the saved snapshot into temporary state objects, executes, captures, writes back, and schedules autosave.
- **List instances:** `math_studio_list_instances` returns `{instance_id, name, tab}` for every Math Studio button on the active note/canvas (read-only, no workspace created).
- **Tool result enrichment:** instance-targeted results include `instance_id`, `instance_name`, and `instance_created: true` when newly created, so the assistant can tell the user the name and continue targeting it.
- Work is saved as if the user did it: calculator history/variables, solver inputs/results, plot/field/data configurations, matrix entries/results, Python cells/outputs/variables/sandbox files, and selected tab all live in the snapshot; inserted graphs/formulas/tables/images are real note/canvas items.

### Complete tool catalogue (39 tools)

All action tools accept optional `instance_id`/`instance_name`. `math_studio_create_instance`, `math_studio_list_instances`, and `math_catalog_search` are not instance-targetable.

#### Calculator (pane: Calculator)
- `math_calculator_evaluate` — evaluate expression (plain or LaTeX) in Calculator, optional angle (`radians`/`degrees`); returns result/error/angle.
- `math_calculator_clear` — clear input/result/error.
- `math_calculator_insert_result` — insert current calculator result into active note/canvas as formula.

#### Solver (pane: Solver)
- `math_solver_solve` — configure/run input with ops `evaluate`, `simplify`, `derivative`, `integral`, `definite`, `deriv_at`, `limit`, `taylor`, `solve`, `ode`, `montecarlo`; fields include variable, at/from/to/order/y0/ode_method/method/samples/seed; returns result, detail, LaTeX, error.
- `math_solver_insert_result` — insert solver result/formula into note/canvas.

#### Graph 2D (pane: Graph 2D)
- `math_graph2d_configure` — mode `CARTESIAN`/`POLAR`/`PARAMETRIC`/`IMPLICIT`/`COMPLEX`, expressions/param_x/param_y/implicit/complex, polar turns, x/y bounds, grid, reset_view.
- `math_graph2d_insert` — optional config then export current view PNG and insert into note/canvas.

#### Graph 3D (pane: Graph 3D)
- `math_graph3d_configure` — mode `CARTESIAN`/`CYLINDRICAL`/`SPHERICAL`/`PARAMETRIC`/`IMPLICIT`/`COMPLEX`, expressions/param arrays/complex, component, bounds, grid, lock_domain, resolution.
- `math_graph3d_insert` — optional config then export 3D surface image and insert.

#### Fields (pane: Fields)
- `math_fields_configure` — scalar/vector 2D/3D lists, ranges, centre, density, level, palette, grid, color_by_value.
- `math_fields_insert` — export current field view PNG and insert.

#### Calculus (pane: Calculus)
- `math_calculus_compute` — tool one of `derivative`, `integral`, `ode`, `root`, `limit`, `series` with expression/variable/at/order/a/b/method/ODE/root/series fields.
- `math_calculus_insert_result` — insert current calculus result as formula.

#### Symbolic (pane: Symbolic)
- `math_symbolic_compute` — operation `derivative`, `second_derivative`, `integral`, `simplify`, `expand`, `taylor`, `solve`, `limit`; expression, variable, at, order.
- `math_symbolic_insert_result` — insert symbolic result into note/canvas.

#### Units (pane: Units)
- `math_units_convert` — value/from/to (+ optional category), returns converted numeric and equivalents list.

#### Data lab (pane: Data lab)
- `math_data_import_csv` — CSV/whitespace/tab text, mode `PAIRS`/`XYERR`/`TABLE`, optional series/table name.
- `math_data_configure` — title, labels, ranges, scales (`LINEAR`/`LOG10`/`POWER`), palette (`STUDIO`/`TABLEAU`/`PASTEL`/`NEON`), grid, show_tangents.
- `math_data_insert` — export current Data lab chart PNG and insert.

#### Matrix (pane: Matrix)
- `math_matrix_add` — add named matrix from cells rows or CSV text.
- `math_matrix_set_cells` — replace/set cells of existing matrix by name.
- `math_matrix_evaluate` — evaluate matrix expression (`A*B`, `det(A)`, `inv(A)`, etc.), optional fractions.
- `math_matrix_remove` — remove named matrix.
- `math_matrix_insert_result` — optional expression/fractions/part; place current result as native table(s)/number(s) or a labelled bundle part.

#### Python (pane: Python)
- `math_python_start_engine` — start shared Python engine and register this note/instance session.
- `math_python_stop_engine` — stop shared engine for all sessions.
- `math_python_shutdown_notebook` — shut down this target session/kernel (keep cells/files).
- `math_python_add_cell` — add code or markdown cell, returns cell_id/index/kind.
- `math_python_set_cell_code` — set source of cell by id or last cell.
- `math_python_run_cell` — add/update and run Python cell; `place_image=true` places image outputs, `place_tables=true` places table outputs into active note/canvas; waits up to 180 s and returns stdout/stderr/error/output previews/placed counts.
- `math_python_run_all` — run all code cells in order with optional placement flags.
- `math_python_restart` — restart target kernel (clear namespace, keep files/cells).
- `math_python_interrupt` — cancel queued/running Python cells for this note/instance.
- `math_python_clear_outputs` — clear cached outputs of every cell.
- `math_python_read_notebook` — return cells (code/kind/exec/busy) and output summaries.

#### Catalog and Math Studio (panes: Catalog / Math Studio)
- `math_catalog_search` — search function/constant catalogue; returns names/syntax/descriptions.
- `math_studio_create_instance` — create a new named Math Studio instance button (name required; optional color and tab); returns `instance_id`, `instance_name`, `placed`, optional `tab`.
- `math_studio_list_instances` — list instance buttons with ids/names/saved tabs.
- `math_studio_open_tab` — switch target Math Studio to `CALCULATOR`, `SOLVER`, `GRAPH_2D`, `GRAPH_3D`, `FIELDS`, `CALCULUS`, `DATA`, `MATRIX`, `PYTHON`, `SYMBOLIC`, `UNITS`, or `CATALOG`.

### Example prompts and workflows

- **Named graph in a new instance:** “Create a Math Studio instance called Sine Wave Plot and graph `sin(x)` from -2π to 2π, then add the graph to the page.” The model calls `math_studio_create_instance` (name/optional tab), `math_graph2d_configure`/`math_graph2d_insert` with the returned `instance_id`, and reports the real result. The button appears on the note/canvas and tapping it reopens the configured plot.
- **Matrix result:** “Compute `det([[2,1],[1,3]])` and determinants/inverse in a new instance, then place the result on the canvas as a table/number.” Uses `math_matrix_add`, `math_matrix_evaluate`, `math_matrix_insert_result`.
- **Python plot:** “Use Python to plot a damped sine wave and put the image on the canvas in a new instance called Damped Oscillation.” Model may create the instance, then `math_python_run_cell(code=..., place_image=true)`; waits for the environment, saves the cell/output in the instance, and inserts the image.
- **Continue existing work:** “Run another cell in the instance called Damped Oscillation” → model calls `math_studio_list_instances`, finds the id/name, then passes `instance_id`/`instance_name` to `math_python_run_cell`. Because workspace IDs are in-process UUIDs, list again after restarting the app; names remain stable.
- **Main workspace explicitly:** “Use the note's main Math Studio to solve `x^2 - 4 = 0`” → `instance_id="note"`.

## Other AI features

- **LLM to Abstract:** uses Light default to sample up to four representative pages (first two opening pages for cover/title/course/instructor details, one middle, last) at a bounded 768 px edge in one request; extracts visible professor/instructor/author names and main topics into both abstract and keywords, writes in app interface language, opens shared metadata editor for review before saving.
- **Convert handwritten to LaTeX/Markdown:** renders whole paged note to temp PDF, rasterizes pages (long edge ≤1600 px), asks Reasoning default vision model for plain LaTeX body or Markdown headings/lists/tables with `$...$`/`\[...\]`; strips code fences/preambles, sanitizes LaTeX, writes via create-document picker with progress/cancel. Paged notes only.
- **Trace scan AI Tune:** asks background vision model for per-page trace parameters, normalizes to explicit manual-threshold/no-auto-enhance recipe, displays photo beside edge preview.
- **Name with AI / chat summaries / image extraction:** use Light/background role with local fallback.

## Privacy, security, and limitations

- Only prompts, bounded context/attachments, API key, and (when tools run) tool arguments/results are sent to the selected provider; no Polars relay/server exists. Provider policies govern retention. A custom `http://` endpoint is unencrypted.
- Model-proposed args/code are untrusted. Keep Python/note-writing tools on **Ask** or **Deny** if you do not want autonomous edits; review the approval dialog's Python block. Approved code executes locally under the Python runtime's app-sandbox + path-guard limits, which are not an OS jail. Background chat prompts always surface as the mandatory app-wide dialog and cannot be dismissed accidentally.
- Denied tools return a refusal JSON to the model; a model may try another tool, so deny/allow policies are the security boundary, not prompt wording.
- Chats are in-memory for the app session; named chats/messages are not persisted to disk. RAG index/caches are app-private and excluded from backup; encrypted-vault notes are excluded from RAG/link indexes.
- Some older/custom endpoints reject tool schemas. The client handles unsupported-tool errors by retrying without tools when appropriate, so the answer flow still works but Math Studio actions are unavailable on that endpoint.
- If no model is configured, chat shows a configuration message; add a profile under Preferences → OCR → AI models. Tool schema errors/failures are reported as real tool results, never fabricated actions.

## Troubleshooting

- **All tools show “Ask” every time:** that is the default; change per-tool policy under Preferences → VLM policies. Reset this page restores defaults.
- **“Denied by the user's secure VLM policy”:** either policy is Deny or you pressed Deny on the Ask dialog. The Ask dialog cannot be dismissed by tapping outside or Back; only Allow/Deny answers it. Ask again and Allow, or adjust policy.
- **Instance not found after app restart:** workspace ids are ephemeral per process; call `math_studio_list_instances` and pass current id or use exact `instance_name`.
- **Python tool times out:** `math_python_run_cell` waits up to 180 s; check Compute Manager/engine state, missing imports, infinite loops, or increase policy attention. Use `math_python_interrupt` or stop engine; inspect stdout/stderr/error in the tool result.
- **Tool did not place output:** check `inserted`/`placed_images`/`placed_tables` and error fields; the instance snapshot/config is still saved even if note placement failed (e.g. no page/active target or image build failure). Retry insert with the same instance.
- **Reply collapses to one line/no text:** fixed by CSS-pixel WebView height measurement and post-load/resize polling; if an old build still shows it, updating is recommended.
- **Code block covers answer:** code blocks are capped at 360 dp height with internal vertical scroll and horizontal scroll for long lines; update to the current release.

## Related pages

- [Study, OCR, handwriting, and AI](study-ai.md) — OCR/formula recognition, LaTeX/Markdown conversion, Trace AI.
- [Math Studio and Calculator](math-studio.md) — all math panes and expression syntax the tools drive.
- [Python Notebook](python-notebook.md) — runtime, sandbox, packages, outputs.
- [Preferences reference](preferences.md) — every LLM and VLM policy setting.

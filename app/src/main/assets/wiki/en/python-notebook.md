# Python Notebook, Compute Manager, and packages

The Python Notebook is an optional, on-demand scientific Python environment inside Polars. It runs locally through Chaquopy (CPython 3.10 for `arm64-v8a`), with an isolated logical session per note or Math Studio instance. Nothing executes on a server and no Python code starts until you explicitly start the engine or an approved VLM tool requests execution.

## Architecture at a glance

- **Runtime:** one Chaquopy Python VM per app process. `app/src/main/python/xnotes_kernel.py` implements `_SESSIONS`, per-session namespaces/execution counters/working directories, path-sandbox wrappers, rich-output rendering, cancellation via `KeyboardInterrupt`, and package-path reloading. `ComputeManager` and `PythonRuntime` serialize execution through a central scheduler so only one cell runs at a time while namespaces stay isolated.
- **Bundled scientific stack (read-only, offline):**
  - NumPy 1.23.3
  - SciPy 1.8.1
  - SymPy 1.12.1
  - Matplotlib 3.6.0 (headless `Agg`, plots exported as inline images)
  - Pillow 11.0.0
  - `polars` compatibility module (`app/src/main/python/polars.py`) implementing `DataFrame`/`Series`, expressions, grouping, joins, CSV/JSON I/O, and the same result-card rendering (`import polars as pl`). Native Polars has no Android wheel, so this pure-Python module is bundled.
  - `manim` compatibility module (`app/src/main/python/manim.py`, bundled as `manim` `xnotes-manim-compat-1`) implementing common Manim mobjects/shapes, `Text`/`MathTex`, axes/graphs, `ValueTracker`, animations (`Create`, `Write`, `FadeIn`, `FadeOut`, `Transform`, `ReplacementTransform`, `.animate`, groups/lag/succession) and `Scene` rendering to PNG + animated GIF in the sandbox with Matplotlib/Pillow; native Manim (Cairo/Pango/ModernGL/Skia) has no Android wheel, so this pure-Python layer is bundled and installed by default.
  - `manim_physics` compatibility module (`app/src/main/python/manim_physics.py`, bundled as `manim-physics` `xnotes-manim-physics-compat-1`) implementing common `manim_physics` APIs—`Charge`, `ElectricField`, `Wire`, `MagneticField`, `Lens`, `Ray`/`snell`/`antisnell`/`intersection`, `RadialWave`/`LinearWave`/`StandingWave`, `Pendulum`/`MultiPendulum`, and `Space`/`SpaceScene` rigid-body simulation—without pymunk, shapely or native extensions; installed by default.
  - `qiskit` compatibility package (`app/src/main/python/qiskit/`, bundled as `qiskit` `1.3.0`) and `qiskit_aer` statevector simulator (`app/src/main/python/qiskit_aer/`, bundled as `qiskit-aer` `0.15.0`), installed by default and offline: QuantumCircuit/registers/parameters, standard gates, Statevector/Operator/DensityMatrix, AerSimulator/Aer/BasicAer/execute/transpile, OpenQASM 2 subset, QFT/RealAmplitudes/EfficientSU2, Sampler/Estimator primitives, Counts/Result and Matplotlib plotting helpers. Upstream Qiskit/Qiskit Aer native/Rust wheels have no Android build, so this pure-Python layer is bundled read-only.
- **Lazy imports:** the kernel does not import NumPy/SciPy/SymPy/Matplotlib/Pillow at startup; a cell pays import cost only when it imports them. Noisy third-party `DeprecationWarning`s (e.g. Matplotlib 3.6 with pyparsing 3.x) are filtered for clean stderr.
- **Sessions:** a note's session key is `note:<uri-or-doc-id>`; an instance's is `instance:<uri-or-unsaved>:<workspaceKey>`. Each session has its own namespace, `In [n]` counter, queue, and sandbox directory under `filesDir/python_notes/<sha256-prefix>/sandbox`. Variables/namespaces never leak between notes or instances.
- **Dormant by design:** opening the Python pane registers the note's session and restores sandbox files, but **does not start Python**. The engine badge shows the off state until you press **Start engine** (or an approved LLM/VLM Python tool runs a cell). This avoids startup cost/RAM when merely browsing Math Studio.
- **Network policy:** cells may access the public internet through a strict HTTPS-only guard (TCP port 443, public-unicast IPv4/IPv6, verified TLS). Loopback, private/LAN, link-local, CGNAT, multicast, reserved, IPv6-transition/scoped addresses, plain HTTP, other ports, UDP/raw sockets, listening sockets and direct hostname sockets are blocked. Downloads go only into the session sandbox under the normal snapshot limits.

## Opening and engine lifecycle

1. Open **Math Studio** (`ƒ` toolbar button) and switch to the **Python** tab, or tap a Math Studio instance configured/opened to Python.
2. On review, the Python pane shows the engine card (state/version/RAM/modules), sandbox files, notebook toolbar, cells, variable inspector, and Packages access.
3. Press **Start engine** in the engine card. Chaquopy initializes Python, configures `MPLCONFIGDIR`/`XDG_CACHE_HOME`/`MPLBACKEND=Agg`, and adds the app-private package directory to `sys.path`.
4. Run individual cells with the cell Run button/Enter/Shift+Enter (per UI), **Run all**, or **Restart & run all**. **Interrupt** cancels queued/running cells; **Restart** clears the namespace/imported state; **Shut down session** ends this note's session (keeping files/cells); **Power engine / Stop engine** shuts down all sessions, unloads bundled/managed modules, trims the heap, stops foreground/polling work, and resets metrics so an idle engine does no background work.
5. The **Compute Manager** badge/tool (configurable tray tool) shows engine state, running/queued task counts, Python version/module count, and live RSS; its popover (tablets) or bottom sheet (phones) offers a master shutdown switch, optional 15-minute idle-kernel auto-reclaim toggle, and per-session rows with status, **Allow background execution**, start/wake, stop/cancel task, restart/clear memory, and shut-down-session controls.
6. **Background execution:** when enabled for a session, opted-in background runs show an ongoing foreground-service notification whose exact action is **Stop**. The engine does not run arbitrary background tasks while off.

## Notebook interface

### Cells

- **Code cells** contain Python source with syntax highlighting, an `In [n]:` prompt, run/stop control, add-above/below, move up/down, duplicate, clear output, Markdown/code conversion, **handwriting-to-code** (stylus/finger ink recognized into code), and delete actions.
- **Markdown cells** render headings, lists, quotes, fenced code, inline bold/italic/code, and links with a preview/edit toggle; markdown cells do not execute.
- **Execution:** cells run through `ComputeManager.submitCell`; the kernel returns a `KernelResult` with stdout/stderr, error/traceback, duration, output list, and variable summaries. A cell's final expression is displayed automatically (`Out [n]:`), while `display(obj)` emits multiple rich outputs.
- **Outputs:** rich cards render text, LaTeX, Markdown, tables, images, errors, stdout, stderr, traceback, and duration. Previews are capped (kernel `_MAX_OUTPUTS = 16`, table preview up to 50 rows/32 columns by default; UI further caps display), while summaries record total rows/dimensions. You can copy outputs or **Place** them on the active note/canvas (see below).
- **State:** `python.variables` holds bounded summaries (up to 80) shown in the inspector; `allowBackground` is per session; `execCount` increments only on execution; errors leave previous variables intact unless the code mutated them; cancellation marks the cell cancelled and keeps the session usable.
- **Line magics:** lightweight magics handled by the kernel: `%pwd`, `%ls`, `%who`, `%whos`, `%reset`, `%matplotlib`, `%version`, `%pip` (bounded notebook-friendly helpers; `Packages` is the full package-manager UI).

### Jupyter notebooks (`.ipynb`)

- The notebook toolbar has **Import .ipynb** and **Export .ipynb** actions. Both work entirely on notebook state and never start the Python engine.
- **Import .ipynb** opens the system document picker (accepting JSON, `application/x-ipynb+json` or providers reporting `.ipynb` as generic binary), reads at most 16 MiB, validates nbformat 4, and replaces the current cells only after the file parses successfully. Code and Markdown cells keep their source, execution counts, stdout/stderr, errors/tracebacks, and cached rich outputs; raw cells are preserved as Markdown. Cell IDs are validated and de-duplicated, and the last imported cell becomes active. Import clears cached variable summaries and, if this note's kernel is already booted and idle, resets its namespace so imported code never sees old variables; sandbox files are kept. A malformed, legacy (nbformat 3), oversized or over-limit file leaves the current notebook unchanged and shows an error message.
- **Export .ipynb** serializes the current notebook as valid nbformat 4.5 JSON with `kernelspec`/`language_info` metadata, source lines, `execution_count`, stream outputs, errors (name/value/traceback), and rich `execute_result`/`display_data` outputs. Text/plain maps to text, `text/latex` to LaTeX cards, `text/markdown` to Markdown cards, `image/*` base64 to image cards, and tables use the standard `text/plain` fallback plus `metadata.xnotes` columns/rows/totalRows so a Polars/Math Studio round-trip keeps the native table. Export uses the note title (sanitized) as the suggested `.ipynb` filename and shows a confirmation or error toast.
- **Import boundaries:** nbformat 4 only, at most 500 cells, 64 outputs per cell, 2,000,000 characters per text field, bounded table metadata, no cell execution, and no sandbox file or variable content embedded in the exported file. Because `.ipynb` files can contain arbitrary code, review imported code before pressing **Start engine** or **Run all**.

### Sandbox Files

- The **Sandbox Files** chip bar lists files in the session sandbox. **Import files** opens the system picker for CSV, TXT, JSON, PNG/JPG/JPEG/WEBP/BMP/GIF (up to 8 MiB per file), copies bytes into the sandbox, and stores them as `SandboxFile` metadata in the note snapshot.
- Use relative paths in cells (`open("data.csv")`, `pl.read_csv("data.csv")`, `df.write_csv("out.csv")`, `plt.savefig("plot.png")`). Sandbox-local absolute paths also work because Java/scientific libraries may canonicalise or require absolute paths; paths outside the session sandbox and parent traversal (`..`) raise `PermissionError` from the kernel's path guard.
- After each cell, the host scans the sandbox incrementally (metadata-first; only changed files are re-read) and mirrors files into the note snapshot. Scan limits: 32 files, 8 MiB per scanned file, 32 MiB total; extra/oversize files are skipped rather than bloating the note.
- Files written by cells persist with the note and are restored on another device/open without starting Python. Deleting a file from the sandbox removes it on next scan; removing a note removes its snapshot.

### Internet access from cells

Python cells have outbound internet access for legitimate online work such as downloading reference images, fetching datasets or calling public HTTPS APIs. Standard Python clients work without extra permissions: `urllib.request`, `http.client`, `socket.create_connection` for TCP 443, plus optional allowlisted packages such as `requests` or `httpx` installed from **Packages**.

### Download an online image into the sandbox

```python
import urllib.request
from PIL import Image

url = "https://example.com/picture.png"
urllib.request.urlretrieve(url, "picture.png")

img = Image.open("picture.png")
img  # shown as an image output; save edits with img.save("copy.jpg")
```

The target is a relative sandbox path, so the file appears in **Sandbox Files** after the cell finishes, can be read by later cells (`open("picture.png", "rb")`) and is mirrored into the note snapshot under the existing limits (32 files, 8 MiB per scanned file, 32 MiB total). Keep downloads within those limits if you want the file to travel inside the saved note; large files remain only in the temporary working sandbox and are skipped by the note scanner. With `requests` installed, `requests.get(url, timeout=30).content` works the same way; use `stream=True`/chunked writes for large responses.

### Network policy and limits

- **HTTPS only:** outbound connections must use TCP port 443. Plain `http://`, port 80 and other ports are rejected with `PermissionError: ... only outbound HTTPS (TCP port 443) connections are allowed ...`. Redirects from HTTPS to HTTP fail for the same reason.
- **Public internet only:** resolved addresses must be global public unicast IPv4/IPv6. Loopback (`127.0.0.0/8`, `::1`), private LAN networks, CGNAT, link-local/metadata addresses, multicast, reserved/documentation ranges, site-local/scoped IPv6, IPv4-mapped private addresses and IPv6 transition prefixes (6to4, Teredo, NAT64) are rejected. Hostnames pointing at localhost or LAN devices cannot be contacted through a cell; use **Sandbox Files → Import files** for local images/data.
- **Verified TLS:** default Python TLS verification stays enabled, and `configure()` points `SSL_CERT_FILE`/`REQUESTS_CA_BUNDLE` at Chaquopy's bundled `cacert.pem` so `urllib`, `ssl` default contexts, and `requests` verify public certificates. Patched `SSLContext.wrap_socket`/`wrap_bio` reject client contexts with certificate or hostname verification disabled, so self-signed/invalid certificates fail with `SSLCertVerificationError` or the verification-disabled context fails with `PermissionError`.
- **No servers, UDP or raw sockets:** only outbound TCP stream sockets are allowed. `bind`, `listen`, `accept`, `sendto`, `sendmsg`, UDP/datagram, raw sockets and external `AF_UNIX` connects/binds are blocked. Local `AF_UNIX` socketpairs are allowed internally so asyncio/async HTTP clients can run. Sources that listen for incoming connections are not supported in cells.
- **Hostname resolution:** `urllib`, `requests`, `httpx`, `socket.create_connection` and `socket.socket.connect` resolve hostnames and validate every address before connecting; direct `_socket` hostname connects are rejected. Proxies pointing at localhost or non-443 ports are blocked; use direct HTTPS URLs.
- **Downloads stay in the sandbox:** responses can only be written through the sandbox file guard (relative paths or paths inside the session sandbox). A cell can still send any data it can read to a public HTTPS destination it chooses, so only run trusted notebooks and review LLM/VLM Python code before approving it.

## Placing outputs into notes/canvases

Every rich output card has **Place** actions (`onPlaceOutput`), which create native editable objects on the active page or infinite canvas instead of screenshots:

| Output type | Placed as |
| --- | --- |
| `markdown` | Rich text box (`PythonOutputFormat.markdownItem`) parsed into paragraphs, lists, tables, code, formulas; Markdown tables become native flow tables. |
| `text` | Editable text box/item, auto-sized/clamped. |
| `latex` | Editable maths formula item (`placeMathResult`). |
| `table` | Native `TableItem` grid for Polars/NumPy/Python arrays, vectors, matrices/tensors, and table outputs. |
| `image` | Resizable `ImageItem` from Matplotlib/Pillow/sandbox images (base64 decoded and saved to the note/canvas image directory). |

The VLM tool can place outputs automatically by setting `place_image=true` / `place_tables=true` on `math_python_run_cell` or `math_python_run_all`. Imported/generated images live with note assets and are subject to normal image/size handling.

## Persistence model

- `PythonNotebookState` serializes to the Math Studio JSON snapshot (`math_studio` for the note's main workspace or `math_json` for a Math Studio instance):
  - `allowBackground`
  - `cells`: id, kind (`code`/`markdown`), code/source, exec count, stdout/stderr/error/traceback/duration, outputs (type, text, latex, table columns/rows/totalRows, image base64/mime/width/height, source, result flag)
  - `variables`: name/type/shape/preview/module
  - `files`: name/size/mime/base64 data
- On restore, outputs are rendered statically without starting Python; running cells are never left marked in-flight; variable summaries and sandbox files return; a recipient can re-run cells with relative sandbox paths intact.
- Notebook snapshots travel with the note/canvas file (including copies, exports, sync, and encrypted folders). The app-private working copies under `filesDir/python_notes/` are not backed up.

## Sandbox behavior and security boundaries

- **Path guard:** the kernel patches common Python file entry points (`open`, `io.open`, `os.open`, `listdir`, `scandir`, `chdir`, `mkdir`/`makedirs`, `remove`/`unlink`, `rename`/`replace`, `rmdir`, `stat`/`lstat`, `access`, `symlink`/`link`, and related helpers) while recording real implementations first. Inside a session, relative paths resolve under that session's sandbox. Absolute paths are accepted only inside the session sandbox (or read-only for trusted bundled/package/system paths required by scientific libraries). Parent traversal, drive-qualified paths, symlink escapes, and writes to app-private data fail with `PermissionError`.
- **Trusted frames:** calls originating from recognized scientific-library frames (Matplotlib font/cache access, NumPy/SciPy/SymPy/Polars internals, importlib, Chaquopy asset importer) receive narrow exceptions only for their own config/cache/package extraction paths. User frames do not receive write access to app-private storage.
- **Process guard:** `import subprocess` is available in cells for compatibility with libraries that inspect it, but process creation is denied with `PermissionError`: `subprocess.Popen`/`run`/`call`/`check_call`/`check_output`/`getoutput`/`getstatusoutput`, `os` and `posix` `system`/`popen`/`fork`/`forkpty`/`exec*`/`spawn*`/`posix_spawn*`, `_posixsubprocess.fork_exec`, `multiprocessing`, `pty`, and process audit events are blocked; `ctypes`/`cffi` and Python/Java interop imports remain blocked as well. Direct `import posix` and `import _posixsubprocess` are blocked in user cells.
- **Network guard:** a Python audit hook plus socket and SSL wrappers enforce the HTTPS/public-unicast/port-443 policy above for outbound sockets, reject bind/listen/accept/sendto/sendmsg, UDP/raw sockets and external AF_UNIX connections, resolve hostnames before validated numeric connects, and reject client SSL contexts with verification or hostname checking disabled. TLS verification uses Chaquopy's bundled CA bundle when available. A cell cannot reach loopback/LAN/metadata services or listen for inbound connections through Python sockets; `AF_UNIX` socketpairs remain only as in-process plumbing. This is a Python-level guardrail, not an OS firewall; native/Java interop or deliberately malicious code can bypass Python hooks, and allowed cells can still upload data they can read to public HTTPS hosts.
- **Not an OS sandbox:** CPython runs in-process with Polars' Android UID and exposes Python/Java interop through Chaquopy. The path, process and network guards are guardrails for normal notebook APIs, not a containment boundary against deliberately malicious Python or native code. Treat code and model-proposed code as trusted local code and review it in the VLM Ask dialog when applicable. See [Sync, security, backups, and updates](sync-security.md).
- **Resource limits:** single cell run timeout for VLM-triggered cells is 180 seconds in the tool path; UI runs are cancellable with `KeyboardInterrupt`; outputs are bounded in count/size; table previews are capped; sandbox scan totals are bounded; the engine can be stopped/powered off to reclaim memory.

## Package manager (Packages)

The **Packages** button in the notebook toolbar opens the curated pure-Python package manager (`PythonPackageManager` / `PythonPackageManagerUi`). It never runs `pip` and never installs arbitrary wheels from the internet.

### UI and workflow

- Search/filter the catalogue with **All**, **Installed**, and **Updates** tabs; bundled packages are shown read-only; refresh metadata, install, update, uninstall, and "update all" actions are available with busy/status/error feedback.
- Metadata is cached for 6 hours in `filesDir/python_notes/packages/catalog.json`; **Refresh** queries `https://pypi.org/pypi/<name>/json` for each allowlisted candidate.
- Installing resolves dependencies from wheel metadata (environment markers supported) but every dependency must also be in the hard-coded allowlist. If a package is not in the trusted catalogue, install/update fails with an explicit error.
- Staged extraction writes into a temporary directory, verifies, and commits transactionally under a mutex; install/update/uninstall updates `installed.json` and reloads the kernel's package path/invalidates caches so newly installed modules import without restarting the engine. Uninstall removes files and registry entries only for that package (and checks dependents).

### Verification and constraints

- **Allowed hosts only:** `pypi.org`, `www.pypi.org`, `files.pythonhosted.org`, HTTPS only, with redirect and URL host validation. JSON metadata capped at 16 MiB; wheel capped at 16 MiB; uncompressed wheel capped at 64 MiB; max 4,000 entries; max 16 MiB per entry.
- **Wheel requirements:** filename/format must be a single pure-Python `py3-none-any` wheel; SHA-256 digest must match the value published in PyPI metadata; archive entries must be relative/non-traversing/non-symlink; reject absolute paths, `..`, native extensions (`.so`, `.pyd`, `.dll`, `.dylib`), ELF/Mach-O/PE payloads, and dangerous entries.
- **Isolation:** installed packages go under `filesDir/python_notes/packages/site-packages`, never into the note sandbox or system paths. Bundled NumPy/SciPy/SymPy/Matplotlib/Pillow/Polars/Manim/Manim Physics are read-only and cannot be replaced/uninstalled. Runtime packages are third-party code executed in-process; uninstall anything you no longer trust.

### Allowlisted catalogue

Bundled/read-only entries: `numpy`, `scipy`, `sympy`, `matplotlib`, `pillow` (import `PIL`), `polars` (compat), `manim` (compat), `manim-physics` (import `manim_physics`, compat), `qiskit` (compat), `qiskit-aer` (import `qiskit_aer`, compat).

Installable trusted pure-Python packages currently include: `requests`, `urllib3`, `certifi`, `charset-normalizer`, `idna`, `httpx`, `httpcore`, `h11`, `anyio`, `sniffio`, `typing-extensions`, `rich`, `pygments`, `markdown-it-py`, `mdurl`, `networkx`, `beautifulsoup4`, `soupsieve`, `python-dateutil`, `tzdata`, `six`, `tabulate`, `openpyxl`, `et-xmlfile`, `pypdf`, `xlsxwriter`, `markdown`, `more-itertools`, `joblib`, `cloudpickle`, `pytest`, `pluggy`, `iniconfig`, `packaging`, `exceptiongroup`, `tomli`, `colorama`; quantum packages `qiskit-algorithms`, `qiskit-dynamics`, `qiskit-qasm3-import`, `openqasm3`, `arraylias`, `multiset`; and science packages `pint`, `uncertainties`, `control`, `simpy`, `mpmath`, `pyomo`, `plotly`, `narwhals`, `emcee`, `corner`, `dynesty`, `ase`, `periodictable`, `chemparse`, `skyfield`, `sgp4`, `jplephem`, `imageio`, `scikit-fuzzy`, `pygad`, with pure-Python dependencies `pyparsing`, `beautifultable`, `wcwidth`, `dill`, `stevedore`, `tqdm`, `attrs`, `sortedcontainers`, `tenacity`, `decorator`, `platformdirs`, `flexcache`, `flexparser`, `pooch`, `threadpoolctl`, `interface-meta`, `autograd`, `opt-einsum`, `setuptools`. Catalog membership is hard-coded; updating app versions may change the list.

## Worked examples

### Pandas-like table with bundled Polars

```python
import polars as pl
df = pl.DataFrame({
    "x": [1, 2, 3, 4],
    "y": [2.0, 4.1, 5.9, 8.2],
})
df.write_csv("data.csv")
df
```

Run the cell, then tap **Place** on the table output to create a native table on the note/canvas. Use `pl.read_csv("data.csv")` in a later cell to reload from the sandbox.

### NumPy matrix and Matplotlib plot

```python
import numpy as np
import matplotlib.pyplot as plt
A = np.array([[2, 1], [1, 3]])
print("det =", np.linalg.det(A))
x = np.linspace(0, 2 * np.pi, 300)
plt.plot(x, np.sin(x))
plt.title("Sine wave")
```

The matrix/array output can be placed as a native table; the Matplotlib figure is captured headless as an image and can be placed as a resizable image or inserted automatically by an approved VLM Python tool with `place_image=true`.

### Symbolic output

```python
import sympy as sp
x = sp.symbols("x")
sp.integrate(sp.sin(x)**2, x)
```

SymPy results with LaTeX render in a rich output card and place as editable formula.

### Manim animation (bundled by default)

```python
from manim import *

class Demo(Scene):
    def construct(self):
        square = Square()
        circle = Circle(color=BLUE)
        self.play(Create(square))
        self.play(Transform(square, circle))
        self.wait()

scene = Demo()
scene.render()  # writes PNG + animated GIF under media/videos/Demo/ in the sandbox
scene           # previews the final frame in the notebook
```

`manim` is bundled and installed by default (not a Packages download): the pure-Python compatibility layer covers common 2D mobject/geometry, text/MathTex, axes/graphs, ValueTracker, animation and Scene APIs and renders via the bundled Matplotlib/Pillow stack. It is not Manim's native Cairo/OpenGL 3D engine; files written by `Scene.render()` stay inside the session sandbox (`media/videos/...`).

### Manim Physics (bundled by default)

```python
from manim import *
from manim_physics import *

class Fields(SpaceScene):
    def construct(self):
        charges = VGroup(Charge(1, LEFT * 2), Charge(-1, RIGHT * 2))
        self.add(charges, ElectricField(*charges))
        p = Pendulum(2)
        self.add(p)
        self.make_rigid_body(*p.bobs)
        p.start_swinging()
        self.wait(2)

scene = Fields()
scene.render()
```

`manim_physics` is bundled and installed by default as the read-only `manim-physics` package (`xnotes-manim-physics-compat-1`). The pure-Python compatibility module covers charges/electric fields, current-carrying wires/magnetic fields, lenses/rays, radial/linear/standing waves and simple pendulum/rigid-body `SpaceScene` simulations. It is not the upstream pymunk/shapely physics engine, and `import subprocess` in cells succeeds only for compatibility while starting processes remains blocked.

## Troubleshooting

- **`import subprocess` succeeds but starting a process fails:** this is intentional. Process creation (`subprocess.Popen`/`run`, `os.system`, `fork`, spawn/exec, `multiprocessing`, `pty`, etc.) raises `PermissionError: Starting processes is blocked in the notebook sandbox`.
- **Python pane says engine is off:** press **Start engine**. Opening the pane intentionally does not start it; this is not an error.
- **`PermissionError: path is outside the notebook sandbox`:** use relative paths (recommended) or paths inside the session sandbox; `..` and app-private/system paths are blocked. Move files in through **Sandbox Files → Import files** or write them from code inside the sandbox.
- **Network request fails with `PermissionError`:** cells only allow outbound HTTPS on port 443 to public internet addresses. Use an `https://` URL (no `http://`, other ports, localhost/LAN IPs or `.local` devices), do not try to bind/listen or use UDP/raw sockets, and import local files with **Sandbox Files → Import files** instead. Hostnames must go through `urllib`, `requests`, `httpx` or `socket.create_connection`, not raw `_socket` connects.
- **HTTPS certificate error:** default TLS verification is enabled against Chaquopy's bundled CA bundle. Check the device clock/network and use a valid public certificate; keep certificate and hostname verification enabled (self-signed or invalid certificates fail with `SSLCertVerificationError` unless code deliberately weakens its own TLS context, which is not recommended). Large downloads may exist in the temporary sandbox but be skipped from the note snapshot by the 8 MiB per-file/32 MiB scan limits.
- **Import fails after installing a package:** confirm package is in the allowlisted catalogue, installation succeeded, and engine was restarted only if a native/broken module is stale; pure-Python installs reload `sys.path` live. Check the error card for missing dependency or rejected wheel.
- **Package install fails verification:** only `py3-none-any` wheels published on PyPI with a matching SHA-256 and allowlisted name/dependencies are accepted. Self-hosted/native/hosted-only packages are intentionally rejected by design.
- **Plot appears blank:** use Matplotlib's headless Agg backend (already default); call `plt.show()` is unnecessary—the kernel captures figures after the cell. Save figures with `plt.savefig("plot.png")` if you need a named sandbox file.
- **Output too large:** previews/cells are capped; print summaries or save large tables to sandbox CSV and import/place smaller ranges.
- **Kernel state confusing:** **Restart** clears namespace without deleting files/cells; **Shut down session** clears this note's session; **Power engine / Stop engine** stops all sessions and frees memory. Background execution requires the per-session switch and shows a Stop notification.

## Related pages

- [Math Studio and Calculator](math-studio.md) — Python tab integration, instances, Matrix/Data hand-offs.
- [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md) — how approved model calls run Python cells and place outputs, plus `math_python_*` tools.
- [Sync, security, backups, and updates](sync-security.md) — Python sandbox and package-manager threat boundaries.
- [Tables and data](tables-and-data.md) — how table outputs become native tables.

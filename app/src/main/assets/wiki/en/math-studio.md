# Math Studio and Calculator

Math Studio is Polars' full-screen mathematics workspace. It combines a scientific and complex calculator, symbolic algebra, numerical calculus, 2D/3D graphing, vector/scalar fields, a Data lab, **Matrix** calculator, **Python Notebook**, unit conversion, and a searchable formula reference. Each note has a main saved workspace, and every placed **Math Studio instance** button has its own complete private workspace. Results can be inserted back as editable maths/formulas, native tables/numbers, or images.

The same expression language is used on every tab. Once you understand the calculator syntax below, it works in Solver, plots, Data lab, and Matrix too. The optional LLM/VLM can drive every tab through 39 secure tools (see [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md)).

## Quick start

1. Open **Math Studio** from the `ƒ` button on a note or canvas toolbar. It restores the last saved pane before first frame (Calculator only if no pane was saved).
2. Type `2 + 3 * 4` and press **Evaluate**. The answer is `14`. The result replaces the input so an operator can continue from it.
3. Clear, then type `x = 3` and press **Evaluate**. Next type `x^2 + 2x + 1`: implicit multiplication gives `16`.
4. Try `sqrt(-1)` (shows `i`), `exp(i*pi)` (shows `-1`), and `sin(pi/2)` (shows `1` in RAD mode).
5. Switch to **Solver** to get exact forms, derivatives, integrals, limits, roots, or ODEs. Use **Insert result** there to place a formula in the note.
6. Switch to **2D plot** and enter `sin(x)` or `x^2 - 2`, then use **Insert graph** to place a PNG on the page.
7. Try **Matrix** (e.g. add `A = [[1,2],[3,4]]` and evaluate `det(A)`, then **Insert result** to place a native table/number) and **Python** (press **Start engine**, run a cell, and **Place** its output). Opening Python does not start the engine automatically.
8. Press the back button to close the studio. The workspace is saved; reopening restores the exact pane plus calculator input/variables/history, Solver choices, plots, fields, calculus, data, matrix entries, Python cells/outputs, units, and symbolic entries.

## Getting in, getting out, and inserting work

- **From the toolbar:** tap `ƒ` on a paged note or canvas toolbar.
- **From a selection:** select an equation, expression, or table and choose a Math Studio destination from the selection menu. Tables/CSV go to the Data lab; equations with `y = …`/`f(x) = …` go to 2D Cartesian; `r = …` goes to Polar; `x`/`y` equations go to 2D Implicit; `z = …` goes to 3D Cartesian; other expressions go to Solver/Symbolic.
- **Math Studio instance:** **Insert → Math Studio instance** (or the Insert menu's Math Studio instance card) puts a movable 48 px calculator badge on a page or canvas. Give it a name and one of six palette colours from its selection menu; tap it to open its own private workspace, separate from the note's main workspace and from every other instance. Deleting the icon closes its studio; a deleted icon's open Studio detects staleness and closes.
- **LLM-created instances:** by default, when the chatbot performs Math Studio work it creates a new instance with a descriptive task-specific name, places its button, stores all work inside it, and reuses it for related steps in that request. You can also ask the model to create or continue a named instance. See [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md).
- **Close and save:** the back arrow stores the workspace to the note/instance and returns to the page. A debounced live save also runs while the studio is open, and instance snapshot changes schedule note/canvas autosave, so a sudden app exit preserves the work.
- **Insert from Solver or Symbolic:** after a calculation, tap **Insert result** to place the formula as editable maths on the current note or canvas.
- **Insert from plots or fields:** tap **Insert graph** for a PNG image, or **Insert animation** to insert a strip with a play badge. Tapping that badge reopens Math Studio with the setup restored and playing.
- **Insert from Matrix:** **Insert result** places matrices as native tables, scalars as numbers, and multi-part results (LU, SVD, eigen, QR) as labelled native tables/numbers stacked as one selection.
- **Insert from Python:** rich outputs (Markdown, text/LaTeX, tables/arrays/matrices, plots/images) have **Place** actions that create native text/formula/table/image items on the active note or canvas.
- **Calculator note:** the Calculator tab itself has no Insert button in the UI. To put a numeric formula into a note, use Solver → `=` Evaluate → **Insert result**, or use the `math_calculator_insert_result` VLM tool from chat. Calculator results can also be sent to the **Units** tab.

## Expression syntax

### Numbers, operators, and precedence

| Syntax | Meaning | Examples |
| --- | --- | --- |
| `+` `−` `*` `/` | Arithmetic; use parentheses to override precedence | `(2+3)*4 = 20` |
| `^` | Power, right-associative | `2^3^2 = 2^(3^2) = 512`; `e^x` |
| `%` | **Remainder/modulo, not percent** | `17 % 5 = 2`; write percentages as `x/100` |
| `!` | Postfix factorial | `5! = 120`; `n!` works with variables |
| `2x`, `3(x+1)`, `2pi` | Implicit multiplication | `2x` means `2*x` |
| unary `−` | Negation; note `-2^2` is `-(2^2)` | `(-2)^2 = 4` |
| `<` `<=` `>` `>=` `=` `!=` | Comparisons return 1 or 0 | `2 < 3` returns `1` |
| `and`, `or` | Logical AND / OR on non-zero values | `1 and 0` returns `0` |

Scientific notation works: `1.5e-3` means `0.0015`. Powers bind tighter than multiplication, and `2^3^2` is parsed right-to-left. Use parentheses freely to avoid ambiguity.

### Names, constants, and variables

- Names start with a letter or `_` and may contain letters, digits, and `_`. Case is accepted; function/constant names are matched case-insensitively.
- Built-in constants include `pi` (or `π`), `tau`, `e`, `i` (or `j`), `phi`, `gamma_e`, `inf`/`infinity`/`∞`, `nan`, and physical constants such as `c`, `h`, `hbar`, `G`, `kB`, `Na`, `R`, `qe`, `me`, `mp`, `mn`, `mu0`, `eps0`, `alpha_fs`, `bohr`, `Ry`, `eV`, and `sigma_sb`.
- In the **Calculator**, assigning `name = expression` stores the value in that workspace. The saved variable appears above the expression field and stays available until the studio is closed. Example: `a = 2`, then `b = a^2 + 1`, then `sqrt(b)`.
- `ans` always holds the last calculated value, including complex values. After evaluating, `ans` can be used in the next expression.
- In **Solver**, plots, and fields, variable names are bound by the tab: `x` in 2D Cartesian, `theta` in polar, `t` in parametric/animations, `x,y` in 3D Cartesian and implicit 2D, `x,y,z` in 3D fields, and `z`/`re`/`im` in complex modes.

### Functions and common tasks

Function calls use parentheses, such as `sin(x)`. A few unary functions also accept a bare argument (`sin x`, `sqrt 2`, `ln x`), but parentheses are clearer and avoid precedence surprises; write `sin(x)^2` rather than `sin^2(x)` in plain text.

| Task | Syntax | Example |
| --- | --- | --- |
| Square/cube/nth root | `sqrt(x)`, `cbrt(x)`, `root(x, n)` | `root(27, 3) = 3`; `sqrt(-1) = i` |
| Natural/base-10/base-b log | `ln(x)`, `log(x)`, `log(x, b)` | `ln(e^2) = 2`; `log(1000) = 3` |
| Trig and inverse trig | `sin`, `cos`, `tan`, `asin`, `acos`, `atan`, `atan2(y,x)` | `sin(pi/2) = 1` |
| Hyperbolic | `sinh`, `cosh`, `tanh` and inverses | `sinh(0) = 0` |
| Complex helpers | `re(z)`, `im(z)`, `arg(z)`, `conj(z)`, `abs(z)` | `abs(3+4i) = 5` |
| Rounding/combining | `floor`, `ceil`, `round`, `trunc`, `frac`, `min`, `max`, `mod(a,b)`, `hypot(x,y)`, `clamp(x,lo,hi)` | `floor(2.7) = 2` |
| Random | `rand()`, `randint(a,b)`, `randn()`, `randseed(n)` | `randseed(42)` makes later random values repeatable |
| Special functions | `gamma`, `zeta`, `erf`, `factorial`, `binomial(n,k)`, Lambert W, Bessel, Airy, elliptic, orthogonal polynomials, number theory | `gamma(5) = 24`; `zeta(2) ≈ 1.644934` |
| Waves/shapes | `heaviside`, `square`, `triangle`, `sawtooth`, `gauss(x,mu,sigma)`, `lorentzian`, `bump` | `gauss(x, 0, 1)` |

`log(100) = 2` and `ln(e) = 1` are the most common source of confusion: `log` alone is base 10, while `ln` is natural log. Use `log(x, 2)` or `log2(x)` for base 2.

### Sums, products, and chained binders

`sum(variable, from, to, body)` adds a body over an integer range; `prod(...)` multiplies. Examples:

- `sum(n, 1, 10, n) = 55`
- `prod(k, 1, 4, k) = 24`
- `sum(n, 0, 10, x^n / n!)` approximates `e^x`
- Chained form: `sum(n, 0, 10)(x^n / n!)`, or nested `sum(n,1,2)(prod(m,1,2)(n*m))`

The index variable is local to the sum/product and restores its previous value afterward.

### Angles, complex numbers, and gaps

- The Calculator has a **RAD/DEG** chip. It changes how `sin`, `cos`, `tan` and inverse trig interpret angles there. Solver and plots evaluate angles in radians; to plot degrees, convert explicitly, for example `sin(x*pi/180)`.
- Complex numbers use `i` (or `j`). `sqrt(-1)` returns `i`; `exp(i*pi)` returns `-1`; `(2+3i)*(4-i) = 11+10i`.
- Real plots show a gap wherever the expression has a significant imaginary part or is undefined, rather than drawing a misleading curve. This is why `sqrt(x)` starts at `x = 0` and `ln(x)` starts at `x > 0`.

## Calculator tab

### Screen guide

- **Expression field:** large monospace input. Type directly or use the keypad below. Press Enter/Done or **Evaluate** to compute.
- **Result field:** after evaluation the formatted answer is placed in the same field. Errors appear below in red.
- **Variables readout:** when variables exist, their names and values are shown above the field.
- **DEG/RAD chip:** toggles radians/degrees for trigonometric functions.
- **Keypad:** digits, `.`, `+`, `−`, `×`, `÷`, parentheses, `=`, `C` (clear), backspace, `Ans`, `π`, `e`, `i`, `%`, factorial, powers, reciprocal, square root, trig/log/hyperbolic functions, `rand()`, `randint(...)` and `randn()`.
- **Send to units:** when the last answer is a finite real value, opens the Units tab seeded with that value.
- **Reference:** opens the Reference tab with insert-at-cursor mode, so choosing a function or constant inserts it into the current calculator expression.
- **History:** on wide screens the history column lists recent calculations; on narrow screens it is available below/alongside the calculator. Tap an entry to put its expression back into the input. History keeps up to 60 entries, newest first, and has its own **Clear** control. Only a new evaluation adds history; typing does not.

### How evaluation works

- **Chain after `=`:** after an answer, typing an operator such as `+`, `−`, `*`, `/`, `^`, `%`, or `)` continues from the displayed answer. Typing a new number or name starts a fresh expression.
- **Assignments:** the whole input `name = expression` stores the value and sets `ans`; invalid names are treated as normal expressions and produce an error.
- **Errors:** a syntax error, unknown symbol, divide-by-zero-style non-finite result, or unreadable number displays an error and leaves the previous answer intact. Fix the input and evaluate again.
- **Complex display:** real results show normally; complex results show `a + bi`/`a − bi` form. `ans` keeps the full complex value even if the display rounds it.

### Worked examples

| Input | Result | What it shows |
| --- | --- | --- |
| `2 + 3 * 4` | `14` | Multiplication precedes addition |
| `(2 + 3) * 4` | `20` | Parentheses override precedence |
| `2pi * 3` | `18.8495559…` | Implicit multiplication and constants |
| `2^3^2` | `512` | Right-associative powers |
| `17 % 5` | `2` | `%` is remainder/modulo, not percent |
| `5!` | `120` | Factorial |
| `sqrt(-1)` | `i` | Complex square root |
| `(2 + 3i) * (4 - i)` | `11 + 10i` | Complex arithmetic with `i` |
| `exp(i*pi)` | `-1` | Euler's identity |
| `abs(3 + 4i)` | `5` | Complex modulus |
| `x = 3`, then `x^2 + 2x + 1` | `16` | Stored variable and implicit multiplication |
| `ans^2` after `sqrt(2)` | `2` | `ans` holds the previous result |
| `sin(pi/2)` in RAD | `1` | Radian mode |
| `sin(30)` in DEG | `0.5` | Degree mode |
| `log(1000)` / `ln(e^2)` | `3` / `2` | Base-10 vs natural log |
| `root(27, 3)` | `3` | nth root |
| `sum(n, 1, 100, n)` | `5050` | Summation |
| `prod(k, 1, 5, k)` | `120` | Product |
| `\frac{1}{2} + \frac{1}{4}` | `0.75` | LaTeX pasted or typed via the maths keyboard |
| `\int_{0}^{1} x^2 dx` | `0.333333…` | LaTeX integral conversion |

## Solver tab

Solver accepts plain calculator syntax or LaTeX (the maths keyboard and handwriting/LaTeX insertion produce LaTeX, which is converted to the engine syntax). Choose an **operation**, the **variable** (default `x`), any extra fields shown for that operation, and optionally a **method**:

- **Auto:** tries symbolic first, falls back to numeric where exact form is unavailable.
- **Symbolic:** requires a closed-form/antiderivative/polynomial result and reports an error when none exists.
- **Numeric:** forces numerical evaluation, quadrature, or root finding.

| Operation | Enter in Expression | Extra fields | Example |
| --- | --- | --- | --- |
| `=` Evaluate | Any expression or LaTeX | Variable not used | `2^10 + sqrt(9)` → `1027` |
| `Simplify` | Expression to simplify | Variable | `(x^2 - 1)/(x - 1)` → `x + 1` |
| `d/dx` Derivative | Function of the variable | Variable, order 1–4 | `x^3 + 2x` → `3x^2 + 2` |
| `∫ dx` Integral | Indefinite integrand | Variable | `x^2` → `x^3/3` |
| `∫ₐᵇ` Definite | Integrand | Variable, From, To, Method | `sin(x)`, 0 to `pi` → `2` |
| `f′(at)` Derivative at point | Function | Variable, At, order 0–6 | `x^3`, At `1` → `3` |
| `lim` Limit | Function | Variable, At, Method | `sin(x)/x`, At `0` → `1` |
| `Taylor` | Function | Variable, At, order 1–24 | `sin(x)`, At `0`, order `9` |
| `Solve` | Polynomial or equation expression | Variable, Guess/At, bracket From/To, Method | `x^2 - 3x + 2` → roots `1, 2` |
| `ODE` | Right-hand side `f(x, y)` only, not `y' = ...` | `x₀`, `y₀`, `x₁`, method | `y` from `x₀=0`, `y₀=1` to `x₁=1` → `e` |
| `Monte Carlo` | Integrand | Variable, From, To, Samples, Seed | `e^(-x^2)` on `[0, 2]` |

Notes:

- **`d/dx` and `Taylor`** return exact text/fraction forms and a LaTeX preview where available.
- **Definite integrals** use symbolic antiderivatives in Symbolic mode; in Auto/Numeric mode they use adaptive Simpson quadrature, with improper quadrature for infinite bounds (`inf`/`-inf`).
- **`Solve`** finds all polynomial roots in the complex plane when possible. Non-polynomial equations use Newton from the Guess, falling back to bisection on the bracket `[From, To]`; Numeric skips the symbolic root path. Ensure the bracket changes sign for bisection.
- **`ODE`** methods are Euler, Midpoint, Heun, Runge–Kutta 4, and Dormand–Prince 45 (`RK45`). RK45 adapts its step; Euler, Midpoint, Heun, and RK4 use a fixed 400-step integration grid. The solution curve is plotted below the result.
- **`Monte Carlo`** reports an estimate with standard error and a convergence trace, using the chosen sample count and seed.
- **`Insert result`** places the result in the current note/canvas as editable LaTeX maths. The inserted formula uses the original input and result.
- If a limit or integral does not settle/converge, an inline error explains why; try switching between Symbolic and Numeric or changing the bounds.

## Graph 2D tab

Select the mode first; each mode has its own list of entries and examples. Up to six curves can be shown per family.

| Mode | Enter | Variables | Examples |
| --- | --- | --- | --- |
| Cartesian | Right side `f(x)` only; plotted as `y = f(x)` | `x` | `sin(x)`, `x^2 - 2`, `e^(-x^2)` |
| Polar | Right side `r(θ)` | `theta` (also `t` while not animating) | `2*cos(3*theta)`, `1 + cos(theta)`; set **Turns** for spirals |
| Parametric | Separate `x(t)` and `y(t)` fields | `t` | `cos(t)` / `sin(t)`; `cos(3t)` / `sin(2t)` |
| Implicit | Left side `f(x, y)` only; plotted as `f(x,y) = 0` | `x`, `y` | `x^2 + y^2 - 4`, `x^2 - y^2 - 1` |
| Complex | Expression `f(z)` on the complex plane | `z` (real/imag supplied automatically) | `z^2`, `exp(z)`; hue shows phase and brightness magnitude |

Controls and styling:

- Add or remove curves/entries; each entry has a visibility eye, a colour dot, and an optional domain section. The global **Domain** card sets the visible x/y window. Entry domains can narrow individual curves.
- Drag to pan and pinch to zoom. **Reset** restores the default window; **Grid** toggles the grid.
- **Insert graph** exports the current view as a PNG. When animation is enabled and has a valid range, **Insert animation** exports a strip with a play badge.
- For polar/implicit curves, a domain narrows θ or x/y sampling. For parametric curves, the domain controls `t` range.
- Complex plots use domain colouring: hue = argument `arg f(z)`, brightness = modulus `|f(z)|`; the legend shows the phase key.
- **Animation** adds a shared parameter `t` with a min/max range, step count, play/pause, and optional **Share t** (for parametric curves, where the curve grows over t).

## Graph 3D tab

| Mode | Enter | Variables | Example |
| --- | --- | --- | --- |
| Cartesian | `f(x, y)` (plotted as `z = f(x,y)`) | `x`, `y` | `sin(x)*cos(y)`, `x^2 - y^2` |
| Cylindrical | Radius `r(θ, z)` | `theta`, `z` (also `th`) | `1 + 0.2*sin(4*theta)` |
| Spherical | Radius expression `r(θ, φ)` | `theta`, `phi` (also `th`, `ph`) | `1 + 0.3*sin(3*theta)*cos(2*phi)` |
| Parametric | Separate `x(u,v)`, `y(u,v)`, `z(u,v)` fields | `u`, `v` (and `t` when animation is active) | Torus: `(2+cos(v))*cos(u)`, `(2+cos(v))*sin(u)`, `sin(v)` |
| Implicit | Expression `f(x, y, z)` only; plotted as `= 0` | `x`, `y`, `z` | `x^2 + y^2 + z^2 - 1` |
| Complex surface | `f(z)`, `z = x + iy` | `z` | `z^2`; choose Real, Imaginary, Magnitude, or Argument |

Controls:

- Orbit with one-finger drag; pinch zooms the camera when **Lock domain** is on. Toggle Lock domain off to let zoom change the sampled box.
- **Domain** sets explicit x/y/z min/max and centre (`cx`, `cy`, `cz`) for every mode. **Resolution** (14–72) controls mesh density and rendering cost.
- Each surface/entry has visibility, colour, remove, add, and per-surface `u`/`v` or parameter domains where available.
- **Grid** toggles the reference grid. Height/value colour ramps help distinguish peaks and wells; the legend identifies them.
- **Animation** adds time `t` and supports **Insert current frame** or **Insert animation**. In parametric mode **Share t** makes the surface sweep over `t`.
- **Insert graph** saves a PNG; **Insert animation** creates a playable animation strip whose badge restores the setup.

## Fields tab

Fields draw a whole grid of values or arrows, not a single curve.

| Mode | Fields to enter | Variables | Example |
| --- | --- | --- | --- |
| Scalar 2D | One expression `f(x, y)` | `x`, `y` | `sin(x)*cos(y)` |
| Vector 2D | Two expressions `P(x,y)`, `Q(x,y)` | `x`, `y` | `-y`, `x` for rotation |
| Scalar 3D | One expression `f(x, y, z)` | `x`, `y`, `z` | `x^2 + y^2 - z^2` |
| Vector 3D | Three expressions `P`, `Q`, `R` | `x`, `y`, `z` | `-y`, `x`, `0` |

- **Region:** `x ±`, `y ±`, `z ±` set the half-width around the centre (`cx`, `cy`, `cz`). **Density** controls arrow/grid spacing. For scalar 3D, **Level** selects the isosurface slice; **Colour map** chooses Jet or another palette; **Colour by value** lets vector arrows use magnitudes instead of per-field colours.
- **On path:** switch the field display from a full grid to sampling only along a curve or surface. In 2D enter `x(s)`, `y(s)` and an `s` range; in 3D enter `x(u,v)`, `y(u,v)`, `z(u,v)` and a `u,v` range. The field is then drawn as a coloured polyline/path or arrow ribbon on that path.
- **Probe:** enter `x₀`, `y₀`, `z₀`; the readout shows the field value or vector at that point. This is also included in exported images.
- **Insert graph** / **Insert animation** export the field view or time animation as PNG data to the note/canvas.

## Calculus tab

This tab gathers six numerical tools (results are numeric, with values, error/iteration details, and a plot where points are available):

- **Derivative:** high-order central difference of order 0–12 at a point; order 0 samples `f` itself.
- **Integral:** definite integral using **Adaptive Simpson**, **Gauss–Legendre**, or **Romberg**; reports value, estimated error, and evaluation count.
- **ODE:** solves `dy/dx = f(x, y)` on `[x₀, x₁]` with a chosen step count and **Euler**, **Midpoint**, **Heun**, **RK4**, or **Dormand–Prince 45**; plots the trajectory.
- **Root:** finds a root with **Bisection** on `[left, right]`, **Newton** from a guess, or **Secant**; reports root, iterations, and residual. Bisection needs a sign change.
- **Limit:** samples both sides of the target and reports a stable two-sided limit when one exists.
- **Series:** sums `a(n)` from `from` to `to` and plots running partial sums; large ranges are sampled for the plot.

Each tool has its own expression, variable, and numeric fields; switch tools with the selector at the top. Errors such as a missing sign change or non-finite result appear inline.

## Data lab tab

The Data lab turns tables into plots and fits. It accepts numeric data pasted as CSV/TSV/text, imported from a note table via selection, or edited point by point.

### Import formats

- **Column pairs:** one point per line as `x y` (or comma/semicolon/tab separated); every two columns become a separate series.
- **`x y [xerr] [yerr]`:** one series per table; two columns mean x/y, three mean x/y/y-error, four mean x/y/x-error/y-error.
- **Table layout:** columns are interpreted by width: 2 = x,y; 3 = x,y,y-error; 4 = x,y,x-error,y-error; otherwise consecutive pairs.
- Use **Replace all series** to start fresh, or append to add datasets. Blank lines and non-numeric cells are skipped.

### Plotting, fitting, and presentation

- Each series has a colour, visibility, line style (Solid/Dashed/Dotted/Off), point markers, x/y error bars, optional fill under the curve, smooth spline, and a tangent count.
- **Fit:** Off, Linear, Polynomial (degree), Exponential, Logarithmic, Power law, or Gaussian. Fits show their equation and weighted R²; y error bars act as weights when present. Exponential/Power/Logarithmic fits skip non-positive points where the transform is undefined.
- **Smooth:** Off, Moving average, or Median with a window size (odd-sized windows 3–101).
- **Titles:** plot title, x label, y label, and palette (Studio, Tableau, Pastel, Neon).
- **Scales & ticks:** x/y scale Linear, Log10, or Power (with custom exponent), tick target, grid, and auto-fit domain. Tangents can be drawn at up to a chosen count within a range, or across the data range when blank.
- **Insert graph** exports the complete chart as PNG; the legend, axis labels, title, fit, error bars, and tangents are rendered through the same pipeline.

## Matrix tab

The Matrix tab is a full complex-matrix calculator with any number of named matrices.

### Managing matrices

- Matrices are created automatically with default names (`A`, `B`, …) and can be renamed. Select a matrix entry to edit cells in a grid; use row/column steppers to add/remove rows and columns and the row/column menus to permuate/reorder them.
- Cell edits accept plain numbers, complex values (`2+3i`), fractions (`1/2`), expressions, and symbols; invalid input is reported at evaluation time.
- **Import:** paste/import CSV/TSV rows, or send a native/flow table from the note (**Send table to Matrix**). If the table contains handwritten cells, Polars reads them into numeric values first. Vectors keep row/column orientation.
- **Fraction display:** toggle decimal vs exact fraction output; `fractions` is also a tool argument.
- Matrices and their snapshot are isolated per note/main workspace or per Math Studio instance.

### Expression syntax and operations

The expression line accepts matrix algebra with usual precedence and parentheses. Examples: `A^3 + B - C*(D+E^9)`, `A*B`, `transpose(A)`, `2*A - 3*B`.

| Operation | Syntax | Notes |
| --- | --- | --- |
| Arithmetic | `+`, `-`, `*`, `/`, integer powers `A^n` | Matrix multiplication is `*`; scalar/matrix combos follow matrix rules; division uses inverse when valid. |
| Determinant / inverse | `det(A)`, `inv(A)` | Singular matrices report an error. |
| Structure | `transpose(A)`, `rank(A)`, `trace(A)`, `rref(A)`, `ref(A)`, `adj(A)`, `cofactor`, `minor` | Works with complex entries. |
| Characteristic | `charpoly(A)`, `eigenvalues(A)`, `eigenvectors(A)`, `eigen(A)` | Eigen results return structured values/bundles as appropriate. |
| Factorisations | `lu(A)`, `qr(A)`, `chol(A)`, `SVD(A)`/`SDV(A)`, `singularValues(A)`, `svdU(A)`, `svdS(A)`, `svdVh(A)` | Multi-part results are shown as labelled bundle cards/parts and can be placed individually or together. |
| Matrix functions | `exp(A,n)` (Taylor series), `solve(A,b)`, `pinv(A)` | Shape/rank errors are reported inline. |
| Constructors | `diag(...)`, `identity(n)`, `zeros(r,c)`, `ones(r,c)`, swaps | Useful in expressions without creating grids manually. |
| Vector helpers | `dot(u,v)`, `norm(v)` | Row/column orientation preserved. |
| Literals/import | Matrix cells, CSV/TSV, table hand-off | Values evaluate with complex arithmetic and angle mode. |

Evaluation runs off the main thread (`state.busy`); errors appear below the expression field and leave the last result selectable.

### Placing Matrix results

After evaluating (or supplying `expression`/`fractions`/`part`), choose **Insert result**:

- A **matrix** becomes one or more native `TableItem` cells (right-aligned numeric table styling) on the active note/canvas.
- A **scalar** (e.g. `det(A)`, `rank(A)`, `trace(A)`) becomes an editable number/text item.
- A **bundle** (LU, SVD, eigen, QR, etc.) becomes labelled native parts: `L`, `U`, `U`/`Σ`/`V` etc. stacked as one selection. Use the optional `part` argument to place a single labelled part.
- Placement uses `MatrixOutputFormat` to build layouts within the page/visible canvas (max width/height fractions) and selects the placed items so they can be dragged immediately. The same action is available to the LLM as `math_matrix_insert_result`.

## Python tab

The Python tab is a full on-demand Jupyter-style notebook integrated into Math Studio. Opening the pane registers the session and restores sandbox files but **does not start the engine**; press **Start engine** (or let an approved VLM Python tool run) to boot CPython. It provides code and Markdown cells, rich outputs (stdout/stderr, LaTeX, tables, Matplotlib/Pillow images), sandbox files, the curated package manager, variable inspector, Compute Manager, and **Place** actions that insert Markdown/text/maths/tables/images as native note/canvas objects. Each note and each instance has its own isolated namespace/session/sandbox. Full details, bundled packages, limits, and security boundaries are in [Python Notebook](python-notebook.md).

## Symbolic tab

Enter an expression, a variable (default `x`), an optional **At** point, and an **order**, then press a button:

- **d/dx** — first symbolic derivative with respect to the variable.
- **d²/dx²** — second symbolic derivative.
- **∫ dx** — indefinite symbolic integral; shows an error if no elementary closed form is found.
- **Simplify** / **Expand** — rewrite the expression algebraically.
- **Taylor** — Taylor polynomial about `At` up to order 1–24.
- **Solve** — polynomial roots in the complex plane; requires a polynomial in the variable.
- **Limit** — symbolic limit as the variable approaches `At`, with numeric fallback.

Results include exact/fraction text, a detail line, and LaTeX where available. The **LaTeX** region is selectable text for pasting; graph/Solver/Symbolic insert actions place editable objects in the note.

## Units tab

- **Categories:** Length, Mass, Time, Temperature, Electric current, Amount of substance, Luminous intensity, Angle, Area, Volume, Speed, Acceleration, Force, Energy, Power, Pressure, Frequency, Charge, Voltage, Capacitance, Resistance, Conductance, Magnetic flux, Magnetic flux density, Inductance, Radioactivity, Absorbed dose, Equivalent dose, Catalytic activity, Data, Density, Dynamic viscosity, Kinematic viscosity, Wavenumber.
- **Converter:** enter a value or expression, pick a category and From/To units, optionally tap **Swap**, and read **Converted**. Temperature conversions include affine offsets (°C/°F/K).
- **Equivalents:** shows the same value in every unit in the category as a table.
- **Use in Calculator:** sends a real converted value back to the Calculator and evaluates it, switching to the Calculator tab.
- Bad/non-numeric input shows a read prompt instead of a result.

## Reference tab

Search the built-in catalogue of functions and constants. Results update as you type and match names, aliases, syntax, and descriptions; category chips narrow the list. Tap a function/constant to place it into the Calculator (at the cursor when opened from the Calculator's **Open reference** button, otherwise replacing the active expression).

- **Function categories:** Elementary, Random, Complex numbers, Trigonometry, Special functions, Bessel & Airy, Elliptic & orthogonal, Spherical harmonics, Number theory, Waves & shapes.
- **Constants:** `pi`, `tau`, `e`, `i`, `phi`, `gamma_e`, `inf`, `nan`, plus physical constants `c`, `h`, `hbar`, `G`, `kB`, `Na`, `R`, `qe`, `me`, `mp`, `mn`, `mu0`, `eps0`, `alpha_fs`, `bohr`, `Ry`, `eV`, `sigma_sb` and common aliases.
- **Selected highlights:** `abs`, `sign`, `floor`, `ceil`, `round`, `trunc`, `frac`, `min`, `max`, `mod`, `hypot`, `clamp`, `rand`, `randint`, `randn`, `randseed`, `sqrt`, `cbrt`, `root`, `exp`, `ln`, `log`, `log2`, `logn`, `sinc`, `re`, `im`, `arg`, `conj`, full trig/hyperbolic and inverses, `gamma`, `beta`, `factorial`, `binomial`, `erf`/`erfc`/`erfi`, Fresnel, zeta, polylog, Lambert W, AGM, Bernoulli, incomplete gamma/beta, hypergeometric, Bessel J/Y/I/K, Airy Ai/Bi, elliptic K/E/Pi, Legendre/associated Legendre/Hermite/Laguerre/Chebyshev, spherical harmonics, `gcd`, `lcm`, `isprime`, `prime`, `totient`, `mobius`, `sigma`, `fib`, `partitions`, and waves/shapes.

## Maths keyboard

The on-screen **maths keyboard** appears while editing inline formulas in flowing text and inside Solver/Symbolic input. It has:

- A fixed number/operator block with digits, operators, `x`, `y`, and parentheses.
- Function pages with fractions, powers, subscripts, square/cube/nth roots, absolute value, derivative/integral templates, sums/products, limits, infinity, arrows, trig/log/exp, `π`, `e`, comparison symbols, Greek letters, and `Δ`.
- An **ABC** letter page with A–Z, a–z, Greek upper/lower case, `∂`, and `∇`.
- Swipeable page dots and controls for clear/dismiss, backspace, caret left/right, **space**, and **Enter**. `#` marks where the caret lands inside a template, and selected text is wrapped/replaced when a template is inserted.
- **Enter** runs the current Solver/Symbolic operation or finishes the formula; **C** clears the focused entry or closes the inline keyboard from text.

## Animations, snapshots, and Math Studio instances

- **Animation:** Graph 2D, Graph 3D, and Fields share a time parameter `t` with min/max range, step count, play/pause, and optional **Share t**. In parametric modes, Share t sweeps the curve/surface over `t`; otherwise `t` is available as a variable in the expression. Insert animation creates an image strip with a play badge; tapping the badge reopens the studio with the setup restored and plays it.
- **Static inserts** create PNG images in the note/canvas. The current view (including legend, axes, fit, and probe readout where applicable) determines the exported image.
- **Main workspace snapshot:** the note keeps its main Math Studio workspace in `math_studio` JSON on the document (`Document.mathStudioJson` / `InfiniteDocument.mathStudioJson`). It covers every tab: calculator input/result/variables/history, Solver fields/result, 2D/3D plots, Fields, Calculus, Data lab series/fit, Matrix entries/input/fraction mode, Python state, Symbolic, Units, and the selected tab.
- **Math Studio instance:** a separate movable 48 px rounded calculator badge created from **Insert → Math Studio instance**. Each instance stores its own complete private snapshot (`studioJson`) inside its document item (`math_instance` / `math_json`) and has its own `workspaceKey` used to isolate its Python kernel/sandbox. Multiple instances can coexist in one note/canvas. It is not resizable by object handles; tap it to open its workspace, or use rename/edit/recolour from the selection menu. Deleting the badge closes its open studio and removes its stored workspace.
- **Isolation and restore:** a brand-new instance starts from fresh defaults and never inherits the note's main workspace or another instance's data. Opening Math Studio or any instance restores the saved snapshot and any pending animation/request synchronously before first composition, so the saved pane never flashes Calculator first. Math Studio instance snapshots, including Matrix and Python cells/outputs/variables/sandbox files, persist with the note/canvas file, exports, copies, sync, and vaults.
- **LLM/VLM automation:** the chatbot can create/list/target instances and run every Math Studio tab through policy-gated tools. By default its Math Studio work creates a new descriptively named instance button and persists calculations/graphs/matrices/Python in that instance; see [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md).

## Worked examples

| Goal | Steps |
| --- | --- |
| Solve `x² − 3x + 2 = 0` exactly | **Solver** → operation `Solve` → expression `x^2 - 3x + 2` → variable `x` → **Compute**. Roots show as `1` and `2`. |
| Find the derivative of `sin(x)·e^x` at `x = 0` | **Solver** → `d/dx` or `f′(at)`. For exact derivative use `d/dx` with variable `x`; for a numeric value use `f′(at)`, At `0`, order `1` (with Auto/Numeric). |
| Evaluate an integral exactly | **Solver** → `∫ₐᵇ` → expression `x^2`, From `0`, To `1`, Method **Symbolic** → result `1/3` (or `0.333333…` in Numeric). |
| Approximate an improper integral | **Solver** → `∫ₐᵇ` → expression `e^(-x^2)`, From `-inf`, To `inf`, Method **Numeric** → approximately `1.7724538509` (`√π`). |
| Plot a circle implicitly | **2D plot** → mode **Implicit** → enter `x^2 + y^2 - 9` → adjust x/y domain to fit `-4..4` → **Insert graph**. |
| Plot a polar rose | **2D plot** → mode **Polar** → expression `2*cos(3*theta)` → set **Turns** to `2` or more → **Insert graph**. |
| Plot a surface | **3D plot** → **Cartesian** → enter `sin(x)*cos(y)` → set domain `x,y` to `-5..5` → rotate/pinch → **Insert graph**. |
| Integrate `y' = y`, `y(0)=1` to `x=1` | **Solver** → operation **ODE** → expression `y` (RHS only) → `x₀=0`, `y₀=1`, `x₁=1`, method `RK45` → **Compute**. The result is approximately `e`; the plot shows the curve. |
| Convert `100 km/h` to `m/s` | **Units** → choose **Speed** → From `km/h`, To `m/s`, Value `100` → **Converted**; tap **Use in Calculator** to return with `27.777…`. |
| Fit a line to data | **Data lab** → **Paste** `x,y` rows or select a table and send it to Data → choose **Linear** fit, adjust labels/scale → **Insert graph**. |
| Explore a complex function | **2D plot** → **Complex** → `exp(z)` or `z^2`; hue is phase, brightness is magnitude. |
| Compute a determinant and inverse | **Matrix** → add/edit `A` or import a table → evaluate `det(A)` or `inv(A)` → **Insert result** places a native table/number on the note/canvas. |
| Decompose a matrix into labelled parts | **Matrix** → evaluate `SVD(A)` or `lu(A)` → **Insert result** places all labelled parts together; use `part="U"`/`"Σ"`/`"L"` for one part. |
| Plot with Python | **Python** → **Start engine** → run Matplotlib code → **Place** the image output (or ask the chatbot to run `math_python_run_cell` with `place_image=true`). Only the engine starts on demand. |
| Keep separate projects | Create a named **Math Studio instance** (or ask the LLM for one), do all work inside it, and leave the note's main workspace untouched. Copy/export the note and the instance snapshot travels in the item. |
| Insert a reusable calculator-note | **Insert → Math Studio instance**, tap the icon, build the workspace; copy the note/canvas file and both carry their own instance data. |

## Common errors and fixes

- **“Unknown symbol x”** — in Calculator variables must be assigned first (`x = 3`); in Solver/plots the variable name must match the field (default `x`). Check whether your mode uses `theta`, `t`, `u`, `v`, or `z`.
- **Wrong trig result** — check the Calculator's RAD/DEG chip. Plots and Solver expect radians; convert degrees with `x*pi/180`.
- **`%` gives a small whole number** — `%` is modulo/remainder. For percent, divide by 100.
- **“No elementary antiderivative”** — use `∫ₐᵇ` with Numeric or Auto instead of indefinite `∫ dx`.
- **“Not a polynomial” on Solve** — transcendental equations need Numeric mode, a good Guess, or a bracket with a sign change for bisection.
- **Blank graphs** — check expressions are non-blank, variables use the right names, the visible domain covers the interesting region, and log/sqrt expressions are real in that range.
- **Complex gaps in real plots** — this is intentional; `sqrt(x)` and `ln(x)` have no real values on the negative side. Use the Complex mode to inspect complex values.
- **Latex is not recognized** — paste plain LaTeX commands such as `\frac{a}{b}`, `\sqrt{x}`, `\int_{0}^{1} x^2 dx`, or use the maths keyboard; remove surrounding Markdown/backticks if mis-parsed.
- **Insert result disabled** — run the operation successfully first; the Calculator tab itself has no UI insert button, and empty/failed results cannot be inserted. Use Solver Evaluate, Matrix/Python Place, or the LLM tool.
- **Matrix error** — check dimensions for `*`, square matrices for `det`/`inv`/`lu`/`qr`/`chol`/`eigen*`/SVD (or `pinv` for rectangular), and right-hand-side row count for `solve(A,b)`. Singular matrices reject inverse/solve.
- **Matrix rows overwritten/truncated** — cell editing respects matrix dimensions; use row/column steppers or re-import CSV/table. Fraction display may show exact rationals while computations remain complex-capable.
- **Python engine off / no output** — opening the tab does not boot Python. Press **Start engine**; check Compute Manager state/RAM and error card. Python outputs only appear after a cell runs; pure-Python package imports may need install via Packages, and `PermissionError` means a path escaped the sandbox (use relative paths/import through Sandbox Files).
- **Python placement disabled** — some output types (empty text/image/failed cell) have nothing to place; ensure the cell produced a non-empty output and an active page/canvas exists.
- **Saved pane flashes Calculator** — fixed in current builds by synchronous restore before first frame; if seen, update.
- **Instance missing after restart or duplicate names** — deleting the badge removes its workspace; names are user/model chosen and may repeat, so use selection/rename to distinguish. Workspace IDs returned by the LLM are per-process; ask it to list instances after an app restart.

## Related pages

- [Study, OCR, handwriting, and AI](study-ai.md) — handwriting recognition and AI features that can send formulas here.
- [Tables and data](tables-and-data.md) — table creation, OCR, Matrix/Data hand-off, solid styling, and numeric alignment.
- [Python Notebook](python-notebook.md) — engine, cells, outputs, packages, sandbox, and limits.
- [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md) — secure tool catalog, policies, named instances, and chat workflows.
- [Notes, drawing, and pages](notes-and-drawing.md) — how editable maths and graph images behave on pages and canvases.
- [Preferences reference](preferences.md) — appearance, touch, and defaults that affect notes and canvases.

# Math Studio

Math Studio is a full-screen mathematics workspace opened from the **Math Studio** toolbar item, or by sending selected formulas, text/flow expressions, or recognized handwriting to it. Each note remembers its own workspace snapshot across close/reopen and export.

## Shared workspace controls

- **Ten tabs** across the top (horizontally scrollable): Calculator, Solver, Graph 2D, Graph 3D, Fields, Calculus, Data, Symbolic, Units, Reference.
- **Close/save:** the back button stores the workspace in the note and returns to the page/canvas. A debounced live save keeps the workspace even if the app closes.
- **Insert results back:** graph tabs have **Insert graph** (PNG) and **Insert animation** (PNG animation frame) buttons; Solver/Symbolic can insert LaTeX back into the note/canvas; Math results become editable maths.
- **Send selections in:** select a formula or table on the page/canvas and choose Math Studio destination — Symbolic, Solver, Graph 2D, Graph 3D, or Data (tables import as data). Polar `r = …`, Cartesian `y = …` / `f(x) = …`, and implicit equations are routed appropriately.
- **Math Studio instances:** **Insert → Math Studio instance** pins a movable 48 px calculator-note icon on a paged note or infinite canvas. Rename it from six palette colours (not resizable); tapping it (or **Open Math Studio** from selection) opens its own independent workspace stored privately in the document (`studioJson`). Multiple independent instances are allowed; deleting the item closes its studio.
- **Workspace persistence:** calculator variables/history, solver choices, plots, fields, symbolic inputs, units and data lab all restore; animation frames can be reopened from their inserted play badge to replay the setup.

## Calculator tab

- **Input and keypad:** monospace expression field with **Evaluate**, **Clear**, **DEG/RAD** toggle, and a pocket-calculator keypad.
- **Keys:** digits, `.`, `+`, `−`, `×`, `÷`, parentheses, `=`, `C`, backspace, `Ans`, `π`, `e`, `i`, `%`, factorial `n!`, powers `x²`/`xʸ`, `1/x`, square root, and functions `sin`, `cos`, `tan`, `asin`, `acos`, `atan`, `sinh`, `cosh`, `tanh`, `ln`, `log`, `rand()`, `randint(...)`, `randn()`.
- **Complex numbers** are first-class; results display real or complex values.
- **Named variables:** enter `name = expression` to store a variable; use it in later expressions. Variable assignments and values show above the input.
- **`ans`:** holds the last answer; after `=`, operator keys continue calculating from `ans`.
- **History:** up to 60 recent calculations, newest first; tap a history entry to reuse its expression. Clear history with the history header control.
- **Send to Units:** a real-valued calculator result can seed the Units converter.
- **Open Reference:** jumps to Reference in insert-at-cursor mode so the chosen constant/function is inserted into the calculator expression.

## Solver tab

Solver accepts plain expressions or LaTeX (the maths keyboard writes LaTeX; `LatexToExpr` converts). Choose an **operation**, a **variable** (default `x`), optional bounds/point/order, and a **method**: **Auto**, **Symbolic**, or **Numeric**.

| Operation | What it does |
| --- | --- |
| `=` Evaluate | Evaluates the expression, including complex values. |
| Simplify | Symbolically simplifies the expression to an exact form. |
| `d/dx` Derivative | Symbolic derivative of order 1–4 with respect to the chosen variable. |
| `∫ dx` Integral | Symbolic indefinite integral; if no elementary antiderivative exists, use definite numeric. |
| `∫ₐᵇ` Definite | Definite integral over lower/upper bounds. Symbolic mode uses the antiderivative; Auto/Numeric use adaptive Simpson (or improper quadrature for infinite bounds) with error estimate and evaluation count. |
| `f′(at)` Derivative at a point | Central-difference numerical derivative of order 0–6 at the chosen point. |
| `lim` Limit | Two-sided limit at a point; symbolic first, numerical fallback. |
| Taylor | Taylor series polynomial about the point, order up to 24, displayed with fractions and LaTeX. |
| Solve | Polynomial roots (complex plane) symbolically, or numeric root around the guess with bisection on `[from, to]` fallback. |
| ODE | Integrates `y′ = f(x,y)` from `x₀,y₀` to `x₁` with **Euler**, **Midpoint**, **Heun**, **Runge–Kutta 4**, or **Dormand–Prince 45**; plots the solution curve and reports final `y(x₁)`. |
| Monte Carlo | Estimates a definite integral over `[from, to]` with a chosen sample count and seed; reports error ± standard error and plots convergence. |

Solver results show exact/fraction or numeric values, a detail line, LaTeX preview where available, and an **Insert result** action.

## Graph 2D tab

- **Modes:** Cartesian `y = f(x)`, Polar `r = f(θ)`, Parametric `(x(t), y(t))`, Implicit `F(x,y) = 0`, and Complex-domain plots `f(z)`.
- **Multiple curves:** add up to six expressions/curves per family; each entry has visibility, colour, and optional domain limits. Parametric curves use per-curve `t` range; polar uses turn count; implicit/complex use x/y domain.
- **Plot controls:** pan/zoom gestures, explicit x/y window fields, grid toggle, reset view, animation `t` parameter, and insert/insert-animation buttons.
- **Complex-domain:** colours map complex phase while magnitude shapes the plot.
- **Graph styling:** theme-aware frame, auto colours, per-entry colour picker, legend, and curve footnotes.

## Graph 3D tab

- **Modes:** Cartesian `z = f(x,y)`, Cylindrical, Spherical, Parametric `(x(u,v), y(u,v), z(u,v))`, Implicit surfaces, and Complex-component surfaces (real, imaginary, magnitude, argument).
- **Surfaces:** add/remove multiple surfaces per mode, each with visibility, colour and per-parameter domains where applicable.
- **Camera and domain:** orbit with drag, pinch zoom, view presets/reset, explicit x/y/z box ranges, **Lock domain** so pinch zooms camera instead of box, grid toggle, resolution slider (14–72), and value/height colour ramp controls.
- **Animation:** optional time `t`, insert current frame, or insert an animation strip; tapping an inserted badge reopens the setup.

## Fields tab

- **Modes:** Scalar 2D, Vector 2D `(P,Q)`, Scalar 3D, Vector 3D `(P,Q,R)`.
- **Multiple fields/entries:** add/remove entries with visibility and colour controls.
- **Region and sampling:** explicit x/y/z ranges, view centre, density, grid toggle, colour-by-value toggle, palette selector (Jet and other ramps), and level slider for scalar 3D isosurfaces.
- **Path/surface sampling:** sample the field only along a 2D curve `C(s)` or 3D surface `S(u,v)`; edit parametric paths and their parameter ranges.
- **Probe tool:** move/set probe coordinates to read the field value/vector at a point.
- **Insert:** insert a static image or animation frame; field colour ramps and height label can be inserted with the plot.

## Calculus tab

Six numerical tools, all with **Compute**, result and detail lines, error messages, and a plot where points are produced:

- **Derivative:** numerical derivative of order 0–12 at a point using central differences.
- **Integral:** definite integral with **Adaptive Simpson**, **Gauss–Legendre**, or **Romberg**; reports value, error estimate and evaluations.
- **ODE:** solves `dy/dx = f(x,y)` over `[x₀,x₁]` with a chosen step count and **Euler**, **Midpoint**, **Heun**, **RK4**, or **Dormand–Prince 45**; plots the trajectory.
- **Root:** finds a root with **Bisection** on `[left,right]`, **Newton** from a guess, or **Secant**; reports root/iterations/residual.
- **Limit:** numerical two-sided limit at a point.
- **Series:** partial sums of a sequence/series from `from` to `to`, with a convergence plot.

## Data lab tab

- **Import data:** paste CSV/TSV/text, import from an existing table via selection, or edit points in the point editor. Choose import mode (Data table or pairs/series) and replace/append options.
- **Series:** add multiple series; rename, show/hide, choose colour and line style (**Solid**, **Dashed**, **Dotted**, **Off**); toggle points, x/y error bars, fill under curve, smooth spline, and tangents.
- **Fits:** **Linear**, **Polynomial** (degree), **Exponential**, **Logarithmic**, **Power law**, and **Gaussian**, with result details and curve overlay.
- **Smoothing:** **Moving average** or **Median** with window size.
- **Axes and scaling:** x/y labels, explicit x/y min/max or **Auto-fit domain**, x/y scales **Linear**, **Log10**, or **Power** with custom power, tick target, grid, and palettes **Studio**, **Tableau**, **Pastel**, **Neon**.
- **Tangent markers:** optional tangent segments at a count across `[from,to]` or over the data range.
- **Insert:** insert graph image; export uses the same rendering pipeline.

## Symbolic tab

Enter an expression, variable, point `at`, and order, then run:

- **Derivative** and **Second derivative** (`d/dx`, `d²/dx²`)
- **Integral** (indefinite symbolic)
- **Simplify** and **Expand**
- **Taylor** expansion about `at` to `order` (1–24)
- **Solve** polynomial roots in the complex plane
- **Limit** as the variable approaches `at`

Results show exact/fraction text, a detail line, and LaTeX where available; use **Insert** to place a formula in the note.

## Units tab

- **Categories:** Length, Mass, Time, Temperature, Electric current, Amount of substance, Luminous intensity, Angle, Area, Volume, Speed, Acceleration, Force, Energy, Power, Pressure, Frequency, Charge, Voltage, Capacitance, Resistance, Conductance, Magnetic flux, Magnetic flux density, Inductance, Radioactivity, Absorbed dose, Equivalent dose, Catalytic activity, Data, Density, Dynamic viscosity, Kinematic viscosity, Wavenumber.
- **Convert:** enter a value/expression, choose category and from/to units, swap direction, and see the result.
- **Equivalents:** shows a table of the same value in every unit of the category.
- **Use in Calculator:** sends the converted real value back to the Calculator and evaluates it.

## Reference tab

Searchable catalogue of built-in functions and constants with category chips and alias matching. Tap a function or constant to insert it into the Calculator (cursor insert when opened from Calculator) or replace the active expression otherwise.

- **Function categories:** Elementary, Random, Complex numbers, Trigonometry, Special functions, Bessel & Airy, Elliptic & orthogonal, Spherical harmonics, Number theory, Waves & shapes.
- **Highlights:** arithmetic/rounding (`abs`, `sign`, `floor`, `ceil`, `round`, `trunc`, `frac`, `min`, `max`, `mod`, `hypot`, `clamp`); random (`rand`, `randint`, `randn`, `randseed`); roots/logs (`sqrt`, `cbrt`, `root`, `exp`, `ln`, `log`, `log2`, `logn`, `sinc`); complex (`re`, `im`, `arg`, `conj`); full trig/hyperbolic plus inverses; gamma/beta/factorial/binomial/error/Fresnel/zeta/polylog/integral/Lambert W/AGM/Bernoulli/incomplete gamma and beta/hypergeometric; Bessel J/Y/I/K and Airy Ai/Bi; elliptic K/E/Pi and Legendre/associated Legendre/Hermite/Laguerre/Chebyshev polynomials; spherical harmonics; number theory (`gcd`, `lcm`, `isprime`, `prime`, `totient`, `mobius`, `sigma`, `fib`, `partitions`); waves/shapes (`heaviside`, `square`, `triangle`, `sawtooth`, `gauss`, `lorentzian`, `bump`).
- **Constants:** `pi`, `tau`, `e`, `i`, `phi`, `gamma_e`, `inf`, `nan`, and physical constants `c`, `hbar`, `h`, `G`, `kB`, `Na`, `R`, `qe`, `me`, `mp`, `mn`, `mu0`, `eps0`, `alpha_fs`, `bohr`, `Ry`, `eV`, `sigma_sb` (and common aliases).

## Maths keyboard

Available while editing formulas in flowing text and inside Solver/symbolic entry. It has:

- **Number/operator block:** digits, operators, `x`, `y`, parentheses.
- **Function pages:** fractions, powers, subscripts, roots (square/cube/nth), absolute value, derivative/integral templates, sums, limits, infinity, arrow, trig/log/exp, `π`, `e`, comparison/equality symbols, Greek letters, `Δ`.
- **ABC/letter page:** A–Z, a–z, Greek lower/upper case, `∂`, `∇`.
- **Controls:** page dots/swipe, clear/dismiss,backspace, left/right caret movement, Enter. `#` marks where the caret lands and selected text is wrapped by templates.

## Animation and insertion

Graph 2D, Graph 3D, and Fields animations use a shared time parameter `t` with range, steps, play/pause, and optional parametric time-sharing (`shareT`). Inserting an animation creates an image strip plus a play badge; tapping the badge reopens Math Studio with that setup restored and playing. Static inserts create PNG images in the note/canvas.

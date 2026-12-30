package com.xnotes.python

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import java.util.zip.ZipFile

/** One coordinate of the trusted package catalog available at runtime. */
data class TrustedPythonPackage(
    val name: String,
    val importName: String,
    val description: String,
)

/** Packages compiled into the APK by Chaquopy; always available and not removable. */
data class BundledPythonPackage(
    val name: String,
    val importName: String,
    val version: String,
    val description: String,
)

data class InstalledPythonPackage(
    val name: String,
    val displayName: String,
    val version: String,
    val summary: String,
    val requiresDist: List<String> = emptyList(),
    val files: List<String> = emptyList(),
    val installedAt: Long = 0L,
)

data class RemotePackageInfo(
    val name: String,
    val version: String,
    val summary: String,
    val requiresDist: List<String>,
    val file: ReleaseFile,
    val fetchedAt: Long,
)

data class ReleaseFile(
    val filename: String,
    val url: String,
    val sha256: String,
    val size: Long,
    val requiresPython: String?,
)

data class PythonPackageEntry(
    val name: String,
    val title: String,
    val importName: String,
    val description: String,
    val version: String?,
    val latestVersion: String?,
    val bundled: Boolean,
    val installed: Boolean,
    val trusted: Boolean,
    val updateAvailable: Boolean,
    val sizeBytes: Long = 0L,
    val requires: List<String> = emptyList(),
    val metadataLoaded: Boolean = false,
)

data class PythonPackageSnapshot(
    val entries: List<PythonPackageEntry> = emptyList(),
    val refreshing: Boolean = false,
    val busy: Boolean = false,
    val status: String? = null,
    val statusError: Boolean = false,
)

data class PackageResult(val ok: Boolean, val message: String, val changed: Boolean = ok)

class PythonPackageException(message: String) : Exception(message)

/**
 * Curated pure-Python package manager. Packages come exclusively from an allowlisted catalog
 * on PyPI, must ship a py3-none-any wheel, and are verified against the SHA-256 digest in
 * PyPI's JSON API before extraction. Files are staged, committed transactionally into the
 * app-private package directory, and never touch the note sandbox.
 */
object PythonPackageManager {
    private const val METADATA_TTL_MS = 6 * 60 * 60 * 1000L
    private const val MAX_JSON_BYTES = 16 * 1024 * 1024L
    private const val MAX_WHEEL_BYTES = 16L * 1024 * 1024
    private const val MAX_WHEEL_UNCOMPRESSED = 64L * 1024 * 1024
    private const val MAX_WHEEL_FILES = 4000
    private const val MAX_WHEEL_ENTRY_BYTES = 16L * 1024 * 1024
    private const val HTTP_TIMEOUT_MS = 15_000

    private val ALLOWED_HOSTS = setOf("pypi.org", "www.pypi.org", "files.pythonhosted.org")
    private val SHA256_RE = Regex("^[0-9a-fA-F]{64}$")
    private val SAFE_WHEEL_NAME = Regex("^[A-Za-z0-9][A-Za-z0-9._+-]*\\.whl$")
    private val IMPORTS = mapOf(
        "pillow" to "PIL",
        "beautifulsoup4" to "bs4",
        "python-dateutil" to "dateutil",
        "markdown-it-py" to "markdown_it",
        "typing-extensions" to "typing_extensions",
        "et-xmlfile" to "et_xmlfile",
        "more-itertools" to "more_itertools",
        "importlib-metadata" to "importlib_metadata",
        "zipp" to "zipp",
        "scikit-fuzzy" to "skfuzzy",
    )

    val BUNDLED: List<BundledPythonPackage> = listOf(
        BundledPythonPackage("numpy", "numpy", "1.23.3", "Numerical arrays, linear algebra, random numbers and scientific computing."),
        BundledPythonPackage("scipy", "scipy", "1.8.1", "Optimization, integration, interpolation, signal processing and scientific algorithms."),
        BundledPythonPackage("sympy", "sympy", "1.12.1", "Symbolic mathematics, algebra, calculus and exact arithmetic."),
        BundledPythonPackage("matplotlib", "matplotlib", "3.6.0", "2D plotting with the headless Agg renderer and inline image output."),
        BundledPythonPackage("pillow", "PIL", "11.0.0", "Image loading, editing and saving."),
        BundledPythonPackage("polars", "polars", "xnotes-polars-compat-1", "Bundled pure-Python Polars-compatible DataFrame engine."),
        BundledPythonPackage("manim", "manim", "xnotes-manim-compat-1", "Animation engine for explanatory math videos (bundled pure-Python Manim-compatible layer)."),
        BundledPythonPackage("manim-physics", "manim_physics", "xnotes-manim-physics-compat-1", "Physics simulation extension for Manim (bundled pure-Python manim_physics-compatible layer)."),
        BundledPythonPackage("qiskit", "qiskit", "1.3.0", "Quantum circuits, gates, quantum information and OpenQASM helpers (bundled pure-Python Qiskit-compatible layer; installed by default)."),
        BundledPythonPackage("qiskit-aer", "qiskit_aer", "0.15.0", "Statevector quantum-circuit simulator backend compatible with Qiskit Aer (bundled pure-Python layer; installed by default)."),
    )

    val TRUSTED: List<TrustedPythonPackage> = listOf(
        TrustedPythonPackage("requests", "requests", "Simple HTTP requests with sessions, auth, JSON and streaming."),
        TrustedPythonPackage("manim", "manim", "Animation engine for explanatory math videos (bundled pure-Python compatibility layer; installed by default)."),
        TrustedPythonPackage("manim-physics", "manim_physics", "Physics simulation extension for Manim (bundled pure-Python compatibility layer; installed by default)."),
        TrustedPythonPackage("urllib3", "urllib3", "Low-level HTTP client used by requests."),
        TrustedPythonPackage("certifi", "certifi", "Curated Mozilla CA bundle for TLS verification."),
        TrustedPythonPackage("charset-normalizer", "charset_normalizer", "Fast charset detection used by requests."),
        TrustedPythonPackage("idna", "idna", "Internationalized domain names in applications."),
        TrustedPythonPackage("httpx", "httpx", "Modern HTTP client with sync and async APIs."),
        TrustedPythonPackage("httpcore", "httpcore", "Low-level HTTP transport for httpx."),
        TrustedPythonPackage("h11", "h11", "Pure-Python HTTP/1.1 protocol implementation."),
        TrustedPythonPackage("anyio", "anyio", "High-level async concurrency and compatibility layer."),
        TrustedPythonPackage("sniffio", "sniffio", "Detect which async library is running."),
        TrustedPythonPackage("typing-extensions", "typing_extensions", "Backports of newer typing features for Python 3.10."),
        TrustedPythonPackage("rich", "rich", "Rich text, tables, progress bars, markdown and syntax highlighting."),
        TrustedPythonPackage("pygments", "pygments", "Syntax highlighting for code and notebooks."),
        TrustedPythonPackage("markdown-it-py", "markdown_it", "Markdown parser used by Rich."),
        TrustedPythonPackage("mdurl", "mdurl", "URL utilities used by markdown-it-py."),
        TrustedPythonPackage("networkx", "networkx", "Graph creation, traversal and network algorithms."),
        TrustedPythonPackage("beautifulsoup4", "bs4", "HTML and XML parsing with a friendly tree API."),
        TrustedPythonPackage("soupsieve", "soupsieve", "CSS selector matching for BeautifulSoup."),
        TrustedPythonPackage("python-dateutil", "dateutil", "Powerful date and time parsing and recurrence rules."),
        TrustedPythonPackage("tzdata", "tzdata", "IANA time zone database used by dateutil and zoneinfo."),
        TrustedPythonPackage("six", "six", "Python 2/3 compatibility helpers used by dateutil."),
        TrustedPythonPackage("tabulate", "tabulate", "Pretty-print tabular data in text and markdown."),
        TrustedPythonPackage("openpyxl", "openpyxl", "Read and write Excel .xlsx workbooks."),
        TrustedPythonPackage("et-xmlfile", "et_xmlfile", "Streaming XML writer used by openpyxl."),
        TrustedPythonPackage("pypdf", "pypdf", "Read, split, merge and write PDF documents."),
        TrustedPythonPackage("xlsxwriter", "xlsxwriter", "Create Excel .xlsx files with formatting and charts."),
        TrustedPythonPackage("markdown", "markdown", "Convert Markdown to HTML."),
        TrustedPythonPackage("more-itertools", "more_itertools", "Extra itertools recipes and iterators."),
        TrustedPythonPackage("joblib", "joblib", "Lightweight pipelining, caching and parallel helpers."),
        TrustedPythonPackage("cloudpickle", "cloudpickle", "Serialize Python objects for parallel and cached workloads."),
        TrustedPythonPackage("pytest", "pytest", "Testing framework for Python code."),
        TrustedPythonPackage("pluggy", "pluggy", "Plugin management used by pytest."),
        TrustedPythonPackage("iniconfig", "iniconfig", "INI configuration reader used by pytest."),
        TrustedPythonPackage("packaging", "packaging", "Version parsing and requirement helpers."),
        TrustedPythonPackage("exceptiongroup", "exceptiongroup", "Exception groups and except* backport."),
        TrustedPythonPackage("tomli", "tomli", "TOML parser used by pytest on Python 3.10."),
        TrustedPythonPackage("colorama", "colorama", "Cross-platform terminal colours."),
        // Quantum computing and Qiskit ecosystem (pure-Python installable packages)
        TrustedPythonPackage("qiskit", "qiskit", "Quantum circuits, gates, quantum information and OpenQASM helpers (bundled pure-Python Qiskit-compatible layer; installed by default)."),
        TrustedPythonPackage("qiskit-aer", "qiskit_aer", "Statevector quantum-circuit simulator backend compatible with Qiskit Aer (bundled pure-Python layer; installed by default)."),
        TrustedPythonPackage("qiskit-algorithms", "qiskit_algorithms", "Qiskit algorithms: amplitude estimation, Grover, VQE, QAOA, phase estimation and optimizers."),
        TrustedPythonPackage("qiskit-dynamics", "qiskit_dynamics", "Quantum dynamics solvers, pulse simulation and time-dependent Hamiltonian tools for Qiskit."),
        TrustedPythonPackage("qiskit-qasm3-import", "qiskit_qasm3_import", "Import OpenQASM 3 programs into Qiskit circuits."),
        TrustedPythonPackage("openqasm3", "openqasm3", "OpenQASM 3 parser and AST used by qiskit-qasm3-import."),
        TrustedPythonPackage("arraylias", "arraylias", "Array-library dispatch helpers used by qiskit-dynamics."),
        TrustedPythonPackage("multiset", "multiset", "Multiset container used by qiskit-dynamics."),
        // Physics, chemistry, astronomy, engineering and general scientific computing
        TrustedPythonPackage("pint", "pint", "Physical units and dimensional analysis with NumPy support."),
        TrustedPythonPackage("uncertainties", "uncertainties", "Error propagation and uncertainty-aware calculations."),
        TrustedPythonPackage("control", "control", "Control-systems analysis and design: transfer functions, state space, LQR."),
        TrustedPythonPackage("simpy", "simpy", "Discrete-event simulation framework for processes and queues."),
        TrustedPythonPackage("mpmath", "mpmath", "Arbitrary-precision floating-point and special-function mathematics."),
        TrustedPythonPackage("pyomo", "pyomo", "Optimization modeling language for linear, nonlinear and mixed-integer programs."),
        TrustedPythonPackage("plotly", "plotly", "Interactive scientific and statistical plotting library."),
        TrustedPythonPackage("narwhals", "narwhals", "Dataframe compatibility layer used by Plotly."),
        TrustedPythonPackage("emcee", "emcee", "Affine-invariant Markov Chain Monte Carlo ensemble sampler."),
        TrustedPythonPackage("corner", "corner", "Corner plots for MCMC and posterior distributions."),
        TrustedPythonPackage("dynesty", "dynesty", "Dynamic nested sampling for Bayesian inference."),
        TrustedPythonPackage("ase", "ase", "Atomic Simulation Environment for atoms, molecules and materials."),
        TrustedPythonPackage("periodictable", "periodictable", "Periodic table, element properties, isotopes and neutron scattering data."),
        TrustedPythonPackage("chemparse", "chemparse", "Parse chemical formulas into element counts."),
        TrustedPythonPackage("skyfield", "skyfield", "High-precision astronomy: ephemerides, positions and rise/set calculations."),
        TrustedPythonPackage("sgp4", "sgp4", "Simplified General Perturbations satellite orbit propagation (SGP4)."),
        TrustedPythonPackage("jplephem", "jplephem", "JPL ephemeris reader used by Skyfield."),
        TrustedPythonPackage("imageio", "imageio", "Read and write scientific image formats."),
        TrustedPythonPackage("scikit-fuzzy", "skfuzzy", "Fuzzy logic, fuzzy control and fuzzy clustering toolkit."),
        TrustedPythonPackage("pygad", "pygad", "Genetic algorithm optimization library."),
        TrustedPythonPackage("beautifultable", "beautifultable", "Pretty-print scientific tabular output in terminals."),
        // Shared pure-Python dependencies of the scientific packages above
        TrustedPythonPackage("pyparsing", "pyparsing", "PEG parser library used by periodictable and scientific tools."),
        TrustedPythonPackage("wcwidth", "wcwidth", "Terminal character width tables used by beautifultable."),
        TrustedPythonPackage("dill", "dill", "Extended pickling used by Qiskit and scientific workflows."),
        TrustedPythonPackage("stevedore", "stevedore", "Dynamic plugin/extension loading used by Qiskit."),
        TrustedPythonPackage("tqdm", "tqdm", "Fast, extensible progress bars for scientific loops."),
        TrustedPythonPackage("attrs", "attrs", "Class definition helpers used by scientific libraries."),
        TrustedPythonPackage("sortedcontainers", "sortedcontainers", "Pure-Python sorted list, dict and set containers."),
        TrustedPythonPackage("tenacity", "tenacity", "Retrying library for robust network and scientific jobs."),
        TrustedPythonPackage("decorator", "decorator", "Decorator helpers used by scientific libraries."),
        TrustedPythonPackage("platformdirs", "platformdirs", "Platform-appropriate data and cache directories."),
        TrustedPythonPackage("flexcache", "flexcache", "Caching library used by Pint."),
        TrustedPythonPackage("flexparser", "flexparser", "Parser library used by Pint."),
        TrustedPythonPackage("pooch", "pooch", "Download and manage scientific data files with hashes."),
        TrustedPythonPackage("threadpoolctl", "threadpoolctl", "Inspect and limit native thread pools used by NumPy/SciPy backends."),
        TrustedPythonPackage("interface-meta", "interface_meta", "Interface enforcement helper used by scientific packages."),
        TrustedPythonPackage("autograd", "autograd", "Automatic differentiation of NumPy and Python code."),
        TrustedPythonPackage("opt-einsum", "opt_einsum", "Optimized tensor contraction paths for NumPy."),
        TrustedPythonPackage("setuptools", "setuptools", "Build, packaging and resource helpers used by scientific packages."),
    )

    private val BUNDLED_BY_NAME = BUNDLED.associateBy { normalize(it.name) }
    private val TRUSTED_BY_NAME = TRUSTED.associateBy { normalize(it.name) }
    private val operationMutex = Mutex()

    private lateinit var appContext: Context
    private lateinit var packagesRoot: File
    private lateinit var siteDir: File
    private lateinit var wheelsDir: File
    private lateinit var registryFile: File
    private lateinit var metadataFile: File
    @Volatile private var initialized = false

    private var installed: Map<String, InstalledPythonPackage> = emptyMap()
    private var remote: Map<String, RemotePackageInfo> = emptyMap()
    private var lastMetadataAt = 0L
    private var refreshing = false
    private var busy = false
    private var statusMessage: String? = null
    private var statusError = false

    private val _snapshot = MutableStateFlow(PythonPackageSnapshot())
    val snapshot: StateFlow<PythonPackageSnapshot> = _snapshot.asStateFlow()

    fun init(context: Context) {
        synchronized(this) {
            if (initialized) return
            appContext = context.applicationContext
            packagesRoot = File(appContext.filesDir, "python_notes/packages")
            siteDir = File(packagesRoot, "site-packages")
            wheelsDir = File(packagesRoot, "wheels")
            registryFile = File(packagesRoot, "installed.json")
            metadataFile = File(packagesRoot, "catalog.json")
            packagesRoot.mkdirs()
            siteDir.mkdirs()
            wheelsDir.mkdirs()
            installed = runCatching { readRegistry() }.getOrDefault(emptyMap())
            val cached = runCatching { readMetadata() }.getOrNull()
            remote = cached?.first.orEmpty()
            lastMetadataAt = cached?.second ?: 0L
            initialized = true
            publishLocked()
        }
    }

    fun packagesDir(): File {
        if (!initialized) throw IllegalStateException("Python package manager is not initialised")
        return siteDir
    }

    private fun requireInit() {
        if (!initialized) throw IllegalStateException("Python package manager is not initialised")
    }

    private fun publishLocked() {
        _snapshot.value = PythonPackageSnapshot(
            entries = buildEntries(),
            refreshing = refreshing,
            busy = busy,
            status = statusMessage,
            statusError = statusError,
        )
    }

    private fun buildEntries(): List<PythonPackageEntry> {
        val entries = ArrayList<PythonPackageEntry>()
        val included = HashSet<String>()
        for (b in BUNDLED) {
            val key = normalize(b.name)
            included.add(key)
            entries.add(
                PythonPackageEntry(
                    name = key,
                    title = b.name,
                    importName = b.importName,
                    description = b.description,
                    version = b.version,
                    latestVersion = b.version,
                    bundled = true,
                    installed = true,
                    trusted = true,
                    updateAvailable = false,
                    metadataLoaded = true,
                ),
            )
        }
        val installedRemote = installed.values.sortedBy { normalize(it.name) }
        for (p in installedRemote) {
            val key = normalize(p.name)
            val catalog = TRUSTED_BY_NAME[key]
            val remoteInfo = remote[key]
            entries.add(
                PythonPackageEntry(
                    name = key,
                    title = catalog?.name ?: p.displayName.ifBlank { p.name },
                    importName = catalog?.importName ?: importNameFor(p.name),
                    description = p.summary.ifBlank { catalog?.description ?: remoteInfo?.summary.orEmpty() },
                    version = p.version,
                    latestVersion = remoteInfo?.version,
                    bundled = false,
                    installed = true,
                    trusted = catalog != null,
                    updateAvailable = remoteInfo != null && compareVersions(remoteInfo.version, p.version) > 0,
                    sizeBytes = remoteInfo?.file?.size ?: 0L,
                    requires = requirementNames(p.requiresDist),
                    metadataLoaded = remoteInfo != null,
                ),
            )
            included.add(key)
        }
        for (t in TRUSTED.sortedBy { it.name.lowercase() }) {
            val key = normalize(t.name)
            if (!included.add(key)) continue
            val r = remote[key]
            entries.add(
                PythonPackageEntry(
                    name = key,
                    title = t.name,
                    importName = t.importName,
                    description = r?.summary?.takeIf { it.isNotBlank() }?.take(260) ?: t.description,
                    version = null,
                    latestVersion = r?.version,
                    bundled = false,
                    installed = false,
                    trusted = true,
                    updateAvailable = false,
                    sizeBytes = r?.file?.size ?: 0L,
                    requires = requirementNames(r?.requiresDist.orEmpty()),
                    metadataLoaded = r != null,
                ),
            )
        }
        for (p in installedRemote) {
            val key = normalize(p.name)
            if (included.contains(key)) continue
            val catalog = TRUSTED_BY_NAME[key]
            entries.add(
                PythonPackageEntry(
                    name = key,
                    title = p.displayName.ifBlank { p.name },
                    importName = catalog?.importName ?: importNameFor(p.name),
                    description = p.summary,
                    version = p.version,
                    latestVersion = null,
                    bundled = false,
                    installed = true,
                    trusted = catalog != null,
                    updateAvailable = false,
                    requires = requirementNames(p.requiresDist),
                    metadataLoaded = false,
                ),
            )
        }
        return entries
    }

    suspend fun refresh(force: Boolean = false): PackageResult = withContext(Dispatchers.IO) {
        requireInit()
        operationMutex.withLock {
            val now = System.currentTimeMillis()
            if (!force && remote.isNotEmpty() && now - lastMetadataAt < METADATA_TTL_MS) {
                return@withLock PackageResult(true, "Catalog is already up to date.", changed = false)
            }
            refreshing = true
            statusMessage = "Checking trusted PyPI catalog…"
            statusError = false
            publishLocked()
            val fetched = ConcurrentHashMap<String, RemotePackageInfo>()
            val failures = ConcurrentHashMap<String, String>()
            try {
                coroutineScope {
                    val gate = Semaphore(6)
                    val catalog = TRUSTED.filterNot { BUNDLED_BY_NAME.containsKey(normalize(it.name)) }
                    catalog.map { pkg ->
                        async(Dispatchers.IO) {
                            gate.withPermit {
                                runCatching { fetchRemotePackage(pkg.name, "") }
                                    .onSuccess { info -> fetched[pkg.name] = info }
                                    .onFailure { err -> failures[pkg.name] = err.message ?: "network error" }
                            }
                        }
                    }.awaitAll()
                }
                if (fetched.isNotEmpty()) {
                    remote = remote + fetched
                    lastMetadataAt = System.currentTimeMillis()
                    persistMetadata()
                }
            } catch (t: Throwable) {
                failures["*"] = t.message ?: t.javaClass.simpleName
            } finally {
                refreshing = false
            }
            when {
                fetched.isEmpty() && failures.isNotEmpty() -> {
                    statusMessage = "Couldn't reach PyPI. Showing cached package metadata."
                    statusError = true
                    publishLocked()
                    PackageResult(false, statusMessage ?: "Network unavailable")
                }
                failures.isNotEmpty() -> {
                    statusMessage = "Checked ${fetched.size} packages; ${failures.size} could not be reached."
                    statusError = true
                    publishLocked()
                    PackageResult(false, statusMessage ?: "Some packages could not be checked")
                }
                else -> {
                    statusMessage = "Trusted package catalog updated."
                    statusError = false
                    publishLocked()
                    PackageResult(true, statusMessage ?: "Updated")
                }
            }
        }
    }

    suspend fun install(name: String): PackageResult = withContext(Dispatchers.IO) {
        requireInit()
        val key = normalize(name)
        operationMutex.withLock {
            if (BUNDLED_BY_NAME.containsKey(key)) return@withLock PackageResult(false, "${titleFor(key)} is bundled with the app and cannot be reinstalled.")
            if (installed.containsKey(key)) return@withLock PackageResult(false, "${titleFor(key)} is already installed.")
            if (!TRUSTED_BY_NAME.containsKey(key)) return@withLock PackageResult(false, "Package '$name' is not in the trusted catalog.")
            busy = true
            statusMessage = "Installing ${titleFor(key)}…"
            statusError = false
            publishLocked()
            val result = runCatching {
                val plan = planInstall(key, installed, updatingRoot = false)
                commitPlan(plan)
                val version = installed[key]?.version ?: plan.firstOrNull { normalize(it.name) == key }?.version.orEmpty()
                PackageResult(true, "Installed ${titleFor(key)} $version".trim())
            }.getOrElse { t ->
                PackageResult(false, t.message ?: t.javaClass.simpleName)
            }
            busy = false
            statusMessage = result.message
            statusError = !result.ok
            publishLocked()
            if (result.ok) notifyKernelPackagesChanged()
            result
        }
    }

    suspend fun update(name: String): PackageResult = withContext(Dispatchers.IO) {
        requireInit()
        val key = normalize(name)
        operationMutex.withLock {
            if (BUNDLED_BY_NAME.containsKey(key)) return@withLock PackageResult(false, "${titleFor(key)} is bundled with the app.")
            if (!installed.containsKey(key)) return@withLock PackageResult(false, "${titleFor(key)} is not installed.")
            busy = true
            statusMessage = "Updating ${titleFor(key)}…"
            statusError = false
            publishLocked()
            val result = runCatching {
                val current = installed[key]
                val latest = resolveRemote(key, "", allowStale = false, forceFresh = true)
                if (current != null && compareVersions(latest.version, current.version) <= 0) {
                    PackageResult(true, "${titleFor(key)} is already up to date.", changed = false)
                } else {
                    val plan = planInstall(key, installed, updatingRoot = true)
                    commitPlan(plan)
                    PackageResult(true, "Updated ${titleFor(key)} to ${latest.version}")
                }
            }.getOrElse { t ->
                PackageResult(false, t.message ?: t.javaClass.simpleName)
            }
            busy = false
            statusMessage = result.message
            statusError = !result.ok
            publishLocked()
            if (result.changed) notifyKernelPackagesChanged()
            result
        }
    }

    suspend fun uninstall(name: String): PackageResult = withContext(Dispatchers.IO) {
        requireInit()
        val key = normalize(name)
        operationMutex.withLock {
            if (BUNDLED_BY_NAME.containsKey(key)) return@withLock PackageResult(false, "${titleFor(key)} is bundled with the app and cannot be removed.")
            val existing = installed[key] ?: return@withLock PackageResult(false, "${titleFor(key)} is not installed.")
            val dependents = installed.values.filter { other ->
                normalize(other.name) != key && requirementNames(other.requiresDist).any { it == key }
            }.map { it.displayName.ifBlank { it.name } }
            if (dependents.isNotEmpty()) {
                return@withLock PackageResult(false, "${titleFor(key)} is required by ${dependents.joinToString(", ")}. Uninstall those first.")
            }
            busy = true
            statusMessage = "Removing ${titleFor(key)}…"
            statusError = false
            publishLocked()
            val result = runCatching {
                removeFiles(existing.files)
                val next = LinkedHashMap(installed)
                next.remove(key)
                persistRegistry(next)
                installed = next
                pruneEmptyDirs(siteDir)
                PackageResult(true, "Uninstalled ${titleFor(key)}")
            }.getOrElse { t ->
                PackageResult(false, t.message ?: t.javaClass.simpleName)
            }
            busy = false
            statusMessage = result.message
            statusError = !result.ok
            publishLocked()
            if (result.ok) notifyKernelPackagesChanged()
            result
        }
    }

    private fun notifyKernelPackagesChanged() {
        runCatching { ComputeManager.onPackagesChanged() }
    }

    suspend fun updateAll(): List<PackageResult> {
        val targets = snapshot.value.entries.filter { it.updateAvailable }.map { it.name }
        val results = ArrayList<PackageResult>()
        for (name in targets) results.add(update(name))
        return results
    }

    // ------------------------------------------------------------------ dependency resolution

    private suspend fun planInstall(root: String, installedSnapshot: Map<String, InstalledPythonPackage>, updatingRoot: Boolean): List<RemotePackageInfo> {
        val plan = LinkedHashMap<String, RemotePackageInfo>()
        val visiting = HashSet<String>()
        suspend fun visit(req: Requirement, isRoot: Boolean) {
            val key = normalize(req.name)
            val bundled = BUNDLED_BY_NAME[key]
            if (bundled != null) {
                if (req.spec.isNotBlank() && !versionSatisfies(bundled.version, req.spec)) {
                    throw PythonPackageException("Requires ${bundled.name} ${req.spec}, but the bundled version is ${bundled.version}.")
                }
                return
            }
            if (!TRUSTED_BY_NAME.containsKey(key)) {
                throw PythonPackageException("Dependency '${req.name}' is not in the trusted package catalog.")
            }
            val installedNow = installedSnapshot[key]
            val alreadyPlanned = plan[key]
            if (alreadyPlanned != null) {
                if (req.spec.isNotBlank() && !versionSatisfies(alreadyPlanned.version, req.spec)) {
                    throw PythonPackageException("Conflicting version requirements for $key (${req.spec}).")
                }
                return
            }
            if (!isRoot && installedNow != null && (req.spec.isBlank() || versionSatisfies(installedNow.version, req.spec))) return
            if (!visiting.add(key)) return
            try {
                val info = resolveRemote(key, req.spec, allowStale = true, forceFresh = false)
                if (req.spec.isNotBlank() && !versionSatisfies(info.version, req.spec)) {
                    throw PythonPackageException("${titleFor(key)} ${info.version} does not satisfy '${req.spec}'.")
                }
                plan[key] = info
                for (dep in parseRequirements(info.requiresDist)) visit(dep, false)
            } finally {
                visiting.remove(key)
            }
        }
        visit(Requirement(root, "", ""), true)
        return plan.values.toList()
    }

    private suspend fun resolveRemote(name: String, spec: String, allowStale: Boolean, forceFresh: Boolean = false): RemotePackageInfo {
        val key = normalize(name)
        val cached = remote[key]
        val cacheFresh = cached != null && (System.currentTimeMillis() - cached.fetchedAt < METADATA_TTL_MS)
        if (!forceFresh && cached != null && (cacheFresh || allowStale) && versionSatisfies(cached.version, spec)) {
            return cached
        }
        val fetched = fetchRemotePackage(name, spec)
        if (spec.isBlank()) {
            remote = remote + (key to fetched)
            persistMetadata()
            publishLocked()
        }
        return fetched
    }

    private fun parseRequirements(lines: List<String>): List<Requirement> {
        val out = ArrayList<Requirement>()
        for (line in lines) {
            val req = parseRequirement(line) ?: continue
            out.add(req)
        }
        return out
    }

    private data class Requirement(val name: String, val spec: String, val marker: String)

    private fun parseRequirement(line: String): Requirement? {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return null
        val semi = trimmed.indexOf(';')
        val main = (if (semi >= 0) trimmed.substring(0, semi) else trimmed).trim()
        val marker = if (semi >= 0) trimmed.substring(semi + 1).trim() else ""
        if (marker.isNotBlank() && !evalMarker(marker)) return null
        val m = Regex("^([A-Za-z0-9][A-Za-z0-9._-]*)(?:\\[[^\\]]*\\])?\\s*(.*)$").find(main) ?: return null
        val name = normalize(m.groupValues[1])
        var spec = m.groupValues[2].trim()
        if (spec.startsWith("(") && spec.endsWith(")")) spec = spec.substring(1, spec.length - 1).trim()
        return Requirement(name, spec, marker)
    }

    private fun requirementNames(lines: List<String>): List<String> =
        lines.mapNotNull { line -> parseRequirement(line)?.name }.distinct()

    // ------------------------------------------------------------------ trusted PyPI fetch

    private suspend fun fetchRemotePackage(requestedName: String, spec: String): RemotePackageInfo = withContext(Dispatchers.IO) {
        val key = normalize(requestedName)
        val encoded = URLEncoder.encode(key, "UTF-8").replace("+", "%20")
        val doc = fetchJson("https://pypi.org/pypi/$encoded/json")
        val info = doc.optJSONObject("info") ?: throw PythonPackageException("PyPI returned no metadata for $requestedName.")
        val latestVersion = info.optString("version", "").trim()
        if (latestVersion.isNotEmpty() && isStable(latestVersion) && versionSatisfies(latestVersion, spec) && pythonCompatible(info.optString("requires_python", ""))) {
            val files = parseFiles(doc.optJSONArray("urls"), info.optString("requires_python", ""))
            val wheel = selectWheel(files, key)
            if (wheel != null) {
                return@withContext RemotePackageInfo(
                    name = info.optString("name", requestedName),
                    version = latestVersion,
                    summary = info.optString("summary", "").trim(),
                    requiresDist = stringList(info.optJSONArray("requires_dist")),
                    file = wheel,
                    fetchedAt = System.currentTimeMillis(),
                )
            }
        }
        // Latest version may require a newer Python or lack a pure wheel. Scan older releases.
        val releases = doc.optJSONObject("releases") ?: throw PythonPackageException("No compatible pure-Python wheel found for $requestedName.")
        val versions = ArrayList<String>()
        val it = releases.keys()
        while (it.hasNext()) {
            val v = it.next()
            if (isStable(v) && (spec.isBlank() || versionSatisfies(v, spec))) versions.add(v)
        }
        versions.sortWith { a, b -> compareVersions(b, a) }
        for (version in versions.take(40)) {
            if (version == latestVersion) continue
            val files = parseFiles(releases.optJSONArray(version), "")
            val candidate = selectWheel(files, key) ?: continue
            val versionDoc = runCatching {
                val encodedVersion = URLEncoder.encode(version, "UTF-8").replace("+", "%20")
                fetchJson("https://pypi.org/pypi/$encoded/$encodedVersion/json")
            }.getOrNull() ?: continue
            val vInfo = versionDoc.optJSONObject("info") ?: continue
            if (!pythonCompatible(vInfo.optString("requires_python", ""))) continue
            val vFiles = parseFiles(versionDoc.optJSONArray("urls"), vInfo.optString("requires_python", ""))
            val vWheel = selectWheel(vFiles, key) ?: candidate
            return@withContext RemotePackageInfo(
                name = vInfo.optString("name", requestedName),
                version = vInfo.optString("version", version),
                summary = vInfo.optString("summary", "").trim(),
                requiresDist = stringList(vInfo.optJSONArray("requires_dist")),
                file = vWheel,
                fetchedAt = System.currentTimeMillis(),
            )
        }
        throw PythonPackageException("No pure-Python wheel compatible with Python 3.10 was found for $requestedName.")
    }

    private fun parseFiles(array: JSONArray?, fallbackRequiresPython: String?): List<ReleaseFile> {
        if (array == null) return emptyList()
        val out = ArrayList<ReleaseFile>()
        for (i in 0 until array.length()) {
            val f = array.optJSONObject(i) ?: continue
            if (f.optBoolean("yanked", false)) continue
            val filename = f.optString("filename", "").trim()
            val url = f.optString("url", "").trim()
            val sha = f.optJSONObject("digests")?.optString("sha256", "")?.trim().orEmpty()
            val size = f.optLong("size", 0L)
            val requiresPython = f.optString("requires_python", "").ifBlank { fallbackRequiresPython.orEmpty() }
            if (filename.isEmpty() || url.isEmpty() || !SHA256_RE.matches(sha)) continue
            if (!isAllowedHttpsUrl(url)) continue
            out.add(ReleaseFile(filename, url, sha.lowercase(), size, requiresPython.ifBlank { null }))
        }
        return out
    }

    private fun selectWheel(files: List<ReleaseFile>, normalizedName: String): ReleaseFile? {
        val candidates = files.filter { file ->
            SAFE_WHEEL_NAME.matches(file.filename) &&
                isPureWheel(file.filename) &&
                wheelDistribution(file.filename)?.let(::normalize) == normalizedName &&
                pythonCompatible(file.requiresPython.orEmpty())
        }
        if (candidates.isEmpty()) return null
        return candidates.sortedWith(compareBy<ReleaseFile> { wheelRank(it.filename) }.thenBy { it.size.coerceAtLeast(0) }).first()
    }

    private fun isPureWheel(filename: String): Boolean {
        if (!filename.endsWith(".whl")) return false
        val parts = filename.dropLast(4).split('-')
        if (parts.size < 5) return false
        val pythonTag = parts[parts.size - 3]
        val abiTag = parts[parts.size - 2]
        val platformTag = parts[parts.size - 1]
        if (abiTag != "none" || platformTag != "any") return false
        return pythonTag.split('.').any { it == "py3" || it == "cp310" }
    }

    private fun wheelRank(filename: String): Int = when {
        filename.contains("-py3-none-any.whl") -> 0
        filename.contains("-py2.py3-none-any.whl") -> 1
        else -> 2
    }

    private fun wheelDistribution(filename: String): String? = filename.substringBefore('-').takeIf { it.isNotBlank() }

    private fun pythonCompatible(requiresPython: String): Boolean {
        val spec = requiresPython.trim()
        if (spec.isEmpty()) return true
        return versionSatisfies("3.10", spec)
    }

    private fun fetchJson(url: String): JSONObject {
        val bytes = readUrlBytes(url, MAX_JSON_BYTES)
        val text = bytes.toString(Charsets.UTF_8)
        return runCatching { JSONObject(text) }.getOrElse { throw PythonPackageException("Invalid package metadata from PyPI.") }
    }

    private fun readUrlBytes(rawUrl: String, maxBytes: Long): ByteArray {
        var url = URL(rawUrl)
        var redirects = 0
        while (true) {
            if (!isAllowedHttpsUrl(url.toString())) {
                throw PythonPackageException("Refused untrusted package URL: ${url.host}")
            }
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = HTTP_TIMEOUT_MS
                readTimeout = HTTP_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "PolarsNotes/1.0 PythonPackageManager")
                setRequestProperty("Accept", "application/json, application/octet-stream")
                setRequestProperty("Accept-Encoding", "gzip")
            }
            try {
                val code = conn.responseCode
                if (code in 301..308) {
                    val location = conn.getHeaderField("Location") ?: throw PythonPackageException("HTTP redirect without location.")
                    conn.disconnect()
                    if (++redirects > 4) throw PythonPackageException("Too many redirects while fetching package metadata.")
                    url = URL(url, location)
                    continue
                }
                if (code !in 200..299) throw PythonPackageException("HTTP $code from ${url.host}.")
                val declared = conn.contentLengthLong
                if (declared > maxBytes) throw PythonPackageException("Download is too large.")
                val raw = conn.inputStream ?: throw PythonPackageException("Empty response from ${url.host}.")
                val stream: InputStream = if (conn.contentEncoding.equals("gzip", true)) GZIPInputStream(raw) else raw
                val bytes = stream.use { readLimitedBytes(it, maxBytes) }
                    ?: throw PythonPackageException("Download exceeded the size limit.")
                return bytes
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun readLimitedBytes(input: InputStream, maxBytes: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun isAllowedHttpsUrl(raw: String): Boolean = runCatching {
        val u = URL(raw)
        u.protocol.equals("https", true) && u.host != null && ALLOWED_HOSTS.contains(u.host.lowercase())
    }.getOrDefault(false)

    private fun stringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until array.length()) {
            val s = array.optString(i, "").trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }

    // ------------------------------------------------------------------ download / extract / commit

    private fun downloadWheel(remote: RemotePackageInfo): File {
        val file = remote.file
        if (!SHA256_RE.matches(file.sha256)) throw PythonPackageException("Invalid SHA-256 digest in metadata.")
        val safeName = file.sha256 + ".whl"
        val target = File(wheelsDir, safeName)
        if (target.isFile && target.length() > 0 && sha256Hex(target) == file.sha256) return target
        val bytes = readUrlBytes(file.url, MAX_WHEEL_BYTES)
        if (file.size > 0 && bytes.size.toLong() != file.size) {
            throw PythonPackageException("Downloaded size mismatch for ${file.filename}.")
        }
        val actual = sha256Hex(bytes)
        if (!actual.equals(file.sha256, ignoreCase = true)) {
            throw PythonPackageException("SHA-256 verification failed for ${file.filename}.")
        }
        val temp = File(wheelsDir, "." + safeName + ".part")
        try {
            temp.writeBytes(bytes)
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            if (temp.exists()) temp.delete()
        }
        return target
    }

    private fun extractWheel(wheel: File, stagingRoot: File, packageKey: String): List<String> {
        val outRoot = File(stagingRoot, packageKey).apply { mkdirs() }
        val rels = ArrayList<String>()
        var count = 0
        var total = 0L
        try {
            ZipFile(wheel).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    count++
                    if (count > MAX_WHEEL_FILES) throw PythonPackageException("Package contains too many files.")
                    val raw = entry.name
                    validateWheelEntry(raw)
                    val lower = raw.lowercase()
                    if (NATIVE_EXTENSIONS.any { lower.endsWith(it) }) {
                        throw PythonPackageException("Package contains a native extension and is not pure Python.")
                    }
                    val bytes = zip.getInputStream(entry).use { readLimitedBytes(it, MAX_WHEEL_ENTRY_BYTES) }
                        ?: throw PythonPackageException("A file in the package is too large.")
                    total += bytes.size
                    if (total > MAX_WHEEL_UNCOMPRESSED) throw PythonPackageException("Package expands beyond the size limit.")
                    if (looksLikeNativeBinary(bytes)) throw PythonPackageException("Package contains a native binary.")
                    val dst = File(outRoot, raw)
                    val rootPath = outRoot.canonicalPath + File.separator
                    if (!dst.canonicalPath.startsWith(rootPath)) throw PythonPackageException("Unsafe path in package archive.")
                    dst.parentFile?.mkdirs()
                    dst.writeBytes(bytes)
                    rels.add(raw)
                }
            }
        } catch (t: Throwable) {
            deleteTree(outRoot)
            throw t
        }
        if (rels.isEmpty()) throw PythonPackageException("Package archive is empty.")
        return rels
    }

    private fun validateWheelEntry(raw: String) {
        if (raw.isBlank() || raw.length > 512) throw PythonPackageException("Unsafe path in package archive.")
        if (raw.startsWith("/") || raw.contains('\\') || raw.contains('\u0000')) throw PythonPackageException("Unsafe path in package archive.")
        if (raw.length >= 2 && raw[1] == ':' && raw[0].isLetter()) throw PythonPackageException("Unsafe path in package archive.")
        val parts = raw.split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) throw PythonPackageException("Unsafe path in package archive.")
    }

    private fun looksLikeNativeBinary(bytes: ByteArray): Boolean {
        if (bytes.size >= 4 && bytes[0] == 0x7f.toByte() && bytes[1] == 'E'.code.toByte() && bytes[2] == 'L'.code.toByte() && bytes[3] == 'F'.code.toByte()) return true
        if (bytes.size >= 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF
            if (b0 == 0xCF && b1 == 0xFA && b2 == 0xED && b3 == 0xFE) return true
            if (b0 == 0xFE && b1 == 0xED && b2 == 0xFA && (b3 == 0xCE || b3 == 0xCF)) return true
        }
        return false
    }

    private fun commitPlan(plan: List<RemotePackageInfo>) {
        if (plan.isEmpty()) throw PythonPackageException("Nothing to install.")
        val id = UUID.randomUUID().toString()
        val stagingRoot = File(packagesRoot, ".staging-$id")
        val backupRoot = File(packagesRoot, ".backup-$id")
        try {
            val staged = LinkedHashMap<String, StagedPackage>()
            for (remote in plan) {
                val key = normalize(remote.name)
                if (BUNDLED_BY_NAME.containsKey(key)) continue
                if (!TRUSTED_BY_NAME.containsKey(key)) throw PythonPackageException("${remote.name} is not in the trusted catalog.")
                val wheel = downloadWheel(remote)
                val rels = extractWheel(wheel, stagingRoot, key)
                staged[key] = StagedPackage(remote, rels)
            }
            val movedNew = ArrayList<File>()
            val movedOld = ArrayList<Pair<File, File>>()
            try {
                for ((key, pkg) in staged) {
                    val old = installed[key]
                    if (old != null) {
                        for (rel in old.files) {
                            val target = safeSiteFile(rel) ?: continue
                            if (target.isFile) {
                                val backup = File(backupRoot, rel)
                                backup.parentFile?.mkdirs()
                                Files.move(target.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING)
                                movedOld.add(target to backup)
                            }
                        }
                    }
                    val srcRoot = File(stagingRoot, key)
                    for (rel in pkg.files) {
                        val src = File(srcRoot, rel)
                        val dst = safeSiteFile(rel) ?: throw PythonPackageException("Unsafe package path.")
                        dst.parentFile?.mkdirs()
                        Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        movedNew.add(dst)
                    }
                }
                val next = LinkedHashMap(installed)
                for ((key, pkg) in staged) {
                    val catalog = TRUSTED_BY_NAME[key]
                    next[key] = InstalledPythonPackage(
                        name = key,
                        displayName = catalog?.name ?: pkg.remote.name,
                        version = pkg.remote.version,
                        summary = pkg.remote.summary.ifBlank { catalog?.description ?: "" }.take(400),
                        requiresDist = pkg.remote.requiresDist,
                        files = pkg.files,
                        installedAt = System.currentTimeMillis(),
                    )
                }
                persistRegistry(next)
                installed = next
                pruneEmptyDirs(siteDir)
            } catch (t: Throwable) {
                for (f in movedNew) runCatching { f.delete() }
                for ((target, backup) in movedOld) {
                    runCatching {
                        if (backup.isFile) {
                            target.parentFile?.mkdirs()
                            Files.move(backup.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        }
                    }
                }
                throw t
            }
        } finally {
            deleteTree(stagingRoot)
            deleteTree(backupRoot)
        }
    }

    private data class StagedPackage(val remote: RemotePackageInfo, val files: List<String>)

    private fun removeFiles(rels: List<String>) {
        for (rel in rels) {
            val f = safeSiteFile(rel) ?: continue
            if (f.isFile) f.delete()
        }
    }

    private fun pruneEmptyDirs(root: File) {
        val canonicalRoot = root.canonicalFile
        root.walkBottomUp().forEach { dir ->
            if (dir != canonicalRoot && dir.isDirectory && dir.canonicalPath.startsWith(canonicalRoot.path + File.separator)) {
                val children = dir.list()
                if (children != null && children.isEmpty()) dir.delete()
            }
        }
    }

    private fun safeSiteFile(rel: String): File? {
        if (rel.isBlank() || rel.startsWith("/") || rel.contains('\\') || rel.contains('\u0000')) return null
        val parts = rel.split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) return null
        val base = siteDir.canonicalFile
        val target = File(base, rel).canonicalFile
        val prefix = base.path + File.separator
        return if (target.path.startsWith(prefix)) target else null
    }

    private fun deleteTree(file: File) {
        if (!file.exists()) return
        val base = packagesRoot.canonicalFile
        if (file.canonicalPath != base.path && !file.canonicalPath.startsWith(base.path + File.separator)) return
        runCatching { file.deleteRecursively() }
    }

    // ------------------------------------------------------------------ registry / metadata persistence

    private fun readRegistry(): Map<String, InstalledPythonPackage> {
        if (!registryFile.isFile) return emptyMap()
        val root = runCatching { JSONObject(registryFile.readText()) }.getOrNull() ?: return emptyMap()
        val arr = root.optJSONArray("packages") ?: return emptyMap()
        val out = LinkedHashMap<String, InstalledPythonPackage>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = normalize(o.optString("name", ""))
            if (name.isEmpty() || BUNDLED_BY_NAME.containsKey(name)) continue
            val version = o.optString("version", "").trim()
            if (version.isEmpty()) continue
            val files = ArrayList<String>()
            o.optJSONArray("files")?.let { fa ->
                for (j in 0 until fa.length()) {
                    val rel = fa.optString(j, "")
                    if (safeSiteFile(rel) != null) files.add(rel)
                }
            }
            val requires = stringList(o.optJSONArray("requires"))
            out[name] = InstalledPythonPackage(
                name = name,
                displayName = o.optString("displayName", name).ifBlank { name },
                version = version,
                summary = o.optString("summary", ""),
                requiresDist = requires,
                files = files,
                installedAt = o.optLong("installedAt", 0L),
            )
        }
        return out
    }

    private fun persistRegistry(map: Map<String, InstalledPythonPackage>) {
        val root = JSONObject()
        root.put("v", 1)
        val arr = JSONArray()
        for (p in map.values.sortedBy { it.name }) {
            arr.put(
                JSONObject()
                    .put("name", p.name)
                    .put("displayName", p.displayName)
                    .put("version", p.version)
                    .put("summary", p.summary)
                    .put("requires", JSONArray(p.requiresDist))
                    .put("files", JSONArray(p.files))
                    .put("installedAt", p.installedAt),
            )
        }
        root.put("packages", arr)
        writeAtomically(registryFile, root.toString())
    }

    private fun readMetadata(): Pair<Map<String, RemotePackageInfo>, Long>? {
        if (!metadataFile.isFile) return null
        val root = runCatching { JSONObject(metadataFile.readText()) }.getOrNull() ?: return null
        val fetchedAt = root.optLong("fetchedAt", 0L)
        val arr = root.optJSONArray("packages") ?: return null
        val out = LinkedHashMap<String, RemotePackageInfo>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = normalize(o.optString("name", ""))
            val version = o.optString("version", "").trim()
            val fileObj = o.optJSONObject("file") ?: continue
            val filename = fileObj.optString("filename", "")
            val url = fileObj.optString("url", "")
            val sha = fileObj.optString("sha256", "")
            if (name.isEmpty() || version.isEmpty() || !SAFE_WHEEL_NAME.matches(filename) || !SHA256_RE.matches(sha) || !isAllowedHttpsUrl(url)) continue
            val file = ReleaseFile(
                filename = filename,
                url = url,
                sha256 = sha.lowercase(),
                size = fileObj.optLong("size", 0L),
                requiresPython = fileObj.optString("requiresPython", "").ifBlank { null },
            )
            out[name] = RemotePackageInfo(
                name = o.optString("title", name),
                version = version,
                summary = o.optString("summary", ""),
                requiresDist = stringList(o.optJSONArray("requires")),
                file = file,
                fetchedAt = o.optLong("fetchedAt", fetchedAt),
            )
        }
        return out to fetchedAt
    }

    private fun persistMetadata() {
        runCatching {
            val root = JSONObject()
            root.put("fetchedAt", lastMetadataAt)
            val arr = JSONArray()
            for (info in remote.values.sortedBy { it.name }) {
                arr.put(
                    JSONObject()
                        .put("name", normalize(info.name))
                        .put("title", info.name)
                        .put("version", info.version)
                        .put("summary", info.summary)
                        .put("requires", JSONArray(info.requiresDist))
                        .put("fetchedAt", info.fetchedAt)
                        .put("file", JSONObject()
                            .put("filename", info.file.filename)
                            .put("url", info.file.url)
                            .put("sha256", info.file.sha256)
                            .put("size", info.file.size)
                            .put("requiresPython", info.file.requiresPython ?: "")),
                )
            }
            root.put("packages", arr)
            writeAtomically(metadataFile, root.toString())
        }
    }

    private fun writeAtomically(target: File, text: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "." + target.name + ".tmp-" + UUID.randomUUID())
        try {
            tmp.writeText(text)
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    // ------------------------------------------------------------------ versions, markers, helpers

    internal fun normalize(name: String): String = name.trim().lowercase().replace('_', '-').replace('.', '-').replace(Regex("-+"), "-")

    private fun titleFor(key: String): String = TRUSTED_BY_NAME[key]?.name ?: BUNDLED_BY_NAME[key]?.name ?: key

    private fun importNameFor(name: String): String {
        val key = normalize(name)
        return IMPORTS[key] ?: key.replace('-', '_')
    }

    private data class ParsedVersion(val epoch: Int, val release: List<Int>, val preRank: Int, val preNumber: Int)

    private fun parseVersion(raw: String): ParsedVersion? {
        var s = raw.trim().lowercase()
        if (s.isEmpty()) return null
        val plus = s.indexOf('+')
        if (plus >= 0) s = s.substring(0, plus)
        var epoch = 0
        val bang = s.indexOf('!')
        if (bang > 0) {
            epoch = s.substring(0, bang).toIntOrNull() ?: 0
            s = s.substring(bang + 1)
        }
        val m = Regex("^(\\d+(?:\\.\\d+)*)(?:[._-]?(a|alpha|b|beta|c|rc|pre|preview|dev)(\\d*))?(?:[._-]?post(\\d*))?.*$").find(s) ?: return null
        val rel = m.groupValues[1].split('.').map { it.toIntOrNull() ?: 0 }
        val tag = m.groupValues[2]
        val preNumber = m.groupValues[3].toIntOrNull() ?: 0
        val preRank = when (tag) {
            "dev" -> -4
            "a", "alpha" -> -3
            "b", "beta" -> -2
            "c", "rc", "pre", "preview" -> -1
            else -> 0
        }
        return ParsedVersion(epoch, rel, preRank, preNumber)
    }

    internal fun compareVersions(a: String, b: String): Int {
        val pa = parseVersion(a)
        val pb = parseVersion(b)
        if (pa == null || pb == null) return a.compareTo(b, ignoreCase = true)
        if (pa.epoch != pb.epoch) return pa.epoch.compareTo(pb.epoch)
        val max = maxOf(pa.release.size, pb.release.size)
        for (i in 0 until max) {
            val x = pa.release.getOrElse(i) { 0 }
            val y = pb.release.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        if (pa.preRank != pb.preRank) return pa.preRank.compareTo(pb.preRank)
        return pa.preNumber.compareTo(pb.preNumber)
    }

    internal fun versionSatisfies(version: String, spec: String): Boolean {
        val s = spec.trim()
        if (s.isEmpty() || s == "*") return true
        val parsed = parseVersion(version) ?: return false
        for (clauseRaw in s.split(',')) {
            val clause = clauseRaw.trim()
            if (clause.isEmpty()) continue
            val m = Regex("^(===|==|!=|>=|<=|~=|>|<)\\s*(.+)$").find(clause) ?: return false
            val op = m.groupValues[1]
            val rhs = m.groupValues[2].trim()
            if (op == "==" || op == "!=") {
                val wildcard = rhs.endsWith(".*")
                val eq = if (wildcard) versionHasPrefix(parsed, rhs.removeSuffix(".*")) else compareVersions(version, rhs) == 0
                if (op == "==" && !eq) return false
                if (op == "!=" && eq) return false
                continue
            }
            if (op == "~=") {
                val p = parseVersion(rhs) ?: return false
                if (compareVersions(version, rhs) < 0) return false
                if (p.release.size <= 1) {
                    val upperMajor = p.release.getOrElse(0) { 0 } + 1
                    if ((parsed.release.firstOrNull() ?: 0) >= upperMajor) return false
                } else {
                    val prefix = p.release.dropLast(1).toMutableList()
                    prefix[prefix.size - 1] = prefix.last() + 1
                    if (compareVersions(version, prefix.joinToString(".")) >= 0) return false
                }
                continue
            }
            val cmp = compareVersions(version, rhs)
            val ok = when (op) {
                ">" -> cmp > 0
                ">=" -> cmp >= 0
                "<" -> cmp < 0
                "<=" -> cmp <= 0
                else -> false
            }
            if (!ok) return false
        }
        return true
    }

    private fun versionHasPrefix(parsed: ParsedVersion, prefix: String): Boolean {
        val p = parseVersion(prefix) ?: return false
        if (parsed.release.size < p.release.size) return false
        for (i in p.release.indices) if (parsed.release[i] != p.release[i]) return false
        return parsed.preRank == 0 && p.preRank == 0
    }

    private fun isStable(version: String): Boolean {
        val s = version.lowercase()
        return !Regex("(?:^|[._-]|\\d)(a|alpha|b|beta|rc|c|pre|preview|dev)\\d*(?:$|[._-])").containsMatchIn(s)
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun sha256Hex(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    // ------------------------------------------------------------------ marker evaluation

    private fun evalMarker(marker: String): Boolean = runCatching { MarkerParser(marker).evaluate() }.getOrDefault(false)

    private class MarkerParser(private val source: String) {
        private val tokens = ArrayList<String>()
        private var pos = 0

        init {
            val re = Regex("\\s*(===|==|!=|>=|<=|~=|>|<|\\(|\\)|'[^']*'|\"[^\"]*\"|[A-Za-z_][A-Za-z0-9_.-]*)")
            var idx = 0
            while (idx < source.length) {
                val match = re.find(source, idx) ?: throw IllegalArgumentException("marker")
                if (match.range.first != idx) throw IllegalArgumentException("marker")
                tokens.add(match.groupValues[1])
                idx = match.range.last + 1
            }
        }

        fun evaluate(): Boolean {
            val value = parseOr()
            if (pos != tokens.size) throw IllegalArgumentException("marker")
            return value
        }

        private fun peek(): String? = tokens.getOrNull(pos)
        private fun take(): String = tokens.getOrNull(pos++) ?: throw IllegalArgumentException("marker")
        private fun match(word: String): Boolean {
            if (peek() == word) {
                pos++
                return true
            }
            return false
        }

        private fun parseOr(): Boolean {
            var v = parseAnd()
            while (match("or")) v = parseAnd() or v
            return v
        }

        private fun parseAnd(): Boolean {
            var v = parseAtom()
            while (match("and")) v = parseAtom() and v
            return v
        }

        private fun parseAtom(): Boolean {
            if (match("(")) {
                val v = parseOr()
                if (!match(")")) throw IllegalArgumentException("marker")
                return v
            }
            val lhs = take()
            var op = take()
            if (op == "not" && peek() == "in") {
                pos++
                op = "not in"
            }
            if (op == "in" && peek() == null) throw IllegalArgumentException("marker")
            val rhs = take()
            val lVal = markerValue(lhs)
            val rVal = markerValue(rhs)
            val isVersion = lhs == "python_version" || lhs == "python_full_version" || lhs == "implementation_version"
            return when (op) {
                "==" -> if (isVersion) compareVersions(lVal, rVal) == 0 else lVal == rVal
                "!=" -> if (isVersion) compareVersions(lVal, rVal) != 0 else lVal != rVal
                ">=" -> if (isVersion) compareVersions(lVal, rVal) >= 0 else lVal >= rVal
                "<=" -> if (isVersion) compareVersions(lVal, rVal) <= 0 else lVal <= rVal
                ">" -> if (isVersion) compareVersions(lVal, rVal) > 0 else lVal > rVal
                "<" -> if (isVersion) compareVersions(lVal, rVal) < 0 else lVal < rVal
                "~=" -> versionSatisfies(lVal, "~=$rVal")
                "in" -> rVal.contains(lVal)
                "not in" -> !rVal.contains(lVal)
                else -> throw IllegalArgumentException("marker")
            }
        }

        private fun markerValue(token: String): String {
            if ((token.startsWith("'") && token.endsWith("'")) || (token.startsWith("\"") && token.endsWith("\""))) {
                return token.substring(1, token.length - 1)
            }
            return when (token) {
                "python_version" -> "3.10"
                "python_full_version", "implementation_version" -> "3.10.0"
                "sys_platform", "platform_system" -> "linux"
                "os_name" -> "posix"
                "platform_machine" -> "aarch64"
                "implementation_name" -> "cpython"
                "extra" -> ""
                else -> ""
            }.let { if (token == "platform_system") "Linux" else it }
        }
    }

    private val NATIVE_EXTENSIONS = listOf(".so", ".pyd", ".dll", ".dylib", ".node", ".jar", ".class")
}

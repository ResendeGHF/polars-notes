package com.xnotes.math

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/** Parsing, evaluation and linear algebra behind the Math Studio Matrix Calculator. */
object MatrixCalc {
    const val MAX_DIM = 64
    const val MAX_EXP_ORDER = 200

    /** Parse one matrix-cell entry. Blank cells are zero; expressions, fractions and complex values work. */
    fun parseCell(raw: String, angle: AngleMode = AngleMode.RADIANS): Complex {
        val text = raw.trim()
        if (text.isEmpty()) return Complex.ZERO
        val prepared = prepareCell(text)
        val expr = try {
            ExpressionParser.parse(prepared)
        } catch (e: Exception) {
            throw MatrixException("Bad expression '$raw': ${e.message ?: "syntax error"}")
        }
        val scope = EvalScope(angle)
        scope.maxIterations = 500_000
        val value = try {
            Evaluator.evaluate(expr, scope)
        } catch (e: Exception) {
            throw MatrixException("Bad expression '$raw': ${e.message ?: "could not evaluate"}")
        }
        if (!value.isFinite) throw MatrixException("Entry '$raw' is not finite")
        return tidy(value)
    }

    /** Parse a matrix grid of cell expressions. */
    fun parseGrid(
        rows: List<List<String>>,
        angle: AngleMode = AngleMode.RADIANS,
        label: String = "Matrix",
    ): Matrix {
        if (rows.isEmpty()) throw MatrixException("$label has no rows")
        val cols = rows.maxOfOrNull { it.size } ?: 0
        if (cols <= 0) throw MatrixException("$label has no columns")
        val cells = ArrayList<Complex>(rows.size * cols)
        for (r in rows.indices) {
            for (c in 0 until cols) {
                val raw = rows[r].getOrElse(c) { "" }
                val value = try {
                    parseCell(raw, angle)
                } catch (e: MatrixException) {
                    throw MatrixException("$label cell (${r + 1},${c + 1}): ${e.message}")
                }
                cells.add(value)
            }
        }
        return Matrix(rows.size, cols, cells)
    }

    /** Evaluate a matrix expression against fixed matrices. */
    fun evaluate(
        expression: String,
        matrices: Map<String, Matrix>,
        angle: AngleMode = AngleMode.RADIANS,
    ): MatrixEvalValue = evaluate(expression, matrices.keys.toList(), { matrices[it] }, angle)

    /**
     * Evaluate against lazily-loaded named matrices. Only matrices the expression actually reads
     * are parsed, so a half-edited unused matrix never blocks an unrelated calculation.
     */
    fun evaluate(
        expression: String,
        names: List<String>,
        provider: (String) -> Matrix?,
        angle: AngleMode = AngleMode.RADIANS,
    ): MatrixEvalValue = MatrixExpressionEngine(names, provider, angle).evaluate(expression)

    fun formatMatrix(
        matrix: Matrix,
        formatter: (Complex) -> String = Numbers::formatComplex,
    ): String = (0 until matrix.rows).joinToString("\n") { r ->
        (0 until matrix.cols).joinToString("  ") { c -> formatter(matrix[r, c]) }
    }

    fun formatValue(value: MatrixEvalValue, fraction: Boolean = false): String {
        val fmt: (Complex) -> String = if (fraction) Numbers::formatComplexFraction else Numbers::formatComplex
        return when (value) {
            is MatrixScalar -> fmt(value.value)
            is MatrixObject -> formatMatrix(value.matrix, fmt)
            is MatrixBundle -> value.title + "\n" + value.parts.joinToString("\n\n") {
                "${it.label}:\n${formatValue(it.value, fraction)}"
            }
        }
    }

    private val MATRIX_FUNCTIONS = setOf(
        "det", "determinant", "inv", "inverse", "transpose", "trans", "ctranspose", "conjugatetranspose",
        "hermitian", "adjoint", "rank", "trace", "rref", "reducedrowechelon", "ref", "rowechelon",
        "adj", "adjugate", "cofactor", "cofactors", "cofactormatrix", "minor", "minors", "charpoly",
        "characteristicpolynomial", "eigenvalues", "eigvals", "eigenvectors", "eigvecs", "eigen",
        "lu", "qr", "chol", "cholesky", "svd", "sdv", "singularvalues", "svdu", "sdvu", "svds",
        "sdvs", "svdv", "sdvv", "svdvh", "svdvt", "solve", "linsolve", "linearsolve", "diag",
        "diagonal", "identity", "eye", "zeros", "ones", "swaprows", "swaprow", "swapcols",
        "swapcolumns", "swapcolumn", "dot", "norm", "frobenius", "pinv", "pseudoinverse", "exp", "conj", "conjugate",
        "sum", "prod", "product",
    )

    private val FUNCTION_NAMES: Set<String> by lazy {
        buildSet {
            addAll(MATRIX_FUNCTIONS)
            addAll(MathCatalog.unaryFunctionNames)
            for (f in MathCatalog.functions) {
                add(f.name.lowercase())
                for (a in f.aliases) add(a.lowercase())
            }
        }
    }

    private val CONSTANT_NAMES: Set<String> = Evaluator.Constants.values.keys

    /**
     * True when [name] is a built-in function (any case) or a lowercase scalar constant. Uppercase
     * single-letter names such as A, C, E and I stay available for the automatic matrix names.
     */
    fun isReservedName(name: String): Boolean =
        name.lowercase() in FUNCTION_NAMES || name in CONSTANT_NAMES

    private fun prepareCell(raw: String): String {
        var t = raw.trim()
        if (t.endsWith("%") && t.length > 1) return "(${t.dropLast(1)})/100"
        val mixed = Regex("^([+-]?\\d+)\\s+(\\d+)\\s*/\\s*(\\d+)$").matchEntire(t)
        if (mixed != null) {
            val (whole, num, den) = mixed.destructured
            return "($whole)+($num)/($den)"
        }
        if (Regex("^[+-]?\\d+,\\d+$").matches(t)) t = t.replace(',', '.')
        if ('\\' in t || '$' in t) t = LatexToExpr.convertOrPass(t)
        return t
    }
}

private sealed interface EvalOutcome
private data class ScalarOutcome(val value: Complex) : EvalOutcome
private data class MatrixOutcome(val matrix: Matrix) : EvalOutcome
private data class BundleOutcome(val value: MatrixBundle) : EvalOutcome

private class MatrixExpressionEngine(
    private val names: List<String>,
    private val provider: (String) -> Matrix?,
    private val angle: AngleMode,
) {
    fun evaluate(expression: String): MatrixEvalValue {
        val raw = expression.trim()
        if (raw.isEmpty()) throw MatrixException("Enter a matrix expression")
        val expr = try {
            ExpressionParser.parse(raw)
        } catch (e: Exception) {
            throw MatrixException(e.message ?: "Could not parse the expression")
        }
        return toValue(eval(expr))
    }

    private fun toValue(value: EvalOutcome): MatrixEvalValue = when (value) {
        is ScalarOutcome -> MatrixScalar(value.value)
        is MatrixOutcome -> MatrixObject(value.matrix)
        is BundleOutcome -> value.value
    }

    private fun requireOutcome(expr: Expr): EvalOutcome = eval(expr)

    private fun eval(expr: Expr): EvalOutcome = when (expr) {
        is Expr.Num -> ScalarOutcome(Complex.real(expr.value))
        is Expr.Var -> evalVar(expr.name)
        is Expr.Neg -> when (val value = eval(expr.value)) {
            is ScalarOutcome -> ScalarOutcome(-value.value)
            is MatrixOutcome -> MatrixOutcome(value.matrix.negate())
            is BundleOutcome -> throw MatrixException("A multi-part result cannot be negated")
        }
        is Expr.Bin -> evalBinary(expr)
        is Expr.Call -> evalCall(expr.name, expr.args)
        is Expr.Factorial, is Expr.Sum, is Expr.Product -> scalarOnly(expr)
    }

    private fun evalVar(name: String): EvalOutcome {
        names.firstOrNull { it == name }?.let { return MatrixOutcome(loadMatrix(it)) }
        if (Evaluator.Constants.values.containsKey(name.lowercase())) {
            return scalarOnly(Expr.Var(name))
        }
        resolveMatrixName(name)?.let { return MatrixOutcome(loadMatrix(it)) }
        throw MatrixException("Unknown matrix '$name'")
    }

    private fun resolveMatrixName(name: String): String? {
        names.firstOrNull { it == name }?.let { return it }
        val folded = names.filter { it.equals(name, ignoreCase = true) }
        if (folded.size > 1) throw MatrixException("Ambiguous matrix name '$name'")
        return folded.firstOrNull()
    }

    private fun loadMatrix(name: String): Matrix =
        provider(name) ?: throw MatrixException("Matrix '$name' is not available")

    private fun scalarOnly(expr: Expr): ScalarOutcome {
        val scope = EvalScope(angle)
        scope.maxIterations = 500_000
        val value = try {
            Evaluator.evaluate(expr, scope)
        } catch (e: Exception) {
            throw MatrixException(e.message ?: "Invalid scalar expression")
        }
        if (!value.isFinite) throw MatrixException("Result is not finite")
        return ScalarOutcome(value)
    }

    private fun evalBinary(expr: Expr.Bin): EvalOutcome {
        when (expr.op) {
            BinOp.ADD, BinOp.SUB, BinOp.MUL, BinOp.DIV, BinOp.POW -> Unit
            else -> return scalarOnly(expr)
        }
        val left = eval(expr.left)
        val right = eval(expr.right)
        return when (expr.op) {
            BinOp.ADD -> when {
                left is ScalarOutcome && right is ScalarOutcome -> ScalarOutcome(left.value + right.value)
                left is MatrixOutcome && right is MatrixOutcome -> MatrixOutcome(left.matrix.add(right.matrix))
                else -> throw MatrixException("Cannot add a scalar and a matrix")
            }
            BinOp.SUB -> when {
                left is ScalarOutcome && right is ScalarOutcome -> ScalarOutcome(left.value - right.value)
                left is MatrixOutcome && right is MatrixOutcome -> MatrixOutcome(left.matrix.subtract(right.matrix))
                else -> throw MatrixException("Cannot subtract a scalar and a matrix")
            }
            BinOp.MUL -> when {
                left is ScalarOutcome && right is ScalarOutcome -> ScalarOutcome(left.value * right.value)
                left is ScalarOutcome && right is MatrixOutcome -> MatrixOutcome(right.matrix.times(left.value))
                left is MatrixOutcome && right is ScalarOutcome -> MatrixOutcome(left.matrix.times(right.value))
                left is MatrixOutcome && right is MatrixOutcome -> MatrixOutcome(left.matrix.multiply(right.matrix))
                else -> throw MatrixException("Invalid multiplication")
            }
            BinOp.DIV -> when {
                left is ScalarOutcome && right is ScalarOutcome -> {
                    if (right.value.abs2() == 0.0) throw MatrixException("Division by zero")
                    ScalarOutcome(left.value / right.value)
                }
                left is MatrixOutcome && right is ScalarOutcome -> {
                    if (right.value.abs2() == 0.0) throw MatrixException("Division by zero")
                    MatrixOutcome(left.matrix.times(Complex.ONE / right.value))
                }
                left is MatrixOutcome && right is MatrixOutcome ->
                    MatrixOutcome(left.matrix.multiply(inverse(right.matrix)))
                left is ScalarOutcome && right is MatrixOutcome ->
                    MatrixOutcome(inverse(right.matrix).times(left.value))
                else -> throw MatrixException("Invalid division")
            }
            BinOp.POW -> when {
                left is ScalarOutcome && right is ScalarOutcome ->
                    ScalarOutcome(complexPow(left.value, right.value))
                left is MatrixOutcome && right is ScalarOutcome ->
                    MatrixOutcome(matrixPower(left.matrix, right.value))
                else -> throw MatrixException("Matrix exponents must be integers, and a matrix cannot be an exponent")
            }
            else -> throw MatrixException("Unsupported operation")
        }
    }

    private fun evalCall(name: String, args: List<Expr>): EvalOutcome {
        val key = name.lowercase()
        return when (key) {
            "det", "determinant" -> {
                requireArgs(key, args, 1)
                ScalarOutcome(determinant(matrixArg(args, 0, key)))
            }
            "inv", "inverse" -> {
                requireArgs(key, args, 1)
                MatrixOutcome(inverse(matrixArg(args, 0, key)))
            }
            "transpose", "trans", "t" -> {
                requireArgs(key, args, 1)
                MatrixOutcome(matrixArg(args, 0, key).transpose())
            }
            "ctranspose", "conjugatetranspose", "hermitian", "adjoint" -> {
                requireArgs(key, args, 1)
                MatrixOutcome(matrixArg(args, 0, key).conjugateTranspose())
            }
            "conj", "conjugate" -> {
                requireArgs(key, args, 1)
                when (val v = eval(args[0])) {
                    is MatrixOutcome -> MatrixOutcome(v.matrix.conjugate())
                    is ScalarOutcome -> ScalarOutcome(v.value.conj())
                    is BundleOutcome -> throw MatrixException("$key expects one value")
                }
            }
            "abs" -> {
                requireArgs(key, args, 1)
                when (val v = eval(args[0])) {
                    is ScalarOutcome -> ScalarOutcome(Complex.real(v.value.abs()))
                    is MatrixOutcome -> MatrixOutcome(v.matrix.mapEntries { Complex.real(it.abs()) })
                    is BundleOutcome -> throw MatrixException("$key expects one value")
                }
            }
            "rank" -> {
                requireArgs(key, args, 1)
                ScalarOutcome(Complex.real(rankOf(matrixArg(args, 0, key)).toDouble()))
            }
            "trace" -> {
                requireArgs(key, args, 1)
                val m = matrixArg(args, 0, key)
                requireSquare(m, key)
                var sum = Complex.ZERO
                for (i in 0 until m.rows) sum += m[i, i]
                ScalarOutcome(tidy(sum))
            }
            "rref", "reducedrowechelon" -> {
                requireArgs(key, args, 1)
                MatrixOutcome(rowReduce(matrixArg(args, 0, key), reduced = true))
            }
            "ref", "rowechelon" -> {
                requireArgs(key, args, 1)
                MatrixOutcome(rowReduce(matrixArg(args, 0, key), reduced = false))
            }
            "adj", "adjugate" -> {
                requireArgs(key, args, 1)
                MatrixOutcome(adjugate(matrixArg(args, 0, key)))
            }
            "cofactor", "cofactors", "cofactormatrix" -> when (args.size) {
                1 -> MatrixOutcome(cofactorMatrix(matrixArg(args, 0, key)))
                3 -> {
                    val m = matrixArg(args, 0, key)
                    requireSquare(m, key)
                    val r = intArg(args, 1, key)
                    val c = intArg(args, 2, key)
                    ScalarOutcome(tidy(cofactorValue(m, r, c)))
                }
                else -> throw MatrixException("$key expects 1 matrix, or a matrix and row, column indices")
            }
            "minor", "minors" -> when (args.size) {
                1 -> MatrixOutcome(minorsMatrix(matrixArg(args, 0, key)))
                3 -> {
                    val m = matrixArg(args, 0, key)
                    requireSquare(m, key)
                    val r = intArg(args, 1, key)
                    val c = intArg(args, 2, key)
                    ScalarOutcome(tidy(minorValue(m, r, c)))
                }
                else -> throw MatrixException("$key expects 1 matrix, or a matrix and row, column indices")
            }
            "charpoly", "characteristicpolynomial" -> {
                requireArgs(key, args, 1)
                val m = matrixArg(args, 0, key)
                requireSquare(m, key)
                MatrixOutcome(Matrix(1, m.rows + 1, characteristicPolynomial(m)))
            }
            "eigenvalues", "eigvals" -> {
                requireArgs(key, args, 1)
                val m = matrixArg(args, 0, key)
                MatrixOutcome(Matrix(m.rows, 1, eigenvaluesOf(m)))
            }
            "eigenvectors", "eigvecs" -> {
                requireArgs(key, args, 1)
                val m = matrixArg(args, 0, key)
                MatrixOutcome(eigenvectorsOf(m))
            }
            "eigen" -> {
                requireArgs(key, args, 1)
                val m = matrixArg(args, 0, key)
                val values = eigenvaluesOf(m)
                val vectors = eigenvectorsOf(m)
                bundle(
                    "Eigen decomposition",
                    "Eigenvalues" to Matrix(m.rows, 1, values),
                    "Eigenvectors" to vectors,
                )
            }
            "lu" -> {
                requireArgs(key, args, 1)
                val m = matrixArg(args, 0, key)
                val (p, l, u) = luDecompose(m)
                bundle("LU decomposition", "P" to p, "L" to l, "U" to u)
            }
            "qr" -> {
                requireArgs(key, args, 1)
                val m = matrixArg(args, 0, key)
                val (q, r) = qrDecompose(m)
                bundle("QR decomposition", "Q" to q, "R" to r)
            }
            "chol", "cholesky" -> {
                requireArgs(key, args, 1)
                MatrixOutcome(cholesky(matrixArg(args, 0, key)))
            }
            "svd", "sdv" -> when (args.size) {
                1 -> {
                    val raw = svdRaw(matrixArg(args, 0, key))
                    bundle(
                        "SVD",
                        "U" to raw.u,
                        "Σ" to raw.s,
                        "Vᴴ" to raw.vh,
                    )
                }
                2 -> {
                    val a = svdRaw(matrixArg(args, 0, key))
                    val b = svdRaw(matrixArg(args, 1, key))
                    BundleOutcome(MatrixBundle(
                        "SVD of both matrices",
                        listOf(
                            MatrixPart("U₁", MatrixObject(a.u)),
                            MatrixPart("Σ₁", MatrixObject(a.s)),
                            MatrixPart("V₁ᴴ", MatrixObject(a.vh)),
                            MatrixPart("U₂", MatrixObject(b.u)),
                            MatrixPart("Σ₂", MatrixObject(b.s)),
                            MatrixPart("V₂ᴴ", MatrixObject(b.vh)),
                        ),
                    ))
                }
                else -> throw MatrixException("$key expects one matrix (or two matrices for both decompositions)")
            }
            "singularvalues" -> {
                requireArgs(key, args, 1)
                val values = svdRaw(matrixArg(args, 0, key)).values
                MatrixOutcome(Matrix(values.size, 1, values.map { Complex.real(it) }))
            }
            "svdu", "sdvu" -> {
                requireArgs(key, args, 1)
                MatrixOutcome(svdRaw(matrixArg(args, 0, key)).u)
            }
            "svds", "sdvs" -> {
                requireArgs(key, args, 1)
                MatrixOutcome(svdRaw(matrixArg(args, 0, key)).s)
            }
            "svdv", "sdvv" -> {
                requireArgs(key, args, 1)
                MatrixOutcome(svdRaw(matrixArg(args, 0, key)).vh.conjugateTranspose())
            }
            "svdvh", "svdvt", "sdvvt" -> {
                requireArgs(key, args, 1)
                MatrixOutcome(svdRaw(matrixArg(args, 0, key)).vh)
            }
            "solve", "linsolve", "linearsolve" -> {
                requireArgs(key, args, 2)
                MatrixOutcome(linearSolve(matrixArg(args, 0, key), matrixArg(args, 1, key)))
            }
            "pinv", "pseudoinverse" -> {
                requireArgs(key, args, 1)
                MatrixOutcome(pseudoInverse(matrixArg(args, 0, key)))
            }
            "diag", "diagonal" -> {
                requireArgs(key, args, 1)
                val m = matrixArg(args, 0, key)
                val values = if (m.isVector) m.cells else (0 until minOf(m.rows, m.cols)).map { m[it, it] }
                MatrixOutcome(Matrix.diagonal(values))
            }
            "identity", "eye" -> {
                requireArgs(key, args, 1)
                val n = positiveInt(args[0], key)
                if (n > MatrixCalc.MAX_DIM) throw MatrixException("$key size must be at most ${MatrixCalc.MAX_DIM}")
                MatrixOutcome(Matrix.identity(n))
            }
            "zeros" -> {
                val (r, c) = dimensions(args, key)
                MatrixOutcome(Matrix.zero(r, c))
            }
            "ones" -> {
                val (r, c) = dimensions(args, key)
                MatrixOutcome(Matrix(r, c, List(r * c) { Complex.ONE }))
            }
            "swaprows", "swaprow" -> {
                requireArgs(key, args, 3)
                val m = matrixArg(args, 0, key)
                val i = intArg(args, 1, key)
                val j = intArg(args, 2, key)
                checkIndex(i, m.rows, key)
                checkIndex(j, m.rows, key)
                val rows = MutableList(m.rows) { r -> m.row(r).toMutableList() }
                val tmp = rows[i - 1]
                rows[i - 1] = rows[j - 1]
                rows[j - 1] = tmp
                MatrixOutcome(Matrix.of(rows.map { it.toList() }))
            }
            "swapcols", "swapcolumns", "swapcolumn" -> {
                requireArgs(key, args, 3)
                val m = matrixArg(args, 0, key)
                val i = intArg(args, 1, key)
                val j = intArg(args, 2, key)
                checkIndex(i, m.cols, key)
                checkIndex(j, m.cols, key)
                val rows = MutableList(m.rows) { r ->
                    m.row(r).toMutableList().also { row ->
                        val tmp = row[i - 1]
                        row[i - 1] = row[j - 1]
                        row[j - 1] = tmp
                    }
                }
                MatrixOutcome(Matrix.of(rows.map { it.toList() }))
            }
            "dot" -> {
                requireArgs(key, args, 2)
                val a = matrixArg(args, 0, key)
                val b = matrixArg(args, 1, key)
                if (!a.isVector || !b.isVector || a.cells.size != b.cells.size) {
                    throw MatrixException("dot expects two vectors of the same length")
                }
                var sum = Complex.ZERO
                for (i in 0 until a.cells.size) sum += a.cells[i].conj() * b.cells[i]
                ScalarOutcome(tidy(sum))
            }
            "norm", "frobenius" -> {
                requireArgs(key, args, 1)
                when (val v = eval(args[0])) {
                    is ScalarOutcome -> ScalarOutcome(Complex.real(v.value.abs()))
                    is MatrixOutcome -> ScalarOutcome(Complex.real(sqrt(v.matrix.cells.sumOf { it.abs2() })))
                    is BundleOutcome -> throw MatrixException("$key expects one value")
                }
            }
            "exp" -> when (args.size) {
                1 -> when (val v = eval(args[0])) {
                    is ScalarOutcome -> ScalarOutcome(v.value.exp())
                    is MatrixOutcome -> MatrixOutcome(matrixExp(v.matrix, 20))
                    is BundleOutcome -> throw MatrixException("exp expects a scalar or matrix")
                }
                2 -> when (val v = eval(args[0])) {
                    is MatrixOutcome -> {
                        val order = intArg(args, 1, key)
                        MatrixOutcome(matrixExp(v.matrix, order))
                    }
                    is ScalarOutcome -> {
                        val order = intArg(args, 1, key)
                        if (order < 0 || order > MatrixCalc.MAX_EXP_ORDER) {
                            throw MatrixException("exp order must be between 0 and ${MatrixCalc.MAX_EXP_ORDER}")
                        }
                        var sum = Complex.ONE
                        var term = Complex.ONE
                        for (k in 1..order) {
                            term = term * v.value / Complex.real(k.toDouble())
                            sum += term
                        }
                        ScalarOutcome(tidy(sum))
                    }
                    is BundleOutcome -> throw MatrixException("exp expects a scalar or matrix")
                }
                else -> throw MatrixException("exp expects a matrix and optional order")
            }
            else -> {
                if (hasMatrixArgument(args)) {
                    throw MatrixException("Function '$name' does not accept matrix arguments")
                }
                scalarOnly(Expr.Call(name, args))
            }
        }
    }

    private fun hasMatrixArgument(args: List<Expr>): Boolean = args.any { arg ->
        when (arg) {
            is Expr.Var -> resolveMatrixName(arg.name) != null
            is Expr.Bin -> hasMatrixArgument(listOf(arg.left, arg.right))
            is Expr.Neg -> hasMatrixArgument(listOf(arg.value))
            is Expr.Call -> hasMatrixArgument(arg.args)
            else -> false
        }
    }

    private fun bundle(title: String, vararg parts: Pair<String, Matrix>): EvalOutcome =
        BundleOutcome(MatrixBundle(title, parts.map { MatrixPart(it.first, MatrixObject(it.second)) }))

    private fun requireArgs(name: String, args: List<Expr>, count: Int) {
        if (args.size != count) throw MatrixException("$name expects $count argument${if (count == 1) "" else "s"}")
    }

    private fun matrixArg(args: List<Expr>, index: Int, fn: String): Matrix {
        val value = eval(args.getOrNull(index) ?: throw MatrixException("$fn is missing an argument"))
        return when (value) {
            is MatrixOutcome -> value.matrix
            is ScalarOutcome -> throw MatrixException("$fn expects a matrix, not a scalar")
            is BundleOutcome -> throw MatrixException("$fn expects a matrix, not a multi-part result")
        }
    }

    private fun intArg(args: List<Expr>, index: Int, fn: String): Int {
        val value = eval(args.getOrNull(index) ?: throw MatrixException("$fn is missing an argument"))
        val c = when (value) {
            is ScalarOutcome -> value.value
            is MatrixOutcome -> if (value.matrix.rows == 1 && value.matrix.cols == 1) value.matrix.cells[0]
            else throw MatrixException("$fn expects an integer")
            is BundleOutcome -> throw MatrixException("$fn expects an integer")
        }
        val real = c.realValue()
        if (!real.isFinite() || abs(real - round(real)) > 1e-9 || abs(real) > 1_000_000.0) {
            throw MatrixException("$fn expects an integer")
        }
        return round(real).toInt()
    }

    private fun positiveInt(expr: Expr, fn: String): Int {
        val value = eval(expr)
        val c = when (value) {
            is ScalarOutcome -> value.value
            is MatrixOutcome -> if (value.matrix.rows == 1 && value.matrix.cols == 1) value.matrix.cells[0]
            else throw MatrixException("$fn expects a positive integer")
            is BundleOutcome -> throw MatrixException("$fn expects a positive integer")
        }
        val real = c.realValue()
        if (!real.isFinite() || abs(real - round(real)) > 1e-9 || real < 1.0) {
            throw MatrixException("$fn expects a positive integer")
        }
        return round(real).toInt()
    }

    private fun dimensions(args: List<Expr>, fn: String): Pair<Int, Int> {
        if (args.size != 1 && args.size != 2) throw MatrixException("$fn expects a size or rows and columns")
        val r = positiveInt(args[0], fn)
        val c = if (args.size == 2) positiveInt(args[1], fn) else r
        if (r > MatrixCalc.MAX_DIM || c > MatrixCalc.MAX_DIM) {
            throw MatrixException("$fn dimensions must be at most ${MatrixCalc.MAX_DIM}")
        }
        return r to c
    }

    private fun checkIndex(index: Int, count: Int, fn: String) {
        if (index !in 1..count) throw MatrixException("$fn index $index is outside 1..$count")
    }
}

// ------------------------------------------------------------------ linear algebra

private fun tidy(z: Complex): Complex {
    if (!z.isFinite) return z
    val eps = 1e-11 * max(1.0, z.abs())
    return Complex(if (abs(z.re) <= eps) 0.0 else z.re, if (abs(z.im) <= eps) 0.0 else z.im)
}

private fun complexPow(base: Complex, exponent: Complex): Complex {
    if (exponent.im == 0.0 && abs(exponent.re) <= 4096.0 && abs(exponent.re - round(exponent.re)) < 1e-12) {
        val n = round(exponent.re).toInt()
        if (base == Complex.ZERO) return if (n == 0) Complex.ONE else Complex.ZERO
        var e = abs(n)
        var a = base
        var result = Complex.ONE
        while (e > 0) {
            if (e and 1 == 1) result *= a
            a *= a
            e = e shr 1
        }
        return if (n < 0) Complex.ONE / result else result
    }
    return base.pow(exponent)
}

private fun maxAbs(a: Matrix): Double = a.cells.maxOfOrNull { it.abs() } ?: 0.0
private fun maxAbs(rows: Array<Array<Complex>>): Double {
    var m = 0.0
    for (row in rows) for (v in row) m = max(m, v.abs())
    return m
}

private fun tolerance(a: Matrix): Double {
    val scale = maxAbs(a)
    return if (scale == 0.0) 1e-300 else scale * 1e-10 * max(a.rows, a.cols)
}

private fun requireSquare(a: Matrix, op: String) {
    if (!a.isSquare) throw MatrixException("$op needs a square matrix, got ${a.rows}×${a.cols}")
}

private fun copyRows(a: Matrix): Array<Array<Complex>> = Array(a.rows) { r -> Array(a.cols) { c -> a[r, c] } }

private fun fromRows(rows: Array<Array<Complex>>): Matrix =
    Matrix(rows.size, rows.firstOrNull()?.size ?: 0, rows.flatMap { it.asIterable() })

private fun determinant(a: Matrix): Complex {
    requireSquare(a, "det")
    val n = a.rows
    if (n == 1) return tidy(a[0, 0])
    val rows = copyRows(a)
    val tol = tolerance(a)
    var det = Complex.ONE
    var sign = 1.0
    for (col in 0 until n) {
        var pivot = col
        var best = rows[col][col].abs()
        for (r in col + 1 until n) {
            val v = rows[r][col].abs()
            if (v > best) { best = v; pivot = r }
        }
        if (best <= tol) return Complex.ZERO
        if (pivot != col) {
            val tmp = rows[col]
            rows[col] = rows[pivot]
            rows[pivot] = tmp
            sign = -sign
        }
        val pv = rows[col][col]
        det *= pv
        for (r in col + 1 until n) {
            val f = rows[r][col] / pv
            if (f.abs2() == 0.0) continue
            for (c in col + 1 until n) rows[r][c] -= f * rows[col][c]
            rows[r][col] = Complex.ZERO
        }
    }
    return tidy(det * Complex.real(sign))
}

private fun inverse(a: Matrix): Matrix {
    requireSquare(a, "inverse")
    val n = a.rows
    val aug = Array(n) { r -> Array(2 * n) { c ->
        when {
            c < n -> a[r, c]
            c - n == r -> Complex.ONE
            else -> Complex.ZERO
        }
    } }
    val tol = tolerance(a)
    for (col in 0 until n) {
        var pivot = col
        var best = aug[col][col].abs()
        for (r in col + 1 until n) {
            val v = aug[r][col].abs()
            if (v > best) { best = v; pivot = r }
        }
        if (best <= tol) throw MatrixException("Matrix is singular and cannot be inverted")
        if (pivot != col) {
            val tmp = aug[col]
            aug[col] = aug[pivot]
            aug[pivot] = tmp
        }
        val pv = aug[col][col]
        for (c in col until 2 * n) aug[col][c] = aug[col][c] / pv
        for (r in 0 until n) {
            if (r == col) continue
            val f = aug[r][col]
            if (f.abs2() == 0.0) continue
            for (c in col until 2 * n) aug[r][c] -= f * aug[col][c]
        }
    }
    val out = List(n * n) { i -> tidy(aug[i / n][n + i % n]) }
    return Matrix(n, n, out)
}

private fun rowReduce(a: Matrix, reduced: Boolean): Matrix {
    val m = a.rows
    val n = a.cols
    val rows = copyRows(a)
    val tol = tolerance(a)
    var pivotRow = 0
    var col = 0
    while (pivotRow < m && col < n) {
        var pivot = pivotRow
        var best = rows[pivotRow][col].abs()
        for (r in pivotRow + 1 until m) {
            val v = rows[r][col].abs()
            if (v > best) { best = v; pivot = r }
        }
        if (best <= tol) {
            col++
            continue
        }
        if (pivot != pivotRow) {
            val tmp = rows[pivotRow]
            rows[pivotRow] = rows[pivot]
            rows[pivot] = tmp
        }
        val pv = rows[pivotRow][col]
        for (c in col until n) rows[pivotRow][c] = rows[pivotRow][c] / pv
        val start = if (reduced) 0 else pivotRow + 1
        for (r in start until m) {
            if (r == pivotRow) continue
            val f = rows[r][col]
            if (f.abs2() == 0.0) continue
            for (c in col until n) rows[r][c] -= f * rows[pivotRow][c]
        }
        pivotRow++
        col++
    }
    return fromRows(rows).mapEntries { tidy(it) }
}

private fun rankOf(a: Matrix): Int {
    val m = a.rows
    val n = a.cols
    val rows = copyRows(a)
    val tol = tolerance(a)
    var rank = 0
    var col = 0
    while (rank < m && col < n) {
        var pivot = rank
        var best = rows[rank][col].abs()
        for (r in rank + 1 until m) {
            val v = rows[r][col].abs()
            if (v > best) { best = v; pivot = r }
        }
        if (best <= tol) {
            col++
            continue
        }
        if (pivot != rank) {
            val tmp = rows[rank]
            rows[rank] = rows[pivot]
            rows[pivot] = tmp
        }
        val pv = rows[rank][col]
        for (r in rank + 1 until m) {
            val f = rows[r][col] / pv
            if (f.abs2() == 0.0) continue
            for (c in col until n) rows[r][c] -= f * rows[rank][c]
            rows[r][col] = Complex.ZERO
        }
        rank++
        col++
    }
    return rank
}

private fun minorValue(a: Matrix, row: Int, col: Int): Complex {
    requireSquare(a, "minor")
    val n = a.rows
    if (n < 2) throw MatrixException("minor needs a matrix of at least 2×2")
    if (row !in 1..n || col !in 1..n) throw MatrixException("minor index ($row,$col) is outside 1..$n")
    val sub = ArrayList<Complex>((n - 1) * (n - 1))
    for (r in 0 until n) {
        if (r == row - 1) continue
        for (c in 0 until n) {
            if (c == col - 1) continue
            sub.add(a[r, c])
        }
    }
    return determinant(Matrix(n - 1, n - 1, sub))
}

private fun cofactorValue(a: Matrix, row: Int, col: Int): Complex {
    val v = minorValue(a, row, col)
    return if ((row + col) % 2 == 0) v else -v
}

private fun minorsMatrix(a: Matrix): Matrix {
    requireSquare(a, "minors")
    val n = a.rows
    if (n == 1) return Matrix(1, 1, listOf(Complex.ONE))
    return Matrix(n, n, List(n * n) { i -> tidy(minorValue(a, i / n + 1, i % n + 1)) })
}

private fun cofactorMatrix(a: Matrix): Matrix {
    requireSquare(a, "cofactor")
    val n = a.rows
    if (n == 1) return Matrix(1, 1, listOf(Complex.ONE))
    return Matrix(n, n, List(n * n) { i -> tidy(cofactorValue(a, i / n + 1, i % n + 1)) })
}

private fun adjugate(a: Matrix): Matrix = cofactorMatrix(a).transpose()

private fun matrixPower(a: Matrix, exponent: Complex): Matrix {
    requireSquare(a, "matrix power")
    if (!exponent.isFinite) throw MatrixException("Exponent is not finite")
    val real = exponent.realValue()
    if (!real.isFinite() || abs(real - round(real)) > 1e-9) {
        throw MatrixException("Matrix powers need an integer exponent")
    }
    val n = round(real).toInt()
    if (abs(n) > 1024) throw MatrixException("Power exponent is too large (max 1024)")
    if (n == 0) return Matrix.identity(a.rows)
    val base = if (n < 0) inverse(a) else a
    var power = abs(n)
    var result = Matrix.identity(a.rows)
    var acc = base
    while (power > 0) {
        if (power and 1 == 1) result = result.multiply(acc)
        power = power shr 1
        if (power > 0) acc = acc.multiply(acc)
    }
    return result.mapEntries { tidy(it) }
}

private fun matrixExp(a: Matrix, order: Int): Matrix {
    requireSquare(a, "exp")
    if (order < 0 || order > MatrixCalc.MAX_EXP_ORDER) {
        throw MatrixException("exp order must be between 0 and ${MatrixCalc.MAX_EXP_ORDER}")
    }
    var sum = Matrix.identity(a.rows)
    var term = Matrix.identity(a.rows)
    for (k in 1..order) {
        term = term.multiply(a).times(Complex.real(1.0 / k))
        sum = sum.add(term)
    }
    return sum.mapEntries { tidy(it) }
}

private fun linearSolve(a: Matrix, b: Matrix): Matrix {
    if (b.rows != a.rows) {
        throw MatrixException("solve needs a right-hand side with ${a.rows} rows (a column vector for one system), got ${b.rows}×${b.cols}")
    }
    if (a.isSquare) {
        val n = a.rows
        val k = b.cols
        val aug = Array(n) { r -> Array(n + k) { c ->
            if (c < n) a[r, c] else b[r, c - n]
        } }
        val tol = tolerance(a)
        var singular = false
        for (col in 0 until n) {
            var pivot = col
            var best = aug[col][col].abs()
            for (r in col + 1 until n) {
                val v = aug[r][col].abs()
                if (v > best) { best = v; pivot = r }
            }
            if (best <= tol) { singular = true; break }
            if (pivot != col) {
                val tmp = aug[col]
                aug[col] = aug[pivot]
                aug[pivot] = tmp
            }
            val pv = aug[col][col]
            for (c in col until n + k) aug[col][c] = aug[col][c] / pv
            for (r in 0 until n) {
                if (r == col) continue
                val f = aug[r][col]
                if (f.abs2() == 0.0) continue
                for (c in col until n + k) aug[r][c] -= f * aug[col][c]
            }
        }
        if (!singular) return Matrix(n, k, List(n * k) { i -> tidy(aug[i / k][n + i % k]) })
    }
    // Rectangular or rank-deficient systems: minimum-norm least-squares solution via A⁺B.
    return pseudoInverse(a).multiply(b).mapEntries { tidy(it) }
}

private fun pseudoInverse(a: Matrix): Matrix {
    val raw = svdRaw(a)
    val m = a.rows
    val n = a.cols
    val v = raw.vh.conjugateTranspose()
    val maxS = raw.values.maxOrNull() ?: 0.0
    val tol = if (maxS == 0.0) 0.0 else maxS * 1e-10
    val sPlus = Matrix(
        n, m,
        List(n * m) { idx ->
            val r = idx / m
            val c = idx % m
            if (r == c && r < raw.values.size && raw.values[r] > tol) Complex.real(1.0 / raw.values[r])
            else Complex.ZERO
        },
    )
    return v.multiply(sPlus).multiply(raw.u.conjugateTranspose())
}

private fun luDecompose(a: Matrix): Triple<Matrix, Matrix, Matrix> {
    requireSquare(a, "LU")
    val n = a.rows
    val u = copyRows(a)
    val p = Array(n) { r -> Array(n) { c -> if (r == c) Complex.ONE else Complex.ZERO } }
    val l = Array(n) { r -> Array(n) { c -> if (r == c) Complex.ONE else Complex.ZERO } }
    val tol = tolerance(a)
    for (k in 0 until n) {
        var pivot = k
        var best = u[k][k].abs()
        for (r in k + 1 until n) {
            val v = u[r][k].abs()
            if (v > best) { best = v; pivot = r }
        }
        if (best <= tol) throw MatrixException("LU decomposition needs a non-singular matrix")
        if (pivot != k) {
            val tu = u[k]; u[k] = u[pivot]; u[pivot] = tu
            val tp = p[k]; p[k] = p[pivot]; p[pivot] = tp
            for (c in 0 until k) {
                val tl = l[k][c]; l[k][c] = l[pivot][c]; l[pivot][c] = tl
            }
        }
        for (r in k + 1 until n) {
            val f = u[r][k] / u[k][k]
            l[r][k] = f
            for (c in k until n) u[r][c] -= f * u[k][c]
            u[r][k] = Complex.ZERO
        }
    }
    return Triple(fromRows(p), fromRows(l), fromRows(u))
}

private fun qrDecompose(a: Matrix): Pair<Matrix, Matrix> {
    val m = a.rows
    val n = a.cols
    if (m < n) throw MatrixException("QR decomposition needs at least as many rows as columns")
    val qCols = ArrayList<List<Complex>>(n)
    val r = Array(n) { Array(n) { Complex.ZERO } }
    val tol = tolerance(a)
    for (j in 0 until n) {
        var v = a.col(j).toMutableList()
        for (i in 0 until j) {
            val qi = qCols[i]
            var dot = Complex.ZERO
            for (k in 0 until m) dot += qi[k].conj() * v[k]
            r[i][j] = dot
            for (k in 0 until m) v[k] -= dot * qi[k]
        }
        val norm = sqrt(v.sumOf { it.abs2() })
        if (norm <= tol) throw MatrixException("QR decomposition needs linearly independent columns")
        r[j][j] = Complex.real(norm)
        qCols.add(v.map { it / Complex.real(norm) })
    }
    val qCells = List(m * n) { idx -> qCols[idx % n][idx / n] }
    return fromRows(Array(m) { rIdx -> Array(n) { cIdx -> qCells[rIdx * n + cIdx] } }) to fromRows(r)
}

private fun cholesky(a: Matrix): Matrix {
    requireSquare(a, "cholesky")
    val n = a.rows
    val scale = maxAbs(a)
    val tol = if (scale == 0.0) 1e-300 else scale * 1e-11
    for (r in 0 until n) for (c in 0 until r) {
        if ((a[r, c] - a[c, r].conj()).abs() > tol) throw MatrixException("Cholesky needs a Hermitian matrix")
    }
    val l = Array(n) { Array(n) { Complex.ZERO } }
    for (i in 0 until n) {
        for (j in 0..i) {
            var sum = a[i, j]
            for (k in 0 until j) sum -= l[i][k] * l[j][k].conj()
            if (i == j) {
                if (abs(sum.im) > tol || sum.re <= tol) throw MatrixException("Matrix is not positive definite")
                l[i][j] = Complex.real(sqrt(sum.re))
            } else {
                l[i][j] = sum / l[j][j]
            }
        }
    }
    return fromRows(l).mapEntries { tidy(it) }
}

private fun characteristicPolynomial(a: Matrix): List<Complex> {
    requireSquare(a, "charpoly")
    val n = a.rows
    val coeff = ArrayList<Complex>(n + 1)
    coeff.add(Complex.ONE)
    var b = Matrix.identity(n)
    for (k in 1..n) {
        val ab = a.multiply(b)
        var tr = Complex.ZERO
        for (i in 0 until n) tr += ab[i, i]
        val ck = -(tr / Complex.real(k.toDouble()))
        coeff.add(tidy(ck))
        b = ab.add(Matrix.identity(n).times(ck))
    }
    return coeff
}

private fun rootsOfPolynomial(coeffIn: List<Complex>): List<Complex> {
    val leading = coeffIn.first()
    if (leading.abs2() == 0.0) throw MatrixException("Characteristic polynomial has zero leading coefficient")
    val coeff = coeffIn.map { it / leading }
    val n = coeff.size - 1
    if (n == 1) return listOf(-coeff[1])
    if (n == 2) {
        val b = coeff[1]
        val c = coeff[2]
        val disc = b * b - Complex.real(4.0) * c
        val root = disc.sqrt()
        val d = Complex.real(2.0)
        return listOf((-b + root) / d, (-b - root) / d)
    }
    val radius = 1.0 + (coeff.drop(1).maxOfOrNull { it.abs() } ?: 1.0)
    var roots = Array(n) { k ->
        val angle = 2.0 * PI * k / n + 0.4
        Complex(radius * cos(angle), radius * sin(angle))
    }
    fun poly(z: Complex): Complex {
        var p = coeff[0]
        for (i in 1..n) p = p * z + coeff[i]
        return p
    }
    for (iter in 0 until 2000) {
        var maxStep = 0.0
        var maxRoot = 0.0
        val next = Array(n) { Complex.ZERO }
        for (i in 0 until n) {
            val zi = roots[i]
            maxRoot = max(maxRoot, zi.abs())
            var denom = Complex.ONE
            for (j in 0 until n) {
                if (j == i) continue
                denom = denom * (zi - roots[j])
            }
            val delta = if (denom.abs2() < 1e-300) Complex.ZERO else poly(zi) / denom
            next[i] = zi - delta
            maxStep = max(maxStep, delta.abs())
        }
        roots = next
        if (maxStep <= 1e-13 * max(1.0, maxRoot)) break
    }
    return roots.toList()
}

private fun hermitianEigen(input: Matrix): Pair<DoubleArray, Matrix> {
    val n = input.rows
    // Average with the conjugate transpose so tiny asymmetries cannot break the Jacobi rotations.
    val h = Array(n) { r -> Array(n) { c -> (input[r, c] + input[c, r].conj()) * Complex.real(0.5) } }
    val v = Array(n) { r -> Array(n) { c -> if (r == c) Complex.ONE else Complex.ZERO } }
    val scale = maxAbs(h)
    val tol = if (scale == 0.0) 0.0 else scale * 1e-13
    var sweeps = 0
    while (sweeps < 60) {
        var off = 0.0
        for (p in 0 until n) for (q in p + 1 until n) off = max(off, h[p][q].abs())
        if (off <= tol) break
        for (p in 0 until n - 1) {
            for (q in p + 1 until n) {
                val apq = h[p][q]
                if (scale == 0.0 || apq.abs() <= scale * 1e-15) continue
                val alpha = h[p][p].re
                val beta = h[q][q].re
                val mid = (alpha + beta) / 2.0
                val diff = (alpha - beta) / 2.0
                val r = hypot(diff, apq.abs())
                val lambda1 = mid + r
                val lambda2 = mid - r
                val x: Complex
                val y: Complex
                if (apq.abs() < 1e-300) {
                    if (alpha >= beta) { x = Complex.ONE; y = Complex.ZERO }
                    else { x = Complex.ZERO; y = Complex.ONE }
                } else {
                    val yy = Complex(lambda1 - alpha, 0.0)
                    val norm = hypot(apq.abs(), yy.abs())
                    x = apq / Complex.real(norm)
                    y = yy / Complex.real(norm)
                }
                val x2 = -y.conj()
                val y2 = x.conj()
                val temp = Array(n) { r -> Array(n) { c -> h[r][c] } }
                for (i in 0 until n) {
                    val hp = h[i][p]
                    val hq = h[i][q]
                    temp[i][p] = hp * x + hq * y
                    temp[i][q] = hp * x2 + hq * y2
                }
                for (j in 0 until n) {
                    val tp = temp[p][j]
                    val tq = temp[q][j]
                    h[p][j] = x.conj() * tp + y.conj() * tq
                    h[q][j] = x2.conj() * tp + y2.conj() * tq
                }
                for (i in 0 until n) {
                    if (i != p && i != q) {
                        h[i][p] = temp[i][p]
                        h[i][q] = temp[i][q]
                    }
                }
                for (i in 0 until n) {
                    val vp = v[i][p]
                    val vq = v[i][q]
                    v[i][p] = vp * x + vq * y
                    v[i][q] = vp * x2 + vq * y2
                }
                h[p][p] = Complex.real(lambda1)
                h[q][q] = Complex.real(lambda2)
                h[p][q] = Complex.ZERO
                h[q][p] = Complex.ZERO
            }
        }
        sweeps++
    }
    val order = (0 until n).sortedByDescending { h[it][it].re }
    val values = DoubleArray(n) { i -> h[order[i]][order[i]].re }
    val cols = List(n) { c ->
        val src = order[c]
        canonicalize(List(n) { r -> v[r][src] })
    }
    val cells = List(n * n) { idx -> cols[idx % n][idx / n] }
    return values to Matrix(n, n, cells)
}

private fun isHermitian(a: Matrix): Boolean {
    if (!a.isSquare) return false
    val tol = max(1e-12, maxAbs(a) * 1e-10)
    for (r in 0 until a.rows) for (c in 0 until a.rows) {
        if ((a[r, c] - a[c, r].conj()).abs() > tol) return false
    }
    return true
}

private fun isTriangular(a: Matrix): Boolean {
    if (!a.isSquare) return false
    val scale = maxAbs(a)
    val tol = if (scale == 0.0) 0.0 else scale * 1e-12
    var upper = true
    var lower = true
    for (r in 0 until a.rows) {
        for (c in 0 until a.cols) {
            if (r > c && a[r, c].abs() > tol) upper = false
            if (r < c && a[r, c].abs() > tol) lower = false
        }
    }
    return upper || lower
}

private fun canonicalize(v: List<Complex>): List<Complex> {
    val first = v.firstOrNull { it.abs() > 1e-12 } ?: return v
    val factor = first.conj() / Complex.real(first.abs())
    return v.map { it * factor }
}

private fun eigenvaluesAndVectors(a: Matrix): Pair<List<Complex>, Matrix> {
    requireSquare(a, "eigen")
    val n = a.rows
    if (isHermitian(a)) {
        val (values, v) = hermitianEigen(a)
        return values.map { Complex.real(it) } to v
    }
    val values: List<Complex> = when {
        n == 1 -> listOf(tidy(a[0, 0]))
        isTriangular(a) -> (0 until n).map { tidy(a[it, it]) }
            .sortedWith(compareByDescending<Complex> { it.re }.thenByDescending { it.im })
        else -> rootsOfPolynomial(characteristicPolynomial(a))
            .map { tidy(it) }
            .sortedWith(compareByDescending<Complex> { it.re }.thenByDescending { it.im })
    }
    return values to eigenvectorsFor(a, values)
}

private fun eigenvectorsFor(a: Matrix, values: List<Complex>): Matrix {
    val n = a.rows
    val cols = ArrayList<List<Complex>>(n)
    val scale = maxAbs(a)
    var last: Complex? = null
    var repeat = 0
    for (lambda in values) {
        if (last != null && (lambda - last).abs() <= 1e-6 * max(1.0, lambda.abs())) repeat++ else repeat = 0
        last = lambda
        val shifted = a.subtract(Matrix.identity(n).times(lambda))
        val normal = shifted.conjugateTranspose().multiply(shifted)
        val (singularSquared, v) = hermitianEigen(normal)
        val largest = singularSquared.maxOrNull() ?: 0.0
        val threshold = if (largest == 0.0) 0.0 else largest * 1e-8
        val nullspace = (0 until n).filter { singularSquared[it] <= threshold }.ifEmpty { listOf(n - 1) }
        val index = nullspace[repeat % nullspace.size]
        var vec = v.col(index)
        val norm = sqrt(vec.sumOf { it.abs2() })
        vec = if (norm > 0.0) vec.map { it / Complex.real(norm) } else vec
        cols.add(canonicalize(vec))
    }
    val cells = List(n * n) { idx -> cols[idx % n][idx / n] }
    return Matrix(n, n, cells)
}

private fun eigenvaluesOf(a: Matrix): List<Complex> = eigenvaluesAndVectors(a).first

private fun eigenvectorsOf(a: Matrix): Matrix = eigenvaluesAndVectors(a).second

private class SvdResult(val u: Matrix, val s: Matrix, val vh: Matrix, val values: List<Double>)

private fun svdRaw(a: Matrix): SvdResult {
    val m = a.rows
    val n = a.cols
    val k = minOf(m, n)
    val ata = a.conjugateTranspose().multiply(a)
    val (eig, v) = hermitianEigen(ata)
    val maxS = sqrt(max(0.0, eig.firstOrNull() ?: 0.0))
    val threshold = if (maxS == 0.0) 0.0 else maxS * 1e-11
    val singular = DoubleArray(k) { i ->
        val raw = sqrt(max(0.0, eig.getOrElse(i) { 0.0 }))
        if (raw <= threshold) 0.0 else raw
    }
    val known = arrayOfNulls<List<Complex>>(m)
    val ortho = ArrayList<List<Complex>>()
    for (i in 0 until k) {
        val s = singular[i]
        if (s <= 0.0) continue
        val av = List(m) { r ->
            var sum = Complex.ZERO
            for (c in 0 until n) sum += a[r, c] * v[c, i]
            sum / Complex.real(s)
        }
        var u = orthonormalize(av, ortho)
        val norm = sqrt(u.sumOf { it.abs2() })
        if (norm > 1e-8) {
            // Keep the phase tied to V: rotating U alone would break U·Σ·Vᴴ = A.
            u = u.map { it / Complex.real(norm) }
            known[i] = u
            ortho.add(u)
        }
    }
    var cand = 0
    val cols = ArrayList<List<Complex>>(m)
    for (slot in 0 until m) {
        val fixed = if (slot < k) known[slot] else null
        if (fixed != null) {
            cols.add(fixed)
            continue
        }
        var chosen: List<Complex>? = null
        while (cand < m) {
            val j = cand++
            val e = List(m) { r -> if (r == j) Complex.ONE else Complex.ZERO }
            val w = orthonormalize(e, ortho)
            val norm = sqrt(w.sumOf { it.abs2() })
            if (norm > 1e-8) {
                val u = canonicalize(w.map { it / Complex.real(norm) })
                ortho.add(u)
                chosen = u
                break
            }
        }
        cols.add(chosen ?: throw MatrixException("Could not complete the SVD basis"))
    }
    val uCells = List(m * m) { idx -> cols[idx % m][idx / m] }
    val u = Matrix(m, m, uCells)
    val sCells = List(m * n) { idx ->
        val r = idx / n
        val c = idx % n
        if (r == c && r < singular.size) Complex.real(singular[r]) else Complex.ZERO
    }
    return SvdResult(u, Matrix(m, n, sCells), v.conjugateTranspose(), singular.toList())
}

private fun orthonormalize(vector: List<Complex>, basis: List<List<Complex>>): List<Complex> {
    var v = vector
    repeat(2) {
        for (q in basis) {
            var dot = Complex.ZERO
            for (i in v.indices) dot += q[i].conj() * v[i]
            v = v.mapIndexed { i, x -> x - dot * q[i] }
        }
    }
    return v
}

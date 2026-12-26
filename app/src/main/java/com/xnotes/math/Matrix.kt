package com.xnotes.math

/** A problem parsing, evaluating or solving a matrix expression. */
class MatrixException(message: String) : Exception(message)

/** Immutable dense complex matrix in row-major order. Vectors keep their 1×n or n×1 shape. */
data class Matrix(val rows: Int, val cols: Int, val cells: List<Complex>) {
    init {
        if (rows <= 0 || cols <= 0) throw MatrixException("Matrix dimensions must be positive")
        if (cells.size != rows * cols) throw MatrixException("Matrix cell count does not match ${rows}×$cols")
    }

    operator fun get(r: Int, c: Int): Complex = cells[r * cols + c]

    fun row(r: Int): List<Complex> = cells.subList(r * cols, (r + 1) * cols)

    fun col(c: Int): List<Complex> = List(rows) { r -> this[r, c] }

    val isSquare: Boolean get() = rows == cols
    val isRowVector: Boolean get() = rows == 1
    val isColumnVector: Boolean get() = cols == 1
    val isVector: Boolean get() = isRowVector || isColumnVector

    fun transpose(): Matrix = Matrix(cols, rows, List(rows * cols) { i ->
        val r = i / rows
        val c = i % rows
        this[c, r]
    })

    fun conjugate(): Matrix = Matrix(rows, cols, cells.map { it.conj() })
    fun conjugateTranspose(): Matrix = transpose().conjugate()

    fun negate(): Matrix = Matrix(rows, cols, cells.map { -it })

    fun times(s: Complex): Matrix = Matrix(rows, cols, cells.map { it * s })

    fun add(other: Matrix): Matrix {
        requireSameShape(other, "add")
        return Matrix(rows, cols, List(cells.size) { cells[it] + other.cells[it] })
    }

    fun subtract(other: Matrix): Matrix {
        requireSameShape(other, "subtract")
        return Matrix(rows, cols, List(cells.size) { cells[it] - other.cells[it] })
    }

    fun multiply(other: Matrix): Matrix {
        if (cols != other.rows) {
            throw MatrixException("Cannot multiply ${rows}×$cols by ${other.rows}×${other.cols}: columns of the first must match rows of the second")
        }
        val out = ArrayList<Complex>(rows * other.cols)
        for (r in 0 until rows) {
            for (c in 0 until other.cols) {
                var sum = Complex.ZERO
                for (k in 0 until cols) sum += this[r, k] * other[k, c]
                out.add(sum)
            }
        }
        return Matrix(rows, other.cols, out)
    }

    fun hadamard(other: Matrix): Matrix {
        requireSameShape(other, "multiply element-wise")
        return Matrix(rows, cols, List(cells.size) { cells[it] * other.cells[it] })
    }

    fun identity(): Matrix = identity(rows)

    fun mapEntries(f: (Complex) -> Complex): Matrix = Matrix(rows, cols, cells.map(f))

    fun submatrix(dropRow: Int, dropCol: Int): Matrix {
        val out = ArrayList<Complex>((rows - 1).coerceAtLeast(0) * (cols - 1).coerceAtLeast(0))
        val outCols = cols - 1
        for (r in 0 until rows) {
            if (r == dropRow) continue
            for (c in 0 until cols) {
                if (c == dropCol) continue
                out.add(this[r, c])
            }
        }
        if (outCols <= 0 || rows <= 1 || cols <= 1) throw MatrixException("Cannot take a minor of a 1×1 matrix")
        return Matrix(rows - 1, outCols, out)
    }

    private fun requireSameShape(other: Matrix, op: String) {
        if (rows != other.rows || cols != other.cols) {
            throw MatrixException("Cannot $op ${rows}×$cols and ${other.rows}×${other.cols} matrices")
        }
    }

    override fun toString(): String = MatrixCalc.formatMatrix(this)

    companion object {
        fun of(rows: List<List<Complex>>): Matrix {
            if (rows.isEmpty() || rows.first().isEmpty()) throw MatrixException("A matrix needs at least one row and one column")
            val cols = rows.first().size
            if (rows.any { it.size != cols }) throw MatrixException("Every matrix row needs the same number of columns")
            return Matrix(rows.size, cols, rows.flatten())
        }

        fun ofReal(rows: List<List<Double>>): Matrix =
            of(rows.map { row -> row.map { Complex.real(it) } })

        fun zero(rows: Int, cols: Int): Matrix = Matrix(rows, cols, List(rows * cols) { Complex.ZERO })

        fun identity(n: Int): Matrix {
            if (n <= 0) throw MatrixException("Matrix size must be positive")
            return Matrix(n, n, List(n * n) { i -> if (i / n == i % n) Complex.ONE else Complex.ZERO })
        }

        fun diagonal(values: List<Complex>): Matrix {
            if (values.isEmpty()) throw MatrixException("A diagonal matrix needs at least one entry")
            val n = values.size
            return Matrix(n, n, List(n * n) { i -> if (i / n == i % n) values[i / n] else Complex.ZERO })
        }
    }
}

/** A value produced by the matrix-expression line. */
sealed interface MatrixEvalValue

/** A scalar/complex result. */
data class MatrixScalar(val value: Complex) : MatrixEvalValue

/** A matrix, including a 1×n row vector or n×1 column vector with its orientation intact. */
data class MatrixObject(val matrix: Matrix) : MatrixEvalValue

/** One labelled part of a multi-matrix result such as SVD, LU, QR or eigenvectors. */
data class MatrixPart(val label: String, val value: MatrixEvalValue)

/** A multi-part result; it cannot be used directly in arithmetic, but its parts can be read individually. */
data class MatrixBundle(val title: String, val parts: List<MatrixPart>) : MatrixEvalValue

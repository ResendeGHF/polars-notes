package com.xnotes.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrixCalculatorTest {

    private fun r(vararg rows: List<Number>): Matrix =
        Matrix.of(rows.map { row -> row.map { Complex.real(it.toDouble()) } })

    private fun c(vararg rows: List<Complex>): Matrix = Matrix.of(rows.toList())

    private fun near(a: Complex, b: Complex, eps: Double = 1e-7): Boolean =
        kotlin.math.abs(a.re - b.re) <= eps && kotlin.math.abs(a.im - b.im) <= eps

    private fun assertMatrix(expected: Matrix, actual: Matrix, eps: Double = 1e-7) {
        assertEquals("rows", expected.rows, actual.rows)
        assertEquals("cols", expected.cols, actual.cols)
        for (i in expected.cells.indices) {
            assertTrue(
                "cell $i: expected ${expected.cells[i]} got ${actual.cells[i]}",
                near(expected.cells[i], actual.cells[i], eps),
            )
        }
    }

    private fun evalMatrix(expression: String, matrices: Map<String, Matrix>): Matrix {
        val value = MatrixCalc.evaluate(expression, matrices)
        assertTrue("expected a matrix result, got $value", value is MatrixObject)
        return (value as MatrixObject).matrix
    }

    private fun evalScalar(expression: String, matrices: Map<String, Matrix> = emptyMap()): Complex {
        val value = MatrixCalc.evaluate(expression, matrices)
        assertTrue("expected a scalar result, got $value", value is MatrixScalar)
        return (value as MatrixScalar).value
    }

    private val A = r(listOf(1, 2), listOf(3, 4))
    private val B = r(listOf(2, 0), listOf(-1, 5))
    private val C = r(listOf(0, 1), listOf(1, 0))
    private val D = r(listOf(1, 1), listOf(0, 1))
    private val E = r(listOf(2, 0), listOf(0, 1))

    @Test fun cellsParseNumbersFractionsPercentComplexAndExpressions() {
        assertEquals(Complex.ZERO, MatrixCalc.parseCell(""))
        assertEquals(0.5, MatrixCalc.parseCell("1/2").re, 1e-12)
        assertEquals(1.5, MatrixCalc.parseCell("1 1/2").re, 1e-12)
        assertEquals(0.5, MatrixCalc.parseCell("50%").re, 1e-12)
        assertEquals(1.5, MatrixCalc.parseCell("1,5").re, 1e-12)
        assertTrue(near(MatrixCalc.parseCell("sqrt(2)"), Complex.real(kotlin.math.sqrt(2.0))))
        assertTrue(near(MatrixCalc.parseCell("2i"), Complex(0.0, 2.0)))
        val grid = MatrixCalc.parseGrid(listOf(listOf("1", "2"), listOf("3", "")), label = "A")
        assertEquals(2, grid.rows)
        assertEquals(2, grid.cols)
        assertEquals(Complex.ZERO, grid[1, 1])
    }

    @Test fun expressionExampleWithFiveMatricesEvaluates() {
        val mats = mapOf("A" to A, "B" to B, "C" to C, "D" to D, "E" to E)
        // A^3 + B - C * (D + E^9); E = diag(2,1), so E^9 = diag(512,1).
        val a3 = A.multiply(A).multiply(A)
        val e9 = Matrix.diagonal(listOf(Complex.real(512.0), Complex.real(1.0)))
        val expected = a3.add(B).subtract(C.multiply(D.add(e9)))
        assertMatrix(expected, evalMatrix("A^3 + B - C * (D + E^9)", mats))
    }

    @Test fun arbitraryManyMatricesAndRenameableNamesWork() {
        val mats = mapOf(
            "A" to A, "B" to B, "C" to C, "D" to D, "E" to E,
            "F" to r(listOf(1)), "G" to r(listOf(2)), "Growth" to r(listOf(1, 2), listOf(3, 4)),
            "tax_2026" to r(listOf(0, 1), listOf(-1, 0)),
        )
        assertMatrix(A.add(B), evalMatrix("A+B", mats))
        assertMatrix(r(listOf(3.0)), evalMatrix("F+G", mats))
        // Exercise arbitrary, renamed identifiers in real expressions.
        assertMatrix(A.add(A), evalMatrix("Growth + Growth", mats))
        assertMatrix(Matrix.identity(2).negate(), evalMatrix("tax_2026^2", mats))
    }

    @Test fun rowAndColumnVectorOrientationIsPreserved() {
        val mats = mapOf(
            "row" to r(listOf(1, 2)),
            "col" to r(listOf(3), listOf(4)),
            "outer" to r(listOf(1), listOf(2)),
            "inner" to r(listOf(3, 4)),
        )
        val inner = evalMatrix("row * col", mats)
        assertEquals(1, inner.rows)
        assertEquals(1, inner.cols)
        assertEquals(11.0, inner[0, 0].re, 1e-12)
        val outer = evalMatrix("outer * inner", mats)
        assertEquals(2, outer.rows)
        assertEquals(2, outer.cols)
        assertEquals(3.0, outer[0, 0].re, 1e-12)
        assertEquals(8.0, outer[1, 1].re, 1e-12)
        val transposed = evalMatrix("transpose(col)", mats)
        assertEquals(1, transposed.rows)
        assertEquals(2, transposed.cols)
        assertEquals(11.0, evalScalar("dot(row, transpose(col))", mats).re, 1e-12)
        val bad = runCatching { MatrixCalc.evaluate("col * row", mats) }
        // col*row is valid (outer product); row*row is not (1×2 times 1×2).
        assertTrue(bad.isSuccess)
        assertTrue(runCatching { MatrixCalc.evaluate("row * row", mats) }.isFailure)
        assertTrue(runCatching { MatrixCalc.evaluate("col * col", mats) }.isFailure)
    }

    @Test fun determinantInverseTransposeRankTraceAndAdjugate() {
        val mats = mapOf("A" to A)
        assertEquals(-2.0, evalScalar("det(A)", mats).re, 1e-10)
        assertEquals(-2.0, evalScalar("determinant(A)", mats).re, 1e-10)
        assertMatrix(r(listOf(-2.0, 1.0), listOf(1.5, -0.5)), evalMatrix("inv(A)", mats), 1e-9)
        assertMatrix(A.transpose(), evalMatrix("transpose(A)", mats))
        assertEquals(2.0, evalScalar("rank(A)", mats).re, 1e-10)
        assertEquals(1.0, evalScalar("rank(R)", mats + ("R" to r(listOf(1, 2), listOf(2, 4)))).re, 1e-10)
        assertEquals(5.0, evalScalar("trace(A)", mats).re, 1e-10)
        assertMatrix(A, evalMatrix("A^0 * A", mats), 1e-10)
        val adj = evalMatrix("adjugate(A)", mats)
        assertMatrix(Matrix.identity(2), A.multiply(adj).times(Complex.real(-0.5)), 1e-9)
        assertTrue(runCatching { MatrixCalc.evaluate("inv([1,2;2,4])", mats) }.isFailure)
        assertTrue(runCatching { MatrixCalc.evaluate("det(row)", mapOf("row" to r(listOf(1, 2)))) }.isFailure)
    }

    @Test fun rankOfRankDeficientAndRowReduction() {
        val m = r(listOf(1, 2, 3), listOf(2, 4, 6), listOf(0, 1, 1))
        val mats = mapOf("M" to m)
        assertEquals(2.0, evalScalar("rank(M)", mats).re, 1e-10)
        assertMatrix(
            r(listOf(1.0, 0.0, 1.0), listOf(0.0, 1.0, 1.0), listOf(0.0, 0.0, 0.0)),
            evalMatrix("rref(M)", mats),
            1e-9,
        )
        val ref = evalMatrix("ref(M)", mats)
        // Row echelon has pivots 1 and zeros below them.
        assertEquals(1.0, ref[0, 0].re, 1e-9)
        assertEquals(0.0, ref[1, 0].re, 1e-9)
        assertEquals(0.0, ref[2, 0].re, 1e-9)
        assertEquals(1.0, ref[1, 1].re, 1e-9)
        assertEquals(0.0, ref[2, 1].re, 1e-9)
    }

    @Test fun minorCofactorMatricesMatchAdjugate() {
        val m = r(listOf(1, 2, 3), listOf(0, 4, 5), listOf(1, 0, 6))
        val mats = mapOf("M" to m)
        val minors = evalMatrix("minors(M)", mats)
        val cof = evalMatrix("cofactor(M)", mats)
        assertEquals(24.0, minors[0, 0].re, 1e-9) // det [[4,5],[0,6]]
        assertEquals(-5.0, minors[0, 1].re, 1e-9)
        assertEquals(24.0, cof[0, 0].re, 1e-9)
        assertEquals(5.0, cof[0, 1].re, 1e-9)
        assertEquals(-5.0, evalScalar("minor(M,1,2)", mats).re, 1e-9)
        assertEquals(5.0, evalScalar("cofactor(M,1,2)", mats).re, 1e-9)
        val adj = evalMatrix("adj(M)", mats)
        assertMatrix(cof.transpose(), adj)
    }

    @Test fun characteristicPolynomialAndEigenDecomposition() {
        val sym = r(listOf(2, 1), listOf(1, 2))
        val mats = mapOf("S" to sym)
        val poly = evalMatrix("charpoly(S)", mats)
        assertEquals(1, poly.rows)
        assertEquals(3, poly.cols)
        assertEquals(1.0, poly[0, 0].re, 1e-9)
        assertEquals(-4.0, poly[0, 1].re, 1e-9)
        assertEquals(3.0, poly[0, 2].re, 1e-9)

        val vals = evalMatrix("eigenvalues(S)", mats)
        assertEquals(2, vals.rows)
        assertEquals(1, vals.cols)
        assertEquals(3.0, vals[0, 0].re, 1e-8)
        assertEquals(1.0, vals[1, 0].re, 1e-8)
        val vecs = evalMatrix("eigenvectors(S)", mats)
        assertEquals(2, vecs.rows)
        assertEquals(2, vecs.cols)
        for (i in 0 until 2) {
            val v = vecs.col(i)
            val av = sym.multiply(Matrix(2, 1, v))
            val expected = Matrix(2, 1, v.map { it * vals[i, 0] })
            assertMatrix(expected, av, 1e-7)
        }
        val combined = MatrixCalc.evaluate("eigenvalues(A + B - C * D)", mapOf("A" to A, "B" to B, "C" to C, "D" to D))
        assertTrue(combined is MatrixObject)
        assertEquals(2, (combined as MatrixObject).matrix.rows)

        // Non-symmetric 3×3 companion matrix with eigenvalues 1, 2, 3.
        val companion = r(listOf(0, 1, 0), listOf(0, 0, 1), listOf(6, -11, 6))
        val cmats = mapOf("C" to companion)
        val cvals = evalMatrix("eigenvalues(C)", cmats)
        val got = (0 until 3).map { cvals[it, 0].re }.sorted()
        assertEquals(listOf(1.0, 2.0, 3.0), got.map { Math.round(it * 1e6) / 1e6 })
        val cvecs = evalMatrix("eigenvectors(C)", cmats)
        for (i in 0 until 3) {
            val v = cvecs.col(i)
            val av = companion.multiply(Matrix(3, 1, v))
            val expected = Matrix(3, 1, v.map { it * cvals[i, 0] })
            assertMatrix(expected, av, 1e-6)
        }

        // A^-1 parses through the unary-minus exponent and matches the inverse.
        assertMatrix(evalMatrix("inv(S)", mats), evalMatrix("S^-1", mats), 1e-9)

        // Complex rotation eigenvalues ±i.
        val rot = r(listOf(0, -1), listOf(1, 0))
        val rv = evalMatrix("eigenvalues(rot)", mapOf("rot" to rot))
        val values = listOf(rv[0, 0], rv[1, 0]).sortedBy { it.im }
        assertTrue(near(values[0], Complex(0.0, -1.0), 1e-7))
        assertTrue(near(values[1], Complex(0.0, 1.0), 1e-7))
        val rvec = evalMatrix("eigenvectors(rot)", mapOf("rot" to rot))
        for (i in 0 until 2) {
            val v = rvec.col(i)
            val av = rot.multiply(Matrix(2, 1, v))
            val expected = Matrix(2, 1, v.map { it * rv[i, 0] })
            assertMatrix(expected, av, 1e-7)
        }
    }

    @Test fun luDecompositionReconstructsPEqualsLU() {
        val m = r(listOf(0, 2, 1), listOf(1, -1, 3), listOf(2, 1, 1))
        val res = MatrixCalc.evaluate("lu(M)", mapOf("M" to m))
        assertTrue(res is MatrixBundle)
        val bundle = res as MatrixBundle
        assertEquals("LU decomposition", bundle.title)
        val p = (bundle.parts.first { it.label == "P" }.value as MatrixObject).matrix
        val l = (bundle.parts.first { it.label == "L" }.value as MatrixObject).matrix
        val u = (bundle.parts.first { it.label == "U" }.value as MatrixObject).matrix
        assertMatrix(p.multiply(m), l.multiply(u), 1e-8)
        for (i in 0 until 3) {
            assertEquals(1.0, l[i, i].re, 1e-9)
            for (j in i + 1 until 3) assertEquals(0.0, l[i, j].re, 1e-9)
            for (j in 0 until i) assertEquals(0.0, u[i, j].re, 1e-9)
        }
    }

    @Test fun choleskyQrAndSolveWork() {
        val spd = r(listOf(4, 2), listOf(2, 3))
        val l = evalMatrix("cholesky(spd)", mapOf("spd" to spd))
        assertMatrix(spd, l.multiply(l.conjugateTranspose()), 1e-8)
        assertTrue(runCatching { MatrixCalc.evaluate("cholesky(singular)", mapOf("singular" to r(listOf(1, 2), listOf(2, 4)))) }.isFailure)

        val qrstuff = r(listOf(1, 1, 0), listOf(1, 0, 1), listOf(0, 1, 1))
        val qr = MatrixCalc.evaluate("qr(Q0)", mapOf("Q0" to qrstuff)) as MatrixBundle
        val q = (qr.parts.first { it.label == "Q" }.value as MatrixObject).matrix
        val rr = (qr.parts.first { it.label == "R" }.value as MatrixObject).matrix
        assertMatrix(qrstuff, q.multiply(rr), 1e-8)
        assertMatrix(Matrix.identity(3), q.conjugateTranspose().multiply(q), 1e-8)

        val x = evalMatrix("solve(A, b)", mapOf("A" to A, "b" to r(listOf(5), listOf(6))))
        assertMatrix(r(listOf(-4), listOf(4.5)), x, 1e-9)

        val tall = r(listOf(1, 0), listOf(0, 1), listOf(1, 1))
        val tallMats = mapOf("T" to tall, "rhs" to r(listOf(1), listOf(2), listOf(3)))
        val least = evalMatrix("solve(T, rhs)", tallMats)
        assertMatrix(r(listOf(1), listOf(2)), least, 1e-8)
        val plus = evalMatrix("pinv(T)", tallMats)
        assertEquals(2, plus.rows)
        assertEquals(3, plus.cols)
        assertMatrix(tall, tall.multiply(plus).multiply(tall), 1e-8)
        assertMatrix(plus, plus.multiply(tall).multiply(plus), 1e-8)
        assertTrue(runCatching { MatrixCalc.evaluate("solve(A, bad)", mapOf("A" to A, "bad" to r(listOf(5, 6)))) }.isFailure)
    }

    @Test fun svdReconstructsRectangularComplexMatrices() {
        val m = c(
            listOf(Complex(1.0, 1.0), Complex(2.0, -1.0), Complex(0.0, 0.5)),
            listOf(Complex(3.0, 0.0), Complex(-1.0, 2.0), Complex(1.0, 0.0)),
        )
        val res = MatrixCalc.evaluate("SVD(M)", mapOf("M" to m))
        assertTrue(res is MatrixBundle)
        val bundle = res as MatrixBundle
        val u = (bundle.parts.first { it.label == "U" }.value as MatrixObject).matrix
        val s = (bundle.parts.first { it.label == "Σ" }.value as MatrixObject).matrix
        val vh = (bundle.parts.first { it.label == "Vᴴ" }.value as MatrixObject).matrix
        assertEquals(2, u.rows); assertEquals(2, u.cols)
        assertEquals(2, s.rows); assertEquals(3, s.cols)
        assertEquals(3, vh.rows); assertEquals(3, vh.cols)
        assertMatrix(m, u.multiply(s).multiply(vh), 1e-7)
        assertMatrix(Matrix.identity(2), u.conjugateTranspose().multiply(u), 1e-7)
        assertMatrix(Matrix.identity(3), vh.conjugateTranspose().multiply(vh), 1e-7)
        val vals = evalMatrix("singularValues(M)", mapOf("M" to m))
        assertEquals(2, vals.rows)
        assertEquals(1, vals.cols)
        assertEquals(s[0, 0].re, vals[0, 0].re, 1e-8)
        assertEquals(s[1, 1].re, vals[1, 0].re, 1e-8)
    }

    @Test fun svdAliasesAndTwoArgumentFormAreAccepted() {
        val m = r(listOf(3, 1), listOf(1, 3))
        val alias = MatrixCalc.evaluate("SDV(M)", mapOf("M" to m))
        assertTrue(alias is MatrixBundle)
        assertEquals(3, (alias as MatrixBundle).parts.size)
        val pair = MatrixCalc.evaluate("SVD(M, M + M)", mapOf("M" to m))
        assertTrue(pair is MatrixBundle)
        assertEquals(6, (pair as MatrixBundle).parts.size)
        val reconstruct = evalMatrix("svdU(M) * svdS(M) * svdVh(M)", mapOf("M" to m))
        assertMatrix(m, reconstruct, 1e-7)
    }

    @Test fun matrixExponentialTaylorSeriesOrder() {
        val nil = r(listOf(0, 1), listOf(0, 0))
        val mats = mapOf("N" to nil)
        assertMatrix(Matrix.identity(2), evalMatrix("exp(N, 0)", mats))
        assertMatrix(r(listOf(1, 1), listOf(0, 1)), evalMatrix("exp(N, 1)", mats), 1e-12)
        assertMatrix(r(listOf(1, 1), listOf(0, 1)), evalMatrix("exp(N, 5)", mats), 1e-12)
        val diag = r(listOf(1, 0), listOf(0, 2))
        val result = evalMatrix("exp(D, 18)", mapOf("D" to diag))
        assertEquals(kotlin.math.E, result[0, 0].re, 1e-8)
        assertEquals(kotlin.math.exp(2.0), result[1, 1].re, 1e-7)
        assertEquals(0.0, result[0, 1].re, 1e-12)
    }

    @Test fun creationAndPermutationHelpersWork() {
        val mats = mapOf("M" to r(listOf(1, 2), listOf(3, 4)), "v" to r(listOf(2, 3)), "W" to r(listOf(5, 6, 7), listOf(8, 9, 10)))
        assertMatrix(Matrix.identity(3), evalMatrix("identity(3)", mats))
        assertMatrix(r(listOf(0, 0), listOf(0, 0)), evalMatrix("zeros(2)", mats))
        assertMatrix(r(listOf(1, 1), listOf(1, 1)), evalMatrix("ones(2, 2)", mats))
        assertMatrix(r(listOf(2, 0), listOf(0, 3)), evalMatrix("diag(v)", mats))
        assertMatrix(r(listOf(3, 4), listOf(1, 2)), evalMatrix("swapRows(M, 1, 2)", mats))
        assertMatrix(r(listOf(2, 1), listOf(4, 3)), evalMatrix("swapCols(M, 1, 2)", mats))
        assertMatrix(r(listOf(1, 2), listOf(3, 4)), evalMatrix("M + 0*M", mats))
        assertMatrix(r(listOf(1, 2), listOf(3, 4)), evalMatrix("M * identity(2)", mats))
        assertTrue(runCatching { MatrixCalc.evaluate("W * M", mats) }.isFailure)
    }

    @Test fun reservedNamesLeaveOrdinaryMatrixLettersAvailable() {
        assertFalse(MatrixCalc.isReservedName("A"))
        assertFalse(MatrixCalc.isReservedName("C"))
        assertFalse(MatrixCalc.isReservedName("E"))
        assertFalse(MatrixCalc.isReservedName("I"))
        assertTrue(MatrixCalc.isReservedName("sin"))
        assertTrue(MatrixCalc.isReservedName("SVD"))
        assertTrue(MatrixCalc.isReservedName("e"))
        assertTrue(MatrixCalc.isReservedName("i"))
        assertTrue(MatrixCalc.isReservedName("pi"))
    }

    @Test fun invalidExpressionsGiveClearFailures() {
        val mats = mapOf("A" to A, "B" to B, "bad" to r(listOf(1, 2, 3)))
        assertTrue(runCatching { MatrixCalc.evaluate("A + B + Unknown", mats) }.isFailure)
        assertTrue(runCatching { MatrixCalc.evaluate("A + 1", mats) }.isFailure)
        assertTrue(runCatching { MatrixCalc.evaluate("A * bad", mats) }.isFailure)
        assertTrue(runCatching { MatrixCalc.evaluate("A^1.5", mats) }.isFailure)
        assertTrue(runCatching { MatrixCalc.evaluate("det(A", mats) }.isFailure)
        assertTrue(runCatching { MatrixCalc.evaluate("  ", mats) }.isFailure)
        assertTrue(runCatching { MatrixCalc.evaluate("A + extra", mats + ("extra" to Matrix.zero(1, 1))) }.isFailure)
    }
}

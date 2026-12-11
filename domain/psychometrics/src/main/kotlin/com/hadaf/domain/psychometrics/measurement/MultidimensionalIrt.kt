package com.hadaf.domain.psychometrics.measurement

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Two abilities, one item at a time.
 *
 * The composite index assumes the fluid and language measures are separate constructs; a
 * multidimensional IRT model is how that claim can be tested rather than asserted. Each item loads on
 * the two dimensions with a stated slope, so an item that discriminates on both stops being evidence
 * for either, and a person's two estimates become correlated rather than independent — which is
 * exactly the fact a "two-index profile" must not hide.
 *
 * The model: `P = 1 / (1 + exp(-(a1*θ1 + a2*θ2 + d)))`, with the intercept `d` rather than a scalar
 * difficulty because a two-dimensional item has no single difficulty.
 *
 * Sources
 * - Reckase, M. D. (2009). *Multidimensional Item Response Theory*. Springer.
 * - Ackerman, T. A. (1994). Using multidimensional item response theory to understand what items and
 *   tests are measuring. *Applied Measurement in Education*, 7(4), 255–278.
 */
object MultidimensionalIrt {

    data class Item2D(
        val id: String,
        val a1: Double,
        val a2: Double,
        val d: Double
    ) {
        /** The multidimensional discrimination: the length of the slope vector. */
        val mdic: Double get() = sqrt(a1 * a1 + a2 * a2)

        /** The angle of the slope vector, in degrees — which construct the item is aimed at. */
        val direction: Double get() = Math.toDegrees(kotlin.math.atan2(a2, a1))
    }

    data class Ability2D(val theta1: Double, val theta2: Double, val rho: Double)

    fun probability(item: Item2D, theta1: Double, theta2: Double): Double {
        val z = item.a1 * theta1 + item.a2 * theta2 + item.d
        return 1.0 / (1.0 + exp(-z))
    }

    /**
     * The information matrix at a point. Its determinant is the test's local information in two
     * dimensions; the diagonal alone would overstate precision when the two constructs correlate.
     */
    fun informationMatrix(item: Item2D, theta1: Double, theta2: Double): Array<DoubleArray> {
        val p = probability(item, theta1, theta2)
        val w = p * (1.0 - p)
        return arrayOf(
            doubleArrayOf(item.a1 * item.a1 * w, item.a1 * item.a2 * w),
            doubleArrayOf(item.a1 * item.a2 * w, item.a2 * item.a2 * w)
        )
    }

    fun determinant(matrix: Array<DoubleArray>): Double =
        matrix[0][0] * matrix[1][1] - matrix[0][1] * matrix[1][0]

    /** Total information across items, summed as matrices. */
    fun testInformation(items: List<Item2D>, theta1: Double, theta2: Double): Array<DoubleArray> {
        val total = Array(2) { DoubleArray(2) }
        items.forEach { item ->
            val information = informationMatrix(item, theta1, theta2)
            for (i in 0..1) for (j in 0..1) total[i][j] += information[i][j]
        }
        return total
    }

    /**
     * Estimates both abilities by a coarse grid search over a plausible range, returning the best
     * point and the implied standard errors from the information matrix at that point.
     */
    fun estimate(
        responses: List<IrtResponse>,
        items: List<Item2D>,
        range: ClosedFloatingPointRange<Double> = -3.0..3.0,
        step: Double = 0.25
    ): Ability2D {
        val byId = items.associateBy { it.id }
        val usable = responses.filter { byId.containsKey(it.itemId) }
        if (usable.isEmpty()) return Ability2D(0.0, 0.0, 0.0)

        var bestLogPosterior = Double.NEGATIVE_INFINITY
        var best1 = 0.0
        var best2 = 0.0
        val priorSd = 1.25
        var index = range.start - step
        while (true) {
            index += step
            if (index > range.endInclusive) break
            var j = range.start - step
            while (true) {
                j += step
                if (j > range.endInclusive) break
                var total = 0.0
                for (response in usable) {
                    val item = byId.getValue(response.itemId)
                    val p = probability(item, index, j).coerceIn(1e-6, 1.0 - 1e-6)
                    total += ln(if (response.correct) p else 1.0 - p)
                }
                // Zero-centred prior, so a sparse log cannot claim a corner of the grid.
                total += -0.5 * (index * index + j * j) / (priorSd * priorSd)
                if (total > bestLogPosterior) {
                    bestLogPosterior = total
                    best1 = index
                    best2 = j
                }
            }
        }

        val information = testInformation(usable.map { byId.getValue(it.itemId) }, best1, best2)
        val determinant = determinant(information).coerceAtLeast(1e-9)
        val se1 = sqrt(information[1][1] / determinant)
        val se2 = sqrt(information[0][0] / determinant)
        val rho = information[0][1] / sqrt(information[0][0] * information[1][1]).coerceAtLeast(1e-12)
        // The estimate's own standard error is reflected in rho: a flat posterior means no profile.
        val shrink = (se1 * se2).coerceAtLeast(0.25)
        return Ability2D(best1, best2, (rho / shrink).coerceIn(-0.99, 0.99))
    }

    /**
     * Whether a two-index profile is interpretable at all. A difference smaller than the joint
     * standard error is not a profile, it is one ability measured twice.
     */
    fun profileIsInterpretable(first: Double, second: Double, se: Double): Boolean =
        abs(first - second) > 1.96 * se

    /** Which dimension an item leans on, in words the catalogue can print. */
    fun itemLabel(item: Item2D): Pair<String, String> {
        if (item.mdic < 0.5) {
            return "آیتم کم‌تمایز؛ در هیچ‌کدام از دو شاخص وزن جدی نمی‌گیرد." to
                "Low-discrimination item: it carries weight in neither index."
        }
        // Compare the two slope magnitudes rather than the angle: the angle is unstable when the
        // fixed intercept `d` is large, the ratio is not.
        val ratio = if (abs(item.a2) <= 1e-9) Double.POSITIVE_INFINITY else abs(item.a1) / abs(item.a2)
        return when {
            ratio >= 2.0 -> "بار عمده روی شاخص سیال." to "Loads mainly on the fluid index."
            ratio <= 0.5 -> "بار عمده روی شاخص زبان." to "Loads mainly on the language index."
            else -> "بار دوگانه: شاهد مشترک، نه شاهد مستقل." to "Cross-loading: shared evidence, not independent."
        }
    }
}

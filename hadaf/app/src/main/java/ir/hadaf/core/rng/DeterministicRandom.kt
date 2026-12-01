package ir.hadaf.core.rng

/**
 * A deterministic pseudo-random generator for stimulus order.
 *
 * HADAF stores the seed of every session in `ExerciseSession.seed`. Two people who run the same
 * exercise with the same seed see the same trial order. That property is what makes a session
 * reproducible during a bug report, and what makes the unit tests stable.
 *
 * The generator is SplitMix64. It is not cryptographic, and it must not be used for keys or
 * tokens. Those come from `SecureRandom` in the data layer.
 */
class DeterministicRandom(seed: Long) {

    private var state: Long = seed

    /** Returns the next 64 random bits. */
    fun nextLong(): Long {
        state += GOLDEN_GAMMA
        var z = state
        z = (z xor (z ushr 30)) * MIX_1
        z = (z xor (z ushr 27)) * MIX_2
        return z xor (z ushr 31)
    }

    /** Returns a value in [0, bound). [bound] must be positive. */
    fun nextInt(bound: Int): Int {
        require(bound > 0) { "bound must be positive, was $bound" }
        // Rejection sampling avoids the modulo bias of `nextLong() % bound`.
        val limit = Long.MAX_VALUE - (Long.MAX_VALUE % bound)
        while (true) {
            val value = nextLong() ushr 1
            if (value < limit) return (value % bound).toInt()
        }
    }

    /** Returns a value in [fromInclusive, toExclusive). */
    fun nextInt(fromInclusive: Int, toExclusive: Int): Int {
        require(toExclusive > fromInclusive) {
            "empty range: [$fromInclusive, $toExclusive)"
        }
        return fromInclusive + nextInt(toExclusive - fromInclusive)
    }

    /** Returns a value in [0.0, 1.0). */
    fun nextDouble(): Double = (nextLong() ushr 11) * DOUBLE_UNIT

    /** Returns true with the given probability. [probability] must be in [0, 1]. */
    fun nextBoolean(probability: Double = 0.5): Boolean {
        require(probability in 0.0..1.0) { "probability must be in [0, 1], was $probability" }
        return nextDouble() < probability
    }

    /** Returns a shuffled copy of [items]. The input list is not modified. */
    fun <T> shuffled(items: List<T>): List<T> {
        val copy = items.toMutableList()
        for (index in copy.lastIndex downTo 1) {
            val swapWith = nextInt(index + 1)
            val kept = copy[index]
            copy[index] = copy[swapWith]
            copy[swapWith] = kept
        }
        return copy
    }

    /** Returns [count] distinct items, in shuffled order. */
    fun <T> sample(items: List<T>, count: Int): List<T> {
        require(count in 0..items.size) {
            "cannot sample $count items from a list of ${items.size}"
        }
        return shuffled(items).subList(0, count).toList()
    }

    /** Returns one item, or null for an empty list. */
    fun <T> pick(items: List<T>): T? = if (items.isEmpty()) null else items[nextInt(items.size)]

    /** Returns one item from a weighted list. Weights must be non-negative and not all zero. */
    fun <T> pickWeighted(items: List<T>, weights: List<Double>): T? {
        require(items.size == weights.size) { "items and weights must have the same size" }
        require(weights.all { it >= 0.0 }) { "weights must not be negative" }
        val total = weights.sum()
        require(total > 0.0) { "at least one weight must be positive" }
        var threshold = nextDouble() * total
        for (index in items.indices) {
            threshold -= weights[index]
            if (threshold < 0.0) return items[index]
        }
        return items.lastOrNull()
    }

    private companion object {
        const val GOLDEN_GAMMA: Long = -0x61c8864680b583ebL
        const val MIX_1: Long = -0x40a7b892e31b1a47L
        const val MIX_2: Long = -0x6b2fb644ecceee15L
        const val DOUBLE_UNIT: Double = 1.0 / (1L shl 53)
    }
}

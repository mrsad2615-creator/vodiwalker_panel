package ir.hadaf.core

import com.google.common.truth.Truth.assertThat
import ir.hadaf.core.rng.DeterministicRandom
import org.junit.Test

/** The stimulus order must be reproducible from the stored seed. */
class DeterministicRandomTest {

    @Test
    fun `the same seed produces the same sequence`() {
        val first = DeterministicRandom(42L)
        val second = DeterministicRandom(42L)
        repeat(50) {
            assertThat(first.nextLong()).isEqualTo(second.nextLong())
        }
    }

    @Test
    fun `different seeds diverge`() {
        val first = DeterministicRandom(1L)
        val second = DeterministicRandom(2L)
        val left = List(16) { first.nextLong() }
        val right = List(16) { second.nextLong() }
        assertThat(left).isNotEqualTo(right)
    }

    @Test
    fun `nextInt stays inside the bound`() {
        val random = DeterministicRandom(7L)
        repeat(1_000) {
            val value = random.nextInt(10)
            assertThat(value).isAtLeast(0)
            assertThat(value).isLessThan(10)
        }
    }

    @Test
    fun `shuffle keeps every element exactly once`() {
        val random = DeterministicRandom(11L)
        val source = (1..20).toList()
        val shuffled = random.shuffled(source)
        assertThat(shuffled).containsExactlyElementsIn(source)
        assertThat(shuffled).isNotEqualTo(source)
    }

    @Test
    fun `sample returns distinct items`() {
        val random = DeterministicRandom(13L)
        val sample = random.sample((1..10).toList(), 4)
        assertThat(sample).hasSize(4)
        assertThat(sample.toSet()).hasSize(4)
    }

    @Test
    fun `nextDouble is inside the unit interval`() {
        val random = DeterministicRandom(17L)
        repeat(500) {
            val value = random.nextDouble()
            assertThat(value).isAtLeast(0.0)
            assertThat(value).isLessThan(1.0)
        }
    }
}

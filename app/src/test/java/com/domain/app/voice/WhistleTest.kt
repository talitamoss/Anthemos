package com.domain.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class WhistleTest {
    private val rate = 16_000

    /** A whistle: each (hz, seconds) note in turn, as one sound. */
    private fun whistle(vararg notes: Pair<Double, Double>): ShortArray {
        val out = ArrayList<Short>()
        var phase = 0.0
        for ((hz, seconds) in notes) repeat((seconds * rate).toInt()) {
            phase += 2 * PI * hz / rate
            out += (6_000 * sin(phase)).toInt().toShort()
        }
        return out.toShortArray()
    }

    private fun hear(samples: ShortArray): List<Tune> {
        val hearer = WhistleHearer(rate)
        return hearer.take(samples, samples.size) + listOfNotNull(hearer.end())
    }

    private fun tune(vararg notes: Pair<Double, Double>) = hear(whistle(*notes)).single()

    // Low then high, the tune taught.
    private fun lowHigh(low: Double = 1_000.0, high: Double = 1_500.0, each: Double = 0.4) =
        tune(low to each, high to each)

    @Test
    fun `a clear note is heard as a whistle, and noise is not`() {
        assertEquals(1, hear(whistle(1_200.0 to 0.5)).size)
        val random = Random(1)
        val noise = ShortArray(rate) { random.nextInt(-6_000, 6_000).toShort() }
        assertTrue(hear(noise).isEmpty())
        // Too short to be a whistle.
        assertTrue(hear(whistle(1_200.0 to 0.1)).isEmpty())
    }

    @Test
    fun `a whistle that stops and starts again is two`() {
        val gap = ShortArray(rate / 2)
        assertEquals(2, hear(whistle(1_200.0 to 0.4) + gap + whistle(1_200.0 to 0.4)).size)
    }

    @Test
    fun `your whistle is heard again, a little higher or slower`() {
        val yours = YourWhistle.learn(listOf(lowHigh(), lowHigh(1_020.0, 1_520.0), lowHigh(990.0, 1_480.0, 0.45)))
        assertNotNull(yours)
        yours!!
        assertTrue(yours.matches(lowHigh()))
        // The same tune a few notes higher, and a little slower.
        assertTrue(yours.matches(lowHigh(1_300.0, 1_950.0, 0.5)))
    }

    @Test
    fun `another tune is not yours`() {
        val yours = YourWhistle.learn(listOf(lowHigh(), lowHigh(), lowHigh()))!!
        // High then low.
        assertFalse(yours.matches(tune(1_500.0 to 0.4, 1_000.0 to 0.4)))
        // One steady note.
        assertFalse(yours.matches(tune(1_200.0 to 0.8)))
        // Much longer.
        assertFalse(yours.matches(lowHigh(each = 2.0)))
    }

    @Test
    fun `three takes too unlike each other aren't learned`() {
        assertNull(YourWhistle.learn(listOf(lowHigh(), tune(1_500.0 to 0.4, 1_000.0 to 0.4), lowHigh())))
    }
}

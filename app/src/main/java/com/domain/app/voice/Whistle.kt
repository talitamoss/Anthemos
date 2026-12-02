// app/src/main/java/com/domain/app/voice/Whistle.kt
package com.domain.app.voice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Your whistle (docs/anthemos.md, "Whistle to wake"; Tal, 2026-12-02:
 * "activate anthemos with a whistle instead of 'hey polly'", their own
 * whistle). A whistle is one clear note at a time, so it's heard without
 * the speech model: each short frame's strongest pitch, kept only when
 * nearly all the sound is at that pitch. A whistle is the run of such
 * frames, as its tune: how the pitch moves, in notes (semitones), not
 * where it starts, so whistling it a little higher or lower still counts.
 */
class WhistleHearer(private val rate: Int) {

    private val frame = ShortArray(FRAME)
    private var filled = 0
    private val pitches = ArrayList<Double>()
    private var gap = 0
    private var frames = 0

    /** Takes sound as it comes; returns the whistles that finished in it. */
    fun take(chunk: ShortArray, n: Int): List<Tune> {
        val done = ArrayList<Tune>()
        var i = 0
        while (i < n) {
            val k = min(n - i, FRAME - filled)
            System.arraycopy(chunk, i, frame, filled, k)
            filled += k
            i += k
            if (filled == FRAME) {
                filled = 0
                step(pitch(frame, rate))?.let { done += it }
            }
        }
        return done
    }

    /** The sound has stopped: a whistle still going is finished. */
    fun end(): Tune? {
        filled = 0
        return finish()
    }

    private fun step(p: Double?): Tune? {
        if (p != null) {
            pitches += p
            frames += 1 + gap
            gap = 0
            if (frames * FRAME > MAX_SECONDS * rate) return finish()
            return null
        }
        if (pitches.isEmpty()) return null
        gap += 1
        return if (gap > GAP) finish() else null
    }

    private fun finish(): Tune? {
        val tune = if (pitches.size >= MIN_FRAMES) Tune.of(pitches, frames * FRAME / rate.toDouble()) else null
        pitches.clear()
        gap = 0
        frames = 0
        return tune
    }

    companion object {
        /** 512 samples: about a 30th of a second. */
        const val FRAME = 512
        /** Short breaks inside a whistle (between notes) don't end it: about a tenth of a second. */
        private const val GAP = 4
        /** Shorter than about a fifth of a second isn't a whistle. */
        private const val MIN_FRAMES = 7
        private const val MAX_SECONDS = 5
        private const val LOW_HZ = 500.0
        private const val HIGH_HZ = 4_000.0
        /** How much of the sound must be at the one pitch. */
        private const val CLEAR = 0.6
        private const val MIN_LEVEL = 150.0

        private val window = DoubleArray(FRAME) { 0.5 - 0.5 * cos(2 * PI * it / (FRAME - 1)) }

        /** The frame's pitch in semitones, or null if it isn't one clear note. */
        fun pitch(samples: ShortArray, rate: Int): Double? {
            var sum = 0.0
            for (s in samples) sum += s.toDouble() * s
            if (sqrt(sum / FRAME) < MIN_LEVEL) return null
            val re = DoubleArray(FRAME) { samples[it] * window[it] }
            val im = DoubleArray(FRAME)
            fft(re, im)
            val lo = (LOW_HZ * FRAME / rate).toInt()
            val hi = min(FRAME / 2 - 2, (HIGH_HZ * FRAME / rate).toInt())
            val power = DoubleArray(FRAME / 2) { re[it] * re[it] + im[it] * im[it] }
            var best = lo
            var total = 0.0
            for (b in lo..hi) {
                total += power[b]
                if (power[b] > power[best]) best = b
            }
            if (total <= 0) return null
            var near = 0.0
            for (b in max(lo, best - 2)..min(hi, best + 2)) near += power[b]
            if (near / total < CLEAR) return null
            // Between bins, from the shape of the peak.
            val a = power[best - 1]; val b = power[best]; val c = power[best + 1]
            val shift = if (a - 2 * b + c != 0.0) 0.5 * (a - c) / (a - 2 * b + c) else 0.0
            val hz = (best + shift) * rate / FRAME
            return 12 * ln(hz / 440.0) / ln(2.0)
        }

        /** A whistle in a recording (Settings, teaching it): the longest one in it. */
        fun inWav(wav: ByteArray, rate: Int): Tune? {
            if (wav.size <= 44) return null
            val pcm = ShortArray((wav.size - 44) / 2)
            ByteBuffer.wrap(wav, 44, pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm)
            val hearer = WhistleHearer(rate)
            val tunes = hearer.take(pcm, pcm.size) + listOfNotNull(hearer.end())
            return tunes.maxByOrNull { it.seconds }
        }

        private fun fft(re: DoubleArray, im: DoubleArray) {
            val n = re.size
            var j = 0
            for (i in 1 until n) {
                var bit = n shr 1
                while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
                j = j xor bit
                if (i < j) {
                    var t = re[i]; re[i] = re[j]; re[j] = t
                    t = im[i]; im[i] = im[j]; im[j] = t
                }
            }
            var len = 2
            while (len <= n) {
                val ang = -2 * PI / len
                for (i in 0 until n step len) {
                    for (k in 0 until len / 2) {
                        val wr = cos(ang * k); val wi = sin(ang * k)
                        val ur = re[i + k]; val ui = im[i + k]
                        val vr = re[i + k + len / 2] * wr - im[i + k + len / 2] * wi
                        val vi = re[i + k + len / 2] * wi + im[i + k + len / 2] * wr
                        re[i + k] = ur + vr; im[i + k] = ui + vi
                        re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
                    }
                }
                len = len shl 1
            }
        }
    }
}

/**
 * A whistle's tune: its pitch through time, centred on its average (not
 * its middle note, which jumps between two notes held equally long), and
 * how long it was.
 */
class Tune(val shape: DoubleArray, val seconds: Double) {

    /** How far apart two tunes are, in notes on average, after lining up their timing. */
    fun distance(other: Tune): Double {
        val n = shape.size
        val m = other.shape.size
        val cost = Array(n + 1) { DoubleArray(m + 1) { Double.MAX_VALUE } }
        val steps = Array(n + 1) { IntArray(m + 1) }
        cost[0][0] = 0.0
        for (i in 1..n) for (j in max(1, i - BAND)..min(m, i + BAND)) {
            val (c, s) = listOf(
                cost[i - 1][j - 1] to steps[i - 1][j - 1],
                cost[i - 1][j] to steps[i - 1][j],
                cost[i][j - 1] to steps[i][j - 1]
            ).minBy { it.first }
            if (c == Double.MAX_VALUE) continue
            cost[i][j] = c + abs(shape[i - 1] - other.shape[j - 1])
            steps[i][j] = s + 1
        }
        return cost[n][m] / steps[n][m]
    }

    /** Close to a length: no more than twice or half as long. */
    fun aboutAsLongAs(other: Tune) = seconds / other.seconds in 0.5..2.0

    fun toJson(): JSONObject = JSONObject().put("shape", JSONArray(shape.toList())).put("seconds", seconds)

    companion object {
        const val POINTS = 40
        private const val BAND = 8

        fun of(pitches: List<Double>, seconds: Double): Tune {
            val middle = pitches.average()
            val shape = DoubleArray(POINTS) {
                val at = it * (pitches.size - 1) / (POINTS - 1).toDouble()
                val i = at.toInt()
                val f = at - i
                val p = if (i + 1 < pitches.size) pitches[i] * (1 - f) + pitches[i + 1] * f else pitches[i]
                p - middle
            }
            return Tune(shape, seconds)
        }

        fun fromJson(o: JSONObject): Tune {
            val a = o.getJSONArray("shape")
            return Tune(DoubleArray(a.length()) { a.getDouble(it) }, o.getDouble("seconds"))
        }
    }
}

/**
 * The whistle you taught it: three takes, and how far a whistle may be
 * from them and still be yours, from how far apart your own three were.
 */
class YourWhistle(val takes: List<Tune>, val limit: Double) {

    /** How far a whistle is from yours, in notes: the nearest of your takes that's about as long. */
    fun distance(tune: Tune): Double? =
        takes.filter { tune.aboutAsLongAs(it) }.minOfOrNull { tune.distance(it) }

    fun matches(tune: Tune) = distance(tune)?.let { it <= limit } == true

    companion object {
        const val TAKES = 3
        /** Your three takes can't be further apart than this and still be one whistle. */
        const val MAX_SPREAD = 3.0
        private const val MIN_LIMIT = 1.0
        private const val MAX_LIMIT = 2.5

        /** Your whistle from three takes, or null if they're too unlike each other. */
        fun learn(takes: List<Tune>): YourWhistle? {
            if (takes.size != TAKES) return null
            var spread = 0.0
            for (i in takes.indices) for (j in i + 1 until takes.size) {
                if (!takes[i].aboutAsLongAs(takes[j])) return null
                spread = max(spread, takes[i].distance(takes[j]))
            }
            if (spread > MAX_SPREAD) return null
            return YourWhistle(takes, (spread * 1.5 + 0.5).coerceIn(MIN_LIMIT, MAX_LIMIT))
        }

        private fun prefs(context: Context) = context.getSharedPreferences("anthemos_wake", Context.MODE_PRIVATE)

        fun load(context: Context): YourWhistle? = runCatching {
            val o = JSONObject(prefs(context).getString("whistle", null) ?: return null)
            val a = o.getJSONArray("takes")
            YourWhistle((0 until a.length()).map { Tune.fromJson(a.getJSONObject(it)) }, o.getDouble("limit"))
        }.getOrNull()

        fun save(context: Context, whistle: YourWhistle) {
            val o = JSONObject().put("takes", JSONArray(whistle.takes.map { it.toJson() })).put("limit", whistle.limit)
            prefs(context).edit().putString("whistle", o.toString()).apply()
        }
    }
}

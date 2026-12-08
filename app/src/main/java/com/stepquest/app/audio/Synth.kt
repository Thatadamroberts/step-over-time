package com.stepquest.app.audio

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Tiny retro synthesiser: oscillators, noise and envelopes rendered to 16-bit mono PCM.
 * Every battle sound is generated from code here, so the game ships with no audio files.
 */
object Synth {
    const val RATE = 22050

    enum class Wave { Sine, Square, Triangle, Saw }

    private fun len(sec: Double) = (sec * RATE).toInt()

    /** Oscillator with a pitch slide from [f0] to [f1], an attack and an exponential decay. */
    fun tone(f0: Double, sec: Double, wave: Wave = Wave.Sine, f1: Double = f0, gain: Double = 0.6,
             attack: Double = 0.005, decay: Double = 4.0, vibrato: Double = 0.0): FloatArray {
        val n = len(sec); val out = FloatArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / RATE
            val k = t / sec
            val f = f0 * (f1 / f0).pow(k) * (1 + vibrato * sin(2 * PI * 6 * t))
            phase += f / RATE
            val p = phase - kotlin.math.floor(phase)
            val v = when (wave) {
                Wave.Sine -> sin(2 * PI * p)
                Wave.Square -> if (p < 0.5) 0.7 else -0.7
                Wave.Triangle -> 4 * abs(p - 0.5) - 1
                Wave.Saw -> (2 * p - 1) * 0.7
            }
            val env = min(1.0, t / attack) * exp(-decay * k)
            out[i] = (v * env * gain).toFloat()
        }
        return out
    }

    /** White noise through a one-pole low-pass whose cutoff sweeps [c0] → [c1] (0..1 = dark..bright). */
    fun noise(sec: Double, gain: Double = 0.5, c0: Double = 0.5, c1: Double = c0, attack: Double = 0.003, decay: Double = 5.0,
              highpass: Boolean = false, seed: Int = 1): FloatArray {
        val n = len(sec); val out = FloatArray(n); val r = Random(seed)
        var lp = 0.0
        for (i in 0 until n) {
            val k = i.toDouble() / n
            val c = c0 + (c1 - c0) * k
            val w = r.nextDouble() * 2 - 1
            lp += c * (w - lp)
            val v = if (highpass) w - lp else lp
            val t = i.toDouble() / RATE
            out[i] = (v * min(1.0, t / attack) * exp(-decay * k) * gain).toFloat()
        }
        return out
    }

    /** Overlays [parts] at their start times (seconds). */
    fun mix(vararg parts: Pair<Double, FloatArray>): FloatArray {
        val n = parts.maxOf { len(it.first) + it.second.size }
        val out = FloatArray(n)
        for ((at, p) in parts) { val o = len(at); for (i in p.indices) out[o + i] += p[i] }
        return out
    }

    /** Scales so the loudest sample sits at [peak] (avoids clipping when layers stack). */
    fun normalize(x: FloatArray, peak: Float = 0.85f): FloatArray {
        val m = x.maxOfOrNull { abs(it) } ?: 0f
        if (m <= 0f) return x
        val g = peak / m
        return FloatArray(x.size) { x[it] * g }
    }

    /** 16-bit PCM mono WAV. */
    fun wav(samples: FloatArray): ByteArray {
        val data = ByteArrayOutputStream(samples.size * 2)
        for (s in samples) {
            val v = (max(-1f, min(1f, s)) * 32767).toInt()
            data.write(v and 0xff); data.write((v shr 8) and 0xff)
        }
        val pcm = data.toByteArray()
        val out = ByteArrayOutputStream(44 + pcm.size)
        DataOutputStream(out).apply {
            fun le32(v: Int) { write(v and 0xff); write((v shr 8) and 0xff); write((v shr 16) and 0xff); write((v shr 24) and 0xff) }
            fun le16(v: Int) { write(v and 0xff); write((v shr 8) and 0xff) }
            writeBytes("RIFF"); le32(36 + pcm.size); writeBytes("WAVE")
            writeBytes("fmt "); le32(16); le16(1); le16(1); le32(RATE); le32(RATE * 2); le16(2); le16(16)
            writeBytes("data"); le32(pcm.size); write(pcm)
        }
        return out.toByteArray()
    }

    private fun note(semitonesFromA4: Int) = 440.0 * 2.0.pow(semitonesFromA4 / 12.0)
    private val C5 = note(3); private val E5 = note(7); private val G5 = note(10); private val C6 = note(15)
    private val A4 = 440.0; private val F4 = note(-4); private val D4 = note(-7); private val A3 = 220.0

    /** The full battle sound set, by name. */
    fun battleSounds(): Map<String, FloatArray> = linkedMapOf(
        // Weapon swing: a quick airy whoosh.
        "swing" to noise(0.14, 0.7, 0.08, 0.45, attack = 0.03, decay = 6.0, seed = 3),
        // Blade/blunt hit: low thump + crunchy burst.
        "hit" to mix(0.0 to tone(140.0, 0.14, Wave.Sine, 55.0, 0.9, decay = 6.0), 0.0 to noise(0.07, 0.6, 0.6, 0.2, decay = 7.0, seed = 5)),
        // Critical: heavier thump with a bright ring on top.
        "crit" to mix(0.0 to tone(110.0, 0.2, Wave.Sine, 45.0, 1.0, decay = 5.0), 0.0 to noise(0.1, 0.8, 0.9, 0.3, decay = 6.0, seed = 7),
            0.01 to tone(1320.0, 0.18, Wave.Square, 880.0, 0.25, decay = 7.0)),
        // Hero takes a hit: duller, lower.
        "hurt" to mix(0.0 to tone(95.0, 0.18, Wave.Triangle, 50.0, 0.9, decay = 5.0), 0.0 to noise(0.08, 0.45, 0.25, 0.1, decay = 7.0, seed = 9)),
        // Elements.
        "fire" to mix(0.0 to noise(0.45, 0.8, 0.1, 0.6, attack = 0.04, decay = 3.5, seed = 11), 0.05 to tone(90.0, 0.35, Wave.Saw, 160.0, 0.25, decay = 4.0)),
        "ice" to mix(0.0 to tone(1568.0, 0.5, gain = 0.4, decay = 5.0), 0.05 to tone(2093.0, 0.45, gain = 0.35, decay = 5.0),
            0.1 to tone(2637.0, 0.4, gain = 0.3, decay = 5.0), 0.0 to noise(0.12, 0.25, 0.9, highpass = true, seed = 13)),
        "bolt" to mix(0.0 to tone(220.0, 0.28, Wave.Square, 1200.0, 0.35, decay = 3.0, vibrato = 0.35), 0.0 to noise(0.3, 0.6, 0.95, 0.4, decay = 4.0, highpass = true, seed = 17)),
        "nature" to mix(0.0 to noise(0.4, 0.55, 0.2, 0.35, attack = 0.06, decay = 3.0, seed = 19), 0.0 to tone(330.0, 0.4, gain = 0.3, vibrato = 0.05, attack = 0.05, decay = 3.0)),
        "holy" to mix(0.0 to tone(C5, 0.6, gain = 0.3, attack = 0.08, decay = 2.5), 0.03 to tone(E5, 0.58, gain = 0.28, attack = 0.08, decay = 2.5),
            0.06 to tone(G5, 0.56, gain = 0.26, attack = 0.08, decay = 2.5), 0.09 to tone(C6, 0.5, gain = 0.2, attack = 0.08, decay = 3.0)),
        "dark" to mix(0.0 to tone(160.0, 0.5, Wave.Saw, 60.0, 0.45, attack = 0.03, decay = 3.0), 0.0 to tone(163.0, 0.5, Wave.Saw, 61.0, 0.4, attack = 0.03, decay = 3.0),
            0.0 to noise(0.4, 0.3, 0.15, 0.05, decay = 3.5, seed = 23)),
        // Support.
        "heal" to mix(0.0 to tone(C5, 0.16, Wave.Triangle, gain = 0.45), 0.07 to tone(E5, 0.16, Wave.Triangle, gain = 0.45),
            0.14 to tone(G5, 0.16, Wave.Triangle, gain = 0.45), 0.21 to tone(C6, 0.3, Wave.Triangle, gain = 0.45, decay = 3.0)),
        "revive" to mix(0.0 to tone(300.0, 0.5, Wave.Sine, 1000.0, 0.45, attack = 0.05, decay = 1.5), 0.3 to tone(C6, 0.4, gain = 0.35, decay = 3.0), 0.36 to tone(G5 * 2, 0.35, gain = 0.25, decay = 3.0)),
        "defend" to mix(0.0 to tone(520.0, 0.35, gain = 0.4, decay = 6.0), 0.0 to tone(1290.0, 0.3, gain = 0.25, decay = 7.0), 0.0 to tone(2240.0, 0.25, gain = 0.15, decay = 8.0),
            0.0 to noise(0.03, 0.4, 0.9, highpass = true, seed = 29)),
        "buff" to mix(0.0 to tone(E5, 0.25, Wave.Triangle, E5 * 1.5, 0.35, attack = 0.02, decay = 3.0), 0.05 to noise(0.2, 0.15, 0.9, highpass = true, decay = 4.0, seed = 31)),
        "coin" to mix(0.0 to tone(1320.0, 0.07, Wave.Square, gain = 0.3, decay = 2.0), 0.07 to tone(1760.0, 0.18, Wave.Square, gain = 0.3, decay = 4.0)),
        // Shield break: glassy shatter.
        "break" to normalize(mix(
            0.0 to noise(0.55, 0.8, 0.95, 0.5, decay = 4.5, highpass = true, seed = 37),
            0.0 to tone(110.0, 0.25, Wave.Sine, 40.0, 0.9, decay = 4.0),
            *List(9) { i -> (0.01 + i * 0.03) to tone(1800.0 + Random(41 + i).nextDouble() * 2600, 0.25, gain = 0.2, decay = 7.0) }.toTypedArray(),
        )),
        // Defeats.
        "enemyDown" to mix(0.0 to tone(440.0, 0.4, Wave.Square, 90.0, 0.35, decay = 2.5), 0.0 to noise(0.3, 0.3, 0.4, 0.05, decay = 4.0, seed = 43)),
        "heroDown" to mix(0.0 to tone(260.0, 0.6, Wave.Triangle, 110.0, 0.55, decay = 2.0), 0.15 to tone(196.0, 0.5, Wave.Triangle, 98.0, 0.4, decay = 2.5)),
        "whiff" to noise(0.18, 0.5, 0.05, 0.3, attack = 0.04, decay = 5.0, seed = 47),
        // Fanfares.
        "victory" to normalize(mix(
            0.0 to tone(C5, 0.14, Wave.Square, gain = 0.35, decay = 2.0), 0.13 to tone(C5, 0.14, Wave.Square, gain = 0.35, decay = 2.0),
            0.26 to tone(C5, 0.14, Wave.Square, gain = 0.35, decay = 2.0), 0.39 to tone(G5, 0.3, Wave.Square, gain = 0.35, decay = 1.5),
            0.66 to tone(E5, 0.14, Wave.Square, gain = 0.35, decay = 2.0), 0.8 to tone(C6, 0.7, Wave.Square, gain = 0.4, decay = 1.6),
            0.8 to tone(G5, 0.7, Wave.Triangle, gain = 0.3, decay = 1.6), 0.8 to tone(E5, 0.7, Wave.Triangle, gain = 0.25, decay = 1.6),
        ), 0.7f),
        "defeat" to normalize(mix(
            0.0 to tone(A4, 0.3, Wave.Triangle, gain = 0.45, decay = 1.5), 0.3 to tone(F4, 0.3, Wave.Triangle, gain = 0.45, decay = 1.5),
            0.6 to tone(D4, 0.3, Wave.Triangle, gain = 0.45, decay = 1.5), 0.9 to tone(A3, 0.9, Wave.Triangle, gain = 0.5, decay = 1.8, vibrato = 0.01),
        ), 0.7f),
        // UI tick for the ability bar.
        "tap" to tone(1800.0, 0.025, Wave.Square, 1200.0, 0.2, decay = 8.0),
    ).mapValues { fadeOut(normalize(it.value, if (it.key in setOf("victory", "defeat", "tap")) 0.6f else 0.85f)) }

    /** Ramps the last few milliseconds to silence so sounds that are still ringing don't end in a click. */
    fun fadeOut(x: FloatArray, sec: Double = 0.015): FloatArray {
        val n = min(x.size, len(sec)); val out = x.copyOf()
        for (i in 0 until n) out[x.size - 1 - i] *= i.toFloat() / n
        return out
    }
}

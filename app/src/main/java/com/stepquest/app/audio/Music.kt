package com.stepquest.app.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Tiny chiptune sequencer. Songs are written as note strings on an eighth-note grid and rendered
 * to a seamless loop: notes that ring past the loop's end wrap around to its start.
 */
object Songs {
    private const val RATE = Synth.RATE

    enum class Inst { Lead, Pulse, Bass, Pad, Kick, Snare, Hat }

    /** One part: [notes] is space-separated tokens, one per eighth note. "-" holds, "." rests, else note+octave like "C5", "F#4", "Bb3". */
    class Part(val inst: Inst, val notes: String, val gain: Double)

    class Song(val bpm: Int, val parts: List<Part>)

    private val names = mapOf("C" to 0, "D" to 2, "E" to 4, "F" to 5, "G" to 7, "A" to 9, "B" to 11)

    fun midi(tok: String): Int {
        var i = 1
        var semi = names.getValue(tok[0].toString())
        if (tok.length > 2 && tok[1] == '#') { semi++; i++ } else if (tok.length > 2 && tok[1] == 'b') { semi--; i++ }
        val oct = tok.substring(i).toInt()
        return 12 * (oct + 1) + semi
    }

    private fun freq(m: Int) = 440.0 * 2.0.pow((m - 69) / 12.0)

    /** Renders [song] to one seamless loop of samples. */
    fun render(song: Song): FloatArray {
        val step = 60.0 / song.bpm / 2 // eighth note
        val steps = song.parts.maxOf { it.notes.trim().split(Regex("\\s+")).size }
        val total = (steps * step * RATE).toInt()
        val out = FloatArray(total)
        val rnd = Random(7)
        for (part in song.parts) {
            val toks = part.notes.trim().split(Regex("\\s+"))
            var i = 0
            while (i < toks.size) {
                val t = toks[i]
                if (t == "." || t == "-") { i++; continue }
                var len = 1
                while (i + len < toks.size && toks[i + len] == "-") len++
                val start = (i * step * RATE).toInt()
                val dur = len * step
                when (part.inst) {
                    Inst.Kick -> add(out, start, drum(0.18, 150.0, 45.0, 0.0), part.gain)
                    Inst.Snare -> add(out, start, drum(0.16, 220.0, 180.0, 0.8, rnd.nextInt()), part.gain)
                    Inst.Hat -> add(out, start, hat(0.05, rnd.nextInt()), part.gain)
                    else -> add(out, start, voice(part.inst, freq(midi(t)), dur), part.gain)
                }
                i += len
            }
        }
        // Gentle normalisation so the mix sits comfortably under sound effects.
        val peak = out.maxOf { kotlin.math.abs(it) }
        if (peak > 0) for (k in out.indices) out[k] = out[k] / peak * 0.8f
        return out
    }

    /** Adds [x] into [out] at [start], wrapping past the end so the loop is seamless. */
    private fun add(out: FloatArray, start: Int, x: FloatArray, gain: Double) {
        for (k in x.indices) { val j = (start + k) % out.size; out[j] += (x[k] * gain).toFloat() }
    }

    private fun voice(inst: Inst, f: Double, dur: Double): FloatArray {
        val release = when (inst) { Inst.Pad -> 0.35; Inst.Bass -> 0.06; else -> 0.12 }
        val n = ((dur + release) * RATE).toInt(); val out = FloatArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / RATE
            val vib = if (inst == Inst.Lead && t > 0.15) 1 + 0.006 * sin(2 * PI * 5.5 * t) else 1.0
            phase += f * vib / RATE
            val p = phase - floor(phase)
            val v = when (inst) {
                Inst.Lead -> if (p < 0.25) 0.8 else -0.8                       // 25% pulse: bright lead
                Inst.Pulse -> if (p < 0.5) 0.6 else -0.6                       // square: arpeggios
                Inst.Bass -> 4 * kotlin.math.abs(p - 0.5) - 1                  // triangle bass
                Inst.Pad -> (sin(2 * PI * p) + 0.5 * sin(4 * PI * p)) * 0.6   // soft organ pad
                else -> 0.0
            }
            val attack = if (inst == Inst.Pad) 0.08 else 0.004
            val held = if (t < dur) 1.0 else exp(-(t - dur) / (release / 4))
            val decay = when (inst) { Inst.Pulse -> exp(-t * 6); Inst.Lead -> 0.75 + 0.25 * exp(-t * 4); else -> 1.0 }
            out[i] = (v * min(1.0, t / attack) * held * decay).toFloat()
        }
        return out
    }

    private fun drum(sec: Double, f0: Double, f1: Double, noise: Double, seed: Int = 1): FloatArray {
        val n = (sec * RATE).toInt(); val out = FloatArray(n); val r = Random(seed)
        var phase = 0.0
        for (i in 0 until n) {
            val k = i.toDouble() / n
            phase += (f0 * (f1 / f0).pow(k)) / RATE
            val tone = sin(2 * PI * phase) * (1 - noise)
            val nz = (r.nextDouble() * 2 - 1) * noise
            out[i] = ((tone + nz) * exp(-k * 6)).toFloat()
        }
        return out
    }

    private fun hat(sec: Double, seed: Int): FloatArray {
        val n = (sec * RATE).toInt(); val out = FloatArray(n); val r = Random(seed)
        var prev = 0.0
        for (i in 0 until n) { val w = r.nextDouble() * 2 - 1; out[i] = ((w - prev) * exp(-i.toDouble() / n * 8)).toFloat(); prev = w }
        return out
    }

    private fun bars(vararg b: String) = b.joinToString(" ")

    // ───────────────────────────── Town: "Greenmoor Lane" (C major, 100 bpm, 16 bars) ─────────────────────────────

    val town = Song(100, listOf(
        Part(Inst.Lead, bars(
            "E5 - G5 - C6 - B5 A5", "G5 - - - E5 - D5 -", "C5 - E5 - A5 - G5 F5", "E5 - - - . . . .",
            "F5 - A5 - C6 - A5 F5", "G5 - E5 - C5 - D5 E5", "D5 - - - G4 - B4 D5", "C5 - - - - - . .",
            "E5 - G5 - C6 - D6 C6", "B5 - G5 - E5 - G5 -", "A5 - C6 - A5 - F5 E5", "D5 - - - . . G5 -",
            "F5 - E5 - D5 - C5 D5", "E5 - G5 - E5 - C5 -", "D5 - - - B4 - G4 -", "C5 - - - - - . .",
        ), 0.28),
        Part(Inst.Pulse, bars(
            *Array(4) { "C4 E4 G4 E4 C4 E4 G4 E4|A3 C4 E4 C4 A3 C4 E4 C4|F3 A3 C4 A3 F3 A3 C4 A3|G3 B3 D4 B3 G3 B3 D4 B3" }
                .flatMap { it.split("|") }.toTypedArray(),
        ), 0.12),
        Part(Inst.Bass, bars(*Array(4) { "C3 - - - G2 - - -|A2 - - - E2 - - -|F2 - - - C3 - - -|G2 - - - D3 - - -" }
            .flatMap { it.split("|") }.toTypedArray()), 0.4),
        Part(Inst.Hat, bars(*Array(16) { ". . x . . . x ." }), 0.06),
    ))

    // ───────────────────────────── Battle: "Steel and Stride" (A minor, 152 bpm, 16 bars) ─────────────────────────────

    val battle = Song(152, listOf(
        Part(Inst.Lead, bars(
            "A4 - C5 - E5 - A5 -", "G5 - F5 - E5 - D5 -", "C5 - D5 - E5 - G5 -", "E5 - - - - - . .",
            "F5 - E5 - D5 - C5 -", "D5 - E5 - F5 - A5 -", "G#5 - - - E5 - B4 -", "E5 - - - - - . .",
            "A5 - G5 - A5 - C6 -", "B5 - A5 - G5 - E5 -", "F5 - G5 - A5 - C6 -", "B5 - - - G5 - . .",
            "A5 - E5 - C5 - A4 -", "F5 - D5 - B4 - G4 -", "G#4 - B4 - E5 - G#5 -", "A5 - - - - - . .",
        ), 0.26),
        Part(Inst.Bass, bars(*Array(4) { "A2 A3 A2 A3 A2 A3 A2 A3|F2 F3 F2 F3 F2 F3 F2 F3|G2 G3 G2 G3 G2 G3 G2 G3|E2 E3 E2 E3 E2 E3 E2 E3" }
            .flatMap { it.split("|") }.toTypedArray()), 0.38),
        Part(Inst.Pad, bars(*Array(4) { "A3 - - - - - - -|F3 - - - - - - -|G3 - - - - - - -|E3 - - - - - - -" }
            .flatMap { it.split("|") }.toTypedArray()), 0.12),
        Part(Inst.Kick, bars(*Array(16) { "x . . . x . x ." }), 0.5),
        Part(Inst.Snare, bars(*Array(16) { ". . x . . . x ." }), 0.28),
        Part(Inst.Hat, bars(*Array(16) { "x x x x x x x x" }), 0.07),
    ))
}

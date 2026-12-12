package com.stepquest.app

import com.stepquest.app.audio.Synth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class SynthTest {
    private val sounds = Synth.battleSounds()

    @Test fun everyBattleSoundIsAudibleUnclippedAndShort() {
        val expected = listOf("swing", "hit", "crit", "hurt", "fire", "ice", "bolt", "nature", "holy", "dark", "heal", "revive",
            "defend", "buff", "coin", "break", "enemyDown", "heroDown", "whiff", "victory", "defeat", "tap")
        assertEquals(expected.toSet(), sounds.keys)
        for ((name, s) in sounds) {
            val peak = s.maxOf { abs(it) }
            val rms = kotlin.math.sqrt(s.sumOf { (it * it).toDouble() } / s.size)
            val sec = s.size.toDouble() / Synth.RATE
            assertTrue("$name is silent", peak > 0.3f && rms > 0.01)
            assertTrue("$name clips ($peak)", peak <= 0.86f)
            assertTrue("$name is $sec s", sec in 0.02..2.5)
        }
    }

    @Test fun wavHeaderIsValidPcm() {
        val bytes = Synth.wav(sounds.getValue("hit"))
        assertEquals("RIFF", String(bytes, 0, 4)); assertEquals("WAVE", String(bytes, 8, 4))
        fun le16(o: Int) = (bytes[o].toInt() and 0xff) or ((bytes[o + 1].toInt() and 0xff) shl 8)
        fun le32(o: Int) = le16(o) or (le16(o + 2) shl 16)
        assertEquals(1, le16(20)); assertEquals(1, le16(22)); assertEquals(Synth.RATE, le32(24)); assertEquals(16, le16(34))
        assertEquals(bytes.size - 44, le32(40))
        // Also leave the WAVs in build/ so they can be listened to.
        val dir = File("build/sfx").apply { mkdirs() }
        sounds.forEach { (n, s) -> File(dir, "$n.wav").writeBytes(Synth.wav(s)) }
    }
}

class SynthEndsCleanlyTest {
    @Test fun everySoundEndsInSilence() {
        for ((name, s) in Synth.battleSounds()) assertTrue("$name ends with a click", abs(s.last()) < 0.01f)
    }
}

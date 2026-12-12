package com.stepquest.app

import com.stepquest.app.audio.Songs
import com.stepquest.app.audio.Synth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class SongsTest {
    @Test fun noteParsing() {
        assertEquals(69, Songs.midi("A4")); assertEquals(60, Songs.midi("C4"))
        assertEquals(78, Songs.midi("F#5")); assertEquals(58, Songs.midi("Bb3")); assertEquals(84, Songs.midi("C6"))
    }

    @Test fun everyPartIsSixteenBarsSoLayersStayAligned() {
        for (song in listOf(Songs.town, Songs.battle))
            for (p in song.parts) assertEquals("${p.inst} length", 128, p.notes.trim().split(Regex("\\s+")).size)
    }

    @Test fun loopsRenderAtTheRightLengthAndLevel() {
        for ((name, song, sec) in listOf(Triple("town", Songs.town, 128 * 0.3), Triple("battle", Songs.battle, 128 * 60.0 / 152 / 2))) {
            val x = Songs.render(song)
            assertEquals("$name length", sec, x.size.toDouble() / Synth.RATE, 0.01)
            val peak = x.maxOf { abs(it) }
            val rms = kotlin.math.sqrt(x.sumOf { (it * it).toDouble() } / x.size)
            assertTrue("$name peak $peak", peak in 0.7f..0.81f)
            assertTrue("$name is too quiet ($rms)", rms > 0.05)
            assertTrue("$name has NaNs", x.none { it.isNaN() })
            // Seamless loop: the jump from the last sample back to the first is no bigger than a normal sample step.
            val typicalStep = (1 until x.size).map { abs(x[it] - x[it - 1]) }.sorted()[x.size * 99 / 100]
            assertTrue("$name loop seam clicks", abs(x.first() - x.last()) <= typicalStep * 1.5f + 0.02f)
            File("build/music").apply { mkdirs() }.resolve("$name.wav").writeBytes(Synth.wav(x))
        }
    }
}

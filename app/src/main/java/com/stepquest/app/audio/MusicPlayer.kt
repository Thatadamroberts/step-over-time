package com.stepquest.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File

/**
 * Background music: town and battle loops, rendered once by [Songs], played with MediaPlayer and
 * crossfaded when the scene changes. Pauses while the app is in the background.
 */
object MusicPlayer {
    enum class Track(val file: String) { Town("music_town.wav"), Battle("music_battle.wav") }

    private const val VOLUME = 0.45f
    private const val FADE_MS = 900L
    private val main = Handler(Looper.getMainLooper())
    private val players = HashMap<Track, MediaPlayer>()
    private val files = HashMap<Track, File>()
    private var wanted: Track? = null
    private var current: Track? = null
    private var paused = false
    var enabled = true
        set(v) { field = v; if (v) apply() else fadeAllOut() }

    fun init(context: Context) {
        if (files.isNotEmpty()) return
        val dir = File(context.cacheDir, "music").apply { mkdirs() }
        Thread({
            runCatching {
                for ((track, song) in listOf(Track.Town to Songs.town, Track.Battle to Songs.battle)) {
                    val f = File(dir, track.file)
                    if (!f.exists() || f.length() < 1000) f.writeBytes(Synth.wav(Songs.render(song)))
                    main.post { files[track] = f; apply() }
                }
            }.onFailure { Log.w("StepQuest", "music render failed", it) }
        }, "stepquest-music").start()
    }

    /** Requests a track; crossfades from whatever is playing. */
    fun play(track: Track) { wanted = track; apply() }

    fun onPause() { paused = true; players.values.forEach { runCatching { if (it.isPlaying) it.pause() } } }
    fun onResume() { paused = false; current?.let { t -> players[t]?.let { runCatching { it.start() } } }; apply() }

    private fun apply() {
        val t = wanted ?: return
        if (!enabled || paused) return
        val f = files[t] ?: return // still rendering; we'll be called again when it's ready
        if (current == t && players[t]?.isPlaying == true) return
        val incoming = players.getOrPut(t) {
            MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                setDataSource(f.path)
                isLooping = true
                prepare()
            }
        }
        val outgoing = current?.takeIf { it != t }?.let { players[it] }
        current = t
        runCatching { incoming.setVolume(0f, 0f); incoming.start() }
        fade(incoming, 0f, VOLUME) {}
        outgoing?.let { p -> fade(p, VOLUME, 0f) { runCatching { p.pause() } } }
    }

    private fun fadeAllOut() { players.values.forEach { p -> if (runCatching { p.isPlaying }.getOrDefault(false)) fade(p, VOLUME, 0f) { runCatching { p.pause() } } } ; current = null }

    private fun fade(p: MediaPlayer, from: Float, to: Float, done: () -> Unit) {
        val steps = 18
        for (i in 1..steps) main.postDelayed({
            val v = from + (to - from) * i / steps
            runCatching { p.setVolume(v, v) }
            if (i == steps) done()
        }, FADE_MS * i / steps)
    }
}

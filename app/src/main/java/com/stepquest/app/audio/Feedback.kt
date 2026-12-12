package com.stepquest.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.stepquest.core.combat.Battle
import com.stepquest.core.combat.BattleEvent
import com.stepquest.core.combat.BattleEventKind
import com.stepquest.core.combat.BattleOutcome
import com.stepquest.core.combat.CommandKind
import com.stepquest.core.party.Element
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Low-latency sound effects, synthesised once at startup and played through SoundPool. */
object Sfx {
    private var pool: SoundPool? = null
    private val ids = ConcurrentHashMap<String, Int>()
    private val ready = ConcurrentHashMap<Int, Boolean>()
    var enabled = true

    fun init(context: Context) {
        if (pool != null) return
        val p = SoundPool.Builder().setMaxStreams(8)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .build()
        p.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready[id] = true }
        pool = p
        val dir = File(context.cacheDir, "sfx").apply { mkdirs() }
        // Synthesis takes a moment; keep it off the main thread.
        Thread({
            runCatching {
                for ((name, samples) in Synth.battleSounds()) {
                    val f = File(dir, "$name.wav")
                    f.writeBytes(Synth.wav(samples))
                    ids[name] = p.load(f.path, 1)
                }
            }.onFailure { Log.w("StepQuest", "sound synthesis failed", it) }
        }, "stepquest-sfx").start()
    }

    /** [rate] shifts pitch (0.5–2.0) for variety. */
    fun play(name: String, volume: Float = 1f, rate: Float = 1f) {
        if (!enabled) return
        val p = pool ?: return
        val id = ids[name] ?: return
        if (ready[id] != true) return
        p.play(id, volume, volume, 1, 0, rate.coerceIn(0.5f, 2f))
    }
}

/** Short, distinct vibrations for battle moments. Silently does nothing on devices without a vibrator. */
object Haptics {
    private var vibrator: Vibrator? = null
    var enabled = true

    fun init(context: Context) {
        vibrator = if (Build.VERSION.SDK_INT >= 31)
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
    }

    private fun vibrate(effect: VibrationEffect) {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching { v.vibrate(effect) }
    }

    private fun predefined(id: Int, fallbackMs: Long, amp: Int) =
        if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(id) else VibrationEffect.createOneShot(fallbackMs, amp)

    /** Landing a normal hit. */
    fun tick() = vibrate(predefined(if (Build.VERSION.SDK_INT >= 29) VibrationEffect.EFFECT_TICK else 0, 12, 90))
    /** Crits and weaknesses. */
    fun heavy() = vibrate(predefined(if (Build.VERSION.SDK_INT >= 29) VibrationEffect.EFFECT_HEAVY_CLICK else 0, 35, 255))
    /** One of your heroes takes damage. */
    fun jolt() = vibrate(VibrationEffect.createOneShot(45, 170))
    /** Shield break: a sharp double knock. */
    fun breakPulse() = vibrate(VibrationEffect.createWaveform(longArrayOf(0, 30, 50, 60), intArrayOf(0, 255, 0, 220), -1))
    /** A hero falls / boss all-party attack. */
    fun rumble() = vibrate(VibrationEffect.createWaveform(longArrayOf(0, 80, 40, 160), intArrayOf(0, 200, 0, 120), -1))
    fun victory() = vibrate(VibrationEffect.createWaveform(longArrayOf(0, 40, 70, 40, 70, 120), intArrayOf(0, 140, 0, 180, 0, 255), -1))
    fun defeat() = vibrate(VibrationEffect.createOneShot(400, 90))
    fun tap() = vibrate(predefined(if (Build.VERSION.SDK_INT >= 29) VibrationEffect.EFFECT_CLICK else 0, 8, 60))
}

/** Maps battle moments to sounds and vibrations, in sync with the animation. */
object BattleFeedback {
    private fun elementSound(e: Element) = when (e) {
        Element.Fire -> "fire"; Element.Ice -> "ice"; Element.Lightning -> "bolt"
        Element.Nature -> "nature"; Element.Holy -> "holy"; Element.Dark -> "dark"; Element.Physical -> "hit"
    }

    /** A command was chosen: weapon swing or spell wind-up as the hero moves. */
    fun command(kind: CommandKind, element: Element) {
        when (kind) {
            CommandKind.Attack -> Sfx.play("swing", 0.8f)
            CommandKind.Skill -> if (element == Element.Physical) Sfx.play("swing", 0.8f, 1.15f)
            CommandKind.Flee -> Sfx.play("whiff", 0.7f)
            else -> {}
        }
    }

    /** Called as each event lands in the battle animation. */
    fun event(b: Battle, e: BattleEvent, castElement: Element) {
        val target = b.unit(e.targetId)
        val source = b.unit(e.sourceId)
        when (e.kind) {
            BattleEventKind.Damage -> when {
                target?.isHero == true -> {
                    Sfx.play(if (source != null && !source.isHero && e.amount > target.stats.maxHp / 4) "crit" else "hurt", 0.9f, 0.9f + (e.amount % 5) * 0.03f)
                    Haptics.jolt()
                }
                e.crit -> { Sfx.play("crit"); Haptics.heavy() }
                e.weak -> { Sfx.play(elementSound(castElement)); Sfx.play("hit", 0.7f, 1.1f); Haptics.heavy() }
                source == null -> Sfx.play("dark", 0.5f, 1.4f) // poison tick
                castElement != Element.Physical -> { Sfx.play(elementSound(castElement), 0.9f); Haptics.tick() }
                else -> { Sfx.play("hit", 0.9f, 0.92f + (e.amount % 7) * 0.025f); Haptics.tick() }
            }
            BattleEventKind.Heal -> Sfx.play("heal", 0.8f)
            BattleEventKind.Revive -> { Sfx.play("revive"); Haptics.tick() }
            BattleEventKind.Break -> { Sfx.play("break"); Haptics.breakPulse() }
            BattleEventKind.Defeated -> if (target?.isHero == true) { Sfx.play("heroDown"); Haptics.rumble() } else { Sfx.play("enemyDown", 0.8f); Haptics.tick() }
            BattleEventKind.Status -> Sfx.play(if (e.text.contains("braces")) "defend" else "buff", 0.8f)
            BattleEventKind.Coins -> Sfx.play("coin", 0.8f)
            BattleEventKind.Miss -> Sfx.play("whiff", 0.7f)
            BattleEventKind.Recover -> Sfx.play("buff", 0.6f, 0.8f)
            BattleEventKind.Info -> if (e.text.contains("devastating")) { Sfx.play("dark"); Haptics.rumble() }
        }
    }

    fun outcome(o: BattleOutcome) = when (o) {
        BattleOutcome.Victory -> { Sfx.play("victory"); Haptics.victory() }
        BattleOutcome.Defeat -> { Sfx.play("defeat"); Haptics.defeat() }
        BattleOutcome.Fled -> Sfx.play("whiff")
        BattleOutcome.Ongoing -> {}
    }

    fun tap() { Sfx.play("tap", 0.5f); Haptics.tap() }
}

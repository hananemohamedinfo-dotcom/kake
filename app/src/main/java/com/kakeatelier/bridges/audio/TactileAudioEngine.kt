package com.kakeatelier.bridges.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Procedural zero-asset tactile sound synthesizer using in-memory 16-bit PCM AudioTracks.
 * All Android audio calls are strictly guarded so headless tests or muted devices never fail.
 */
class TactileAudioEngine {

    private enum class Cue {
        BRIDGE_SINGLE,
        BRIDGE_DOUBLE,
        BRIDGE_ERASE,
        ISLAND_SATISFIED,
        ERROR_TAP,
        HINT_CHIME,
        VICTORY_STAMP
    }

    private val released = AtomicBoolean(false)
    private val tracks = ConcurrentHashMap<Cue, AudioTrack>()
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "KakeTactileAudio").apply { isDaemon = true }
    }

    private val waveforms: Map<Cue, ShortArray> by lazy {
        mapOf(
            Cue.BRIDGE_SINGLE to synthesizeBridgeSingle(),
            Cue.BRIDGE_DOUBLE to synthesizeBridgeDouble(),
            Cue.BRIDGE_ERASE to synthesizeBridgeErase(),
            Cue.ISLAND_SATISFIED to synthesizeIslandSatisfied(),
            Cue.ERROR_TAP to synthesizeErrorTap(),
            Cue.HINT_CHIME to synthesizeHintChime(),
            Cue.VICTORY_STAMP to synthesizeVictoryStamp()
        )
    }

    fun playBridgeSingle() = trigger(Cue.BRIDGE_SINGLE)

    fun playBridgeDouble() = trigger(Cue.BRIDGE_DOUBLE)

    fun playBridgeErase() = trigger(Cue.BRIDGE_ERASE)

    fun playIslandSatisfied() = trigger(Cue.ISLAND_SATISFIED)

    fun playErrorTap() = trigger(Cue.ERROR_TAP)

    fun playHintChime() = trigger(Cue.HINT_CHIME)

    fun playVictoryStamp() = trigger(Cue.VICTORY_STAMP)

    fun release() {
        if (!released.compareAndSet(false, true)) return
        try {
            executor.execute { releaseTracksInternal() }
        } catch (_: Throwable) {
            releaseTracksInternal()
        } finally {
            try {
                executor.shutdown()
            } catch (_: Throwable) {
                // Ignore shutdown race
            }
        }
    }

    private fun trigger(cue: Cue) {
        if (released.get()) return
        try {
            executor.execute {
                if (!released.get()) {
                    playCueOnAudioThread(cue)
                }
            }
        } catch (_: Throwable) {
            // Safe no-op if executor already shutting down or audio unavailable
        }
    }

    private fun playCueOnAudioThread(cue: Cue) {
        try {
            val samples = waveforms[cue] ?: return
            val track = getOrCreateTrack(cue, samples) ?: return
            if (track.state != AudioTrack.STATE_INITIALIZED) return

            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
            track.reloadStaticData()
            track.play()
        } catch (_: Throwable) {
            // Never crash on headless JVM, missing audio HAL, or device focus quirks
        }
    }

    private fun getOrCreateTrack(cue: Cue, samples: ShortArray): AudioTrack? {
        tracks[cue]?.let { existing ->
            if (existing.state == AudioTrack.STATE_INITIALIZED) {
                return existing
            }
            tracks.remove(cue)
            safeReleaseTrack(existing)
        }

        val bufferBytes = samples.size * 2
        if (bufferBytes <= 0) return null

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(bufferBytes)
            .build()

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            safeReleaseTrack(track)
            return null
        }

        val written = track.write(samples, 0, samples.size)
        if (written <= 0) {
            safeReleaseTrack(track)
            return null
        }

        tracks[cue] = track
        return track
    }

    private fun releaseTracksInternal() {
        val snapshot = tracks.values.toList()
        tracks.clear()
        for (track in snapshot) {
            safeReleaseTrack(track)
        }
    }

    private fun safeReleaseTrack(track: AudioTrack) {
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
        } catch (_: Throwable) {
            // Ignore
        }
        try {
            track.release()
        } catch (_: Throwable) {
            // Ignore
        }
    }

    /** Crisp dry drafting-board woodblock click (~48 ms). */
    private fun synthesizeBridgeSingle(): ShortArray {
        val durationSec = 0.048
        val count = (SAMPLE_RATE * durationSec).roundToInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = smoothEnvelope(t, attack = 0.0018, duration = durationSec) * exp(-t * 82.0)
            val body = sin(2.0 * PI * 740.0 * t) * 0.72 +
                sin(2.0 * PI * 1480.0 * t) * 0.22 +
                sin(2.0 * PI * 2210.0 * t) * 0.06
            out[i] = toPcm16(body * env * 0.42)
        }
        return out
    }

    /** Twin-tone double woodblock tap (~104 ms). */
    private fun synthesizeBridgeDouble(): ShortArray {
        val durationSec = 0.104
        val secondOffset = 0.044
        val count = (SAMPLE_RATE * durationSec).roundToInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            var sample = 0.0
            if (t < 0.046) {
                val env1 = smoothEnvelope(t, attack = 0.0018, duration = 0.046) * exp(-t * 85.0)
                sample += (sin(2.0 * PI * 740.0 * t) * 0.75 + sin(2.0 * PI * 1480.0 * t) * 0.25) * env1 * 0.36
            }
            if (t >= secondOffset) {
                val t2 = t - secondOffset
                val env2 = smoothEnvelope(t2, attack = 0.0018, duration = durationSec - secondOffset) * exp(-t2 * 78.0)
                sample += (sin(2.0 * PI * 980.0 * t2) * 0.75 + sin(2.0 * PI * 1960.0 * t2) * 0.25) * env2 * 0.42
            }
            out[i] = toPcm16(sample)
        }
        return out
    }

    /** Soft damped brush/erase thud (~56 ms). */
    private fun synthesizeBridgeErase(): ShortArray {
        val durationSec = 0.056
        val count = (SAMPLE_RATE * durationSec).roundToInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = t / durationSec
            val freq = 340.0 - 180.0 * progress
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = smoothEnvelope(t, attack = 0.003, duration = durationSec) * exp(-t * 58.0)
            out[i] = toPcm16(sin(phase) * env * 0.30)
        }
        return out
    }

    /** Warm ceramic harmonic ping when an island reaches exact degree (~155 ms). */
    private fun synthesizeIslandSatisfied(): ShortArray {
        val durationSec = 0.155
        val count = (SAMPLE_RATE * durationSec).roundToInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = smoothEnvelope(t, attack = 0.004, duration = durationSec) * exp(-t * 24.0)
            val tone = sin(2.0 * PI * 880.0 * t) * 0.70 +
                sin(2.0 * PI * 1320.0 * t) * 0.24 +
                sin(2.0 * PI * 1760.0 * t) * 0.06
            out[i] = toPcm16(tone * env * 0.30)
        }
        return out
    }

    /** Soft low muted error thud (~96 ms). */
    private fun synthesizeErrorTap(): ShortArray {
        val durationSec = 0.096
        val count = (SAMPLE_RATE * durationSec).roundToInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = smoothEnvelope(t, attack = 0.004, duration = durationSec) * exp(-t * 36.0)
            val tone = sin(2.0 * PI * 168.0 * t) * 0.72 +
                sin(2.0 * PI * 134.0 * t) * 0.28
            out[i] = toPcm16(tone * env * 0.36)
        }
        return out
    }

    /** Delicate ascending two-note brass hint bell (~240 ms). */
    private fun synthesizeHintChime(): ShortArray {
        val durationSec = 0.240
        val secondStart = 0.070
        val count = (SAMPLE_RATE * durationSec).roundToInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            var sample = 0.0
            val env1 = smoothEnvelope(t, attack = 0.004, duration = durationSec) * exp(-t * 16.0)
            sample += (sin(2.0 * PI * 659.25 * t) * 0.78 + sin(2.0 * PI * 1318.5 * t) * 0.22) * env1 * 0.24

            if (t >= secondStart) {
                val t2 = t - secondStart
                val env2 = smoothEnvelope(t2, attack = 0.004, duration = durationSec - secondStart) * exp(-t2 * 14.0)
                sample += (sin(2.0 * PI * 987.77 * t2) * 0.78 + sin(2.0 * PI * 1975.5 * t2) * 0.22) * env2 * 0.26
            }
            out[i] = toPcm16(sample)
        }
        return out
    }

    /** Celebratory hanko stamp impulse + staggered 3-note pentatonic chord (~480 ms). */
    private fun synthesizeVictoryStamp(): ShortArray {
        val durationSec = 0.480
        val count = (SAMPLE_RATE * durationSec).roundToInt()
        val out = ShortArray(count)
        val notes = doubleArrayOf(587.33, 880.0, 1318.51) // D5, A5, E6
        val starts = doubleArrayOf(0.020, 0.075, 0.130)

        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            var sample = 0.0

            // Subtle tactile paper stamp thump at t = 0
            if (t < 0.055) {
                val thumpEnv = smoothEnvelope(t, attack = 0.002, duration = 0.055) * exp(-t * 68.0)
                sample += sin(2.0 * PI * 195.0 * t) * thumpEnv * 0.28
            }

            for (n in notes.indices) {
                val start = starts[n]
                if (t >= start) {
                    val nt = t - start
                    val env = smoothEnvelope(nt, attack = 0.005, duration = durationSec - start) * exp(-nt * 7.5)
                    val freq = notes[n]
                    sample += (sin(2.0 * PI * freq * nt) * 0.80 + sin(2.0 * PI * freq * 2.0 * nt) * 0.20) * env * 0.20
                }
            }

            out[i] = toPcm16(sample)
        }
        return out
    }

    private fun smoothEnvelope(t: Double, attack: Double, duration: Double): Double {
        if (t < 0.0 || t >= duration) return 0.0
        val attackGain = if (t < attack) t / attack else 1.0
        val release = minOf(0.012, duration * 0.25)
        val remaining = duration - t
        val releaseGain = if (remaining < release) remaining / release else 1.0
        return attackGain * releaseGain
    }

    private fun toPcm16(value: Double): Short {
        val clamped = value.coerceIn(-0.98, 0.98)
        return (clamped * Short.MAX_VALUE).roundToInt().toShort()
    }

    companion object {
        private const val SAMPLE_RATE = 22_050
    }
}

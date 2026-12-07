package com.ticktockpasscode.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Zero-asset synthesized PCM AudioTrack SFX engine for Tick Tock Passcode.
 * Generates crisp tactical ticks, letter reveal blips, buzz alarms, defusal chimes,
 * and deep explosion booms in memory, with instant dead-quiet mute on buzz-in.
 */
class SoundEngine {
    private val sampleRate = 22050
    private val executor = Executors.newCachedThreadPool()
    private val activeTracks = CopyOnWriteArrayList<AudioTrack>()
    private val muted = AtomicBoolean(false)

    // Pre-synthesized PCM buffers (lightweight, ~100KB total in RAM)
    private val tickNormalPcm = synthTick(freq = 1150.0, durationMs = 45, amp = 0.45)
    private val tockNormalPcm = synthTick(freq = 880.0, durationMs = 45, amp = 0.40)
    private val tickUrgentPcm = synthTick(freq = 1650.0, durationMs = 65, amp = 0.65)
    private val tockUrgentPcm = synthTick(freq = 1320.0, durationMs = 65, amp = 0.60)
    private val letterRevealPcm = synthLetterReveal()
    private val buzzAlarmPcm = synthBuzzAlarm()
    private val defusalChimePcm = synthDefusalChime()
    private val explosionBoomPcm = synthExplosionBoom()

    private var tickToggle = false

    fun muteAll() {
        muted.set(true)
        stopAllActiveTracks()
    }

    fun unmute() {
        muted.set(false)
    }

    fun playTick(urgent: Boolean = false) {
        if (muted.get()) return
        tickToggle = !tickToggle
        val pcm = when {
            urgent && tickToggle -> tickUrgentPcm
            urgent && !tickToggle -> tockUrgentPcm
            tickToggle -> tickNormalPcm
            else -> tockNormalPcm
        }
        playPcmAsync(pcm)
    }

    fun playLetterReveal() {
        if (muted.get()) return
        playPcmAsync(letterRevealPcm)
    }

    fun playBuzzAlarm() {
        // Brief alert that plays only if not already muted; caller mutes right after or before
        if (muted.get()) return
        playPcmAsync(buzzAlarmPcm)
    }

    fun playDefusalChime() {
        muted.set(false)
        playPcmAsync(defusalChimePcm)
    }

    fun playExplosionBoom() {
        muted.set(false)
        stopAllActiveTracks()
        playPcmAsync(explosionBoomPcm)
    }

    fun release() {
        muted.set(true)
        stopAllActiveTracks()
        executor.shutdownNow()
    }

    private fun stopAllActiveTracks() {
        val snapshot = activeTracks.toList()
        activeTracks.clear()
        for (track in snapshot) {
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                    track.stop()
                }
                track.release()
            } catch (_: Throwable) {
                // Ignore cleanup races
            }
        }
    }

    private fun playPcmAsync(pcm: ShortArray) {
        executor.execute {
            if (muted.get()) return@execute
            var track: AudioTrack? = null
            try {
                val byteLen = pcm.size * 2
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(byteLen.coerceAtLeast(2048))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(pcm, 0, pcm.size)
                if (muted.get()) {
                    track.release()
                    return@execute
                }
                activeTracks.add(track)
                track.play()
                val durationMs = (pcm.size * 1000L) / sampleRate + 40L
                Thread.sleep(durationMs)
            } catch (_: Throwable) {
                // Interrupted or muted
            } finally {
                track?.let { t ->
                    activeTracks.remove(t)
                    try {
                        t.stop()
                        t.release()
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    private fun synthTick(freq: Double, durationMs: Int, amp: Double): ShortArray {
        val count = (sampleRate * durationMs) / 1000
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val env = exp(-t * 65.0)
            val click = sin(2.0 * PI * freq * t) + 0.35 * sin(2.0 * PI * (freq * 2.1) * t)
            out[i] = (click * env * amp * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun synthLetterReveal(): ShortArray {
        val durationMs = 150
        val count = (sampleRate * durationMs) / 1000
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val progress = i.toDouble() / count
            val freq = if (progress < 0.45) 740.0 else 1174.66 // F#5 -> D6 crisp LCD chirp
            val env = exp(-t * 14.0) * (if (i < 120) i / 120.0 else 1.0)
            val s = sin(2.0 * PI * freq * t) * 0.7 + sin(2.0 * PI * freq * 2.0 * t) * 0.2
            out[i] = (s * env * 0.55 * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun synthBuzzAlarm(): ShortArray {
        val durationMs = 240
        val count = (sampleRate * durationMs) / 1000
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val freq = 920.0 + 280.0 * sin(2.0 * PI * 18.0 * t)
            val env = (1.0 - (i.toDouble() / count) * 0.35)
            // Mildly clipped square-ish tactical klaxon
            val raw = sin(2.0 * PI * freq * t)
            val shaped = (raw * 1.6).coerceIn(-1.0, 1.0)
            out[i] = (shaped * env * 0.55 * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun synthDefusalChime(): ShortArray {
        // Ascending tactical major 7th arpeggio: C5, E5, G5, C6
        val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50)
        val noteDurMs = 130
        val tailMs = 320
        val totalMs = notes.size * noteDurMs + tailMs
        val count = (sampleRate * totalMs) / 1000
        val out = ShortArray(count)

        for (n in notes.indices) {
            val startIdx = (sampleRate * n * noteDurMs) / 1000
            val freq = notes[n]
            val durSamples = (sampleRate * (noteDurMs + tailMs)) / 1000
            for (j in 0 until durSamples) {
                val idx = startIdx + j
                if (idx >= count) break
                val t = j.toDouble() / sampleRate
                val env = exp(-t * 6.5) * (if (j < 100) j / 100.0 else 1.0)
                val tone = sin(2.0 * PI * freq * t) * 0.75 + sin(2.0 * PI * freq * 2.0 * t) * 0.15
                val mixed = out[idx] + (tone * env * 0.35 * Short.MAX_VALUE).toInt()
                out[idx] = mixed.coerceIn(-32767, 32767).toShort()
            }
        }
        return out
    }

    private fun synthExplosionBoom(): ShortArray {
        val durationMs = 1150
        val count = (sampleRate * durationMs) / 1000
        val out = ShortArray(count)
        val rng = Random(42)
        var lpNoise = 0.0
        var phase = 0.0

        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            // Sub-bass frequency drop from 140Hz down to 28Hz
            val bassFreq = 28.0 + 112.0 * exp(-t * 5.2)
            phase += 2.0 * PI * bassFreq / sampleRate
            val bass = sin(phase) * exp(-t * 2.6)

            // Low-pass filtered blast noise
            val white = rng.nextDouble(-1.0, 1.0)
            val cutoff = 0.25 * exp(-t * 2.8) + 0.03
            lpNoise += cutoff * (white - lpNoise)
            val blast = lpNoise * exp(-t * 3.1) * 1.9

            // Initial punch crack
            val crack = if (t < 0.04) white * (1.0 - t / 0.04) * 0.9 else 0.0

            val sample = (bass * 0.75 + blast * 0.85 + crack * 0.5).coerceIn(-1.0, 1.0)
            out[i] = (sample * 0.92 * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }
}

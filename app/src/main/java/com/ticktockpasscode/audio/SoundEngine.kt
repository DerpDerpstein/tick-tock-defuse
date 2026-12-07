package com.ticktockpasscode.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Hybrid PCM AudioTrack SFX engine for Tick Tock Defuse.
 * Uses realistic sampled mechanical tick/tock WAV clips from assets (with urgent
 * pitch/gain variants) alongside synthesized letter reveal blips, buzz alarms,
 * defusal chimes, and deep explosion booms in memory, with instant dead-quiet mute on buzz-in.
 */
class SoundEngine(context: Context) {
    private val appContext = context.applicationContext
    private val sampleRate = 22050
    private val executor = Executors.newCachedThreadPool()
    private val musicScheduler = Executors.newSingleThreadScheduledExecutor()
    private val activeTracks = CopyOnWriteArrayList<AudioTrack>()
    private val muted = AtomicBoolean(false)

    private val musicLock = Any()
    private var currentMusicPlayer: MediaPlayer? = null
    private var currentMusicTag: String? = null
    private var currentMusicVolume: Float = 0.70f
    private var fadingOutPlayer: MediaPlayer? = null
    private var delayedMusicFuture: ScheduledFuture<*>? = null
    private var fadeInFuture: ScheduledFuture<*>? = null
    private var fadeOutFuture: ScheduledFuture<*>? = null

    private val gameplayTracks = listOf(
        "audio/game_music.m4a",
        "audio/game_music_2.m4a",
        "audio/game_music_3.m4a",
        "audio/lobby_music.m4a"
    )
    private var gameplayTrackIndex = 0
    private var currentRoundTrackAsset = gameplayTracks[0]

    // Preloaded PCM buffers (realistic tick/tock/beep samples + synthesized SFX in RAM)
    private val tickNormalPcm = loadWavAssetPcm(appContext, "audio/tick.wav")
        ?: synthTick(freq = 1150.0, durationMs = 45, amp = 0.45)
    private val tockNormalPcm = loadWavAssetPcm(appContext, "audio/tock.wav")
        ?: synthTick(freq = 880.0, durationMs = 45, amp = 0.40)
    private val tickUrgentPcm = makeUrgentVariant(tickNormalPcm, pitchRatio = 1.12, gain = 1.25)
    private val tockUrgentPcm = makeUrgentVariant(tockNormalPcm, pitchRatio = 1.12, gain = 1.25)
    private val letterRevealPcm = synthLetterReveal()
    private val buzzAlarmPcm = synthBuzzAlarm()
    private val defusalChimePcm = synthDefusalChime()
    private val defuseBeepPcm = loadWavAssetPcm(appContext, "audio/defuse_beep.wav")
        ?: defusalChimePcm
    private val explosionBoomPcm = synthExplosionBoom()

    private var tickToggle = false

    fun muteAll() {
        muted.set(true)
        stopAllActiveTracks()
        stopMusic()
    }

    fun unmute() {
        muted.set(false)
    }

    fun playLobbyMusic() {
        synchronized(musicLock) {
            if (currentMusicTag == "lobby" && currentMusicPlayer?.isPlaying == true) return
            crossfadeOutCurrentLocked(durationMs = 1000L)
            val mp = createAssetMediaPlayer("audio/lobby_music.m4a", volume = 0.0f, looping = true) ?: return
            currentMusicPlayer = mp
            currentMusicTag = "lobby"
            currentMusicVolume = 0.70f
            mp.start()
            startFadeInLocked(mp, targetVolume = 0.70f, durationMs = 1200L)
        }
    }

    fun playMissionCompleteMusic() {
        synchronized(musicLock) {
            if (currentMusicTag == "podium" && currentMusicPlayer?.isPlaying == true) return
            crossfadeOutCurrentLocked(durationMs = 900L)
            val mp = createAssetMediaPlayer("audio/mission_complete.m4a", volume = 0.0f, looping = true) ?: return
            currentMusicPlayer = mp
            currentMusicTag = "podium"
            currentMusicVolume = 0.70f
            mp.start()
            startFadeInLocked(mp, targetVolume = 0.70f, durationMs = 1000L)
        }
    }

    /**
     * Cycles through 4 stereo gameplay tracks at 70% volume, timed so the track ends
     * right when the round countdown hits 0. Smoothly crossfades out any previous music
     * and fades the new gameplay track in over 1.8s so mid-song starts feel seamless.
     * If the remaining countdown is longer than the track, plays silence at the start.
     */
    fun startRoundMusic(remainingSeconds: Int, advanceTrack: Boolean = true) {
        synchronized(musicLock) {
            if (muted.get()) {
                stopMusicLocked()
                return
            }
            if (advanceTrack) {
                currentRoundTrackAsset = gameplayTracks[gameplayTrackIndex % gameplayTracks.size]
                gameplayTrackIndex = (gameplayTrackIndex + 1) % gameplayTracks.size
            }
            crossfadeOutCurrentLocked(durationMs = 1400L)
            val mp = createAssetMediaPlayer(currentRoundTrackAsset, volume = 0.0f, looping = false) ?: return
            val songDurationMs = mp.duration.toLong().coerceAtLeast(1000L)
            val remainingMs = remainingSeconds.coerceAtLeast(1) * 1000L
            currentMusicPlayer = mp
            currentMusicTag = "round"
            currentMusicVolume = 0.70f

            if (remainingMs <= songDurationMs) {
                val seekMs = (songDurationMs - remainingMs).toInt().coerceIn(0, (songDurationMs - 100L).toInt().coerceAtLeast(0))
                mp.seekTo(seekMs)
                mp.start()
                startFadeInLocked(mp, targetVolume = 0.70f, durationMs = 1800L)
            } else {
                val delayMs = remainingMs - songDurationMs
                delayedMusicFuture = musicScheduler.schedule({
                    synchronized(musicLock) {
                        if (!muted.get() && currentMusicPlayer === mp && currentMusicTag == "round") {
                            try {
                                mp.seekTo(0)
                                mp.setVolume(0.0f, 0.0f)
                                mp.start()
                                startFadeInLocked(mp, targetVolume = 0.70f, durationMs = 1800L)
                            } catch (_: Throwable) {
                            }
                        }
                    }
                }, delayMs, TimeUnit.MILLISECONDS)
            }
        }
    }

    fun stopMusic() {
        synchronized(musicLock) {
            stopMusicLocked()
        }
    }

    private fun crossfadeOutCurrentLocked(durationMs: Long) {
        delayedMusicFuture?.cancel(false)
        delayedMusicFuture = null
        fadeInFuture?.cancel(false)
        fadeInFuture = null
        releaseFadingOutLocked()

        val oldMp = currentMusicPlayer
        val startVol = currentMusicVolume
        currentMusicPlayer = null
        currentMusicTag = null

        if (oldMp == null) return
        val isPlaying = try { oldMp.isPlaying } catch (_: Throwable) { false }
        if (!isPlaying || durationMs <= 0L) {
            safeReleasePlayer(oldMp)
            return
        }

        fadingOutPlayer = oldMp
        val steps = 20
        val stepMs = (durationMs / steps).coerceAtLeast(25L)
        var step = 0
        fadeOutFuture = musicScheduler.scheduleAtFixedRate({
            synchronized(musicLock) {
                if (fadingOutPlayer !== oldMp) {
                    fadeOutFuture?.cancel(false)
                    return@synchronized
                }
                step++
                val frac = (1f - step.toFloat() / steps.toFloat()).coerceIn(0f, 1f)
                val vol = startVol * frac
                try {
                    if (step >= steps) {
                        fadeOutFuture?.cancel(false)
                        fadeOutFuture = null
                        fadingOutPlayer = null
                        safeReleasePlayer(oldMp)
                    } else {
                        oldMp.setVolume(vol, vol)
                    }
                } catch (_: Throwable) {
                    fadeOutFuture?.cancel(false)
                    fadeOutFuture = null
                    fadingOutPlayer = null
                    safeReleasePlayer(oldMp)
                }
            }
        }, stepMs, stepMs, TimeUnit.MILLISECONDS)
    }

    private fun startFadeInLocked(mp: MediaPlayer, targetVolume: Float, durationMs: Long) {
        fadeInFuture?.cancel(false)
        val steps = 24
        val stepMs = (durationMs / steps).coerceAtLeast(30L)
        var step = 0
        fadeInFuture = musicScheduler.scheduleAtFixedRate({
            synchronized(musicLock) {
                if (muted.get() || currentMusicPlayer !== mp) {
                    fadeInFuture?.cancel(false)
                    return@synchronized
                }
                step++
                val frac = (step.toFloat() / steps.toFloat()).coerceIn(0f, 1f)
                val vol = targetVolume * frac
                try {
                    mp.setVolume(vol, vol)
                    if (step >= steps) {
                        fadeInFuture?.cancel(false)
                        fadeInFuture = null
                    }
                } catch (_: Throwable) {
                    fadeInFuture?.cancel(false)
                    fadeInFuture = null
                }
            }
        }, stepMs, stepMs, TimeUnit.MILLISECONDS)
    }

    private fun releaseFadingOutLocked() {
        fadeOutFuture?.cancel(false)
        fadeOutFuture = null
        fadingOutPlayer?.let { old ->
            fadingOutPlayer = null
            safeReleasePlayer(old)
        }
    }

    private fun safeReleasePlayer(mp: MediaPlayer) {
        try {
            if (mp.isPlaying) mp.stop()
        } catch (_: Throwable) {
        }
        try {
            mp.release()
        } catch (_: Throwable) {
        }
    }

    private fun stopMusicLocked() {
        delayedMusicFuture?.cancel(false)
        delayedMusicFuture = null
        fadeInFuture?.cancel(false)
        fadeInFuture = null
        releaseFadingOutLocked()
        currentMusicTag = null
        currentMusicPlayer?.let { mp ->
            currentMusicPlayer = null
            safeReleasePlayer(mp)
        }
    }

    private fun createAssetMediaPlayer(assetPath: String, volume: Float, looping: Boolean): MediaPlayer? {
        return try {
            appContext.assets.openFd(assetPath).use { afd ->
                MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    isLooping = looping
                    setVolume(volume, volume)
                    prepare()
                }
            }
        } catch (_: Throwable) {
            null
        }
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

    fun playDefusedSequence() {
        muted.set(false)
        stopAllActiveTracks()
        synchronized(musicLock) {
            stopMusicLocked()
            val mp = createAssetMediaPlayer("audio/bomb_defused.m4a", volume = 0.65f, looping = false)
            if (mp != null) {
                currentMusicPlayer = mp
                currentMusicTag = "defused"
                currentMusicVolume = 0.65f
                mp.start()
            }
        }
        playPcmAsync(defuseBeepPcm)
    }

    fun playExplosionBoom() {
        muted.set(false)
        stopAllActiveTracks()
        synchronized(musicLock) {
            stopMusicLocked()
            val mp = createAssetMediaPlayer("audio/bomb_blown.m4a", volume = 0.60f, looping = false)
            if (mp != null) {
                currentMusicPlayer = mp
                currentMusicTag = "blown"
                currentMusicVolume = 0.60f
                mp.start()
            }
        }
        playPcmAsync(explosionBoomPcm)
    }

    fun release() {
        muted.set(true)
        stopAllActiveTracks()
        stopMusic()
        executor.shutdownNow()
        musicScheduler.shutdownNow()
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

    private fun loadWavAssetPcm(context: Context, assetPath: String): ShortArray? {
        return try {
            val bytes = context.assets.open(assetPath).use { it.readBytes() }
            if (bytes.size < 44) return null
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            // Walk RIFF chunks starting after 12-byte RIFF/WAVE header to locate "data"
            var offset = 12
            while (offset + 8 <= bytes.size) {
                val id0 = bytes[offset].toInt().toChar()
                val id1 = bytes[offset + 1].toInt().toChar()
                val id2 = bytes[offset + 2].toInt().toChar()
                val id3 = bytes[offset + 3].toInt().toChar()
                val chunkSize = bb.getInt(offset + 4)
                val dataStart = offset + 8
                if (id0 == 'd' && id1 == 'a' && id2 == 't' && id3 == 'a') {
                    val safeLen = chunkSize.coerceIn(0, bytes.size - dataStart)
                    val sampleCount = safeLen / 2
                    val out = ShortArray(sampleCount)
                    bb.position(dataStart)
                    for (i in 0 until sampleCount) {
                        out[i] = bb.short
                    }
                    return out
                }
                if (chunkSize < 0) break
                offset = dataStart + chunkSize + (chunkSize and 1)
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun makeUrgentVariant(source: ShortArray, pitchRatio: Double, gain: Double): ShortArray {
        if (source.isEmpty()) return source
        val outLen = (source.size / pitchRatio).toInt().coerceAtLeast(1)
        val out = ShortArray(outLen)
        for (i in 0 until outLen) {
            val srcPos = i * pitchRatio
            val idx = srcPos.toInt()
            val frac = srcPos - idx
            val s0 = source[idx.coerceAtMost(source.lastIndex)].toDouble()
            val s1 = source[(idx + 1).coerceAtMost(source.lastIndex)].toDouble()
            val interp = s0 + (s1 - s0) * frac
            out[i] = (interp * gain).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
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

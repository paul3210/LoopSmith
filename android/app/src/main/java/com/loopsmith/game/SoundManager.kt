package com.loopsmith.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

enum class AudioThemeId {
    OBSIDIAN_SLATE,
    DAYLIGHT_PAPER,
    BRUSHED_BRASS,
    DEEP_SEA_GLASS
}

private enum class AudioTimbre {
    GLASS,
    MARIMBA,
    RHODES,
    VIBRAPHONE
}

private class AudioThemeProfile(
    val scale: FloatArray,
    val trailScale: FloatArray,
    val waveChord: FloatArray,
    val syncChord: FloatArray,
    val dualChord: FloatArray,
    val prismChord: FloatArray,
    val fanfare: FloatArray,
    val timbre: AudioTimbre
)

class SoundManager {

    private val sampleRate = 22050
    private val muted = AtomicBoolean(false)
    private val released = AtomicBoolean(false)
    private val activeTheme = AtomicReference(AudioThemeId.OBSIDIAN_SLATE)
    private val executor: ExecutorService = Executors.newFixedThreadPool(3)
    private val activeTracks = CopyOnWriteArrayList<AudioTrack>()
    private val maxPolyphony = 10

    private val profiles: Map<AudioThemeId, AudioThemeProfile> = mapOf(
        AudioThemeId.OBSIDIAN_SLATE to AudioThemeProfile(
            scale = floatArrayOf(523.25f, 587.33f, 659.25f, 783.99f, 880.0f, 1046.5f, 1174.66f, 1318.51f, 1567.98f, 1760.0f),
            trailScale = floatArrayOf(440.00f, 493.88f, 554.37f, 659.25f, 739.99f, 880.00f, 987.77f, 1108.73f),
            waveChord = floatArrayOf(261.63f, 392.0f, 493.88f, 587.33f, 659.25f),
            syncChord = floatArrayOf(523.25f, 783.99f, 1046.5f),
            dualChord = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.5f, 1567.98f),
            prismChord = floatArrayOf(1046.5f, 1318.51f, 1567.98f, 2093.0f, 2637.02f),
            fanfare = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.5f, 1318.51f),
            timbre = AudioTimbre.GLASS
        ),
        AudioThemeId.DAYLIGHT_PAPER to AudioThemeProfile(
            scale = floatArrayOf(392.0f, 440.0f, 493.88f, 587.33f, 659.25f, 783.99f, 880.0f, 987.77f, 1174.66f, 1318.51f),
            trailScale = floatArrayOf(392.0f, 440.0f, 493.88f, 587.33f, 659.25f, 783.99f, 880.0f, 987.77f),
            waveChord = floatArrayOf(196.0f, 293.66f, 369.99f, 440.0f, 493.88f),
            syncChord = floatArrayOf(392.0f, 587.33f, 783.99f),
            dualChord = floatArrayOf(392.0f, 493.88f, 587.33f, 783.99f, 1174.66f),
            prismChord = floatArrayOf(783.99f, 987.77f, 1174.66f, 1567.98f, 1975.53f),
            fanfare = floatArrayOf(392.0f, 493.88f, 587.33f, 783.99f, 987.77f),
            timbre = AudioTimbre.MARIMBA
        ),
        AudioThemeId.BRUSHED_BRASS to AudioThemeProfile(
            scale = floatArrayOf(349.23f, 392.0f, 440.0f, 523.25f, 587.33f, 698.46f, 783.99f, 880.0f, 1046.5f, 1174.66f),
            trailScale = floatArrayOf(349.23f, 392.0f, 440.0f, 523.25f, 587.33f, 698.46f, 783.99f, 880.0f),
            waveChord = floatArrayOf(174.61f, 220.0f, 261.63f, 329.63f, 392.0f),
            syncChord = floatArrayOf(349.23f, 440.0f, 523.25f),
            dualChord = floatArrayOf(261.63f, 349.23f, 440.0f, 523.25f, 659.25f),
            prismChord = floatArrayOf(698.46f, 880.0f, 1046.5f, 1318.51f, 1567.98f),
            fanfare = floatArrayOf(349.23f, 440.0f, 523.25f, 659.25f, 783.99f),
            timbre = AudioTimbre.RHODES
        ),
        AudioThemeId.DEEP_SEA_GLASS to AudioThemeProfile(
            scale = floatArrayOf(293.66f, 349.23f, 392.0f, 440.0f, 523.25f, 587.33f, 698.46f, 783.99f, 880.0f, 1046.5f),
            trailScale = floatArrayOf(293.66f, 349.23f, 392.0f, 440.0f, 523.25f, 587.33f, 698.46f, 783.99f),
            waveChord = floatArrayOf(146.83f, 220.0f, 261.63f, 349.23f, 440.0f),
            syncChord = floatArrayOf(293.66f, 440.0f, 523.25f),
            dualChord = floatArrayOf(293.66f, 349.23f, 440.0f, 587.33f, 880.0f),
            prismChord = floatArrayOf(587.33f, 783.99f, 880.0f, 1174.66f, 1567.98f),
            fanfare = floatArrayOf(293.66f, 392.0f, 440.0f, 523.25f, 698.46f),
            timbre = AudioTimbre.VIBRAPHONE
        )
    )

    // Pre-synthesized static buffers for zero-latency recurring FX
    private val gameOverThudBuffer: ShortArray = synthesizeGameOverThud(durationSec = 0.42f, amplitude = 0.50f)
    private val emptyLoopBuffer: ShortArray = synthesizeSineTriangle(
        freqStart = 240f,
        freqEnd = 130f,
        durationSec = 0.12f,
        amplitude = 0.20f,
        triangleMix = 0.55f
    )
    private val startTransitionBuffer: ShortArray = synthesizeStartTransition(durationSec = 0.19f, amplitude = 0.34f)
    private val uiTapBuffer: ShortArray = synthesizeSineTriangle(
        freqStart = 680f,
        freqEnd = 520f,
        durationSec = 0.032f,
        amplitude = 0.14f,
        triangleMix = 0.28f
    )

    private val trailTickBuffersByTheme: Map<AudioThemeId, Array<ShortArray>> =
        profiles.mapValues { (_, p) ->
            Array(p.trailScale.size) { idx ->
                synthesizeSineTriangle(
                    freqStart = p.trailScale[idx],
                    freqEnd = p.trailScale[idx] * 1.035f,
                    durationSec = 0.028f,
                    amplitude = 0.15f,
                    triangleMix = if (p.timbre == AudioTimbre.MARIMBA) 0.65f else 0.30f
                )
            }
        }

    private val fanfareBuffersByTheme: Map<AudioThemeId, ShortArray> =
        profiles.mapValues { (_, p) ->
            synthesizeThemedArpeggio(
                frequencies = p.fanfare,
                stepGapSec = 0.048f,
                noteDurationSec = 0.30f,
                amplitude = 0.38f,
                timbre = p.timbre
            )
        }

    private fun currentProfile(): AudioThemeProfile =
        profiles[activeTheme.get()] ?: profiles.getValue(AudioThemeId.OBSIDIAN_SLATE)

    fun setTheme(themeId: AudioThemeId) {
        activeTheme.set(themeId)
    }

    fun getTheme(): AudioThemeId = activeTheme.get()

    fun isMuted(): Boolean = muted.get()

    fun setMuted(isMuted: Boolean) {
        muted.set(isMuted)
    }

    fun toggleMute(): Boolean {
        val next = !muted.get()
        muted.set(next)
        return next
    }

    fun playUiTap() {
        if (muted.get() || released.get()) return
        playBufferAsync(uiTapBuffer)
    }

    fun playTrailTick(stepIndex: Int) {
        if (muted.get() || released.get()) return
        val buffers = trailTickBuffersByTheme[activeTheme.get()]
            ?: trailTickBuffersByTheme.getValue(AudioThemeId.OBSIDIAN_SLATE)
        val idx = stepIndex.coerceIn(0, buffers.lastIndex)
        playBufferAsync(buffers[idx])
    }

    fun playPopChime(combo: Int, nodeCount: Int, isChainPulse: Boolean) {
        if (muted.get() || released.get()) return
        val p = currentProfile()
        val offset = (combo - 1).coerceIn(0, 4)
        val count = if (isChainPulse) nodeCount.coerceIn(4, 6) else nodeCount.coerceIn(1, 5)

        executor.execute {
            if (muted.get() || released.get()) return@execute
            val scaled = FloatArray(count) { i ->
                p.scale[(offset + i).coerceAtMost(p.scale.lastIndex)]
            }
            val pcm = synthesizeThemedArpeggio(
                frequencies = scaled,
                stepGapSec = 0.032f,
                noteDurationSec = 0.34f,
                amplitude = 0.33f,
                timbre = p.timbre
            )
            playPcmBlocking(pcm)
        }
    }

    fun playPrismShimmer() {
        if (muted.get() || released.get()) return
        val p = currentProfile()
        executor.execute {
            if (muted.get() || released.get()) return@execute
            val pcm = synthesizeThemedArpeggio(
                frequencies = p.prismChord,
                stepGapSec = 0.026f,
                noteDurationSec = 0.44f,
                amplitude = 0.28f,
                timbre = AudioTimbre.GLASS
            )
            playPcmBlocking(pcm)
        }
    }

    fun playDualSyncChord() {
        if (muted.get() || released.get()) return
        val p = currentProfile()
        executor.execute {
            if (muted.get() || released.get()) return@execute
            val pcm = synthesizeThemedArpeggio(
                frequencies = p.dualChord,
                stepGapSec = 0.028f,
                noteDurationSec = 0.50f,
                amplitude = 0.32f,
                timbre = p.timbre
            )
            playPcmBlocking(pcm)
        }
    }

    fun playGrazeTick(combo: Int) {
        if (muted.get() || released.get()) return
        val lift = 1f + (combo - 1).coerceIn(0, 4) * 0.055f

        executor.execute {
            if (muted.get() || released.get()) return@execute
            val pcm = synthesizeSineTriangle(
                freqStart = 1480f * lift,
                freqEnd = 1120f * lift,
                durationSec = 0.068f,
                amplitude = 0.22f,
                triangleMix = 0.32f
            )
            playPcmBlocking(pcm)
        }
    }

    fun playLassoShatterThud() {
        if (muted.get() || released.get()) return
        executor.execute {
            if (muted.get() || released.get()) return@execute
            val pcm = synthesizeSineTriangle(
                freqStart = 132f,
                freqEnd = 42f,
                durationSec = 0.24f,
                amplitude = 0.40f,
                triangleMix = 0.50f
            )
            playPcmBlocking(pcm)
        }
    }

    fun playWaveChord() {
        if (muted.get() || released.get()) return
        val p = currentProfile()
        executor.execute {
            if (muted.get() || released.get()) return@execute
            val pcm = synthesizeThemedArpeggio(
                frequencies = p.waveChord,
                stepGapSec = 0.042f,
                noteDurationSec = 0.72f,
                amplitude = 0.24f,
                timbre = p.timbre
            )
            playPcmBlocking(pcm)
        }
    }

    fun playPulseTick() {
        if (muted.get() || released.get()) return
        executor.execute {
            if (muted.get() || released.get()) return@execute
            val pcm = synthesizeSineTriangle(
                freqStart = 640f,
                freqEnd = 420f,
                durationSec = 0.042f,
                amplitude = 0.10f,
                triangleMix = 0.20f
            )
            playPcmBlocking(pcm)
        }
    }

    fun playSyncChime(syncLevel: Int) {
        if (muted.get() || released.get()) return
        val p = currentProfile()
        val lift = 2.0.pow(((syncLevel - 1).coerceIn(0, 4) * 2.0) / 12.0).toFloat()
        executor.execute {
            if (muted.get() || released.get()) return@execute
            val lifted = FloatArray(p.syncChord.size) { i -> p.syncChord[i] * lift }
            val pcm = synthesizeThemedArpeggio(
                frequencies = lifted,
                stepGapSec = 0.025f,
                noteDurationSec = 0.36f,
                amplitude = 0.28f,
                timbre = p.timbre
            )
            playPcmBlocking(pcm)
        }
    }

    fun playFeverFanfare() {
        if (muted.get() || released.get()) return
        val buf = fanfareBuffersByTheme[activeTheme.get()]
            ?: fanfareBuffersByTheme.getValue(AudioThemeId.OBSIDIAN_SLATE)
        playBufferAsync(buf)
    }

    fun playGameOverThud() {
        if (muted.get() || released.get()) return
        playBufferAsync(gameOverThudBuffer)
    }

    fun playEmptyLoop() {
        if (muted.get() || released.get()) return
        playBufferAsync(emptyLoopBuffer)
    }

    fun playStartTransition() {
        if (muted.get() || released.get()) return
        playBufferAsync(startTransitionBuffer)
    }

    private fun playBufferAsync(samples: ShortArray) {
        if (muted.get() || released.get()) return
        executor.execute {
            if (!muted.get() && !released.get()) {
                playPcmBlocking(samples)
            }
        }
    }

    private fun playPcmBlocking(samples: ShortArray) {
        if (released.get() || samples.isEmpty()) return

        while (activeTracks.size >= maxPolyphony) {
            val oldest = activeTracks.firstOrNull() ?: break
            activeTracks.remove(oldest)
            safeReleaseTrack(oldest)
        }

        val byteSize = samples.size * 2
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        var track: AudioTrack? = null
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(byteSize)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                return
            }

            track.write(samples, 0, samples.size)
            activeTracks.add(track)
            track.play()

            val sleepMs = ((samples.size.toFloat() / sampleRate) * 1000f).toLong() + 25L
            Thread.sleep(sleepMs)
        } catch (_: Throwable) {
            // AudioTrack interrupted during lifecycle tear-down
        } finally {
            if (track != null) {
                activeTracks.remove(track)
                safeReleaseTrack(track)
            }
        }
    }

    private fun safeReleaseTrack(track: AudioTrack) {
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
        } catch (_: IllegalStateException) {
        }
        try {
            track.release()
        } catch (_: Throwable) {
        }
    }

    fun release() {
        released.set(true)
        for (track in activeTracks) {
            safeReleaseTrack(track)
        }
        activeTracks.clear()
        executor.shutdownNow()
    }

    private fun synthesizeSineTriangle(
        freqStart: Float,
        freqEnd: Float,
        durationSec: Float,
        amplitude: Float,
        triangleMix: Float
    ): ShortArray {
        val count = (sampleRate * durationSec).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        var phase = 0.0
        val attackSamples = (count * 0.08f).toInt().coerceAtLeast(1)

        for (i in 0 until count) {
            val t = i.toFloat() / count
            val freq = freqStart + (freqEnd - freqStart) * t
            phase += (2.0 * PI * freq) / sampleRate
            val norm = ((phase / (2.0 * PI)) % 1.0 + 1.0) % 1.0
            val sine = sin(phase)
            val tri = 1.0 - 4.0 * abs(norm - 0.5)
            val wave = sine * (1.0 - triangleMix) + tri * triangleMix

            val attackEnv = if (i < attackSamples) i.toFloat() / attackSamples else 1f
            val decayEnv = exp((-5.2 * t)).toFloat()
            val sampleVal = (wave * amplitude * attackEnv * decayEnv).coerceIn(-1.0, 1.0)
            out[i] = (sampleVal * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthesizeThemedArpeggio(
        frequencies: FloatArray,
        stepGapSec: Float,
        noteDurationSec: Float,
        amplitude: Float,
        timbre: AudioTimbre
    ): ShortArray {
        val gapSamples = (sampleRate * stepGapSec).toInt()
        val noteSamples = (sampleRate * noteDurationSec).toInt()
        val total = gapSamples * (frequencies.size - 1).coerceAtLeast(0) + noteSamples
        val mix = FloatArray(total)
        val attack = (sampleRate * if (timbre == AudioTimbre.MARIMBA) 0.003f else 0.006f).toInt().coerceAtLeast(1)

        for (nIdx in frequencies.indices) {
            val offset = nIdx * gapSamples
            val freq = frequencies[nIdx]
            var phase = 0.0

            for (i in 0 until noteSamples) {
                val t = i.toFloat() / noteSamples
                phase += (2.0 * PI * freq) / sampleRate
                val norm = ((phase / (2.0 * PI)) % 1.0 + 1.0) % 1.0
                val sine = sin(phase)
                val tri = 1.0 - 4.0 * abs(norm - 0.5)

                val wave = when (timbre) {
                    AudioTimbre.GLASS -> {
                        val over = sin(phase * 2.0) * 0.22 * (1.0 - t)
                        val shimmer = sin(phase * 3.0) * 0.08 * (1.0 - t)
                        0.72 * sine + 0.18 * tri + over + shimmer
                    }
                    AudioTimbre.MARIMBA -> {
                        val knock = sin(phase * 3.98) * 0.20 * exp((-14.0 * t))
                        0.32 * sine + 0.68 * tri + knock
                    }
                    AudioTimbre.RHODES -> {
                        val bell = sin(phase * 2.0) * 0.28 * exp((-7.5 * t))
                        val warmth = sin(phase * 0.5) * 0.10
                        0.78 * sine + 0.14 * tri + bell + warmth
                    }
                    AudioTimbre.VIBRAPHONE -> {
                        val tremolo = 0.84 + 0.16 * sin(2.0 * PI * 4.8 * (i.toDouble() / sampleRate))
                        val bar = sin(phase * 4.0) * 0.12 * exp((-10.0 * t))
                        (0.84 * sine + 0.16 * tri + bar) * tremolo
                    }
                }

                val decayRate = when (timbre) {
                    AudioTimbre.MARIMBA -> -8.8
                    AudioTimbre.RHODES -> -4.6
                    AudioTimbre.VIBRAPHONE -> -3.8
                    AudioTimbre.GLASS -> -5.4
                }
                val env = (if (i < attack) i.toFloat() / attack else 1f) * exp((decayRate * t)).toFloat()
                mix[offset + i] += (wave * amplitude * 0.55f * env).toFloat()
            }
        }

        val out = ShortArray(total)
        for (i in 0 until total) {
            out[i] = (mix[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthesizeGameOverThud(durationSec: Float, amplitude: Float): ShortArray {
        val count = (sampleRate * durationSec).toInt()
        val out = ShortArray(count)
        var phaseSub = 0.0
        var phaseTri = 0.0
        var rng = 0x4C4F4F50
        var lp = 0f

        for (i in 0 until count) {
            val t = i.toFloat() / count
            val fSub = 128f * exp((-5.8 * t)).toFloat() + 34f
            phaseSub += (2.0 * PI * fSub) / sampleRate
            phaseTri += (2.0 * PI * (fSub * 1.5)) / sampleRate

            val normTri = ((phaseTri / (2.0 * PI)) % 1.0 + 1.0) % 1.0
            val tri = 1.0 - 4.0 * abs(normTri - 0.5)

            rng = rng xor (rng shl 13)
            rng = rng xor (rng ushr 17)
            rng = rng xor (rng shl 5)
            val white = (rng and 0xFFFF) / 32768f - 1f
            lp = lp * 0.78f + white * 0.22f

            val env = exp((-5.0 * t)).toFloat()
            val sampleVal = ((sin(phaseSub) * 0.65 + tri * 0.25 + lp * 0.35) * amplitude * env)
                .coerceIn(-1.0, 1.0)
            out[i] = (sampleVal * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthesizeStartTransition(durationSec: Float, amplitude: Float): ShortArray {
        val count = (sampleRate * durationSec).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        var phaseSweep = 0.0
        var phaseChime = 0.0
        val clickSamples = (sampleRate * 0.016f).toInt().coerceAtLeast(1)

        for (i in 0 until count) {
            val t = i.toFloat() / count
            val sweepFreq = 260f + 720f * (t * t)
            phaseSweep += (2.0 * PI * sweepFreq) / sampleRate
            phaseChime += (2.0 * PI * 1046.5f) / sampleRate

            val clickEnv = if (i < clickSamples) (1f - i.toFloat() / clickSamples) else 0f
            val click = sin(2.0 * PI * 1850f * i / sampleRate) * clickEnv * 0.65

            val whooshEnv = (if (t < 0.12f) t / 0.12f else 1f) * exp((-6.2 * t)).toFloat()
            val whoosh = (sin(phaseSweep) * 0.72 + sin(phaseChime) * 0.28 * t) * whooshEnv

            val sampleVal = ((click + whoosh) * amplitude).coerceIn(-1.0, 1.0)
            out[i] = (sampleVal * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }
}

package com.loopsmith.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

class SoundManager {

    private val sampleRate = 22050
    private val muted = AtomicBoolean(false)
    private val released = AtomicBoolean(false)
    private val executor: ExecutorService = Executors.newFixedThreadPool(3)
    private val activeTracks = CopyOnWriteArrayList<AudioTrack>()
    private val maxPolyphony = 10

    // Pre-synthesized static buffers for zero-latency recurring FX
    private val trailTickBuffers: Array<ShortArray>
    private val feverFanfareBuffer: ShortArray
    private val gameOverThudBuffer: ShortArray
    private val emptyLoopBuffer: ShortArray
    private val startTransitionBuffer: ShortArray

    init {
        val pentatonic = floatArrayOf(440.00f, 493.88f, 554.37f, 659.25f, 739.99f, 880.00f, 987.77f, 1108.73f)
        trailTickBuffers = Array(pentatonic.size) { idx ->
            synthesizeSineTriangle(
                freqStart = pentatonic[idx],
                freqEnd = pentatonic[idx] * 1.04f,
                durationSec = 0.028f,
                amplitude = 0.18f,
                triangleMix = 0.35f
            )
        }
        feverFanfareBuffer = synthesizeArpeggio(
            frequencies = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.50f, 1318.51f),
            stepGapSec = 0.048f,
            noteDurationSec = 0.28f,
            amplitude = 0.40f
        )
        gameOverThudBuffer = synthesizeGameOverThud(durationSec = 0.42f, amplitude = 0.52f)
        emptyLoopBuffer = synthesizeSineTriangle(
            freqStart = 240f,
            freqEnd = 130f,
            durationSec = 0.12f,
            amplitude = 0.20f,
            triangleMix = 0.55f
        )
        startTransitionBuffer = synthesizeStartTransition(durationSec = 0.19f, amplitude = 0.34f)
    }

    fun isMuted(): Boolean = muted.get()

    fun setMuted(isMuted: Boolean) {
        muted.set(isMuted)
    }

    fun toggleMute(): Boolean {
        val next = !muted.get()
        muted.set(next)
        return next
    }

    fun playTrailTick(stepIndex: Int) {
        if (muted.get() || released.get()) return
        val idx = stepIndex.coerceIn(0, trailTickBuffers.lastIndex)
        playBufferAsync(trailTickBuffers[idx])
    }

    fun playPopChime(combo: Int, nodeCount: Int, isChainPulse: Boolean) {
        if (muted.get() || released.get()) return
        val pentatonic = floatArrayOf(523.25f, 587.33f, 659.25f, 783.99f, 880.00f, 1046.50f, 1174.66f, 1318.51f, 1567.98f, 1760.00f)
        val offset = (combo - 1).coerceIn(0, 4)
        val count = if (isChainPulse) nodeCount.coerceIn(4, 6) else nodeCount.coerceIn(1, 5)

        executor.execute {
            if (muted.get() || released.get()) return@execute
            val scaled = FloatArray(count) { i ->
                pentatonic[(offset + i).coerceAtMost(pentatonic.lastIndex)]
            }
            val pcm = synthesizeArpeggio(
                frequencies = scaled,
                stepGapSec = 0.032f,
                noteDurationSec = 0.32f,
                amplitude = 0.34f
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
                amplitude = 0.24f,
                triangleMix = 0.35f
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
                amplitude = 0.42f,
                triangleMix = 0.50f
            )
            playPcmBlocking(pcm)
        }
    }

    fun playWaveChord() {
        if (muted.get() || released.get()) return
        executor.execute {
            if (muted.get() || released.get()) return@execute
            val pcm = synthesizeArpeggio(
                frequencies = floatArrayOf(261.63f, 392.00f, 493.88f, 587.33f, 659.25f),
                stepGapSec = 0.040f,
                noteDurationSec = 0.72f,
                amplitude = 0.24f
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
        val lift = 2.0.pow(((syncLevel - 1).coerceIn(0, 4) * 2.0) / 12.0).toFloat()
        executor.execute {
            if (muted.get() || released.get()) return@execute
            val pcm = synthesizeArpeggio(
                frequencies = floatArrayOf(523.25f * lift, 783.99f * lift, 1046.50f * lift),
                stepGapSec = 0.025f,
                noteDurationSec = 0.36f,
                amplitude = 0.28f
            )
            playPcmBlocking(pcm)
        }
    }

    fun playFeverFanfare() {
        if (muted.get() || released.get()) return
        playBufferAsync(feverFanfareBuffer)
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

    private fun synthesizeArpeggio(
        frequencies: FloatArray,
        stepGapSec: Float,
        noteDurationSec: Float,
        amplitude: Float
    ): ShortArray {
        val gapSamples = (sampleRate * stepGapSec).toInt()
        val noteSamples = (sampleRate * noteDurationSec).toInt()
        val total = gapSamples * (frequencies.size - 1) + noteSamples
        val mix = FloatArray(total)
        val attack = (sampleRate * 0.005f).toInt().coerceAtLeast(1)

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
                val overtone = sin(phase * 2.0) * 0.20 * (1.0 - t)
                val wave = 0.7 * sine + 0.3 * tri + overtone
                val env = (if (i < attack) i.toFloat() / attack else 1f) * exp((-5.4 * t)).toFloat()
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

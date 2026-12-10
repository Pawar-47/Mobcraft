package com.terravox.mobcraft.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.min
import kotlin.math.sin

/**
 * Procedural synthesizer for footsteps, mining, placement, and crafting feedback —
 * the Android AudioTrack port of the prototype's Web Audio engine (audio.ts).
 * Zero external audio files — works completely offline.
 */
class SfxEngine {
    @Volatile
    private var muted = false

    private var track: AudioTrack? = null
    private val queue = ConcurrentLinkedQueue<ShortArray>()
    private var writerThread: Thread? = null

    companion object {
        private const val SAMPLE_RATE = 44100
    }

    fun setMuted(m: Boolean) {
        muted = m
    }

    fun isMuted(): Boolean = muted

    @Volatile
    private var disabled = false

    private fun ensureTrack(): AudioTrack? {
        if (muted || disabled) return null
        val t = track
        if (t != null) return t
        synchronized(this) {
            if (track == null) {
                // Audio is optional: a device that cannot open a stream must not kill the game
                try {
                    val minBuf = AudioTrack.getMinBufferSize(
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                    )
                    val newTrack = AudioTrack(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                        AudioFormat.Builder()
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build(),
                        maxOf(minBuf, 16384),
                        AudioTrack.MODE_STREAM,
                        0,
                    )
                    newTrack.play()
                    track = newTrack
                    val w = Thread({
                        val buf = ShortArray(4096)
                        while (!Thread.currentThread().isInterrupted) {
                            val pcm = queue.poll()
                            if (pcm == null) {
                                try {
                                    Thread.sleep(4)
                                } catch (e: InterruptedException) {
                                    return@Thread
                                }
                                continue
                            }
                            var offset = 0
                            while (offset < pcm.size) {
                                val n = minOf(buf.size, pcm.size - offset)
                                System.arraycopy(pcm, offset, buf, 0, n)
                                val written = try {
                                    newTrack.write(buf, 0, n)
                                } catch (e: IllegalStateException) {
                                    -1
                                }
                                if (written <= 0) break
                                offset += written
                            }
                        }
                    }, "terravox-sfx")
                    w.isDaemon = true
                    w.start()
                    writerThread = w
                } catch (e: Throwable) {
                    disabled = true
                    track = null
                    return null
                }
            }
            return track
        }
    }

    fun playStep(kind: String) {
        when (kind) {
            "stone" -> tone("triangle", 175.0 + Math.random() * 35, 65.0, 0.06, 0.06, 0.09)
            "water" -> tone("sine", 320.0 + Math.random() * 80, 140.0, 0.11, 0.07, 0.11)
            else -> tone("sine", 110.0 + Math.random() * 25, 48.0, 0.065, 0.055, 0.09)
        }
    }

    fun playMineHit(hardness: Double) {
        if (hardness > 1.8) {
            tone("square", 260.0 + Math.random() * 40, 70.0, 0.055, 0.07, 0.06)
        } else {
            tone("triangle", 155.0 + Math.random() * 40, 70.0, 0.055, 0.07, 0.06)
        }
    }

    fun playBreak(isRare: Boolean) {
        if (ensureTrack() == null) return
        // Noise crunch with a bandpass filter
        val bufSize = (SAMPLE_RATE * 0.09).toInt()
        val pcm = ShortArray(bufSize)
        val centerFreq = if (isRare) 950.0 else 480.0
        // Simple resonant biquad bandpass
        val w0 = 2.0 * Math.PI * centerFreq / SAMPLE_RATE
        val alpha = sin(w0) / (2.0 * 1.2) // Q = 1.2
        val b0 = alpha
        val b2 = -alpha
        val a0 = 1.0 + alpha
        val a1 = -2.0 * Math.cos(w0)
        val a2 = 1.0 - alpha
        val b0n = b0 / a0
        val b2n = b2 / a0
        val a1n = a1 / a0
        val a2n = a2 / a0
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
        for (i in 0 until bufSize) {
            val x0 = (Math.random() * 2 - 1) * (1.0 - i.toDouble() / bufSize)
            val y0 = b0n * (x0 - x2) + b2n * x0 - a1n * y1 - a2n * y2
            x2 = x1; x1 = x0
            y2 = y1; y1 = y0
            val s = (y0 * 2.4).coerceIn(-1.0, 1.0)
            pcm[i] = (s * Short.MAX_VALUE).toInt().toShort()
        }
        queue.add(pcm)

        if (isRare) {
            tone("sine", 660.0, 990.0, 0.16, 0.08, 0.18)
        }
    }

    fun playPlace() {
        tone("triangle", 210.0, 115.0, 0.06, 0.1, 0.075)
    }

    /** Short pickup "pop" like Minecraft item collection. */
    fun playPop() {
        tone("sine", 640.0 + Math.random() * 120.0, 300.0, 0.05, 0.09, 0.08)
    }

    fun playCraft() {
        val freqs = doubleArrayOf(523.25, 659.25, 783.99)
        for ((idx, freq) in freqs.withIndex()) {
            val delaySamples = (idx * 0.055 * SAMPLE_RATE).toInt()
            val dur = 0.18
            val total = delaySamples + (dur * SAMPLE_RATE).toInt()
            val pcm = ShortArray(total)
            var phase = 0.0
            val dPhase = 2.0 * Math.PI * freq / SAMPLE_RATE
            for (i in delaySamples until total) {
                val t = (i - delaySamples).toDouble() / SAMPLE_RATE
                val g = 0.07 * Math.exp(-t * 12.0)
                val s = sin(phase) * g
                pcm[i] = (s * Short.MAX_VALUE).toInt().toShort()
                phase += dPhase
            }
            if (ensureTrack() != null) queue.add(pcm)
        }
    }

    /** Distant thunder rumble for a lightning strike (filtered noise over a low sine). */
    fun playThunder() {
        if (ensureTrack() == null) return
        val n = (SAMPLE_RATE * 1.1).toInt()
        val pcm = ShortArray(n)
        var lowPass = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            lowPass += ((Math.random() * 2 - 1) - lowPass) * 0.035
            val env = Math.exp(-t * 2.2) * (1.0 - Math.exp(-t * 45.0))
            val rumble = sin(2.0 * Math.PI * 46.0 * t) * 0.35 * Math.exp(-t * 3.4)
            val s = (lowPass * 2.4 + rumble) * env * 0.55
            pcm[i] = (s.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
        queue.add(pcm)
    }

    /** Generic decaying oscillator sweep (exponential frequency + gain ramps). */
    private fun tone(type: String, f0: Double, f1: Double, sweepT: Double, gain: Double, dur: Double) {
        val trackRef = ensureTrack() ?: return
        val n = (dur * SAMPLE_RATE).toInt()
        val pcm = ShortArray(n)
        var phase = 0.0
        // Web Audio exponentialRampToValueAtTime(gain -> 0.001, dur) equivalent decay
        val decayK = Math.log(gain / 0.001) / dur
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = if (sweepT <= 0) 1.0 else min(1.0, t / sweepT)
            val f = f0 * Math.pow(f1 / f0, progress)
            val g = gain * Math.exp(-decayK * t)
            val s: Double = when (type) {
                "sine" -> sin(phase) * g
                "triangle" -> (2.0 / Math.PI * Math.asin(sin(phase))) * g
                else -> // square
                    (if (sin(phase) >= 0) 1.0 else -1.0) * g
            }
            pcm[i] = (s * Short.MAX_VALUE).toInt().toShort()
            phase += 2.0 * Math.PI * f / SAMPLE_RATE
            if (phase > 2.0 * Math.PI) phase -= 2.0 * Math.PI
        }
        queue.add(pcm)
    }

    fun release() {
        writerThread?.interrupt()
        track?.stop()
        track?.release()
        track = null
    }
}

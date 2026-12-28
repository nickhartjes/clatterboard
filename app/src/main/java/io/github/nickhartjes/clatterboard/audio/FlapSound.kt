package io.github.nickhartjes.clatterboard.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import io.github.nickhartjes.clatterboard.R
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt
import kotlin.random.Random

enum class Volume(val label: String, val gain: Float) {
    OFF("OFF", 0f),
    LOW("LOW", 0.35f),
    MEDIUM("MEDIUM", 0.7f),
    HIGH("HIGH", 1.2f),
}

/**
 * Plays one recorded flap hit for every flap that lands, placed at the exact sample where it lands
 * and panned to the module's position. The clatter of a busy board is the sum of those hits, just
 * like the real thing, rather than a loop.
 */
class FlapSound(context: Context, private val modules: Int, private val cols: Int) {
    @Volatile var volume = Volume.MEDIUM

    private val hits: FloatArray = context.resources.openRawResource(R.raw.flaps).use { input ->
        val wav = ByteBuffer.wrap(input.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        wav.position(WAV_HEADER)
        val pcm = wav.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        FloatArray(pcm.remaining()) { pcm.get(it) / 32768f }
    }
    private val hitCount = hits.size / HIT_LENGTH

    // Every module sounds slightly different, and always like itself.
    private val moduleRate = FloatArray(modules) { 0.86f + Random.nextFloat() * 0.26f }

    private val lock = Object()
    private var running = false
    private var thread: Thread? = null

    // Landings waiting for the mixer thread (guarded by lock).
    private val queueTime = LongArray(QUEUE)
    private val queueModule = IntArray(QUEUE)
    private var queued = 0

    /** Reports that a flap of [module] landed at [timeNs] (System.nanoTime base). */
    fun land(module: Int, timeNs: Long, last: Boolean) {
        enqueue(if (last) module + modules else module, timeNs)
    }

    private fun enqueue(code: Int, timeNs: Long) {
        if (volume == Volume.OFF) return
        synchronized(lock) {
            if (!running || queued == QUEUE) return
            queueTime[queued] = timeNs
            queueModule[queued] = code
            queued++
            lock.notifyAll()
        }
    }

    /** One heavy card dropping, at [pan] from 0 (left) to 1 (right). */
    fun strike(pan: Float, timeNs: Long) = enqueue(HEAVY + (pan * (cols - 1)).toInt(), timeNs)

    /** The stroke of the hour: heavy cards together, the lowest one from the middle. */
    fun toll(pan: Float, timeNs: Long) {
        val col = (pan * (cols - 1)).toInt()
        enqueue(DEEP + HEAVY + col, timeNs)
        enqueue(DEEP + HEAVY + cols / 2, timeNs + 4_000_000)
        enqueue(HEAVY + col, timeNs + 11_000_000)
    }

    fun start() {
        synchronized(lock) {
            if (running) return
            running = true
        }
        thread = Thread(::play, "flap-mixer").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    /** A TV that refuses this kind of output gets a silent board, not a crash. */
    private fun play() = try {
        mix()
    } catch (e: RuntimeException) {
        Log.w("FlapSound", "No sound", e)
    }

    fun stop() {
        synchronized(lock) {
            running = false
            queued = 0
            lock.notifyAll()
        }
        thread?.join(500)
        thread = null
    }

    private fun mix() {
        val format = AudioFormat.Builder()
            .setSampleRate(RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .build()
        val minimum = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        if (minimum <= 0) return // no audio output on this device
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minimum, BLOCK * 4 * 4))
            .build()

        val left = FloatArray(BLOCK)
        val right = FloatArray(BLOCK)
        val out = ShortArray(BLOCK * 2)
        val time = LongArray(QUEUE)
        val module = IntArray(QUEUE)

        val vPos = FloatArray(VOICES)
        val vEnd = IntArray(VOICES)
        val vRate = FloatArray(VOICES)
        val vLeft = FloatArray(VOICES)
        val vRight = FloatArray(VOICES)
        val vWait = IntArray(VOICES)
        var voices = 0

        var frame = 0L // next frame to be written
        var epochNs = 0L
        var epochFrame = 0L
        var playing = false
        var silentBlocks = 0

        try {
            while (true) {
                var n: Int
                synchronized(lock) {
                    if (running && queued == 0 && voices == 0 && silentBlocks > IDLE_BLOCKS) {
                        if (playing) {
                            track.pause()
                            track.flush()
                            playing = false
                        }
                        while (running && queued == 0) lock.wait()
                    }
                    if (!running) return
                    n = queued
                    queueTime.copyInto(time, 0, 0, n)
                    queueModule.copyInto(module, 0, 0, n)
                    queued = 0
                }
                if (!playing) {
                    track.play()
                    playing = true
                    silentBlocks = 0
                    if (n > 0) {
                        epochNs = time[0]
                        epochFrame = frame + LOOKAHEAD
                    }
                }

                for (i in 0 until n) {
                    var at = epochFrame + (time[i] - epochNs) * RATE / 1_000_000_000L
                    if (at < frame || at > frame + RATE / 4) {
                        // The audio and display clocks drifted apart; line them up again.
                        epochNs = time[i]
                        epochFrame = frame + LOOKAHEAD
                        at = epochFrame
                    }
                    if (voices == VOICES) continue
                    val heavy = module[i] >= HEAVY
                    val last = !heavy && module[i] >= modules
                    val deep = module[i] >= DEEP
                    val m = if (heavy) module[i] % HEAVY else module[i] % modules
                    val hit = Random.nextInt(hitCount)
                    val pan = 0.12f + 0.76f * (m % cols) / (cols - 1f)
                    val gain = (0.55f + Random.nextFloat() * 0.45f) * if (deep) {
                        3.4f
                    } else if (heavy) {
                        1.9f
                    } else if (last) {
                        1.35f
                    } else {
                        1f
                    }
                    vPos[voices] = (hit * HIT_LENGTH).toFloat()
                    vEnd[voices] = (hit + 1) * HIT_LENGTH - 1
                    vRate[voices] =
                        moduleRate[m] * (0.97f + Random.nextFloat() * 0.06f) *
                        if (deep) {
                            0.34f
                        } else if (heavy) {
                            0.55f
                        } else if (last) {
                            0.88f
                        } else {
                            1f
                        }
                    vLeft[voices] = gain * sqrt(1 - pan)
                    vRight[voices] = gain * sqrt(pan)
                    vWait[voices] = (at - frame).toInt()
                    voices++
                }

                left.fill(0f)
                right.fill(0f)
                var v = 0
                while (v < voices) {
                    var pos = vPos[v]
                    val end = vEnd[v]
                    val rate = vRate[v]
                    val gl = vLeft[v]
                    val gr = vRight[v]
                    var s = vWait[v]
                    vWait[v] = maxOf(0, s - BLOCK)
                    while (s < BLOCK && pos < end) {
                        val p = pos.toInt()
                        val x = hits[p] + (hits[p + 1] - hits[p]) * (pos - p)
                        left[s] += x * gl
                        right[s] += x * gr
                        pos += rate
                        s++
                    }
                    vPos[v] = pos
                    if (pos >= end) {
                        voices--
                        vPos[v] = vPos[voices]
                        vEnd[v] = vEnd[voices]
                        vRate[v] = vRate[voices]
                        vLeft[v] = vLeft[voices]
                        vRight[v] = vRight[voices]
                        vWait[v] = vWait[voices]
                    } else {
                        v++
                    }
                }

                val gain = volume.gain
                for (i in 0 until BLOCK) {
                    out[i * 2] = limit(left[i] * gain)
                    out[i * 2 + 1] = limit(right[i] * gain)
                }
                if (track.write(out, 0, out.size) < 0) return
                frame += BLOCK
                silentBlocks = if (voices == 0) silentBlocks + 1 else 0
            }
        } finally {
            track.release()
        }
    }

    /** Soft limiter: a full-board change is loud but never clips. */
    private fun limit(x: Float): Short = (x / (1f + kotlin.math.abs(x)) * 32000f).toInt().toShort()

    private companion object {
        const val RATE = 48_000
        const val WAV_HEADER = 44
        const val HIT_LENGTH = 2880 // matches tools/cut_flaps.py
        const val BLOCK = 480
        const val HEAVY = 1 shl 20 // marks a strike in the queue
        const val DEEP = 1 shl 21 // and a slower, heavier one
        const val VOICES = 160
        const val QUEUE = 2048
        const val LOOKAHEAD = 960 // absorbs the jitter of display frames
        const val IDLE_BLOCKS = 60
    }
}

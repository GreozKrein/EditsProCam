package com.editsprocam.editor

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max

object Waveform {
    private const val BUCKETS = 200
    private val cache = ConcurrentHashMap<String, FloatArray>()

    /** Normalised peak amplitude per bucket across the whole file; cached per path. */
    suspend fun peaks(path: String): FloatArray = cache[path] ?: withContext(Dispatchers.Default) {
        compute(path).also { cache[path] = it }
    }

    private fun compute(path: String): FloatArray {
        val peaks = FloatArray(BUCKETS)
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(path)
            val ti = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: return peaks
            ex.selectTrack(ti)
            val fmt = ex.getTrackFormat(ti)
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1) else 1L
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(fmt, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            while (!outDone) {
                if (!inDone) {
                    val i = codec.dequeueInputBuffer(5000)
                    if (i >= 0) {
                        val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 5000)
                if (o >= 0) {
                    val sb = codec.getOutputBuffer(o)!!.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    var m = 0
                    while (sb.hasRemaining()) m = max(m, abs(sb.get().toInt()))
                    val b = ((info.presentationTimeUs.toDouble() / durUs) * BUCKETS).toInt().coerceIn(0, BUCKETS - 1)
                    peaks[b] = max(peaks[b], m / 32768f)
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                }
            }
            val top = peaks.max().takeIf { it > 0f } ?: 1f
            for (i in peaks.indices) peaks[i] /= top
        } catch (_: Exception) {
            // unreadable audio: draw a flat strip
        } finally {
            runCatching { codec?.stop(); codec?.release() }
            ex.release()
        }
        return peaks
    }
}

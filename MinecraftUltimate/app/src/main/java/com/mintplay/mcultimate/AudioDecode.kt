package com.mintplay.mcultimate

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import org.json.JSONObject
import java.nio.ByteOrder

/** Decodes a bundled Ogg asset to 16-bit mono PCM, trimmed or padded to the exact length the bake recorded. */
object AudioDecode {
    class Pcm(val data: ShortArray, val rate: Int)
    private val lengths = HashMap<String, Int>()

    private fun expected(ctx: Context, dir: String, name: String): Int {
        synchronized(lengths) {
            if (lengths.isEmpty() || !lengths.containsKey("$dir/") ) {
                runCatching { val j = JSONObject(ctx.assets.open("$dir/lengths.json").bufferedReader().readText()); j.keys().forEach { lengths["$dir/$it"] = j.getInt(it) } }
                lengths["$dir/"] = 0
            }
            return lengths["$dir/$name"] ?: -1
        }
    }

    fun decode(ctx: Context, dir: String, name: String): Pcm? = runCatching {
        val fd = ctx.assets.openFd("$dir/$name.ogg")
        val ex = MediaExtractor(); ex.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length); fd.close()
        ex.selectTrack(0)
        val fmt = ex.getTrackFormat(0)
        val rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE); val ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(fmt, null, null, 0); codec.start()
        var out = ShortArray(rate * 20); var n = 0
        val info = MediaCodec.BufferInfo(); var inDone = false; var outDone = false
        while (!outDone) {
            if (!inDone) {
                val ii = codec.dequeueInputBuffer(5000)
                if (ii >= 0) {
                    val buf = codec.getInputBuffer(ii)!!
                    val sz = ex.readSampleData(buf, 0)
                    if (sz < 0) { codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                    else { codec.queueInputBuffer(ii, 0, sz, ex.sampleTime, 0); ex.advance() }
                }
            }
            val oi = codec.dequeueOutputBuffer(info, 5000)
            if (oi >= 0) {
                val sb = codec.getOutputBuffer(oi)!!.order(ByteOrder.nativeOrder()).asShortBuffer()
                sb.position(info.offset / 2); val cnt = info.size / 2
                val frames = cnt / ch
                if (n + frames > out.size) out = out.copyOf(maxOf(out.size * 2, n + frames))
                if (ch == 1) { sb.get(out, n, cnt) } else { val tmp = ShortArray(cnt); sb.get(tmp); for (f in 0 until frames) out[n + f] = tmp[f * ch] }
                n += frames
                codec.releaseOutputBuffer(oi, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
            }
        }
        codec.stop(); codec.release(); ex.release()
        val want = expected(ctx, dir, name)
        android.util.Log.i("MU", "decode $name rate=$rate decoded=$n want=$want")
        Pcm(if (want > 0) out.copyOf(want) else out.copyOf(n), rate)
    }.getOrNull()
}

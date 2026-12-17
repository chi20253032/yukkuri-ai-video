package com.mintplay.mcultimate

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import com.mintplay.mcultimate.engine.B
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Plays the episode's baked music loops and effects (rendered from the HTML player's own synth).
 * Music files are shared (bgm_<mood>.wav) unless a part has its own (<part>_bgm_<mood>.wav).
 * Music: one looping AudioTrack per mood with a 1.6 s crossfade, started at (t*.37) % loop length like bgmTick.
 * Effects: SoundPool, with the same name mapping as the page's sfx().
 */
class NativeAudio(private val ctx: Context, private val prefix: String) {
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val pool = SoundPool.Builder().setMaxStreams(12).setAudioAttributes(attrs).build()
    private val ids = HashMap<String, Int>()
    private val pcm = java.util.concurrent.ConcurrentHashMap<String, ShortArray>()
    @Volatile private var released = false
    private var decodeQueue: java.util.concurrent.LinkedBlockingDeque<String>? = null
    /** Mood asked for before its music finished decoding: started as soon as it is ready. */
    @Volatile private var pending: Pair<String, Double>? = null; private var pendingAt = 0L
    private var sr = 32000
    private val main = Handler(Looper.getMainLooper())
    private class Voice(val track: AudioTrack, var gain: Float, var target: Float)
    private val voices = HashMap<String, Voice>()
    private var curMood = ""
    var enabled = true; var musicOn = true; var sfxOn = true
    private val MUSIC = .5f; private val SFX = 1f

    init {
        val files = ctx.assets.list("native/audio") ?: emptyArray()
        for (f in files) if (f.startsWith("sfx_") && f.endsWith(".ogg")) ctx.assets.openFd("native/audio/$f").use { ids[f.removePrefix("sfx_").removeSuffix(".ogg")] = pool.load(it, 1) }
        // Music: decode off the UI thread; a part's own track wins over the shared one.
        val music = files.filter { it.endsWith(".ogg") && (it.startsWith("bgm_") || it.startsWith(prefix + "bgm_")) }.sortedBy { if (it.startsWith(prefix)) 0 else 1 }
        val queue = java.util.concurrent.LinkedBlockingDeque<String>(music)
        decodeQueue = queue
        Thread {
            while (!released) {
                // a mood the player is waiting for jumps the queue
                val want = pending?.first?.let { k -> music.firstOrNull { it.removePrefix(prefix).removePrefix("bgm_").removeSuffix(".ogg") == k } }
                val f = if (want != null && queue.remove(want)) want else queue.pollFirst() ?: break
                val key = f.removePrefix(prefix).removePrefix("bgm_").removeSuffix(".ogg")
                if (pcm.containsKey(key)) continue
                val d = AudioDecode.decode(ctx, "native/audio", f.removeSuffix(".ogg")) ?: continue
                sr = d.rate; pcm[key] = d.data
                main.post { val p = pending; if (p != null && p.first == key && !released) { pending = null; curMood = ""; bgm(key, p.second + (System.currentTimeMillis() - pendingAt) / 1000.0, true) } }
            }
        }.apply { priority = Thread.NORM_PRIORITY - 1 }.start()
        main.post(object : Runnable { override fun run() { fade(); main.postDelayed(this, 50) } })
    }

    private fun fade() {
        val it = voices.entries.iterator()
        while (it.hasNext()) {
            val (_, v) = it.next()
            val step = .05f / 2.4f
            v.gain = if (v.gain < v.target) minOf(v.target, v.gain + step) else maxOf(v.target, v.gain - step)
            try { v.track.setVolume(kotlin.math.sin(v.gain * Math.PI / 2).toFloat() * MUSIC * (if (underwater) .75f else 1f) * (if (enabled && musicOn) 1f else 0f)) } catch (_: Exception) {}
            if (v.target == 0f && v.gain <= 0f) { try { v.track.stop(); v.track.release() } catch (_: Exception) {}; it.remove() }
        }
    }

    /** Called on the UI thread with the playhead; switches the music mood like bgmTick. */
    fun bgm(mood: String, t: Double, playing: Boolean) {
        if (!playing) { stopMusic(); return }
        if (mood == curMood) return
        val data = pcm[mood] ?: run { pending = mood to t; pendingAt = System.currentTimeMillis(); voices.values.forEach { it.target = 0f }; curMood = mood; return }
        voices.values.forEach { it.target = 0f }
        val tr = AudioTrack.Builder().setAudioAttributes(attrs)
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(data.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
        tr.write(data, 0, data.size)
        tr.setLoopPoints(0, data.size, -1)
        tr.setPlaybackHeadPosition(((t * .37 * sr).toLong() % data.size).toInt())
        tr.setVolume(0f); tr.play()
        android.util.Log.i("MU", "music start $mood ${data.size} state=${tr.playState}")
        voices[mood + System.nanoTime()] = Voice(tr, 0f, 1f)
        curMood = mood
    }

    fun stopMusic() {
        pending = null
        if (curMood.isEmpty()) return
        voices.values.forEach { it.target = 0f }; curMood = ""
    }

    /** Effect trigger from the simulation (already suppressed while seeking). */
    /** Where the listener is: under water muffles and lowers effects, a cave adds a short echo. */
    @Volatile var underwater = false; @Volatile var cave = false
    private val echoH = Handler(Looper.getMainLooper())

    /** [vol] 0..1 from distance, [pan] -1 (left) .. 1 (right) from the camera's point of view. */
    fun sfx(name: String, arg: Any?, vol: Float = 1f, pan: Float = 0f) {
        if (!enabled || !sfxOn) return
        val k = when (name) {
            "break" -> when (arg) { B.LEAVES, B.DIRT, B.GRASS, B.SAND -> "break_soft"; B.LOG, B.PLANKS -> "break_wood"; else -> "break_stone" }
            "groan", "firework" -> name + (Math.random() * 3).toInt()
            else -> name
        }
        val id = ids[k] ?: return
        val p = pan.coerceIn(-1f, 1f); val v = vol.coerceIn(0f, 1f) * SFX * (if (underwater) .7f else 1f)
        // equal-power pan
        val l = v * kotlin.math.cos((p + 1) * Math.PI / 4).toFloat() * 1.414f; val r = v * kotlin.math.sin((p + 1) * Math.PI / 4).toFloat() * 1.414f
        val rate = if (underwater) .78f else 1f
        pool.play(id, l.coerceIn(0f, 1f), r.coerceIn(0f, 1f), 1, 0, rate)
        if (cave && !underwater) echoH.postDelayed({ if (!released) pool.play(id, l * .28f, r * .28f, 0, 0, rate) }, 140)
    }

    fun release() { released = true; main.removeCallbacksAndMessages(null); voices.values.forEach { try { it.track.release() } catch (_: Exception) {} }; voices.clear(); pool.release() }
}

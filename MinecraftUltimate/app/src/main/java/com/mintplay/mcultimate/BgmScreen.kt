package com.mintplay.mcultimate

import android.content.Context
import android.media.AudioAttributes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray

data class BgmTrack(val id: String, val group: String, val name: String, val desc: String, val color: Color, val bpm: Int, val sec: Double)

/** Native BGM collection: plays the baked seamless loops (assets/native/bgmset), each three times, then the next one. */
class BgmPlayer(private val ctx: Context) {
    private var tr: android.media.AudioTrack? = null
    @Volatile private var token = 0
    /** Decodes the Ogg loop off the UI thread, then loops it sample-exactly with a static AudioTrack. */
    fun play(id: String) {
        stop(); val my = ++token
        Thread {
            val d = AudioDecode.decode(ctx, "native/bgmset", "col_$id") ?: return@Thread
            if (my != token) return@Thread
            val t = android.media.AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(android.media.AudioFormat.Builder().setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).setSampleRate(d.rate).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(d.data.size * 2).setTransferMode(android.media.AudioTrack.MODE_STATIC).build()
            t.write(d.data, 0, d.data.size); t.setLoopPoints(0, d.data.size, -1)
            synchronized(this) { if (my != token) { t.release(); return@Thread }; tr = t; t.play(); android.util.Log.i("MU", "bgmset play $id ${d.data.size} state=${t.playState}") }
        }.start()
    }
    fun pause() { synchronized(this) { runCatching { tr?.pause() } } }
    fun resume() { synchronized(this) { runCatching { tr?.play() } } }
    fun stop() { synchronized(this) { token++; runCatching { tr?.stop(); tr?.release() }; tr = null } }
}

fun loadBgmSet(ctx: Context): List<BgmTrack> {
    val a = JSONArray(ctx.assets.open("native/bgmset/bgmset.json").bufferedReader().readText())
    return (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
        BgmTrack(o.getString("id"), o.getString("g"), o.getString("n"), o.getString("d"), Color(android.graphics.Color.parseColor(o.getString("c"))), o.getInt("bpm"), o.getDouble("sec")) } }
}

@Composable
fun BgmScreen(tv: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tracks = remember { loadBgmSet(ctx) }
    val player = remember { BgmPlayer(ctx) }
    var cur by remember { mutableIntStateOf(-1) }
    var playing by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(true) }
    var shuffle by remember { mutableStateOf(false) }
    var elapsed by remember { mutableStateOf(0.0) }
    DisposableEffect(Unit) { onDispose { player.stop() } }
    fun start(i: Int) { cur = i; elapsed = 0.0; player.play(tracks[i].id); playing = true }
    fun next() { if (tracks.isEmpty()) return; start(if (shuffle) (tracks.indices - cur).random() else (cur + 1) % tracks.size) }
    LaunchedEffect(cur, playing, auto) {
        while (playing && cur >= 0) {
            delay(250); elapsed += .25
            if (auto && elapsed >= tracks[cur].sec * 3) next()
        }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val side = if (tv) 48.dp else 16.dp
    val controls: @Composable () -> Unit = {
            Btn(if (playing) "一時停止" else "再生") {
                if (cur < 0) start(0) else if (playing) { player.pause(); playing = false } else { player.resume(); playing = true }
            }
            Spacer(Modifier.width(8.dp)); Btn("次へ") { next() }
            Spacer(Modifier.width(8.dp)); Btn(if (auto) "連続再生: オン" else "連続再生: オフ") { auto = !auto }
            Spacer(Modifier.width(8.dp)); Btn(if (shuffle) "シャッフル: オン" else "シャッフル: オフ") { shuffle = !shuffle }
    }
    Column(Modifier.fillMaxSize().background(Palette.void).padding(horizontal = side, vertical = if (tv) 27.dp else 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Btn("戻る", Modifier.focusRequester(first), Ic.BACK) { player.stop(); onBack() }
            Spacer(Modifier.width(12.dp))
            Text("BGM集", color = Palette.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            if (tv) { Spacer(Modifier.weight(1f)); controls() }
        }
        if (!tv) Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState())) { controls() }
        val now = tracks.getOrNull(cur)
        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (now != null) { Pic(Ic.NOTE, 15.dp, now.color); Spacer(Modifier.width(8.dp)) }
            Text(if (now == null) "曲を選んでください" else "${now.name}　${now.bpm} BPM", color = now?.color ?: Palette.dim, fontSize = 15.sp)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
                if (i == 0 || tracks[i - 1].group != t.group)
                    Text(t.group, color = Palette.dim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                TrackRow(t, i == cur, playing && i == cur) { start(i) }
            }
        }
    }
}

@Composable
private fun Btn(label: String, modifier: Modifier = Modifier, icon: Ic? = null, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }; val f by src.collectIsFocusedAsState()
    Row(modifier.background(if (f) Palette.line2 else Palette.raise).border(1.dp, if (f) Palette.grass else Palette.line)
        .clickable(interactionSource = src, indication = null, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Pic(icon, 13.dp, Palette.ink); Spacer(Modifier.width(6.dp)) }
        Text(label, color = Palette.ink, fontSize = 14.sp)
    }
}

@Composable
private fun TrackRow(t: BgmTrack, sel: Boolean, on: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }; val f by src.collectIsFocusedAsState()
    Row(Modifier.fillMaxWidth().background(if (sel) Palette.raise else Palette.solid).border(if (f) 2.dp else 1.dp, if (f) Palette.grass else Palette.line)
        .clickable(interactionSource = src, indication = null, onClick = onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(14.dp).background(t.color))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, color = Palette.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(t.desc, color = Palette.dim, fontSize = 12.sp)
        }
        if (on) Pic(Ic.NOTE, 14.dp, t.color) else Text("${t.bpm} BPM", color = Palette.dim, fontSize = 12.sp)
    }
}

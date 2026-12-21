package com.mintplay.mcultimate

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

/** Bumped when the library comes back to the front, so progress marks re-read the saved positions. */
object LibraryRefresh { var tick by mutableIntStateOf(0) }

private class Progress(val frac: Float, val done: Boolean)

@Composable
private fun progressOf(id: String): Progress {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val tick = LibraryRefresh.tick
    return remember(id, tick) {
        val sp = ctx.getSharedPreferences("native_resume", android.content.Context.MODE_PRIVATE)
        val end = runCatching { org.json.JSONObject(ctx.assets.open("native/$id.meta.json").bufferedReader().readText()).getDouble("end") }.getOrDefault(0.0)
        val pos = sp.getFloat(id, 0f).toDouble()
        Progress(if (end > 0) (pos / end).toFloat().coerceIn(0f, 1f) else 0f, sp.getBoolean("done_$id", false))
    }
}

@Composable
fun LibraryScreen(tv: Boolean, onScene: (Scene) -> Unit, onRecords: () -> Unit, onOpen: (Episode) -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val side = if (tv) 48.dp else 16.dp
    LazyColumn(
        Modifier.fillMaxSize().background(Palette.void),
        contentPadding = PaddingValues(start = side, end = side, top = if (tv) 27.dp else 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Header() }
        item { UpdateBanner() }
        item { Hero(tv, Modifier.focusRequester(first), onOpen) }
        item { Section("エピソード  ${Catalog.episodes.size}本 ・ 合計${totalTime()}") }
        items(Catalog.episodes, key = { it.id }) { ep -> EpisodeRow(ep, Modifier) { onOpen(ep) } }
        item { Highlights(onScene) }
        item { Section("記録") }
        item { RecordsRow(onRecords) }
        item { Section("サウンド") }
        item { EpisodeRow(Catalog.sound, Modifier) { onOpen(Catalog.sound) } }
        item { Section("次回予告") }
        item { LockedRow() }
        item {
            Text(
                "ナレーションは端末の音声読み上げエンジン（日本語）を使います。v${UpdateCheck.current(androidx.compose.ui.platform.LocalContext.current)}",
                color = Palette.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun Header() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Brand()
        Text("実況ライブラリ", color = Palette.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.line))
}

@Composable
fun Brand() = Text(
    buildAnnotatedString {
        append("MINECRAFT ")
        withStyle(SpanStyle(color = Palette.grass)) { append("ULTIMATE") }
    },
    color = Palette.ink, fontFamily = FontFamily.Monospace, letterSpacing = 2.sp, fontSize = 14.sp,
)

@Composable
fun Chip(text: String, bg: Color) = Text(
    text, color = Palette.void, fontFamily = FontFamily.Monospace, fontSize = 11.sp, letterSpacing = 1.5.sp,
    modifier = Modifier.background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
)

/** Large picture of the part to watch now: the one in progress, else the first one not finished yet. */
@Composable
private fun Hero(tv: Boolean, focusMod: Modifier, onOpen: (Episode) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current; val tick = LibraryRefresh.tick
    val ep = remember(tick) {
        val sp = ctx.getSharedPreferences("native_resume", android.content.Context.MODE_PRIVATE); val rec = Records(ctx)
        Catalog.episodes.firstOrNull { it.id == sp.getString("last", null) && !rec.done(it.id) } ?: Catalog.episodes.firstOrNull { !rec.done(it.id) } ?: Catalog.episodes.last()
    }
    val pg = progressOf(ep.id); val going = pg.frac > .01f && !pg.done
    val src = remember { MutableInteractionSource() }; val focused by src.collectIsFocusedAsState()
    Box(Modifier.fillMaxWidth().padding(top = 6.dp).then(focusMod).height(if (tv) 250.dp else 230.dp)
        .border(if (focused) 3.dp else 1.dp, if (focused) Palette.gold else Palette.line, RectangleShape)
        .clickable(interactionSource = src, indication = null) { onOpen(ep) }.padding(3.dp)) {
        SceneImage(Scenes.cover(ep.id), ep, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Transparent, .35f to Color(0x22070A0D), 1f to Color(0xF2070A0D))))
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(ep.chip, Palette.grass); Text(if (going) "続きから見る" else ep.minutes, color = Palette.gold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(ep.title, color = Palette.ink, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 31.sp)
                    Text(ep.desc, color = Color(0xFFC9D4D2), fontSize = 13.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Row(Modifier.background(if (focused) Palette.gold else Palette.grass).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pic(Ic.PLAY, 14.dp, Palette.void); Spacer(Modifier.width(6.dp)); Text("再生", color = Palette.void, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
            if (going) Box(Modifier.fillMaxWidth().height(4.dp).background(Palette.line2)) { Box(Modifier.fillMaxWidth(pg.frac).height(4.dp).background(Palette.gold)) }
        }
    }
}

/** Highlights: one tap jumps straight into a boss fight or a view. */
@Composable
private fun Highlights(onScene: (Scene) -> Unit) {
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    val list = remember(tab) { Scenes.all.filter { tab == 0 || (tab == 1) == it.boss } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Section("名場面集")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("すべて", "ボス戦", "景色と出来事").forEachIndexed { i, n ->
                val src = remember { MutableInteractionSource() }; val f by src.collectIsFocusedAsState()
                Text(n, color = if (tab == i) Palette.void else Palette.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.background(if (tab == i) Palette.grass else Palette.solid).border(if (f) 3.dp else 1.dp, if (f) Palette.gold else Palette.line, RectangleShape)
                        .clickable(interactionSource = src, indication = null) { tab = i }.padding(horizontal = 14.dp, vertical = 9.dp))
            }
        }
        key(tab) { androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.asset }) { sc ->
                val src = remember { MutableInteractionSource() }; val f by src.collectIsFocusedAsState()
                Column(Modifier.width(196.dp).background(Palette.solid).border(if (f) 3.dp else 1.dp, if (f) Palette.gold else Palette.line, RectangleShape)
                    .clickable(interactionSource = src, indication = null) { onScene(sc) }.padding(4.dp)) {
                    SceneImage(sc, sc.ep, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    Column(Modifier.padding(horizontal = 6.dp, vertical = 7.dp)) {
                        Text(sc.title, color = Palette.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${sc.ep.chip}  ${sc.t / 60}:${"%02d".format(sc.t % 60)}", color = Palette.dim, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            if (sc.boss) Text("ボス", color = Color(0xFFFF8A8A), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            }
        } }
    }
}

@Composable
private fun RecordsRow(onClick: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current; val tick = LibraryRefresh.tick
    val r = remember(tick) { Records(ctx) }
    val src = remember { MutableInteractionSource() }; val f by src.collectIsFocusedAsState()
    Row(Modifier.fillMaxWidth().background(Palette.solid).border(if (f) 3.dp else 1.dp, if (f) Palette.gold else Palette.line, RectangleShape)
        .clickable(interactionSource = src, indication = null, onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Pic(Ic.TROPHY, 30.dp, Palette.gold)
        Column(Modifier.weight(1f)) {
            Text("視聴記録と実績", color = Palette.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("見た時間 ${Records.time(r.watched)} ・ ボス ${r.bosses.size}体 ・ 実績 ${Records.ALL.count { r.unlocked(it) }}/${Records.ALL.size}", color = Palette.dim, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Section(t: String) = Text(
    t, color = Palette.dim, fontFamily = FontFamily.Monospace, fontSize = 11.sp, letterSpacing = 3.sp,
    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
)

/** Pixel-art cover, drawn from the episode palette (same idea as the web library). */
@Composable
fun Cover(pal: List<Color>, seed: Int, modifier: Modifier) {
    Canvas(modifier.clipToBounds()) {
        val cols = 60; val rows = 34; val px = size.width / cols; val py = size.height / rows
        drawRect(pal[0])
        var r = seed * 9301 + 49297
        fun rnd(): Float { r = (r * 9301 + 49297) % 233280; return r / 233280f }
        val base = rows * .55f
        for (x in 0 until cols) {
            val y = (base + sin(x * .18f + seed) * 3 + rnd() * 2).toInt()
            drawRect(pal[1], Offset(x * px, y * py), Size(px + .5f, 2 * py))
            drawRect(pal[2], Offset(x * px, (y + 2) * py), Size(px + .5f, size.height))
        }
        repeat(14) { drawRect(pal[3], Offset((rnd() * cols).toInt() * px, (rnd() * base).toInt() * py), Size(2 * px, 2 * py)) }
    }
}

@Composable
private fun EpisodeRow(ep: Episode, focusMod: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth()
            .then(focusMod)
            .background(Palette.solid)
            .border(if (focused) 3.dp else 1.dp, if (focused) Palette.gold else Palette.line, RectangleShape)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SceneImage(Scenes.cover(ep.id), ep, Modifier.width(if (LocalTv.current) 160.dp else 132.dp).aspectRatio(16f / 9f))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(ep.chip, if (ep.isSound) Palette.ion else Palette.grass)
                Text(ep.minutes, color = Palette.dim, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, softWrap = false)
                if (!ep.isSound) { val pg = progressOf(ep.id)
                    if (pg.done) Row(verticalAlignment = Alignment.CenterVertically) { Pic(Ic.CHECK, 11.dp, Palette.grass); Spacer(Modifier.width(3.dp)); Text("視聴済み", color = Palette.grass, fontSize = 11.sp, maxLines = 1, softWrap = false) }
                    else if (pg.frac > .01f) Text("${(pg.frac * 100).toInt()}%", color = Palette.gold, fontSize = 11.sp, maxLines = 1, softWrap = false) }
            }
            Text(ep.title, color = Palette.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(ep.desc, color = Palette.dim, fontSize = 13.sp)
            if (!ep.isSound) { val pg = progressOf(ep.id)
                if (pg.frac > .01f && !pg.done) Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(3.dp).background(Palette.line)) {
                    Box(Modifier.fillMaxWidth(pg.frac).height(3.dp).background(Palette.gold)) } }
        }
        if (LocalTv.current) Text(
            if (ep.isSound) "聴く" else "再生",
            color = Palette.void, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.background(if (focused) Palette.gold else Palette.grass).padding(horizontal = 20.dp, vertical = 12.dp),
        )
        else Pic(if (ep.isSound) Ic.NOTE else Ic.PLAY, 20.dp, Palette.grass)   // the whole card is the button; leave the width to the text
    }
}

@Composable
private fun LockedRow() {
    Row(
        Modifier.fillMaxWidth().background(Palette.solid)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box {
            Cover(listOf(Color(0xFF06050C), Palette.purple, Color(0xFF120C22), Color(0xFF2FB7B0)), 7,
                Modifier.width(120.dp).aspectRatio(60f / 34f))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("PART ${Catalog.episodes.size + 1}", Palette.purple)
                Text("制作予定", color = Palette.dim, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
            Text("次の冒険", color = Palette.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("深淵の主を倒したその先へ。次のパートを制作中です。", color = Palette.dim, fontSize = 13.sp)
            listOf("公開されたらアプリの更新でお知らせします")
                .forEach { Row(verticalAlignment = Alignment.CenterVertically) { Pic(Ic.PLAY, 9.dp, Color(0xFFC9B6EF)); Spacer(Modifier.width(6.dp)); Text(it, color = Color(0xFFC9B6EF), fontSize = 12.sp) } }
        }
        Text("LOCKED", color = Palette.purple, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
    }
}

/** Sum of the episodes' "約N分" labels, e.g. "約5時間10分". */
private fun totalTime(): String {
    val m = Catalog.episodes.sumOf { Regex("(\\d+)").find(it.minutes)?.value?.toInt() ?: 0 }
    return if (m >= 60) "約${m / 60}時間" + (if (m % 60 > 0) "${m % 60}分" else "") else "約${m}分"
}

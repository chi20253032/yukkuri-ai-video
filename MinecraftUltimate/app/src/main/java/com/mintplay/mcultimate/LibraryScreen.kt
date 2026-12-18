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
fun LibraryScreen(tv: Boolean, onOpen: (Episode) -> Unit) {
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
        item { Hero() }
        item { ContinueCard(onOpen) }
        item { Section("エピソード") }
        items(Catalog.episodes, key = { it.id }) { ep ->
            EpisodeRow(ep, if (ep.id == "p1") Modifier.focusRequester(first) else Modifier) { onOpen(ep) }
        }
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
        Chip("LIBRARY", Palette.grass)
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

@Composable
private fun Hero() {
    Column(Modifier.padding(top = 14.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            buildAnnotatedString {
                append("ミントと進める\n")
                withStyle(SpanStyle(color = Palette.grass)) { append("${Catalog.episodes.size}つの冒険") }
                append("と、次の扉")
            },
            color = Palette.ink, fontSize = 32.sp, lineHeight = 38.sp, fontFamily = FontFamily.Monospace,
        )
        Text(
            "全パートがリアルタイム3D・字幕と音声つき。好きなパートから再生できます。",
            color = Palette.dim, fontSize = 14.sp,
        )
        Text("エピソード ${Catalog.episodes.size} ・ 合計 ${totalTime()} ・ BGM ${Catalog.sound.minutes} ・ 次回 PART ${Catalog.episodes.size + 1} 制作予定",
            color = Palette.dim, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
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
    Canvas(modifier) {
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
        Cover(ep.palette, Catalog.all.indexOf(ep) + 1, Modifier.width(120.dp).aspectRatio(60f / 34f))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(ep.chip, if (ep.isSound) Palette.ion else Palette.grass)
                Text(ep.minutes, color = Palette.dim, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                if (!ep.isSound) { val pg = progressOf(ep.id)
                    if (pg.done) Row(verticalAlignment = Alignment.CenterVertically) { Pic(Ic.CHECK, 11.dp, Palette.grass); Spacer(Modifier.width(3.dp)); Text("視聴済み", color = Palette.grass, fontSize = 11.sp) }
                    else if (pg.frac > .01f) Text("続きから ${(pg.frac * 100).toInt()}%", color = Palette.gold, fontSize = 11.sp) }
            }
            Text(ep.title, color = Palette.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(ep.desc, color = Palette.dim, fontSize = 13.sp)
            if (!ep.isSound) { val pg = progressOf(ep.id)
                if (pg.frac > .01f && !pg.done) Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(3.dp).background(Palette.line)) {
                    Box(Modifier.fillMaxWidth(pg.frac).height(3.dp).background(Palette.gold)) } }
        }
        Text(
            if (ep.isSound) "聴く" else "再生",
            color = Palette.void, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.background(if (focused) Palette.gold else Palette.grass).padding(horizontal = 20.dp, vertical = 12.dp),
        )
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

/** Big "continue watching" card for the part played last, unless it was watched to the end. */
@Composable
private fun ContinueCard(onOpen: (Episode) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val tick = LibraryRefresh.tick
    val last = remember(tick) { ctx.getSharedPreferences("native_resume", android.content.Context.MODE_PRIVATE).getString("last", null) } ?: return
    val ep = Catalog.episodes.firstOrNull { it.id == last } ?: return
    val pg = progressOf(ep.id)
    if (pg.done || pg.frac <= .01f) return
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp).background(Palette.solid)
            .border(if (focused) 3.dp else 2.dp, if (focused) Palette.gold else Palette.grass, RectangleShape)
            .clickable(interactionSource = src, indication = null) { onOpen(ep) }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Cover(ep.palette, Catalog.all.indexOf(ep) + 1, Modifier.width(160.dp).aspectRatio(60f / 34f))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("続きから見る", color = Palette.gold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text("${ep.chip}  ${ep.title}", color = Palette.ink, fontWeight = FontWeight.Bold, fontSize = 19.sp)
            Box(Modifier.fillMaxWidth().height(4.dp).background(Palette.line)) { Box(Modifier.fillMaxWidth(pg.frac).height(4.dp).background(Palette.gold)) }
            Text("${(pg.frac * 100).toInt()}% まで見ました", color = Palette.dim, fontSize = 12.sp)
        }
        Row(Modifier.background(if (focused) Palette.gold else Palette.grass).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Pic(Ic.PLAY, 14.dp, Palette.void); Spacer(Modifier.width(6.dp)); Text("再生", color = Palette.void, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

/** Sum of the episodes' "約N分" labels, e.g. "約5時間10分". */
private fun totalTime(): String {
    val m = Catalog.episodes.sumOf { Regex("(\\d+)").find(it.minutes)?.value?.toInt() ?: 0 }
    return if (m >= 60) "約${m / 60}時間" + (if (m % 60 > 0) "${m % 60}分" else "") else "約${m}分"
}

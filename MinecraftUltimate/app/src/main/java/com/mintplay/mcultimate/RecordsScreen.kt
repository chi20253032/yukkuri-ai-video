package com.mintplay.mcultimate

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Viewing records and achievements. */
@Composable
fun RecordsScreen(tv: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current; val tick = LibraryRefresh.tick
    val r = remember(tick) { Records(ctx).also { it.check() } }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val side = if (tv) 48.dp else 16.dp
    LazyColumn(Modifier.fillMaxSize().background(Palette.void), contentPadding = PaddingValues(start = side, end = side, top = if (tv) 27.dp else 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            val src = remember { MutableInteractionSource() }; val f by src.collectIsFocusedAsState()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.focusRequester(first).background(if (f) Palette.gold else Palette.solid).border(1.dp, if (f) Palette.gold else Palette.line).clickable(src, null, onClick = onBack).padding(12.dp)) { Pic(Ic.BACK, 18.dp, if (f) Palette.void else Palette.ink) }
                Text("視聴記録と実績", color = Palette.ink, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("見た時間", Records.time(r.watched), Modifier.weight(1f)); Stat("完走", "${r.doneCount} / ${Catalog.episodes.size}", Modifier.weight(1f))
                Stat("倒したボス", "${r.bosses.size}体", Modifier.weight(1f)); Stat("写真", "${r.photos}枚", Modifier.weight(1f))
            }
        }
        if (r.bosses.isNotEmpty()) item { Text("見届けたボス： " + r.bosses.joinToString("、"), color = Palette.dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp)) }
        item { Text("実績  ${Records.ALL.count { r.unlocked(it) }} / ${Records.ALL.size}", color = Palette.gold, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp)) }
        items(Records.ALL, key = { it.id }) { a ->
            val on = r.unlocked(a); val now = a.now(r).coerceAtMost(a.goal)
            // focusable so a TV remote can scroll the list
            val src = remember { MutableInteractionSource() }; val f by src.collectIsFocusedAsState()
            Row(Modifier.fillMaxWidth().focusable(interactionSource = src).background(Palette.solid).border(if (f) 2.dp else 1.dp, if (f) Palette.gold else Palette.line, RectangleShape).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Pic(Ic.TROPHY, 26.dp, if (on) Palette.gold else Palette.line2)
                Column(Modifier.weight(1f)) {
                    Text(a.name, color = if (on) Palette.ink else Palette.dim, fontWeight = FontWeight.Bold, fontSize = 15.sp); Text(a.how, color = Palette.dim, fontSize = 12.sp)
                    if (!on && a.goal > 1) Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(3.dp).background(Palette.line)) { Box(Modifier.fillMaxWidth(now / a.goal.toFloat()).height(3.dp).background(Palette.grass)) }
                }
                if (on) Text("解除", color = Palette.gold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                else if (a.goal > 1) Text(if (a.goal >= 60) "${now / 60} / ${a.goal / 60}分" else "$now / ${a.goal}", color = Palette.dim, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, m: Modifier) = Column(m.background(Palette.raise).padding(horizontal = 10.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(value, color = Palette.ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, softWrap = false); Text(label, color = Palette.dim, fontSize = 11.sp, maxLines = 1)
}

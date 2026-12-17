package com.mintplay.mcultimate

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/** Newer release on GitHub, if any. */
data class Update(val version: String, val url: String)

object UpdateCheck {
    private const val API = "https://api.github.com/repos/chi20253032/yukkuri-ai-video/releases?per_page=10"

    fun current(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" }.getOrDefault("")

    /** "2.0.3" -> [2,0,3]; compares numerically. */
    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }; val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
        return false
    }

    suspend fun fetch(ctx: Context): Update? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(API).openConnection() as HttpURLConnection
            c.connectTimeout = 5000; c.readTimeout = 5000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            val arr = JSONArray(c.inputStream.bufferedReader().readText())
            val cur = current(ctx)
            (0 until arr.length()).map { arr.getJSONObject(it) }
                .filter { it.optString("tag_name").startsWith("mcultimate-v") && !it.optBoolean("draft") }
                .map { Update(it.optString("tag_name").removePrefix("mcultimate-v"), it.optString("html_url")) }
                .filter { newer(it.version, cur) }
                .maxWithOrNull { p, q -> if (newer(p.version, q.version)) 1 else if (p.version == q.version) 0 else -1 }
        }.getOrNull()
    }
}

@Composable
fun UpdateBanner() {
    val ctx = LocalContext.current
    var up by remember { mutableStateOf<Update?>(null) }
    LaunchedEffect(Unit) { up = UpdateCheck.fetch(ctx) }
    val u = up ?: return
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).background(Palette.solid)
            .border(if (focused) 3.dp else 1.dp, if (focused) Palette.gold else Palette.grass, RectangleShape)
            .clickable(interactionSource = src, indication = null) {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u.url))) }
            }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Chip("NEW", Palette.gold)
        Text("新しいバージョン v${u.version} があります", color = Palette.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text("開く", color = Palette.void, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.background(if (focused) Palette.gold else Palette.grass).padding(horizontal = 14.dp, vertical = 8.dp))
    }
}

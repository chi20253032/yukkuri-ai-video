package com.mintplay.mcultimate

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One highlight: where to jump and the still picture taken from exactly that moment. */
class Scene(val part: String, val t: Int, val title: String, val boss: Boolean = false) {
    val asset get() = "scenes/${part}_$t.webp"
    val ep get() = Catalog.episodes.first { it.id == part }
}

object Scenes {
    val all = listOf(
        Scene("p1", 460, "海辺の草原"), Scene("p1", 660, "ダイヤ発見"), Scene("p1", 800, "はじめての夜"), Scene("p1", 1010, "わが家と塔づくり"), Scene("p1", 1060, "ミントタワー"), Scene("p1", 1095, "ゾンビキング", true),
        Scene("p2", 310, "ネザーに到着"), Scene("p2", 440, "溶岩の川を渡る"), Scene("p2", 500, "ガスト襲来", true), Scene("p2", 690, "ネザー要塞"), Scene("p2", 780, "ブレイズ戦", true),
        Scene("p3", 340, "ストロングホールド"), Scene("p3", 610, "エンドポータル起動"), Scene("p3", 710, "ドラゴンの咆哮"), Scene("p3", 1150, "空中戦", true), Scene("p3", 1500, "エンダードラゴン決戦", true),
        Scene("p4", 200, "虚空のブリッジ"), Scene("p4", 505, "エンドシティ"), Scene("p4", 1180, "エリトラ飛行"), Scene("p4", 2990, "ウィザー戦", true), Scene("p4", 3450, "ビーコン点灯"),
        Scene("p5", 200, "サンゴ礁の海"), Scene("p5", 900, "エルダーガーディアン", true), Scene("p5", 1130, "森の洋館"), Scene("p5", 1620, "エヴォーカー", true), Scene("p5", 1950, "山あいの村"), Scene("p5", 3070, "ウォーデン出現", true), Scene("p5", 3440, "リングレース"),
        Scene("p6", 870, "古代都市ふたたび"), Scene("p6", 2700, "ウォーデン再戦", true), Scene("p6", 3530, "門が開く"), Scene("p6", 3680, "深淵・第一層"), Scene("p6", 4110, "深淵を滑空"), Scene("p6", 5900, "深淵の主", true), Scene("p6", 6450, "主・最終形態", true), Scene("p6", 6750, "崩壊からの脱出"), Scene("p6", 7000, "朝日"),
    )
    /** The picture that stands for each part on the home screen. */
    private val covers = mapOf("p1" to 1060, "p2" to 440, "p3" to 1500, "p4" to 200, "p5" to 1130, "p6" to 5900)
    fun cover(part: String) = all.firstOrNull { it.part == part && it.t == covers[part] }

    private val cache = object : android.util.LruCache<String, ImageBitmap>(24) {}
    fun cached(a: String): ImageBitmap? = cache.get(a)
    suspend fun load(ctx: Context, a: String): ImageBitmap? = cache.get(a) ?: withContext(Dispatchers.IO) {
        runCatching { ctx.assets.open(a).use { BitmapFactory.decodeStream(it) }?.asImageBitmap() }.getOrNull()?.also { cache.put(a, it) } }
}

/** A real scene of the episode; the drawn pixel cover shows until it is loaded (and stays when there is none). */
@Composable
fun SceneImage(sc: Scene?, ep: Episode, modifier: Modifier) {
    val ctx = LocalContext.current
    val img by produceState(sc?.let { Scenes.cached(it.asset) }, sc) { value = sc?.let { Scenes.load(ctx, it.asset) } }
    val i = img
    if (i != null) Image(i, null, modifier, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium)
    else Cover(ep.palette, Catalog.all.indexOf(ep) + 1, modifier)
}

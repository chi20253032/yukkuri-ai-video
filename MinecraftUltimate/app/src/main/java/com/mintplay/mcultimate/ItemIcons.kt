package com.mintplay.mcultimate

import android.content.Context
import android.graphics.*

/** 16x16 pixel item icons, a port of the page's drawIcon; block items are cut from the baked texture atlas. */
class ItemIcons(ctx: Context) {
    private val atlas: Bitmap? = runCatching { ctx.assets.open("native/atlas.png").use { BitmapFactory.decodeStream(it) } }.getOrNull()
    private val cache = HashMap<String, Bitmap>()
    private val paint = Paint().apply { isFilterBitmap = false; isAntiAlias = false }

    companion object {
        val KIND = mapOf("斧" to "axe", "ツルハシ" to "pickaxe", "剣" to "sword", "弓" to "bow", "木材" to "planks", "丸石" to "cobble", "ガラス" to "glass",
            "ランプ" to "lamp", "ダイヤ" to "diamond", "黒曜石" to "obs", "火打石" to "flint", "ロッド" to "rod", "アイ" to "eye", "パール" to "pearl", "金" to "gold",
            "矢" to "arrow", "ロケット" to "rocket", "エリトラ" to "elytra", "エメラルド" to "emerald", "頭" to "skull", "スター" to "star",
            "松明" to "torch", "羊毛" to "wool", "シャード" to "shard", "深淵の核" to "core")
        private fun c(s: String): Int { val h = s.removePrefix("#"); val f = if (h.length == 3) h.map { "$it$it" }.joinToString("") else h; return (0xFF000000 or f.toLong(16)).toInt() }
    }

    fun get(label: String, tier: Int): Bitmap? {
        val kind = KIND[label] ?: return null
        val key = "$kind$tier"
        return cache.getOrPut(key) { make(kind, tier) }
    }

    private fun make(kind: String, tier: Int): Bitmap {
        val b = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888); val cv = Canvas(b); val p = Paint()
        fun px(x: Int, y: Int, w: Int, h: Int, col: String) { p.color = c(col); cv.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), p) }
        val tc = arrayOf("#b08a52", "#9aa0a8", "#e6e8ee", "#4ee8ec")[tier.coerceIn(0, 3)]; val hc = "#7a5230"
        fun handle() { for (i in 0 until 9) px(3 + i, 12 - i, 1, 1, hc) }
        when (kind) {
            "axe" -> { handle(); px(8, 2, 5, 2, tc); px(9, 4, 4, 2, tc); px(10, 6, 2, 1, tc) }
            "pickaxe" -> { handle(); px(4, 3, 9, 2, tc); px(3, 4, 2, 3, tc); px(12, 4, 2, 3, tc) }
            "sword" -> { for (i in 0 until 10) px(4 + i, 11 - i, 2, 1, tc); px(3, 11, 4, 1, "#6a6a72"); px(4, 10, 1, 3, "#6a6a72"); px(2, 13, 2, 2, hc) }
            "bow" -> { for (q in arrayOf(11 to 1, 12 to 3, 13 to 5, 13 to 8, 12 to 11, 11 to 13, 10 to 14)) px(q.first, q.second, 1, 2, hc); for (j in 2 until 14) px(10, j, 1, 1, "#e8e8e8") }
            "flint" -> { px(3, 9, 6, 4, "#4a4a52"); px(5, 6, 5, 5, "#6a6a74"); px(9, 4, 3, 3, "#8a8a96"); px(9, 10, 4, 2, "#aab"); px(11, 8, 3, 2, "#ffb050") }
            "rod" -> for (q in 0 until 10) px(3 + q, 12 - q, 2, 2, if (q % 3 == 0) "#ffd860" else "#f0a010")
            "arrow" -> { for (a in 0 until 11) px(3 + a, 12 - a, 1, 1, "#9a7a4a"); px(11, 2, 3, 3, "#dde"); px(2, 11, 3, 3, "#fff") }
            "pearl" -> { px(5, 3, 6, 10, "#1a8a76"); px(3, 5, 10, 6, "#1a8a76"); px(6, 5, 3, 3, "#6af0c8"); px(9, 9, 2, 2, "#0c4a40") }
            "eye" -> { px(5, 3, 6, 10, "#2fd88a"); px(3, 5, 10, 6, "#2fd88a"); px(6, 6, 4, 4, "#0c2a1c"); px(7, 7, 2, 2, "#7fffc0") }
            "rocket" -> { for (r in 0 until 9) px(4 + r, 11 - r, 2, 2, if (r < 2) "#ffd060" else if (r % 2 == 1) "#d83a3a" else "#f0f0f0"); px(11, 2, 3, 3, "#ff9020") }
            "elytra" -> { px(1, 4, 6, 5, "#b4b8c6"); px(9, 4, 6, 5, "#b4b8c6"); px(3, 9, 4, 3, "#9094a4"); px(9, 9, 4, 3, "#9094a4"); px(7, 3, 2, 8, "#5a5a68") }
            "emerald" -> { px(5, 3, 6, 10, "#27c566"); px(3, 5, 10, 6, "#27c566"); px(6, 5, 3, 3, "#9af0b8") }
            "skull" -> { px(3, 3, 10, 9, "#2a2a30"); px(4, 6, 3, 2, "#e8e8f0"); px(9, 6, 3, 2, "#e8e8f0"); px(6, 10, 4, 2, "#e8e8f0") }
            "star" -> { px(7, 1, 2, 14, "#ffffe0"); px(1, 7, 14, 2, "#ffffe0"); px(4, 4, 8, 8, "#ffffff") }
            "torch" -> { for (i in 0 until 8) px(6 + (i shr 2), 13 - i, 2, 1, "#7a5230"); px(7, 3, 3, 3, "#ffd060"); px(8, 2, 1, 1, "#fff6c0"); px(6, 4, 1, 2, "#ff9020") }
            "wool" -> { px(2, 3, 12, 10, "#e8e8ec"); px(2, 3, 12, 2, "#ffffff"); for (k in 0 until 6) px(3 + ((k * 5) % 10), 6 + ((k * 3) % 6), 2, 1, "#c8c8d0") }
            "shard" -> { px(7, 1, 3, 14, "#2a6a80"); px(5, 4, 7, 8, "#3ab0c8"); px(8, 2, 2, 5, "#9af6ff"); px(6, 8, 2, 3, "#7ae0f0") }
            "core" -> { px(4, 4, 8, 8, "#1a1030"); px(5, 5, 6, 6, "#7a4cff"); px(6, 6, 4, 4, "#9af6ff"); px(7, 7, 2, 2, "#ffffff"); px(7, 1, 2, 3, "#b07cff"); px(7, 12, 2, 3, "#b07cff"); px(1, 7, 3, 2, "#b07cff"); px(12, 7, 3, 2, "#b07cff") }
            "gold" -> { px(2, 6, 12, 6, "#c89a10"); px(3, 5, 10, 2, "#ffe060"); px(3, 7, 10, 4, "#f0c030"); px(4, 8, 3, 2, "#fff0a0") }
            else -> atlas?.let { a ->
                val tile = when (kind) { "obs" -> 24; "planks" -> 9; "cobble" -> 10; "glass" -> 14; "lamp" -> 15; else -> 13 }
                val tx = tile and 7; val ty = tile shr 3
                cv.drawBitmap(a, Rect(tx * 16, ty * 16, tx * 16 + 16, ty * 16 + 16), Rect(0, 0, 16, 16), paint)
            }
        }
        return b
    }

    fun draw(c: Canvas, label: String, tier: Int, l: Float, t: Float, size: Float) {
        val b = get(label, tier) ?: return
        c.drawBitmap(b, Rect(0, 0, 16, 16), RectF(l, t, l + size, t + size), paint)
    }
}

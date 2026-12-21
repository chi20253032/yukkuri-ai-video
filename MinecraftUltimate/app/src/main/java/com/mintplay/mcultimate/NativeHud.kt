package com.mintplay.mcultimate

import android.content.Context
import android.graphics.*
import android.speech.tts.TextToSpeech
import android.view.View
import org.json.JSONObject
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Snapshot of the simulation the overlay draws; written by the GL thread, read by the UI thread. */
class HudState {
    @Volatile var t = 0.0; @Volatile var hp = 20.0; @Volatile var heldSlot = 0; @Volatile var tier = 0
    @Volatile var counts = IntArray(9); @Volatile var labels = Array(9) { "" }; @Volatile var tiers = IntArray(9); @Volatile var mined = 0; @Volatile var placed = 0; @Volatile var kills = 0; @Volatile var diamonds = 0
    @Volatile var bossFrac = -1.0; @Volatile var bossName = ""; @Volatile var fps = false; @Volatile var hurt = 0.0; @Volatile var day = 1.0
    @Volatile var flash = 0.0; @Volatile var fpsNow = 0.0; @Volatile var showFps = false; @Volatile var autoLow = false; @Volatile var bar = 0f; @Volatile var ended = false; @Volatile var playing = true; @Volatile var seeking = false; @Volatile var bx = 0; @Volatile var by = 0; @Volatile var bz = 0
    /** Seek progress 0..1, viewer camera, photo mode and its look, boss name card. */
    @Volatile var seekP = 0f; @Volatile var freeCam = false; @Volatile var photo = false; @Volatile var filter = 0; @Volatile var hideHero = false; @Volatile var introAt = 0L; @Volatile var introName = ""; @Volatile var bossFx = true
    @Volatile var dark = 0.0; @Volatile var curse = 0.0; @Volatile var whiteF = 0.0; @Volatile var warp = 0.0; @Volatile var alert = -1.0
}

class EpisodeUi(json: JSONObject) {
    class Line(val t: Double, val dur: Double, val text: String)
    class Card(val t: Double, val s: String, val h: String, val e: String)
    class Banner(val t: Double, val h: String, val s: String)
    class Craft(val t0: Double, val t1: Double, val h: String, val it: List<Pair<String, String>>)
    class Objective(val l: String, val t: Double)
    val lines = json.getJSONArray("lines").let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Line(o.getDouble("t"), o.optDouble("dur", 3.0), o.getString("text")) } } }
    val cards = json.getJSONArray("cards").let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Card(o.getDouble("t"), o.getString("s"), o.getString("h"), o.getString("e")) } } }
    val banners = json.getJSONArray("banners").let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Banner(o.getDouble("t"), o.getString("h"), o.getString("s")) } } }
    val crafts = json.getJSONArray("crafts").let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o ->
        Craft(o.getDouble("t0"), o.getDouble("t1"), o.getString("h"), o.getJSONArray("it").let { b -> (0 until b.length()).map { b.getJSONArray(it).let { q -> q.getString(0) to q.optString(1, "") } } }) } } }
    val objs = json.getJSONArray("objs").let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Objective(o.getString("l"), o.getDouble("t")) } } }
    val end = json.getDouble("end")
    private val cine = json.getJSONArray("cine").let { a -> (0 until a.length()).map { a.getJSONArray(it).let { q -> q.getDouble(0) to q.getDouble(1) } } }
    val chapters = cards.map { it.t }
    fun lineAt(t: Double): Int { var r = -1; for (i in lines.indices) if (lines[i].t <= t) r = i else break; return r }
    fun cineAt(t: Double) = cine.any { t >= it.first && t < it.second }
}

/** Japanese narration through the platform TTS, triggered as the playhead crosses each line. */
class Narrator(ctx: Context) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(ctx, this); @Volatile private var ok = false
    var enabled = true; var lastIdx = -1
    var rate = 1.0; set(v) { field = v; if (ok) tts.setSpeechRate((1.12 * v).toFloat().coerceIn(.5f, 2.5f)) }
    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) { tts.setLanguage(Locale.JAPANESE); tts.setSpeechRate((1.12 * rate).toFloat().coerceIn(.5f, 2.5f)); tts.setPitch(1.2f); ok = true }
    }
    fun update(ui: EpisodeUi, t: Double, playing: Boolean) {
        val li = ui.lineAt(t)
        if (!playing) return
        if (li != lastIdx) {
            lastIdx = li
            if (li >= 0 && t - ui.lines[li].t < .8 && ok && enabled) tts.speak(ui.lines[li].text, TextToSpeech.QUEUE_FLUSH, null, "l$li")
        }
    }
    fun resync(ui: EpisodeUi, t: Double) { lastIdx = ui.lineAt(t); if (ok) tts.stop() }
    fun stop() { if (ok) tts.stop() }
    fun shutdown() { tts.shutdown() }
}

/** Canvas overlay: chapter cards, banners, crafting panel, objectives, hearts, hotbar, boss bar, subtitles. */
class HudView(ctx: Context, val ui: EpisodeUi, val st: HudState) : View(ctx) {
    private val dp = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    var capOn = true; var objsOn = true; var capSize = 1; var capBg = 2
    /** Portrait: the stage is a small 16:9 strip; captions and objectives move to the info panel below and the bar does not overlap. */
    var portrait = false
    private var k = 1f
    private val vig = Paint(); private var vigW = 0f; private var vigH = 0f
    private val icons = ItemIcons(ctx)
    private val SLOT_NAMES = arrayOf("斧", "ツルハシ", "剣", "弓", "木材", "丸石", "ガラス", "ランプ", "ダイヤ")
    private val TIER_COL = intArrayOf(0xFF9C7A4A.toInt(), 0xFF8E8E8E.toInt(), 0xFFD8D8D8.toInt(), 0xFF5BE3D9.toInt())

    private fun fmt(t: Double): String { val s = max(0, t.toInt()); return "%d:%02d".format(s / 60, s % 60) }
    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, col: Int, align: Paint.Align = Paint.Align.LEFT, shadow: Boolean = true) {
        tp.textSize = size * dp * k; tp.textAlign = align
        if (shadow) { tp.color = 0xC0000000.toInt(); c.drawText(s, x + 1.5f * dp * k, y + 1.5f * dp * k, tp) }
        tp.color = col; c.drawText(s, x, y, tp)
    }
    private fun box(c: Canvas, l: Float, t: Float, r: Float, b: Float, col: Int, rad: Float = 8f) { p.color = col; c.drawRoundRect(l, t, r, b, rad * dp * k, rad * dp * k, p) }
    private fun sstep(a: Double, b: Double, x: Double) = min(1.0, max(0.0, (x - a) / (b - a))).let { it * it * (3 - 2 * it) }

    private val warpP = Paint(); private var warpW = 0f; private var warpH = 0f
    private val darkP = Paint(); private var darkW = 0f; private var darkH = 0f
    override fun onDraw(c: Canvas) {
        val t = st.t; val W = width.toFloat(); val H = height.toFloat()
        // Layout was designed for a ~360dp-tall landscape screen; shrink on smaller stages.
        k = min(1f, max(.45f, min(H / (360 * dp), W / (640 * dp)))); val u = dp * k
        val bar = if (portrait) 0f else st.bar
        val showObjs = objsOn && !portrait; val showCap = capOn && !portrait
        val cine = ui.cineAt(t)
        if (st.seeking) {   // the picture is not ready: show how far the jump has got
            c.drawColor(0xFF080B0E.toInt()); val bw = min(W * .5f, 280 * u); val y = H / 2
            text(c, "読み込み中  ${(st.seekP * 100).toInt()}%", W / 2, y - 14 * u, 15f, Color.WHITE, Paint.Align.CENTER)
            p.color = 0xFF26323A.toInt(); c.drawRect(W / 2 - bw / 2, y, W / 2 + bw / 2, y + 5 * u, p); p.color = 0xFF8EE060.toInt(); c.drawRect(W / 2 - bw / 2, y, W / 2 - bw / 2 + bw * st.seekP, y + 5 * u, p)
            postInvalidateOnAnimation(); return
        }
        if (st.photo) { postInvalidateOnAnimation(); return }
        // soft vignette (cinematic look the web version does not have)
        if (vigW != W || vigH != H) { vigW = W; vigH = H; vig.shader = RadialGradient(W / 2, H / 2, max(W, H) * .72f, intArrayOf(0, 0, 0x55000000), floatArrayOf(0f, .62f, 1f), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, W, H, vig)
        // story overlays: darkness, curse tint, the warp swirl, white flashes
        if (st.dark > .005) {
            if (darkW != W || darkH != H) { darkW = W; darkH = H; darkP.shader = RadialGradient(W / 2, H / 2, max(W, H) * .6f, intArrayOf(0x40000000, 0x40000000, 0xF2000000.toInt()), floatArrayOf(0f, .1f, .8f), Shader.TileMode.CLAMP) }
            darkP.alpha = (min(1.0, st.dark) * 255).toInt(); c.drawRect(0f, 0f, W, H, darkP)
        }
        if (st.curse > .005) { p.color = Color.argb((min(1.0, st.curse) * 110).toInt(), 70, 140, 120); c.drawRect(0f, 0f, W, H, p) }
        if (st.warp > .005) {
            if (warpW != W || warpH != H) { warpW = W; warpH = H; warpP.shader = RadialGradient(W / 2, H / 2, max(W, H) * .7f, intArrayOf(0x8CBE6EFF.toInt(), 0xEB460A82.toInt(), 0xEB460A82.toInt()), floatArrayOf(0f, .75f, 1f), Shader.TileMode.CLAMP) }
            warpP.alpha = (min(1.0, st.warp) * 255).toInt(); c.drawRect(0f, 0f, W, H, warpP)
        }
        if (st.whiteF > .005) { p.color = Color.argb((min(1.0, st.whiteF) * 255).toInt(), 255, 255, 255); c.drawRect(0f, 0f, W, H, p) }
        if (cine) { p.color = Color.BLACK; c.drawRect(0f, 0f, W, H * .09f, p); c.drawRect(0f, H * .91f, W, H, p) }
        if (!cine) {
            // objectives
            if (showObjs) {
                var y = 22 * u + 62 * u * bar
                box(c, 10 * u, 10 * u + 62 * u * bar, 170 * u, (18 + ui.objs.size * 20) * u + 62 * u * bar, 0x66000000)
                for (o in ui.objs) { val dn = t >= o.t; y += 20 * u; val col = if (dn) 0xFF8CF08C.toInt() else Color.WHITE
                    Icons.draw(c, if (dn) Ic.CHECK else Ic.BOX, 25 * u, y - 6.5f * u, 12 * u, col); text(c, o.l, 36 * u, y - 2 * u, 13f, col) }
            }
            // clock / coords
            if (st.bar < .05f) text(c, "X ${st.bx}  Y ${st.by}  Z ${st.bz}", W - 12 * u, 24 * u, 12f, Color.WHITE, Paint.Align.RIGHT)
            // hearts
            val lift = 104 * u * bar; val hx = W / 2 - 150 * u; val hy = H - 74 * u - lift
            for (h in 0 until 10) { val cl = if (st.hp >= 2 * h + 2) 0xFFE53935.toInt() else if (st.hp >= 2 * h + 1) 0xFFEF9A9A.toInt() else 0x55FFFFFF
                p.color = cl; c.drawRect(hx + h * 15 * u, hy, hx + h * 15 * u + 11 * u, hy + 11 * u, p) }
            text(c, "Lv ${st.mined / 12}", W / 2 + 150 * u, hy + 10 * u, 12f, 0xFF9CFF6A.toInt(), Paint.Align.RIGHT)
            // hotbar
            val sw = 34 * u; val x0 = W / 2 - sw * 4.5f; val y0 = H - 54 * u - lift
            box(c, x0 - 3 * u, y0 - 3 * u, x0 + sw * 9 + 3 * u, y0 + sw + 3 * u, 0x88000000.toInt(), 4f)
            for (s in 0 until 9) {
                val l = x0 + s * sw; val tier = st.tiers[s]
                p.color = 0x55303030; c.drawRect(l + 2 * u, y0 + 2 * u, l + sw - 2 * u, y0 + sw - 2 * u, p)
                if (icons.get(st.labels[s], tier) != null) icons.draw(c, st.labels[s], tier, l + 3 * u, y0 + 3 * u, sw - 6 * u)
                else text(c, st.labels[s].take(3), l + sw / 2, y0 + sw / 2 + 4 * u, 9f, Color.WHITE, Paint.Align.CENTER)
                if (st.counts[s] > 0) text(c, st.counts[s].toString(), l + sw - 3 * u, y0 + sw - 3 * u, 10f, Color.WHITE, Paint.Align.RIGHT)
                if (s == st.heldSlot) { p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * u; p.color = Color.WHITE; c.drawRect(l + 1 * u, y0 + 1 * u, l + sw - 1 * u, y0 + sw - 1 * u, p); p.style = Paint.Style.FILL }
            }
            if (st.fps) { p.color = 0xCCFFFFFF.toInt(); c.drawRect(W / 2 - 8 * u, H / 2 - 1 * u, W / 2 + 8 * u, H / 2 + 1 * u, p); c.drawRect(W / 2 - 1 * u, H / 2 - 8 * u, W / 2 + 1 * u, H / 2 + 8 * u, p) }
        }
        // boss bar
        if (st.bossFrac >= 0) {
            text(c, st.bossName, W / 2, 30 * u, 14f, 0xFFFF8A80.toInt(), Paint.Align.CENTER)
            box(c, W / 2 - 160 * u, 36 * u, W / 2 + 160 * u, 46 * u, 0x88000000.toInt(), 3f)
            box(c, W / 2 - 160 * u, 36 * u, W / 2 - 160 * u + (320 * u * st.bossFrac).toFloat(), 46 * u, 0xFFE53935.toInt(), 3f)
        }
        // chapter card
        for (cd in ui.cards) if (t >= cd.t && t - cd.t < 5.2) {
            val a = (min(sstep(0.0, .6, t - cd.t), 1 - sstep(4.4, 5.2, t - cd.t)) * 255).toInt()
            box(c, W / 2 - 220 * u, H / 2 - 70 * u, W / 2 + 220 * u, H / 2 + 60 * u, Color.argb(a * 170 / 255, 0, 0, 0), 14f)
            text(c, cd.s, W / 2, H / 2 - 38 * u, 14f, Color.argb(a, 120, 230, 200), Paint.Align.CENTER)
            text(c, cd.h, W / 2, H / 2 + 4 * u, 30f, Color.argb(a, 255, 255, 255), Paint.Align.CENTER)
            text(c, cd.e, W / 2, H / 2 + 38 * u, 15f, Color.argb(a, 230, 230, 230), Paint.Align.CENTER)
        }
        // banner
        for (b in ui.banners) if (t >= b.t && t - b.t < 3.4) {
            val a = (min(sstep(0.0, .3, t - b.t), 1 - sstep(2.9, 3.4, t - b.t)) * 255).toInt()
            text(c, b.h, W / 2, H * .3f, 36f, Color.argb(a, 255, 214, 79), Paint.Align.CENTER)
            text(c, b.s, W / 2, H * .3f + 30 * u, 16f, Color.argb(a, 255, 255, 255), Paint.Align.CENTER)
        }
        // crafting panel
        for (cr in ui.crafts) if (t >= cr.t0 && t < cr.t1) {
            val top = H * .2f; box(c, W - 260 * u, top, W - 14 * u, top + (40 + cr.it.size * 24) * u, 0xAA000000.toInt())
            text(c, cr.h, W - 246 * u, top + 26 * u, 16f, 0xFFFFD54F.toInt())
            cr.it.forEachIndexed { i, q -> text(c, q.first, W - 246 * u, top + (52 + i * 24) * u, 13f, Color.WHITE); text(c, q.second, W - 24 * u, top + (52 + i * 24) * u, 13f, 0xFF8CF08C.toInt(), Paint.Align.RIGHT) }
        }
        // end stats
        if (t >= ui.end - 11) {
            box(c, W / 2 - 180 * u, H / 2 - 80 * u, W / 2 + 180 * u, H / 2 + 80 * u, 0xAA000000.toInt(), 14f)
            text(c, "RESULT", W / 2, H / 2 - 48 * u, 20f, 0xFFFFD54F.toInt(), Paint.Align.CENTER)
            val rows = listOf("掘ったブロック" to st.mined, "置いたブロック" to st.placed, "倒した敵" to st.kills, "ダイヤ" to st.diamonds)
            rows.forEachIndexed { i, r -> text(c, r.first, W / 2 - 150 * u, H / 2 - 16 * u + i * 26 * u, 15f, Color.WHITE); text(c, r.second.toString(), W / 2 + 150 * u, H / 2 - 16 * u + i * 26 * u, 15f, Color.WHITE, Paint.Align.RIGHT) }
        }
        // subtitles
        val li = ui.lineAt(t)
        if (showCap && li >= 0 && t < ui.lines[li].t + ui.lines[li].dur) {
            val fs = floatArrayOf(15f, 19f, 25f)[capSize.coerceIn(0, 2)]
            val s = ui.lines[li].text; tp.textSize = fs * u; val tw = tp.measureText(s)
            val by = if (cine) H * .91f - 14 * u - 70 * u * bar else H - 92 * u - 104 * u * bar
            val bgA = intArrayOf(0, 0x60, 0xB0)[capBg.coerceIn(0, 2)]
            if (bgA > 0) box(c, W / 2 - tw / 2 - 16 * u, by - (fs + 11) * u, W / 2 + tw / 2 + 16 * u, by + 10 * u, bgA shl 24)
            text(c, s, W / 2, by - 3 * u, fs, Color.WHITE, Paint.Align.CENTER, bgA == 0)
        }
        if (st.alert >= 0 && !cine) {
            val aw = min(W * .34f, 260 * u); val ax = W / 2 - aw / 2; val ay = H * .17f
            text(c, "警戒度", W / 2, ay, 11f, 0xFFBBFFFF.toInt(), Paint.Align.CENTER, false)
            box(c, ax, ay + 4 * u, ax + aw, ay + 12 * u, 0xB300141A.toInt(), 1f)
            val fw = (aw * st.alert.coerceIn(0.0, 1.0)).toFloat()
            if (fw > 0) { p.shader = LinearGradient(ax, 0f, ax + aw, 0f, intArrayOf(0xFF2FD8D0.toInt(), 0xFF9AF6FF.toInt(), 0xFFFF5A7A.toInt()), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP); c.drawRect(ax, ay + 4 * u, ax + fw, ay + 12 * u, p); p.shader = null }
            text(c, "静か", ax, ay + 22 * u, 9f, 0xB3BBFFFF.toInt(), Paint.Align.LEFT, false)
            text(c, "注意", W / 2, ay + 22 * u, 9f, 0xB3BBFFFF.toInt(), Paint.Align.CENTER, false)
            text(c, "危険", ax + aw, ay + 22 * u, 9f, 0xB3BBFFFF.toInt(), Paint.Align.RIGHT, false)
        }
        val ia = android.os.SystemClock.uptimeMillis() - st.introAt
        if (st.bossFx && ia in 0..3200) {   // boss entrance: a dark band with the name
            val a = (min(ia / 350f, (3200 - ia) / 600f)).coerceIn(0f, 1f); val y = H * .4f; val hh = 34 * u
            p.shader = LinearGradient(0f, 0f, W, 0f, intArrayOf(0, Color.argb((a * 215).toInt(), 10, 4, 8), Color.argb((a * 215).toInt(), 10, 4, 8), 0), floatArrayOf(0f, .25f, .75f, 1f), Shader.TileMode.CLAMP); c.drawRect(0f, y - hh, W, y + hh, p); p.shader = null
            val lw = W * .3f * min(1f, ia / 700f); p.color = Color.argb((a * 255).toInt(), 230, 70, 70); c.drawRect(W / 2 - lw, y - hh, W / 2 + lw, y - hh + 2 * u, p); c.drawRect(W / 2 - lw, y + hh - 2 * u, W / 2 + lw, y + hh, p)
            text(c, "BOSS", W / 2, y - 14 * u, 11f, Color.argb((a * 255).toInt(), 255, 140, 140), Paint.Align.CENTER, false)
            text(c, st.introName, W / 2, y + 16 * u, 26f, Color.argb((a * 255).toInt(), 255, 255, 255), Paint.Align.CENTER, false)
        }
        if (st.showFps) {
            val f = st.fpsNow; val col = if (f >= 50) 0xFF8CF08C.toInt() else if (f >= 28) 0xFFFFD54F.toInt() else 0xFFFF6E6E.toInt()
            box(c, W / 2 - 52 * u, 6 * u, W / 2 + 52 * u, 26 * u, 0x99000000.toInt(), 4f)
            text(c, "%.0f FPS%s".format(f, if (st.autoLow) " 軽量" else ""), W / 2, 21 * u, 12f, col, Paint.Align.CENTER, false)
        }
        if (st.flash > .01) { p.color = Color.argb((min(1.0, st.flash) * 70).toInt(), 230, 235, 255); c.drawRect(0f, 0f, W, H, p) }
        // hurt flash / fades
        if (st.hurt > 0.01) { p.color = Color.argb((st.hurt * .8 * 120).toInt(), 255, 0, 0); c.drawRect(0f, 0f, W, H, p) }
        val fade = min(1.0, (1 - sstep(0.0, 1.6, t)) + sstep(ui.end - 3.5, ui.end, t))
        if (fade > 0.005) { p.color = Color.argb((fade * 255).toInt(), 0, 0, 0); c.drawRect(0f, 0f, W, H, p) }
        postInvalidateOnAnimation()
    }
}

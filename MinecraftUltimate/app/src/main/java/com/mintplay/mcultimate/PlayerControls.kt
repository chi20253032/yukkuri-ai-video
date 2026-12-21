package com.mintplay.mcultimate

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Player options, kept between sessions. */
class PlayerSettings(ctx: Context) {
    private val sp = ctx.getSharedPreferences("player_settings", Context.MODE_PRIVATE)
    var music = sp.getBoolean("music", true); var sfx = sp.getBoolean("sfx", true); var voice = sp.getBoolean("voice", true)
    var caps = sp.getBoolean("caps", true); var objs = sp.getBoolean("objs", true); var speed = sp.getFloat("speed", 1f).toDouble()
    /** 0 high, 1 standard, 2 battery saver. */
    var quality = sp.getInt("quality", 1)
    var showFps = sp.getBoolean("fps", false)
    var autoNext = sp.getBoolean("autonext", false)
    /** Lets the player drop resolution and shadows by itself when frames run slow. */
    var autoQ = sp.getBoolean("autoq", true)
    var capSize = sp.getInt("capsize", 1); var capBg = sp.getInt("capbg", 2)
    /** Extra picture effects, each can be switched off by itself; [bossFx] = name card and slow motion. */
    var fxReflect = sp.getBoolean("fx_reflect", true); var fxRays = sp.getBoolean("fx_rays", true); var fxAo = sp.getBoolean("fx_ao", true); var bossFx = sp.getBoolean("boss_fx", true)
    fun save() = sp.edit().putBoolean("fx_reflect", fxReflect).putBoolean("fx_rays", fxRays).putBoolean("fx_ao", fxAo).putBoolean("boss_fx", bossFx).putBoolean("music", music).putBoolean("sfx", sfx).putBoolean("voice", voice).putBoolean("caps", caps)
        .putBoolean("objs", objs).putFloat("speed", speed.toFloat()).putInt("quality", quality).putBoolean("fps", showFps).putBoolean("autonext", autoNext).putBoolean("autoq", autoQ).putInt("capsize", capSize).putInt("capbg", capBg).apply()
    companion object { val SPEEDS = doubleArrayOf(.5, .75, 1.0, 1.25, 1.5, 2.0); val QUALITY = arrayOf("高画質", "標準", "省電力"); val SCALE = floatArrayOf(1f, .85f, .6f); val CAPSIZE = arrayOf("小", "中", "大"); val CAPBG = arrayOf("なし", "薄い", "濃い") }
}

interface PlayerHost {
    fun togglePlay(); fun setPlay(on: Boolean); fun seekTo(t: Double); fun exitPlayer(); fun openNext(); fun settingsChanged()
    fun setFreeCam(on: Boolean); fun orbit(dx: Double, dy: Double); fun zoomCam(k: Double); fun panCam(dx: Double, dy: Double); fun setPhoto(on: Boolean); fun shoot()
    val nextLabel: String
}

/**
 * Touch and remote-control player UI drawn on a Canvas: bottom bar (seek bar with chapter ticks, play, +-10 s, time),
 * chapter list, settings, resume and end prompts. All icons come from [Icons], never from text glyphs.
 */
class PlayerControls(ctx: Context, val ui: EpisodeUi, val st: HudState, val set: PlayerSettings, val title: String, val host: PlayerHost) : View(ctx) {
    private val dp = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val ACCENT = 0xFF8EE060.toInt(); private val DIM = 0xFFB4C4C2.toInt()

    enum class Panel { NONE, CHAPTERS, SETTINGS }
    enum class Prompt { NONE, RESUME, END }
    var panel = Panel.NONE; var prompt = Prompt.NONE; var resumeT = 0.0
    private var lastTouch = SystemClock.uptimeMillis(); private var shown = 1f; private var wantShown = true
    private var endShown = false

    private class Item(val id: String, val row: Int, val rect: RectF, val act: () -> Unit)
    private val items = ArrayList<Item>(); private var focus: String? = null
    private var dragSeek = false; private var dragT = 0.0; private var downX = 0f; private var downY = 0f; private var panelScroll = 0f; private var scrollStartY = 0f; private var moved = false

    // the system would lay a white film over the whole picture for a focused view when a keyboard or gamepad is used
    init { isFocusable = true; isFocusableInTouchMode = true; if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); requestFocus() }
    // Pre-IME runs before the framework spends the first D-pad press on leaving touch mode.
    override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_HOME || keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (event.action == KeyEvent.ACTION_DOWN) return key(keyCode)
        return keyCode == KeyEvent.KEYCODE_BACK
    }

    fun poke() { lastTouch = SystemClock.uptimeMillis(); wantShown = true }
    private val barVisible get() = shown > .02f
    private fun fmt(t: Double): String { val s = max(0, t.toInt()); return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, col: Int, align: Paint.Align = Paint.Align.LEFT) { tp.textSize = size * dp; tp.textAlign = align; tp.color = col; c.drawText(s, x, y, tp) }
    private fun chapterAt(t: Double): Int { var r = -1; for (i in ui.cards.indices) if (ui.cards[i].t <= t + .01) r = i; return r }
    private fun alphaOf(col: Int, a: Float) = Color.argb((Color.alpha(col) * a).toInt(), Color.red(col), Color.green(col), Color.blue(col))

    private fun seekX0() = 24 * dp; private fun seekX1() = width - 24 * dp; private fun seekY() = height - 74 * dp
    private fun tAtX(x: Float) = ((x - seekX0()) / (seekX1() - seekX0())).coerceIn(0f, 1f) * ui.end

    override fun onDraw(c: Canvas) {
        val W = width.toFloat(); val H = height.toFloat(); val u = dp
        val now = SystemClock.uptimeMillis()
        if ((st.t >= ui.end - 1.2 || st.ended) && !endShown) { endShown = true; autoNextAt = now + 6000; prompt = Prompt.END; panel = Panel.NONE; focus = "e_next"; host.setPlay(false) }
        if (st.t < ui.end - 5 && !st.ended) endShown = false
        val keep = !st.playing || panel != Panel.NONE || prompt != Prompt.NONE || dragSeek
        if (!keep && now - lastTouch > 3200) wantShown = false
        shown += ((if (wantShown || keep) 1f else 0f) - shown) * .25f
        items.clear()
        if (st.photo) { drawPhoto(c); drawToast(c, now); postInvalidateOnAnimation(); return }
        val a = shown; st.bar = shown
        if (a > .02f) {
            // gradients top and bottom
            p.shader = LinearGradient(0f, H - 150 * u, 0f, H, 0, alphaOf(0xD0000000.toInt(), a), Shader.TileMode.CLAMP); c.drawRect(0f, H - 150 * u, W, H, p)
            p.shader = LinearGradient(0f, 0f, 0f, 80 * u, alphaOf(0xB0000000.toInt(), a), 0, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, W, 80 * u, p); p.shader = null
            // top: back + title + chapter
            val bb = RectF(12 * u, 10 * u, 56 * u, 54 * u); button(c, "back", 0, bb, Ic.BACK, a) { host.exitPlayer() }
            // top right: viewer camera and photo mode
            val pb = RectF(W - 56 * u, 10 * u, W - 12 * u, 54 * u); button(c, "photo", 0, pb, Ic.CAMERA, a) { openPhoto() }
            val fb = RectF(W - 104 * u, 10 * u, W - 60 * u, 54 * u); button(c, "free", 0, fb, Ic.ORBIT, a, st.freeCam) { toggleFree() }
            c.save(); c.clipRect(0f, 0f, W - 110 * u, 60 * u)
            text(c, title, 66 * u, 30 * u, 15f, alphaOf(Color.WHITE, a))
            val ci = chapterAt(if (dragSeek) dragT else st.t); if (ci >= 0) text(c, ui.cards[ci].h, 66 * u, 49 * u, 12f, alphaOf(DIM, a))
            c.restore()
            // seek bar
            val x0 = seekX0(); val x1 = seekX1(); val sy = seekY(); val tt = if (dragSeek) dragT else st.t
            val fx = x0 + (x1 - x0) * (tt / ui.end).toFloat().coerceIn(0f, 1f)
            val fSeek = focus == "seek"
            p.color = alphaOf(0x55FFFFFF, a); c.drawRect(x0, sy - 2 * u, x1, sy + 2 * u, p)
            p.color = alphaOf(ACCENT, a); c.drawRect(x0, sy - 2 * u, fx, sy + 2 * u, p)
            for (cd in ui.cards) { val tx = x0 + (x1 - x0) * (cd.t / ui.end).toFloat(); p.color = alphaOf(0xFF0B0E10.toInt(), a); c.drawRect(tx - 1.2f * u, sy - 3 * u, tx + 1.2f * u, sy + 3 * u, p) }
            p.color = alphaOf(Color.WHITE, a); val kr = if (dragSeek || fSeek) 9 * u else 6.5f * u; c.drawRect(fx - kr, sy - kr, fx + kr, sy + kr, p)
            if (fSeek) { p.style = Paint.Style.STROKE; p.strokeWidth = 2 * u; p.color = alphaOf(ACCENT, a); c.drawRect(fx - kr - 3 * u, sy - kr - 3 * u, fx + kr + 3 * u, sy + kr + 3 * u, p); p.style = Paint.Style.FILL }
            items.add(Item("seek", 1, RectF(x0 - 10 * u, sy - 22 * u, x1 + 10 * u, sy + 22 * u)) {})
            if (dragSeek) {   // preview bubble
                val lab = fmt(dragT) + (if (ci >= 0) "  " + ui.cards[ci].h else "")
                val li = ui.lineAt(dragT); val line = if (li >= 0) ui.lines[li].text.let { if (it.length > 26) it.take(25) + "…" else it } else ""
                tp.textSize = 13 * u; val tw = max(tp.measureText(lab), tp.measureText(line)) + 24 * u
                val bx = (fx - tw / 2).coerceIn(8 * u, W - tw - 8 * u); val top = sy - (if (line.isEmpty()) 54 else 76) * u
                p.color = 0xE8101418.toInt(); c.drawRoundRect(bx, top, bx + tw, sy - 24 * u, 6 * u, 6 * u, p)
                text(c, lab, bx + tw / 2, top + 20 * u, 13f, ACCENT, Paint.Align.CENTER)
                if (line.isNotEmpty()) text(c, line, bx + tw / 2, top + 42 * u, 13f, Color.WHITE, Paint.Align.CENTER)
            }
            // buttons row
            val by = H - 32 * u; val bs = 44 * u
            var x = 16 * u
            button(c, "rew", 2, RectF(x, by - bs / 2, x + bs, by + bs / 2), Ic.BACK10, a) { host.seekTo(st.t - 10) }; x += bs + 4 * u
            button(c, "play", 2, RectF(x, by - bs / 2, x + bs, by + bs / 2), if (st.playing) Ic.PAUSE else Ic.PLAY, a) { host.togglePlay() }; x += bs + 4 * u
            button(c, "fwd", 2, RectF(x, by - bs / 2, x + bs, by + bs / 2), Ic.FWD10, a) { host.seekTo(st.t + 10) }; x += bs + 14 * u
            val time = fmt(tt) + " / " + fmt(ui.end); tp.textSize = 14 * u; val room = W - 16 * u - 3 * bs - 14 * u - x; val fit = min(1f, room / tp.measureText(time))
            text(c, time, x, by + 5 * u, 14f * fit, alphaOf(Color.WHITE, a))
            if (st.seeking && W > 560 * u) text(c, "読み込み中…", x + 150 * u, by + 5 * u, 13f, alphaOf(ACCENT, a))
            var rx = W - 16 * u - bs
            button(c, "set", 2, RectF(rx, by - bs / 2, rx + bs, by + bs / 2), Ic.GEAR, a) { panel = if (panel == Panel.SETTINGS) Panel.NONE else Panel.SETTINGS; panelScroll = 0f; focus = "s0" }; rx -= bs + 4 * u
            button(c, "chap", 2, RectF(rx, by - bs / 2, rx + bs, by + bs / 2), Ic.LIST, a) { openChapters() }; rx -= bs + 4 * u
            button(c, "mark", 2, RectF(rx, by - bs / 2, rx + bs, by + bs / 2), Ic.FLAG, a) { addMark() }
            // centre play icon while paused
            if (!st.playing && prompt == Prompt.NONE && panel == Panel.NONE && !st.seeking) {
                p.color = alphaOf(0x99000000.toInt(), a); c.drawCircle(W / 2, H / 2, 38 * u, p); Icons.draw(c, Ic.PLAY, W / 2 + 3 * u, H / 2, 34 * u, alphaOf(Color.WHITE, a))
            }
        }
        when (panel) { Panel.CHAPTERS -> drawChapters(c); Panel.SETTINGS -> drawSettings(c); else -> {} }
        if (prompt != Prompt.NONE) drawPrompt(c)
        drawToast(c, now)
        if (focus != null && items.none { it.id == focus }) focus = null
        postInvalidateOnAnimation()
    }

    private fun drawToast(c: Canvas, now: Long) {
        if (now >= toastUntil) return
        val u = dp; tp.textSize = 14 * u; val tw = tp.measureText(toast) + 28 * u; val x = width / 2f
        p.color = 0xE0101418.toInt(); c.drawRoundRect(x - tw / 2, 70 * u, x + tw / 2, 104 * u, 8 * u, 8 * u, p); text(c, toast, x, 92 * u, 14f, Color.WHITE, Paint.Align.CENTER)
    }

    // ---------- viewer camera and photo mode ----------
    private val touchHint get() = context.packageManager.hasSystemFeature("android.hardware.touchscreen")
    private fun toggleFree() {
        val on = !st.freeCam; host.setFreeCam(on)
        if (on) { focus = null; wantShown = false; lastTouch = 0; showToast(if (touchHint) "自由カメラ：なぞって回す・2本指で拡大" else "自由カメラ：十字キーで回す・決定でメニュー・戻るで終了", 3500) } else showToast("自由カメラを終了しました")
    }
    private var camKeys = true
    private fun openPhoto() { panel = Panel.NONE; host.setPhoto(true); camKeys = true; focus = null; showToast(if (touchHint) "なぞって構図を決めて、丸いボタンで撮影" else "十字キーで構図・決定で撮影・戻るでメニュー", 3500) }
    private fun closePhoto() { host.setPhoto(false); st.filter = 0; st.hideHero = false; focus = "photo"; poke() }
    private fun drawPhoto(c: Canvas) {
        val u = dp; val W = width.toFloat(); val H = height.toFloat(); val y = H - 44 * u
        p.color = 0xA0000000.toInt(); c.drawRect(0f, H - 88 * u, W, H, p)
        val sr = 28 * u; val f = focus == "ph_shoot" || camKeys && !touchHint
        p.color = Color.WHITE; c.drawCircle(W / 2, y, sr, p); p.color = 0xFF101418.toInt(); c.drawCircle(W / 2, y, sr - 4 * u, p); p.color = if (f) ACCENT else Color.WHITE; c.drawCircle(W / 2, y, sr - 7 * u, p)
        val side = min(130 * u, W / 2 - sr - 22 * u - 52 * u)
        items.add(Item("ph_close", 50, RectF(10 * u, 10 * u, 54 * u, 54 * u)) { closePhoto() }); val cb = items.removeAt(items.size - 1); button(c, "ph_close", 50, cb.rect, Ic.CLOSE, 1f, act = cb.act)
        chip(c, "ph_filter", RectF(W / 2 - sr - 14 * u - side, y - 20 * u, W / 2 - sr - 14 * u, y + 20 * u), "色：" + FILTERS[st.filter]) { st.filter = (st.filter + 1) % FILTERS.size }
        items.add(Item("ph_shoot", 50, RectF(W / 2 - sr, y - sr, W / 2 + sr, y + sr)) { host.shoot() })
        chip(c, "ph_hero", RectF(W / 2 + sr + 14 * u, y - 20 * u, W / 2 + sr + 14 * u + side, y + 20 * u), if (st.hideHero) "主人公：なし" else "主人公：あり") { st.hideHero = !st.hideHero }
    }
    private fun chip(c: Canvas, id: String, r: RectF, label: String, act: () -> Unit) {
        val f = focus == id; p.color = if (f) 0x66FFFFFF else 0x33FFFFFF; c.drawRoundRect(r, 8 * dp, 8 * dp, p)
        if (f) { p.style = Paint.Style.STROKE; p.strokeWidth = 2 * dp; p.color = ACCENT; c.drawRoundRect(r, 8 * dp, 8 * dp, p); p.style = Paint.Style.FILL }
        text(c, label, r.centerX(), r.centerY() + 5 * dp, 13f, Color.WHITE, Paint.Align.CENTER); items.add(Item(id, 50, r, act))
    }
    private val FILTERS = arrayOf("ふつう", "あたたかい", "白黒", "映画", "あざやか")
    private fun camKey(code: Int): Boolean {
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> host.orbit(.14, 0.0); KeyEvent.KEYCODE_DPAD_RIGHT -> host.orbit(-.14, 0.0)
            KeyEvent.KEYCODE_DPAD_UP -> host.orbit(0.0, .1); KeyEvent.KEYCODE_DPAD_DOWN -> host.orbit(0.0, -.1)
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> host.zoomCam(.88)
            KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> host.zoomCam(1.14)
            else -> return false
        }
        return true
    }
    private fun photoKey(code: Int): Boolean {
        val center = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) { if (camKeys) { camKeys = false; focus = "ph_filter" } else closePhoto(); return true }
        if (camKeys) { if (center) host.shoot() else return camKey(code); return true }
        val row = items.filter { it.row == 50 }.sortedBy { it.rect.centerX() }; val i = row.indexOfFirst { it.id == focus }
        when {
            code == KeyEvent.KEYCODE_DPAD_LEFT -> focus = row.getOrNull(max(0, i - 1))?.id; code == KeyEvent.KEYCODE_DPAD_RIGHT -> focus = row.getOrNull(min(row.size - 1, i + 1))?.id
            code == KeyEvent.KEYCODE_DPAD_UP -> { camKeys = true; focus = null }
            center -> row.getOrNull(i)?.act?.invoke(); else -> return false
        }
        return true
    }

    private fun button(c: Canvas, id: String, row: Int, r: RectF, ic: Ic, a: Float, on: Boolean = false, act: () -> Unit) {
        val f = focus == id
        p.color = alphaOf(if (f) 0x66FFFFFF else 0x22FFFFFF, a); c.drawRoundRect(r, 8 * dp, 8 * dp, p)
        if (f) { p.style = Paint.Style.STROKE; p.strokeWidth = 2 * dp; p.color = alphaOf(ACCENT, a); c.drawRoundRect(r, 8 * dp, 8 * dp, p); p.style = Paint.Style.FILL }
        Icons.draw(c, ic, r.centerX(), r.centerY(), r.height() * .48f, alphaOf(if (on) ACCENT else Color.WHITE, a))
        items.add(Item(id, row, r, act))
    }

    private fun textButton(c: Canvas, id: String, row: Int, r: RectF, label: String, ic: Ic?, primary: Boolean, act: () -> Unit) {
        val f = focus == id
        p.color = if (primary) ACCENT else 0x33FFFFFF; c.drawRoundRect(r, 8 * dp, 8 * dp, p)
        if (f) { p.style = Paint.Style.STROKE; p.strokeWidth = 3 * dp; p.color = Color.WHITE; c.drawRoundRect(r, 8 * dp, 8 * dp, p); p.style = Paint.Style.FILL }
        val col = if (primary) 0xFF0B1A08.toInt() else Color.WHITE
        tp.textSize = 15 * dp; val tw = tp.measureText(label); val iw = if (ic != null) 22 * dp else 0f
        val sx = r.centerX() - (tw + iw) / 2
        if (ic != null) Icons.draw(c, ic, sx + 8 * dp, r.centerY(), 16 * dp, col)
        text(c, label, sx + iw, r.centerY() + 5 * dp, 15f, col)
        items.add(Item(id, row, r, act))
    }

    private fun panelRect(): RectF { val w = min(360 * dp, width * .8f); return RectF(width - w, 0f, width.toFloat(), height.toFloat()) }

    fun openChapters() {
        panel = if (panel == Panel.CHAPTERS) Panel.NONE else Panel.CHAPTERS
        val ci = max(0, chapterAt(st.t)); focus = "c$ci"; panelScroll = max(0f, ci * 52 * dp - height * .35f)
    }

    private fun drawChapters(c: Canvas) {
        val r = panelRect(); val u = dp
        p.color = 0xF00E1418.toInt(); c.drawRect(r, p)
        text(c, "チャプター", r.left + 20 * u, 36 * u, 16f, Color.WHITE)
        button(c, "pclose", 10, RectF(r.right - 52 * u, 10 * u, r.right - 12 * u, 50 * u), Ic.CLOSE, 1f) { panel = Panel.NONE; focus = "chap" }
        val top = 62 * u; val rh = 52 * u
        val bmRows = if (marks.isEmpty()) 0 else marks.size + 1
        maxScroll = max(0f, (ui.cards.size + bmRows) * rh - (height - top - 10 * u))
        panelScroll = panelScroll.coerceIn(0f, maxScroll)
        c.save(); c.clipRect(r.left, top, r.right, r.bottom)
        val cur = chapterAt(st.t)
        for ((i, cd) in ui.cards.withIndex()) {
            val y = top + i * rh - panelScroll; if (y > height || y + rh < top) { items.add(Item("c$i", 20 + i, RectF(r.left, y, r.right, y + rh - 4 * u)) { seekChapter(i) }); continue }
            val rr = RectF(r.left + 10 * u, y, r.right - 10 * u, y + rh - 4 * u); val f = focus == "c$i"
            p.color = if (i == cur) 0xFF1D2A22.toInt() else 0xFF151D22.toInt(); c.drawRoundRect(rr, 6 * u, 6 * u, p)
            if (f) { p.style = Paint.Style.STROKE; p.strokeWidth = 2 * u; p.color = ACCENT; c.drawRoundRect(rr, 6 * u, 6 * u, p); p.style = Paint.Style.FILL }
            text(c, fmt(cd.t), rr.left + 12 * u, rr.centerY() + 5 * u, 13f, if (i == cur) ACCENT else DIM)
            text(c, cd.h, rr.left + 70 * u, rr.centerY() - 2 * u, 14f, Color.WHITE)
            text(c, cd.s, rr.left + 70 * u, rr.centerY() + 15 * u, 10f, DIM)
            if (i == cur) Icons.draw(c, Ic.PLAY, rr.right - 18 * u, rr.centerY(), 12 * u, ACCENT)
            items.add(Item("c$i", 20 + i, rr) { seekChapter(i) })
        }
        if (marks.isNotEmpty()) {
            val hy = top + ui.cards.size * rh - panelScroll
            text(c, "しおり", r.left + 20 * u, hy + 32 * u, 13f, DIM)
            for ((j, m) in marks.withIndex()) {
                val y = top + (ui.cards.size + 1 + j) * rh - panelScroll
                val rr = RectF(r.left + 10 * u, y, r.right - 58 * u, y + rh - 4 * u); val f = focus == "b$j"
                p.color = 0xFF151D22.toInt(); c.drawRoundRect(rr, 6 * u, 6 * u, p)
                if (f) { p.style = Paint.Style.STROKE; p.strokeWidth = 2 * u; p.color = ACCENT; c.drawRoundRect(rr, 6 * u, 6 * u, p); p.style = Paint.Style.FILL }
                Icons.draw(c, Ic.FLAG, rr.left + 18 * u, rr.centerY(), 14 * u, ACCENT)
                text(c, fmt(m), rr.left + 34 * u, rr.centerY() + 5 * u, 13f, Color.WHITE)
                val ch = chapterAt(m); if (ch >= 0) text(c, ui.cards[ch].h, rr.left + 84 * u, rr.centerY() + 5 * u, 13f, DIM)
                items.add(Item("b$j", 20 + ui.cards.size + j * 2, rr) { host.seekTo(m); panel = Panel.NONE })
                val xr = RectF(r.right - 52 * u, y + 4 * u, r.right - 12 * u, y + rh - 8 * u); val fx2 = focus == "bx$j"
                p.color = if (fx2) 0x66FFFFFF else 0x22FFFFFF; c.drawRoundRect(xr, 6 * u, 6 * u, p)
                if (fx2) { p.style = Paint.Style.STROKE; p.strokeWidth = 2 * u; p.color = ACCENT; c.drawRoundRect(xr, 6 * u, 6 * u, p); p.style = Paint.Style.FILL }
                Icons.draw(c, Ic.CLOSE, xr.centerX(), xr.centerY(), 14 * u, Color.WHITE)
                items.add(Item("bx$j", 21 + ui.cards.size + j * 2, xr) { marks.removeAt(j); saveMarks(); focus = if (marks.isEmpty()) "c0" else "b${min(j, marks.size - 1)}" })
            }
        }
        c.restore()
    }
    private var maxScroll = 0f
    /** Uptime when the end screen moves on by itself (continuous play); -1 once the viewer touches anything. */
    private var autoNextAt = -1L
    private val bmPrefs = context.getSharedPreferences("bookmarks", Context.MODE_PRIVATE)
    private var marks: MutableList<Double> = bmPrefs.getString(title, "")!!.split(',').mapNotNull { it.toDoubleOrNull() }.sorted().toMutableList()
    private fun saveMarks() = bmPrefs.edit().putString(title, marks.joinToString(",") { "%.1f".format(java.util.Locale.US, it) }).apply()
    private var toast = ""; private var toastUntil = 0L
    fun showToast(s: String, ms: Long = 1600) { toast = s; toastUntil = SystemClock.uptimeMillis() + ms }
    fun addMark() {
        val t = st.t
        if (marks.any { abs(it - t) < 3 }) { toast = "ここには、しおりがあります"; toastUntil = SystemClock.uptimeMillis() + 1600; return }
        marks.add(t); marks.sort(); if (marks.size > 30) marks.removeAt(0); saveMarks()
        toast = "しおりを追加しました  " + fmt(t); toastUntil = SystemClock.uptimeMillis() + 1600
    }
    private fun seekChapter(i: Int) { host.seekTo(ui.cards[i].t + .05); panel = Panel.NONE; focus = "chap"; poke() }

    private fun drawSettings(c: Canvas) {
        val r = panelRect(); val u = dp
        p.color = 0xF00E1418.toInt(); c.drawRect(r, p)
        text(c, "設定", r.left + 20 * u, 36 * u, 16f, Color.WHITE)
        button(c, "pclose", 10, RectF(r.right - 52 * u, 10 * u, r.right - 12 * u, 50 * u), Ic.CLOSE, 1f) { panel = Panel.NONE; focus = "set" }
        val rows = listOf<Triple<String, String, Boolean?>>(Triple("BGM", "", set.music), Triple("効果音", "", set.sfx), Triple("ナレーション", "", set.voice),
            Triple("字幕", "", set.caps), Triple("目標リスト", "", set.objs), Triple("再生速度", fmtSpeed(set.speed), null), Triple("画質", PlayerSettings.QUALITY[set.quality], null), Triple("FPS表示", "", set.showFps), Triple("次のパートを自動再生", "", set.autoNext),
            Triple("重いとき自動で画質を下げる", "", set.autoQ), Triple("字幕の大きさ", PlayerSettings.CAPSIZE[set.capSize], null), Triple("字幕の背景", PlayerSettings.CAPBG[set.capBg], null),
            Triple("水面の反射", "", set.fxReflect), Triple("光の筋", "", set.fxRays), Triple("物の角の影", "", set.fxAo), Triple("ボスの演出", "", set.bossFx))
        val top = 62 * u; val rh = 50 * u
        maxScroll = max(0f, rows.size * rh - (height - top - 10 * u)); panelScroll = panelScroll.coerceIn(0f, maxScroll)
        c.save(); c.clipRect(r.left, top, r.right, r.bottom)
        for ((i, row) in rows.withIndex()) {
            val rr = RectF(r.left + 10 * u, top + i * rh - panelScroll, r.right - 10 * u, top + (i + 1) * rh - 6 * u - panelScroll); val f = focus == "s$i"
            p.color = 0xFF151D22.toInt(); c.drawRoundRect(rr, 6 * u, 6 * u, p)
            if (f) { p.style = Paint.Style.STROKE; p.strokeWidth = 2 * u; p.color = ACCENT; c.drawRoundRect(rr, 6 * u, 6 * u, p); p.style = Paint.Style.FILL }
            text(c, row.first, rr.left + 14 * u, rr.centerY() + 5 * u, 14f, Color.WHITE)
            val on = row.third
            if (on != null) {   // switch
                val sw = RectF(rr.right - 58 * u, rr.centerY() - 11 * u, rr.right - 14 * u, rr.centerY() + 11 * u)
                p.color = if (on) ACCENT else 0xFF3A4A50.toInt(); c.drawRoundRect(sw, 11 * u, 11 * u, p)
                p.color = Color.WHITE; c.drawCircle(if (on) sw.right - 11 * u else sw.left + 11 * u, sw.centerY(), 8 * u, p)
            } else {
                Icons.draw(c, Ic.BACK10, rr.right - 110 * u, rr.centerY(), 12 * u, DIM); Icons.draw(c, Ic.FWD10, rr.right - 22 * u, rr.centerY(), 12 * u, DIM)
                text(c, row.second, rr.right - 66 * u, rr.centerY() + 5 * u, 14f, ACCENT, Paint.Align.CENTER)
            }
            items.add(Item("s$i", 30 + i, rr) { toggleSetting(i, 1, null) })
        }
        c.restore()
    }
    private fun fmtSpeed(s: Double) = (if (s == s.toInt().toDouble()) "%.1f" else "%.2f").format(s).trimEnd('0').trimEnd('.') + "倍"
    private fun toggleSetting(i: Int, dir: Int, x: Float?) {
        when (i) {
            0 -> set.music = !set.music; 1 -> set.sfx = !set.sfx; 2 -> set.voice = !set.voice; 3 -> set.caps = !set.caps; 4 -> set.objs = !set.objs
            5 -> { val sp = PlayerSettings.SPEEDS; var k = sp.indexOfFirst { abs(it - set.speed) < 1e-6 }.let { if (it < 0) 2 else it }
                val d = if (x != null && x < panelRect().right - 66 * dp) -1 else dir; k = (k + d + sp.size) % sp.size; set.speed = sp[k] }
            7 -> set.showFps = !set.showFps
            8 -> set.autoNext = !set.autoNext
            9 -> set.autoQ = !set.autoQ
            12 -> set.fxReflect = !set.fxReflect; 13 -> set.fxRays = !set.fxRays; 14 -> set.fxAo = !set.fxAo; 15 -> set.bossFx = !set.bossFx
            10 -> { val d = if (x != null && x < panelRect().right - 66 * dp) -1 else dir; set.capSize = (set.capSize + d + 3) % 3 }
            11 -> { val d = if (x != null && x < panelRect().right - 66 * dp) -1 else dir; set.capBg = (set.capBg + d + 3) % 3 }
            6 -> { val d = if (x != null && x < panelRect().right - 66 * dp) -1 else dir; set.quality = (set.quality + d + 3) % 3 }
        }
        set.save(); host.settingsChanged()
    }

    private fun drawPrompt(c: Canvas) {
        val u = dp; val W = width.toFloat(); val H = height.toFloat()
        p.color = 0x99000000.toInt(); c.drawRect(0f, 0f, W, H, p)
        val bw = min(460 * u, W - 32 * u); val r = RectF(W / 2 - bw / 2, H / 2 - 90 * u, W / 2 + bw / 2, H / 2 + 90 * u)
        p.color = 0xF0151D22.toInt(); c.drawRoundRect(r, 12 * u, 12 * u, p)
        val btW = (bw - 48 * u) / 2; val btY = r.bottom - 66 * u
        val b1 = RectF(r.left + 16 * u, btY, r.left + 16 * u + btW, btY + 48 * u); val b2 = RectF(r.right - 16 * u - btW, btY, r.right - 16 * u, btY + 48 * u)
        if (prompt == Prompt.RESUME) {
            text(c, "前回の続きがあります", W / 2, r.top + 40 * u, 18f, Color.WHITE, Paint.Align.CENTER)
            text(c, fmt(resumeT) + " から再生できます", W / 2, r.top + 68 * u, 14f, DIM, Paint.Align.CENTER)
            textButton(c, "r_cont", 40, b1, "続きから", Ic.PLAY, true) { prompt = Prompt.NONE; focus = null; host.setPlay(true); poke() }
            textButton(c, "r_start", 40, b2, "最初から", Ic.RESTART, false) { prompt = Prompt.NONE; focus = null; host.seekTo(0.0); host.setPlay(true); poke() }
        } else {
            text(c, "おしまい", W / 2, r.top + 40 * u, 18f, Color.WHITE, Paint.Align.CENTER)
            val auto = set.autoNext && host.nextLabel == "次のパートへ" && autoNextAt > 0
            if (auto) { val left = ((autoNextAt - SystemClock.uptimeMillis()) / 1000.0).coerceAtLeast(0.0)
                text(c, "%d秒後に次のパートを再生します".format(kotlin.math.ceil(left).toInt()), W / 2, r.top + 68 * u, 14f, ACCENT, Paint.Align.CENTER)
                if (left <= 0) { autoNextAt = -1L; host.openNext() } }
            else text(c, "最後まで見てくれてありがとう！", W / 2, r.top + 68 * u, 14f, DIM, Paint.Align.CENTER)
            textButton(c, "e_again", 40, b1, "もう一度", Ic.RESTART, false) { prompt = Prompt.NONE; focus = null; host.seekTo(0.0); host.setPlay(true); poke() }
            textButton(c, "e_next", 40, b2, host.nextLabel, Ic.NEXT, true) { host.openNext() }
        }
    }

    // ---------- touch ----------
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y
        if ((st.photo || st.freeCam && panel == Panel.NONE && prompt == Prompt.NONE) && camTouch(e)) return true
        if (e.actionMasked == MotionEvent.ACTION_DOWN && prompt == Prompt.END && autoNextAt > 0 && items.none { it.row == 40 && it.rect.contains(x, y) }) autoNextAt = -1L
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x; downY = y; moved = false; scrollStartY = panelScroll
                if (prompt == Prompt.NONE && panel == Panel.NONE && barVisible && abs(y - seekY()) < 26 * dp && x > seekX0() - 14 * dp && x < seekX1() + 14 * dp) { dragSeek = true; dragT = tAtX(x) }
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(x - downX) > 8 * dp || abs(y - downY) > 8 * dp) moved = true
                if (dragSeek) dragT = tAtX(x)
                else if (panel != Panel.NONE && x > panelRect().left) panelScroll = (scrollStartY - (y - downY)).coerceIn(0f, maxScroll)
            }
            MotionEvent.ACTION_UP -> {
                if (dragSeek) { dragSeek = false; host.seekTo(dragT); poke(); return true }
                if (!moved) tap(x, y)
                poke()
            }
            MotionEvent.ACTION_CANCEL -> dragSeek = false
        }
        return true
    }

    private var lx = 0f; private var ly = 0f; private var ld = 0f; private var camDrag = false
    /** Drags and pinches for the viewer camera; taps on buttons and the seek bar fall through. */
    private fun camTouch(e: MotionEvent): Boolean {
        fun mid() { val n = min(2, e.pointerCount); lx = 0f; ly = 0f; for (i in 0 until n) { lx += e.getX(i) / n; ly += e.getY(i) / n }; ld = if (n == 2) kotlin.math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)) else 0f }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { mid(); camDrag = false; if (st.photo) { downX = e.x; downY = e.y; moved = false; return true } }
            MotionEvent.ACTION_POINTER_DOWN -> { mid(); camDrag = true; dragSeek = false; moved = true; return true }
            MotionEvent.ACTION_POINTER_UP -> { val k = if (e.actionIndex == 0) 1 else 0; lx = e.getX(k); ly = e.getY(k); ld = 0f; return true }
            MotionEvent.ACTION_MOVE -> {
                if (dragSeek) return false
                if (!camDrag && (abs(e.x - downX) > 8 * dp || abs(e.y - downY) > 8 * dp)) { camDrag = true; moved = true; mid(); return true }
                if (!camDrag) return true
                val ox = lx; val oy = ly; val od = ld; mid()
                if (e.pointerCount >= 2) { if (od > 0 && ld > 0) { host.zoomCam((od / ld).toDouble()); host.panCam((lx - ox).toDouble() / height, (ly - oy).toDouble() / height) } }
                else host.orbit((lx - ox) / (110.0 * dp), (ly - oy) / (140.0 * dp))
                return true
            }
            MotionEvent.ACTION_UP -> { if (camDrag) { camDrag = false; return true }; if (st.photo) { items.firstOrNull { it.row == 50 && it.rect.contains(e.x, e.y) }?.act?.invoke(); return true } }
            MotionEvent.ACTION_CANCEL -> camDrag = false
        }
        return false
    }

    private fun tap(x: Float, y: Float) {
        if (prompt != Prompt.NONE) { items.firstOrNull { it.row == 40 && it.rect.contains(x, y) }?.act?.invoke(); return }
        if (panel != Panel.NONE) {
            if (x < panelRect().left) { panel = Panel.NONE; return }
            val it = (items.firstOrNull { it.id == "pclose" && it.rect.contains(x, y) } ?: items.lastOrNull { it.row >= 20 && y > 62 * dp && it.rect.contains(x, y) }) ?: return
            if (it.id.startsWith("s")) toggleSetting(it.id.drop(1).toInt(), 1, x) else it.act()
            return
        }
        if (!barVisible) { wantShown = true; return }
        val hit = items.firstOrNull { it.row < 10 && it.id != "seek" && it.rect.contains(x, y) }
        if (hit != null) { hit.act(); return }
        // empty area: centre toggles play, otherwise hide the bar
        if (abs(x - width / 2f) < width * .18f && abs(y - height / 2f) < height * .2f) host.togglePlay() else wantShown = false
    }

    // ---------- keys (TV remote, keyboard) ----------
    fun key(code: Int): Boolean {
        if (st.photo) return photoKey(code)
        if (st.freeCam && panel == Panel.NONE && prompt == Prompt.NONE && focus == null) {
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) { toggleFree(); return true }
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) { poke(); focus = "play"; return true }
            if (camKey(code)) return true
        }
        if (prompt == Prompt.END && autoNextAt > 0 && code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER) autoNextAt = -1L
        val center = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
        when (code) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> { host.togglePlay(); poke(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { host.setPlay(true); return true }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { host.setPlay(false); poke(); return true }
            KeyEvent.KEYCODE_MEDIA_REWIND -> { host.seekTo(st.t - 10); poke(); return true }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { host.seekTo(st.t + 10); poke(); return true }
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_UP -> { val i = chapterAt(st.t) + 1; if (i < ui.cards.size) { host.seekTo(ui.cards[i].t + .05); showToast(ui.cards[i].h) }; poke(); return true }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> { var i = chapterAt(st.t); if (i >= 0 && st.t - ui.cards[i].t < 3) i--; i = max(0, i); host.seekTo(ui.cards[i].t + .05); showToast(ui.cards[i].h); poke(); return true }
            KeyEvent.KEYCODE_BOOKMARK, KeyEvent.KEYCODE_M, KeyEvent.KEYCODE_PROG_RED -> { addMark(); return true }
            KeyEvent.KEYCODE_PROG_GREEN, KeyEvent.KEYCODE_B -> { val m = marks.firstOrNull { it > st.t + 1 } ?: marks.firstOrNull(); if (m != null) { host.seekTo(m); showToast("しおり  " + fmt(m)) } else showToast("しおりがありません"); poke(); return true }
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> { val k = code - KeyEvent.KEYCODE_0; host.seekTo(ui.end * k / 10.0); showToast("${k * 10}%  " + fmt(ui.end * k / 10.0)); poke(); return true }
            KeyEvent.KEYCODE_C -> { set.caps = !set.caps; set.save(); host.settingsChanged(); return true }
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                when { prompt == Prompt.END -> host.exitPlayer(); prompt == Prompt.RESUME -> items.firstOrNull { it.id == "r_cont" }?.act?.invoke()
                    panel != Panel.NONE -> { focus = if (panel == Panel.CHAPTERS) "chap" else "set"; panel = Panel.NONE }
                    barVisible && st.playing -> { wantShown = false; focus = null; shown = 0f }
                    else -> host.exitPlayer() }
                return true
            }
        }
        if (prompt != Prompt.NONE) {
            when {
                code == KeyEvent.KEYCODE_DPAD_LEFT -> focus = items.firstOrNull { it.row == 40 }?.id
                code == KeyEvent.KEYCODE_DPAD_RIGHT -> focus = items.lastOrNull { it.row == 40 }?.id
                center -> (items.firstOrNull { it.id == focus } ?: items.firstOrNull { it.row == 40 })?.act?.invoke()
                else -> return false
            }
            return true
        }
        if (panel != Panel.NONE) {
            val list = items.filter { it.row >= 20 }; val idx = list.indexOfFirst { it.id == focus }
            when {
                code == KeyEvent.KEYCODE_DPAD_UP -> focus = list.getOrNull(max(0, idx - 1))?.id
                code == KeyEvent.KEYCODE_DPAD_DOWN -> focus = list.getOrNull(min(list.size - 1, idx + 1))?.id
                center -> list.getOrNull(idx)?.let { if (it.id.startsWith("s")) toggleSetting(it.id.drop(1).toInt(), 1, null) else it.act() }
                code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val f = focus
                    if (f == "s5" || f == "s6" || f == "s10" || f == "s11") toggleSetting(f.drop(1).toInt(), if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1, null)
                    else if (code == KeyEvent.KEYCODE_DPAD_LEFT && f != null && f.startsWith("s")) toggleSetting(f.drop(1).toInt(), 1, null)
                    else if (code == KeyEvent.KEYCODE_DPAD_LEFT) { focus = "chap"; panel = Panel.NONE }
                }
                else -> return false
            }
            if (panel != Panel.NONE) items.firstOrNull { it.id == focus }?.rect?.let { rr ->
                val top = 62 * dp; if (rr.top < top) panelScroll -= top - rr.top; if (rr.bottom > height - 10 * dp) panelScroll += rr.bottom - (height - 10 * dp)
                panelScroll = panelScroll.coerceIn(0f, maxScroll) }
            return true
        }
        if (!barVisible || focus == null) {
            // bar hidden: quick actions, and any key shows the bar
            when {
                code == KeyEvent.KEYCODE_DPAD_LEFT -> host.seekTo(st.t - 10)
                code == KeyEvent.KEYCODE_DPAD_RIGHT -> host.seekTo(st.t + 10)
                code == KeyEvent.KEYCODE_DPAD_UP -> { poke(); openChapters(); return true }
                code == KeyEvent.KEYCODE_DPAD_DOWN -> { poke(); focus = "play"; return true }
                center -> { if (barVisible) focus = "play" else host.togglePlay() }
                else -> return false
            }
            poke(); return true
        }
        poke()
        val cur = items.firstOrNull { it.id == focus } ?: return true
        when {
            center -> if (cur.id != "seek") cur.act() else host.togglePlay()
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val d = if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                if (cur.id == "seek") host.seekTo(st.t + 10 * d)
                else { val row = items.filter { it.row == cur.row }.sortedBy { it.rect.centerX() }; val i = row.indexOf(cur); row.getOrNull(i + d)?.let { focus = it.id } }
            }
            code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN -> {
                val nr = cur.row + if (code == KeyEvent.KEYCODE_DPAD_UP) -1 else 1
                val row = items.filter { it.row == nr }
                if (row.isEmpty()) { if (nr > 2) { focus = null; wantShown = false } } else focus = row.minByOrNull { abs(it.rect.centerX() - cur.rect.centerX()) }!!.id
            }
            else -> return false
        }
        return true
    }
}

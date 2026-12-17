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
    fun save() = sp.edit().putBoolean("music", music).putBoolean("sfx", sfx).putBoolean("voice", voice).putBoolean("caps", caps)
        .putBoolean("objs", objs).putFloat("speed", speed.toFloat()).putInt("quality", quality).putBoolean("fps", showFps).apply()
    companion object { val SPEEDS = doubleArrayOf(.5, .75, 1.0, 1.25, 1.5, 2.0); val QUALITY = arrayOf("高画質", "標準", "省電力"); val SCALE = floatArrayOf(1f, .85f, .6f) }
}

interface PlayerHost {
    fun togglePlay(); fun setPlay(on: Boolean); fun seekTo(t: Double); fun exitPlayer(); fun openNext(); fun settingsChanged()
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

    init { isFocusable = true; isFocusableInTouchMode = true }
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
        if ((st.t >= ui.end - 1.2 || st.ended) && !endShown) { endShown = true; prompt = Prompt.END; panel = Panel.NONE; focus = "e_next"; host.setPlay(false) }
        if (st.t < ui.end - 5 && !st.ended) endShown = false
        val keep = !st.playing || panel != Panel.NONE || prompt != Prompt.NONE || dragSeek
        if (!keep && now - lastTouch > 3200) wantShown = false
        shown += ((if (wantShown || keep) 1f else 0f) - shown) * .25f
        items.clear()
        val a = shown; st.bar = shown
        if (a > .02f) {
            // gradients top and bottom
            p.shader = LinearGradient(0f, H - 150 * u, 0f, H, 0, alphaOf(0xD0000000.toInt(), a), Shader.TileMode.CLAMP); c.drawRect(0f, H - 150 * u, W, H, p)
            p.shader = LinearGradient(0f, 0f, 0f, 80 * u, alphaOf(0xB0000000.toInt(), a), 0, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, W, 80 * u, p); p.shader = null
            // top: back + title + chapter
            val bb = RectF(12 * u, 10 * u, 56 * u, 54 * u); button(c, "back", 0, bb, Ic.BACK, a) { host.exitPlayer() }
            text(c, title, 66 * u, 30 * u, 15f, alphaOf(Color.WHITE, a))
            val ci = chapterAt(if (dragSeek) dragT else st.t); if (ci >= 0) text(c, ui.cards[ci].h, 66 * u, 49 * u, 12f, alphaOf(DIM, a))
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
                val lab = fmt(dragT) + (if (ci >= 0) "  " + ui.cards[ci].h else ""); tp.textSize = 13 * u; val tw = tp.measureText(lab) + 20 * u
                val bx = (fx - tw / 2).coerceIn(8 * u, W - tw - 8 * u)
                p.color = 0xE0101418.toInt(); c.drawRoundRect(bx, sy - 54 * u, bx + tw, sy - 24 * u, 6 * u, 6 * u, p)
                text(c, lab, bx + tw / 2, sy - 34 * u, 13f, Color.WHITE, Paint.Align.CENTER)
            }
            // buttons row
            val by = H - 32 * u; val bs = 44 * u
            var x = 16 * u
            button(c, "rew", 2, RectF(x, by - bs / 2, x + bs, by + bs / 2), Ic.BACK10, a) { host.seekTo(st.t - 10) }; x += bs + 4 * u
            button(c, "play", 2, RectF(x, by - bs / 2, x + bs, by + bs / 2), if (st.playing) Ic.PAUSE else Ic.PLAY, a) { host.togglePlay() }; x += bs + 4 * u
            button(c, "fwd", 2, RectF(x, by - bs / 2, x + bs, by + bs / 2), Ic.FWD10, a) { host.seekTo(st.t + 10) }; x += bs + 14 * u
            text(c, fmt(tt) + " / " + fmt(ui.end), x, by + 5 * u, 14f, alphaOf(Color.WHITE, a))
            if (st.seeking) text(c, "読み込み中…", x + 150 * u, by + 5 * u, 13f, alphaOf(ACCENT, a))
            var rx = W - 16 * u - bs
            button(c, "set", 2, RectF(rx, by - bs / 2, rx + bs, by + bs / 2), Ic.GEAR, a) { panel = if (panel == Panel.SETTINGS) Panel.NONE else Panel.SETTINGS; focus = "s0" }; rx -= bs + 4 * u
            button(c, "chap", 2, RectF(rx, by - bs / 2, rx + bs, by + bs / 2), Ic.LIST, a) { openChapters() }
            // centre play icon while paused
            if (!st.playing && prompt == Prompt.NONE && panel == Panel.NONE && !st.seeking) {
                p.color = alphaOf(0x99000000.toInt(), a); c.drawCircle(W / 2, H / 2, 38 * u, p); Icons.draw(c, Ic.PLAY, W / 2 + 3 * u, H / 2, 34 * u, alphaOf(Color.WHITE, a))
            }
        }
        when (panel) { Panel.CHAPTERS -> drawChapters(c); Panel.SETTINGS -> drawSettings(c); else -> {} }
        if (prompt != Prompt.NONE) drawPrompt(c)
        if (focus != null && items.none { it.id == focus }) focus = null
        postInvalidateOnAnimation()
    }

    private fun button(c: Canvas, id: String, row: Int, r: RectF, ic: Ic, a: Float, act: () -> Unit) {
        val f = focus == id
        p.color = alphaOf(if (f) 0x66FFFFFF else 0x22FFFFFF, a); c.drawRoundRect(r, 8 * dp, 8 * dp, p)
        if (f) { p.style = Paint.Style.STROKE; p.strokeWidth = 2 * dp; p.color = alphaOf(ACCENT, a); c.drawRoundRect(r, 8 * dp, 8 * dp, p); p.style = Paint.Style.FILL }
        Icons.draw(c, ic, r.centerX(), r.centerY(), r.height() * .48f, alphaOf(Color.WHITE, a))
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
        maxScroll = max(0f, ui.cards.size * rh - (height - top - 10 * u))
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
        c.restore()
    }
    private var maxScroll = 0f
    private fun seekChapter(i: Int) { host.seekTo(ui.cards[i].t + .05); panel = Panel.NONE; focus = "chap"; poke() }

    private fun drawSettings(c: Canvas) {
        val r = panelRect(); val u = dp
        p.color = 0xF00E1418.toInt(); c.drawRect(r, p)
        text(c, "設定", r.left + 20 * u, 36 * u, 16f, Color.WHITE)
        button(c, "pclose", 10, RectF(r.right - 52 * u, 10 * u, r.right - 12 * u, 50 * u), Ic.CLOSE, 1f) { panel = Panel.NONE; focus = "set" }
        val rows = listOf<Triple<String, String, Boolean?>>(Triple("BGM", "", set.music), Triple("効果音", "", set.sfx), Triple("ナレーション", "", set.voice),
            Triple("字幕", "", set.caps), Triple("目標リスト", "", set.objs), Triple("再生速度", fmtSpeed(set.speed), null), Triple("画質", PlayerSettings.QUALITY[set.quality], null), Triple("FPS表示", "", set.showFps))
        val top = 66 * u; val rh = min(54 * u, (height - top - 10 * u) / rows.size)
        for ((i, row) in rows.withIndex()) {
            val rr = RectF(r.left + 10 * u, top + i * rh, r.right - 10 * u, top + (i + 1) * rh - 6 * u); val f = focus == "s$i"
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
    }
    private fun fmtSpeed(s: Double) = (if (s == s.toInt().toDouble()) "%.1f" else "%.2f").format(s).trimEnd('0').trimEnd('.') + "倍"
    private fun toggleSetting(i: Int, dir: Int, x: Float?) {
        when (i) {
            0 -> set.music = !set.music; 1 -> set.sfx = !set.sfx; 2 -> set.voice = !set.voice; 3 -> set.caps = !set.caps; 4 -> set.objs = !set.objs
            5 -> { val sp = PlayerSettings.SPEEDS; var k = sp.indexOfFirst { abs(it - set.speed) < 1e-6 }.let { if (it < 0) 2 else it }
                val d = if (x != null && x < panelRect().right - 66 * dp) -1 else dir; k = (k + d + sp.size) % sp.size; set.speed = sp[k] }
            7 -> set.showFps = !set.showFps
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
            text(c, "最後まで見てくれてありがとう！", W / 2, r.top + 68 * u, 14f, DIM, Paint.Align.CENTER)
            textButton(c, "e_again", 40, b1, "もう一度", Ic.RESTART, false) { prompt = Prompt.NONE; focus = null; host.seekTo(0.0); host.setPlay(true); poke() }
            textButton(c, "e_next", 40, b2, host.nextLabel, Ic.NEXT, true) { host.openNext() }
        }
    }

    // ---------- touch ----------
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x; downY = y; moved = false; scrollStartY = panelScroll
                if (prompt == Prompt.NONE && panel == Panel.NONE && barVisible && abs(y - seekY()) < 26 * dp && x > seekX0() - 14 * dp && x < seekX1() + 14 * dp) { dragSeek = true; dragT = tAtX(x) }
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(x - downX) > 8 * dp || abs(y - downY) > 8 * dp) moved = true
                if (dragSeek) dragT = tAtX(x)
                else if (panel == Panel.CHAPTERS && x > panelRect().left) panelScroll = (scrollStartY - (y - downY)).coerceIn(0f, maxScroll)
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

    private fun tap(x: Float, y: Float) {
        if (prompt != Prompt.NONE) { items.firstOrNull { it.row == 40 && it.rect.contains(x, y) }?.act?.invoke(); return }
        if (panel != Panel.NONE) {
            if (x < panelRect().left) { panel = Panel.NONE; return }
            val it = items.lastOrNull { it.row >= 10 && it.rect.contains(x, y) } ?: return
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
        val center = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
        when (code) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> { host.togglePlay(); poke(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { host.setPlay(true); return true }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { host.setPlay(false); poke(); return true }
            KeyEvent.KEYCODE_MEDIA_REWIND -> { host.seekTo(st.t - 10); poke(); return true }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { host.seekTo(st.t + 10); poke(); return true }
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
                    if (f == "s5" || f == "s6") toggleSetting(f.drop(1).toInt(), if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1, null)
                    else if (code == KeyEvent.KEYCODE_DPAD_LEFT && f != null && f.startsWith("s")) toggleSetting(f.drop(1).toInt(), 1, null)
                    else if (code == KeyEvent.KEYCODE_DPAD_LEFT) { focus = "chap"; panel = Panel.NONE }
                }
                else -> return false
            }
            if (panel == Panel.CHAPTERS) { val i = focus?.drop(1)?.toIntOrNull() ?: 0; val rh = 52 * dp; val y = i * rh
                if (y < panelScroll) panelScroll = y; if (y + rh > panelScroll + height - 72 * dp) panelScroll = y + rh - (height - 72 * dp) }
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

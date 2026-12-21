package com.mintplay.mcultimate

import android.content.Context
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import android.view.ViewGroup
import kotlin.math.max
import kotlin.math.min

/**
 * Root of the player. Landscape: the stage (3D view + HUD) fills the screen.
 * Portrait: the stage is a 16:9 strip at the top and [InfoView] fills the rest; the controls always cover everything.
 */
class PlayerLayout(ctx: Context, private val stage: List<View>, private val info: InfoView, private val controls: View, private val hud: HudView) : ViewGroup(ctx) {
    init { stage.forEach { addView(it) }; addView(info); addView(controls) }
    var portrait = false; private set

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws); val h = MeasureSpec.getSize(hs); setMeasuredDimension(w, h)
        portrait = h > w * 1.1f
        val sh = if (portrait) w * 9 / 16 else h
        stage.forEach { it.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(sh, MeasureSpec.EXACTLY)) }
        info.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(max(0, h - sh - topInset()), MeasureSpec.EXACTLY))
        controls.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        hud.portrait = portrait; info.visibility = if (portrait) VISIBLE else GONE
    }
    private fun topInset() = if (portrait) (28 * resources.displayMetrics.density).toInt() else 0
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l; val top = topInset()
        stage.forEach { it.layout(0, top, w, top + it.measuredHeight) }
        val y = top + stage[0].measuredHeight
        info.layout(0, y, w, y + info.measuredHeight)
        controls.layout(0, 0, w, b - t)
    }
}

/** Portrait panel under the video: title, chapter, the current narration line, objectives and stats. */
class InfoView(ctx: Context, val ui: EpisodeUi, val st: HudState, val title: String) : View(ctx) {
    private val dp = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    var capOn = true; var objsOn = true; var capSize = 1; var capBg = 2
    private var capFs = 0f; private var capText = ""; private var capLayout: StaticLayout? = null

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, col: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) {
        tp.textSize = size * dp; tp.color = col; tp.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT; tp.textAlign = align; c.drawText(s, x, y, tp)
    }

    override fun onDraw(c: Canvas) {
        val W = width.toFloat(); val u = dp; val t = st.t; val pad = 18 * u
        c.drawColor(0xFF0B0F14.toInt())
        var y = 30 * u
        text(c, title, pad, y, 16f, Color.WHITE, true)
        val ci = ui.cards.indexOfLast { it.t <= t }
        if (ci >= 0) { y += 22 * u; text(c, "${ui.cards[ci].s}  ${ui.cards[ci].h}", pad, y, 13f, 0xFF78E6C8.toInt()) }
        y += 18 * u
        p.color = 0xFF1E2A36.toInt(); c.drawRect(pad, y, W - pad, y + 1 * u, p); y += 16 * u
        // narration line, wrapped
        val li = ui.lineAt(t)
        if (capOn) {
            val s = if (li >= 0 && t < ui.lines[li].t + ui.lines[li].dur + 2.5) ui.lines[li].text else ""
            val fs = floatArrayOf(15f, 19f, 25f)[capSize.coerceIn(0, 2)] * u
            if (fs != capFs || s != capText || capLayout == null || capLayout!!.width != (W - 2 * pad - 24 * u).toInt()) {
                capText = s; capFs = fs; tp.textSize = fs; tp.typeface = Typeface.DEFAULT_BOLD; tp.textAlign = Paint.Align.LEFT; tp.color = Color.WHITE
                capLayout = StaticLayout.Builder.obtain(s, 0, s.length, tp, max(1, (W - 2 * pad - 24 * u).toInt())).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4 * u, 1f).build()
            }
            val lay = capLayout!!; val bh = max(64 * u, lay.height + 24 * u)
            p.color = intArrayOf(0, 0x80151D26.toInt(), 0xFF151D26.toInt())[capBg.coerceIn(0, 2)]; c.drawRoundRect(pad, y, W - pad, y + bh, 10 * u, 10 * u, p)
            p.color = 0xFF5BE38C.toInt(); c.drawRect(pad, y + 10 * u, pad + 3 * u, y + bh - 10 * u, p)
            if (capText.isNotEmpty()) { tp.textSize = fs; tp.typeface = Typeface.DEFAULT_BOLD; tp.color = Color.WHITE; c.save(); c.translate(pad + 14 * u, y + 12 * u); lay.draw(c); c.restore() }
            y += bh + 22 * u
        }
        if (objsOn) {
            text(c, "目標", pad, y, 12f, 0xFF8A97A6.toInt(), true); y += 10 * u
            for (o in ui.objs) { val dn = t >= o.t; y += 26 * u; val col = if (dn) 0xFF8CF08C.toInt() else Color.WHITE
                Icons.draw(c, if (dn) Ic.CHECK else Ic.BOX, pad + 8 * u, y - 6 * u, 14 * u, col); text(c, o.l, pad + 26 * u, y, 15f, col) }
            y += 24 * u
        }
        // stats row
        val stats = listOf("掘った" to st.mined, "置いた" to st.placed, "倒した" to st.kills, "ダイヤ" to st.diamonds)
        val cw = (W - 2 * pad) / stats.size
        if (y + 50 * u < height - 130 * u * st.bar) stats.forEachIndexed { i, (k, v) ->
            val x = pad + i * cw + cw / 2
            text(c, v.toString(), x, y + 6 * u, 20f, Color.WHITE, true, Paint.Align.CENTER)
            text(c, k, x, y + 24 * u, 11f, 0xFF8A97A6.toInt(), false, Paint.Align.CENTER) }
        postInvalidateOnAnimation()
    }
}

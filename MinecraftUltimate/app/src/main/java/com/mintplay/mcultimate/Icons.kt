package com.mintplay.mcultimate

import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.layout.size

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/** Flat pixel-style icons drawn with paths, so no glyph ever falls back to the system emoji font. */
enum class Ic { CHECK, BOX, PLAY, PAUSE, BACK10, FWD10, GEAR, LIST, NOTE, BACK, NEXT, RESTART, DOT, CLOSE, FLAG, CAMERA, ORBIT, TROPHY }

object Icons {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    /** Draws [ic] centred on (cx, cy) inside a square of side [s]. */
    fun draw(c: Canvas, ic: Ic, cx: Float, cy: Float, s: Float, col: Int) {
        p.color = col; p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.SQUARE; p.strokeJoin = Paint.Join.MITER
        val u = s / 16f; val l = cx - 8 * u; val t = cy - 8 * u
        fun r(x0: Float, y0: Float, x1: Float, y1: Float) = c.drawRect(l + x0 * u, t + y0 * u, l + x1 * u, t + y1 * u, p)
        fun poly(vararg v: Float) { path.reset(); path.moveTo(l + v[0] * u, t + v[1] * u); var i = 2; while (i < v.size) { path.lineTo(l + v[i] * u, t + v[i + 1] * u); i += 2 }; path.close(); c.drawPath(path, p) }
        fun stroke(w: Float, vararg v: Float) { p.style = Paint.Style.STROKE; p.strokeWidth = w * u; path.reset(); path.moveTo(l + v[0] * u, t + v[1] * u); var i = 2; while (i < v.size) { path.lineTo(l + v[i] * u, t + v[i + 1] * u); i += 2 }; c.drawPath(path, p); p.style = Paint.Style.FILL }
        when (ic) {
            Ic.CHECK -> stroke(2.6f, 2.5f, 8.5f, 6.5f, 12.5f, 13.5f, 3.5f)
            Ic.BOX -> { r(2f, 2f, 14f, 4f); r(2f, 12f, 14f, 14f); r(2f, 2f, 4f, 14f); r(12f, 2f, 14f, 14f) }
            Ic.PLAY -> poly(4f, 2f, 14f, 8f, 4f, 14f)
            Ic.PAUSE -> { r(3f, 2f, 7f, 14f); r(9f, 2f, 13f, 14f) }
            Ic.BACK10 -> { poly(8f, 3f, 1f, 8f, 8f, 13f); poly(15f, 3f, 8f, 8f, 15f, 13f) }
            Ic.FWD10 -> { poly(1f, 3f, 8f, 8f, 1f, 13f); poly(8f, 3f, 15f, 8f, 8f, 13f) }
            Ic.NEXT -> { poly(2f, 2f, 11f, 8f, 2f, 14f); r(11f, 2f, 14f, 14f) }
            Ic.RESTART -> { r(2f, 2f, 5f, 14f); poly(14f, 2f, 5f, 8f, 14f, 14f) }
            Ic.BACK -> { stroke(2.4f, 9f, 2.5f, 3.5f, 8f, 9f, 13.5f); r(4f, 7f, 14f, 9f) }
            Ic.LIST -> { for (i in 0 until 3) { r(1f, 2f + i * 5f, 4f, 5f + i * 5f); r(6f, 2.5f + i * 5f, 15f, 4.5f + i * 5f) } }
            Ic.GEAR -> { r(6.5f, 0.5f, 9.5f, 3.5f); r(6.5f, 12.5f, 9.5f, 15.5f); r(0.5f, 6.5f, 3.5f, 9.5f); r(12.5f, 6.5f, 15.5f, 9.5f)
                poly(2f, 4f, 4f, 2f, 6f, 4f, 4f, 6f); poly(12f, 2f, 14f, 4f, 12f, 6f, 10f, 4f); poly(2f, 12f, 4f, 10f, 6f, 12f, 4f, 14f); poly(12f, 10f, 14f, 12f, 12f, 14f, 10f, 12f)
                p.style = Paint.Style.STROKE; p.strokeWidth = 3.2f * u; c.drawCircle(cx, cy, 4.4f * u, p); p.style = Paint.Style.FILL }
            Ic.NOTE -> { r(9f, 1f, 11f, 12f); r(11f, 1f, 15f, 3f); r(11f, 3f, 13f, 5f); c.drawCircle(l + 7f * u, t + 12f * u, 3f * u, p) }
            Ic.DOT -> c.drawCircle(cx, cy, 2.5f * u, p)
            Ic.FLAG -> { r(3f, 1f, 5f, 15f); r(5f, 2f, 13f, 3f); r(5f, 3f, 12f, 7f); r(5f, 7f, 13f, 8f) }
            Ic.CAMERA -> { p.style = Paint.Style.STROKE; p.strokeWidth = 2f * u; c.drawRect(l + 1.5f * u, t + 4f * u, l + 14.5f * u, t + 13.5f * u, p); c.drawCircle(cx, t + 8.8f * u, 2.6f * u, p); p.style = Paint.Style.FILL; r(5f, 1.5f, 11f, 4f) }
            Ic.ORBIT -> { c.drawCircle(cx, cy, 2.6f * u, p); p.style = Paint.Style.STROKE; p.strokeWidth = 1.8f * u; c.drawArc(l + 1f * u, t + 4f * u, l + 15f * u, t + 12f * u, -50f, 300f, false, p); p.style = Paint.Style.FILL; poly(14.5f, 1.5f, 14.8f, 7f, 10f, 4.8f) }
            Ic.TROPHY -> { r(4f, 1f, 12f, 8f); r(5f, 8f, 11f, 9.5f); r(7f, 9f, 9f, 13f); r(4f, 13f, 12f, 15f); r(1f, 2f, 4f, 3.6f); r(1f, 2f, 2.6f, 7f); r(1f, 5.6f, 4f, 7f); r(12f, 2f, 15f, 3.6f); r(13.4f, 2f, 15f, 7f); r(12f, 5.6f, 15f, 7f) }
            Ic.CLOSE -> { stroke(2.4f, 3f, 3f, 13f, 13f); stroke(2.4f, 13f, 3f, 3f, 13f) }
        }
    }
}

/** Compose wrapper around [Icons]. */
@androidx.compose.runtime.Composable
fun Pic(ic: Ic, size: androidx.compose.ui.unit.Dp, color: androidx.compose.ui.graphics.Color, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier) {
    androidx.compose.foundation.Canvas(modifier.then(androidx.compose.ui.Modifier.size(size))) {
        drawContext.canvas.nativeCanvas.let { Icons.draw(it, ic, this.size.width / 2, this.size.height / 2, this.size.minDimension, color.toArgbInt()) }
    }
}
private fun androidx.compose.ui.graphics.Color.toArgbInt() = android.graphics.Color.argb((alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())

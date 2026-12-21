package com.mintplay.mcultimate

import com.mintplay.mcultimate.engine.Sim
import com.mintplay.mcultimate.engine.Vec3
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Viewer-controlled camera that circles the hero. Written by touch/remote on the UI thread, read by the GL thread. */
class FreeCam {
    @Volatile var on = false; @Volatile private var fresh = false
    @Volatile private var yaw = 0.0; @Volatile private var pitch = .3; @Volatile private var dist = 6.0
    @Volatile private var px = 0.0; @Volatile private var py = 0.0; @Volatile private var pz = 0.0
    private var cy = 0.0; private var cp = .3; private var cd = 6.0; private var clip = 1.0
    val pos = Vec3(); val look = Vec3()

    fun enter() { fresh = true; on = true }
    fun rotate(dx: Double, dy: Double) { yaw -= dx; pitch = (pitch + dy).coerceIn(-1.35, 1.45) }
    fun zoom(k: Double) { dist = (dist * k).coerceIn(1.6, 40.0) }
    /** Slides the centre of the picture sideways / up and down. */
    fun pan(dx: Double, dy: Double) {
        val s = dist * 1.1; px = (px - cos(yaw) * dx * s).coerceIn(-14.0, 14.0); pz = (pz + sin(yaw) * dx * s).coerceIn(-14.0, 14.0); py = (py + dy * s).coerceIn(-4.0, 12.0)
    }

    fun update(sm: Sim, dt: Double) {
        val b = sm.bot.b; val hy = b.y + 1.2
        if (fresh) {   // start from where the film camera is
            fresh = false; px = 0.0; py = 0.0; pz = 0.0; clip = 1.0
            val dx = sm.renderPos.x - b.x; val dy = sm.renderPos.y - hy; val dz = sm.renderPos.z - b.z; val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < 1.6) { yaw = sm.bot.yaw + Math.PI; pitch = .25; dist = 5.0 } else { yaw = atan2(dx, dz); pitch = asin((dy / d).coerceIn(-1.0, 1.0)).coerceIn(-1.35, 1.45); dist = d.coerceIn(2.5, 16.0) }
            cy = yaw; cp = pitch; cd = dist
        }
        val k = 1 - exp(-dt * 12); cy += (yaw - cy) * k; cp += (pitch - cp) * k; cd += (dist - cd) * k
        val tx = b.x + px; val ty = hy + py; val tz = b.z + pz
        val vx = sin(cy) * cos(cp); val vy = sin(cp); val vz = cos(cy) * cos(cp)
        // stay on the near side of walls
        var free = cd; val n = max(8, (cd * 4).toInt())
        for (i in 1..n) { val d = cd * i / n; if (sm.camSolid(floor(tx + vx * d).toInt(), floor(ty + vy * d).toInt(), floor(tz + vz * d).toInt())) { free = max(.7, cd * (i - 1.4) / n); break } }
        val want = free / cd; clip = if (want < clip) want else clip + (want - clip) * (1 - exp(-dt * 4))
        val d = cd * clip; pos.set(tx + vx * d, ty + vy * d, tz + vz * d); look.set(tx, ty, tz)
    }
}

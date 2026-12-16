package com.mintplay.mcultimate.engine

import kotlin.math.max
import kotlin.math.min

fun dMat(hex: Int, em: Int = 0x140a22) = lam(hex, em)
val DRB = FbCol(0xb030ff, 0xff80ff, doubleArrayOf(.8, .3, 1.0))

/** End island layout the dragon fight uses (END in the page). */
class EndInfo(val cx: Double, val cz: Double, val top: Int, val crystals: List<CrystalSrc>)
class CrystalSrc(val x: Double, val y: Double, val z: Double, val a: Double, var alive: Boolean = true)

/** Port of Dragon / dragonStep. */
class Dragon(sim: Sim, x: Double, y: Double, z: Double, end: EndInfo) : Mob(sim) {
    override val b = Body(1.0, 1.0)
    var pitch = 0.0; var bank = 0.0; var turn = 1.2; var mode = "orbit"; var cx = end.cx; var cz = end.cz; var alt = 52.0; var R = 36.0; var dirs = 1.0
    var state = 0; var fbT = 3.0; var flap = 0.0; var jaw = 0.0; var hpFn: ((Double) -> Double)? = null; var landed = false; var fbOn = false
    var perchPt = P3(end.cx, end.top + 5.2, end.cz)
    val extra = Obj(); val tail = ArrayList<Obj>(); lateinit var jawG: Obj
    private class Wing(val sh: Obj, val ou: Obj, val sd: Double)
    private val wings = ArrayList<Wing>()
    init {
        b.x = x; b.y = y; b.z = z; hp = 200.0; maxHp = 200.0; boss = true; aimY = .4; fly = true; speed = 14.0; keepT = 7.0
        val e = Ent(); ent = e
        val dk = dMat(0x1b1724); val dk2 = dMat(0x2a2236); val mem = dMat(0x3b2d52, 0x1a1030); e.mats.add(dk); e.mats.add(dk2); e.mats.add(mem)
        fun bx(w: Double, h: Double, d: Double, m: Mat, px: Double, py: Double, pz: Double, par: Obj = e.root) = par.add(box(w, h, d, m, px, py, pz))
        bx(3.4, 2.6, 7.0, dk, 0.0, 0.0, 0.0); bx(1.2, .7, 5.5, dk2, 0.0, 1.5, 0.0)
        for (i in 0 until 4) bx(.5, .7, .6, dk2, 0.0, 1.9, -2.2 + i * 1.5)
        bx(2.0, 2.0, 2.4, dk, 0.0, .4, 4.2); bx(1.8, 1.8, 2.2, dk, 0.0, .6, 6.2); bx(1.6, 1.6, 2.0, dk, 0.0, .6, 8.0)
        val head = Obj(); head.pos.set(0.0, .7, 10.2); e.root.add(head); e.head = head
        bx(2.8, 1.7, 2.8, dk, 0.0, 0.0, 0.0, head); bx(1.7, .9, 2.2, dk, 0.0, -.25, 2.1, head)
        jawG = Obj(); jawG.pos.set(0.0, -.7, .9); head.add(jawG); bx(1.5, .4, 3.0, dk2, 0.0, 0.0, 1.3, jawG)
        val eyeM = glowMat(0xff40ff)
        bx(.4, .3, .15, eyeM, -.95, .35, 1.42, head); bx(.4, .3, .15, eyeM, .95, .35, 1.42, head)
        bx(.3, .9, .3, dk2, -1.0, .9, -.5, head); bx(.3, .9, .3, dk2, 1.0, .9, -.5, head)
        bx(.5, .3, .3, eyeM, -.5, -.1, 3.1, head); bx(.5, .3, .3, eyeM, .5, -.1, 3.1, head)
        for (p in arrayOf(doubleArrayOf(-1.2, 2.4), doubleArrayOf(1.2, 2.4), doubleArrayOf(-1.2, -1.6), doubleArrayOf(1.2, -1.6))) bx(.9, 2.2, .9, dk2, p[0], -1.8, p[1])
        for (sd in doubleArrayOf(-1.0, 1.0)) {
            val sh = Obj(); sh.pos.set(sd * 1.7, 1.0, 1.4); e.root.add(sh)
            bx(7.0, .35, .5, dk, sd * 3.5, 0.0, -.6, sh); bx(7.0, .12, 3.6, mem, sd * 3.5, -.05, .9, sh)
            val ou = Obj(); ou.pos.set(sd * 7, 0.0, 0.0); sh.add(ou)
            bx(7.4, .3, .45, dk, sd * 3.7, 0.0, -.4, ou); bx(7.4, .1, 2.6, mem, sd * 3.7, -.05, .6, ou)
            wings.add(Wing(sh, ou, sd))
        }
        e.root.scale.set(1.15, 1.15, 1.15); e.root.rotOrder = "YXZ"
        val sizes = doubleArrayOf(1.7, 1.55, 1.4, 1.25, 1.1, .95, .8, .65, .5)
        for (t in sizes.indices) { val sg = box(sizes[t], sizes[t] * .85, 2.1, if (t % 2 == 1) dk else dk2); extra.add(sg); tail.add(sg); sg.pos.set(x, y, z - 4 - t * 2) }
        sim.addRoot(e.root); sim.addRoot(extra)
    }
    override fun step(dt: Double) {
        val e = ent; val s = sim; val bot = s.bot
        val f = hpFn; if (f != null && dead == 0.0) hp = max(.5, f(s.simT))
        if (hurtT > 0) hurtT -= dt
        var sp = speed; var tx = 0.0; var ty = 0.0; var tz = 0.0; var tgt = false
        if (dead > 0) {
            dead += dt
            if (dead > 6) { e.root.visible = false; extra.visible = false; return }
            b.y += dt * .8; b.x += JM.sin(dead * 17) * .02
            flap += dt * 2.2; jaw = .9
            if (!s.FAST && Math.random() < dt * 40) s.fx.sparks.add(b.x + (Math.random() - .5) * 8, b.y + (Math.random() - .5) * 3, b.z + (Math.random() - .5) * 8, 0.0, 5 + Math.random() * 4, 0.0, .9, .4, 1.0, .6, 1.2, 0.0)
        } else if (mode == "orbit") {
            val a = JM.atan2(b.z - cz, b.x - cx); val la = a + dirs * .4
            tx = cx + JM.cos(la) * R; ty = alt + JM.sin(s.simClock * .5) * 4; tz = cz + JM.sin(la) * R; tgt = true
        } else if (mode == "strafe") {
            val bx0 = bot.b.x; val bz0 = bot.b.z; val d0 = JM.hypot(bx0 - b.x, bz0 - b.z)
            if (state == 0) {
                tx = bx0; ty = bot.b.y + 2.5; tz = bz0; tgt = true; sp = speed * 1.25; if (d0 < 10) state = 1
                fbT -= dt; if (fbT <= 0 && d0 < 42 && d0 > 14 && fbOn) { fbT = 2.4; s.launchFireball(this, P3(b.x + JM.sin(yaw) * 8, b.y, b.z + JM.cos(yaw) * 8), true, 3.0, DRB) }
            } else {
                val ox = b.x - bx0; val oz = b.z - bz0; val ol = JM.hypot(ox, oz).let { if (it == 0.0) 1.0 else it }
                tx = bx0 + ox / ol * 60; ty = alt - 4; tz = bz0 + oz / ol * 60; tgt = true; if (d0 > 38) state = 0
            }
        } else if (mode == "perch") {
            val P = perchPt; val pd = JM.hypot(P.x - b.x, P.z - b.z, P.y - b.y)
            if (pd > 16) { tx = P.x; ty = P.y + 8; tz = P.z; tgt = true }
            else {
                val k = min(1.0, dt * 1.3); b.x += (P.x - b.x) * k; b.y += (P.y - b.y + JM.sin(s.simClock * 1.6) * .5) * k; b.z += (P.z - b.z) * k
                val wy = JM.atan2(bot.b.x - b.x, bot.b.z - b.z); yaw += clamp(JM.angDiff(yaw, wy), -1.2 * dt, 1.2 * dt); pitch *= 1 - min(1.0, dt * 3); bank *= 1 - min(1.0, dt * 3)
                landed = pd < 1
            }
        }
        if (tgt) {
            val dx = tx - b.x; val dy = ty - b.y; val dz = tz - b.z; val hd = JM.hypot(dx, dz); val wy2 = JM.atan2(dx, dz); val dy2 = JM.angDiff(yaw, wy2)
            yaw += clamp(dy2, -turn * dt, turn * dt)
            pitch = lerp(pitch, clamp(JM.atan2(dy, max(hd, 1.0)), -.55, .5), min(1.0, dt * 2))
            bank = lerp(bank, clamp(dy2 * .8, -.7, .7), min(1.0, dt * 3))
            val cp = JM.cos(pitch)
            b.x += JM.sin(yaw) * cp * sp * dt; b.y += JM.sin(pitch) * sp * dt; b.z += JM.cos(yaw) * cp * sp * dt
        }
        flap += dt * (if (mode == "perch" && dead == 0.0) 3.4 else 4.6)
        e.root.pos.set(b.x, b.y, b.z); e.root.rot.set(-pitch, yaw, -bank)
        val fa = JM.sin(flap); val fb = JM.sin(flap - .9)
        for (w in wings) { w.sh.rot.z = w.sd * fa * .55; w.ou.rot.z = w.sd * fb * .5 }
        e.head.rot.x = if (dead > 0) -.5 else if (mode == "perch") .25 else -pitch * .3
        jawG.rot.x = jaw * .6 + (if (fbT < .5 && fbOn) .5 else 0.0)
        val fx0 = JM.sin(yaw) * JM.cos(pitch); val fy0 = JM.sin(pitch); val fz0 = JM.cos(yaw) * JM.cos(pitch)
        var px = b.x - fx0 * 3.9; var py = b.y - fy0 * 3.9 - .1; var pz = b.z - fz0 * 3.9
        for (sg in tail) {
            val ddx = sg.pos.x - px; val ddy = sg.pos.y - py - .12; val ddz = sg.pos.z - pz; val dl = JM.hypot(ddx, ddy, ddz).let { if (it == 0.0) 1.0 else it }
            val L = 2.0; sg.pos.set(px + ddx / dl * L, py + ddy / dl * L, pz + ddz / dl * L); sg.lookAt(px, py, pz); px = sg.pos.x; py = sg.pos.y; pz = sg.pos.z
        }
        val hv = if (hurtT > 0) .2 else 0.0
        if (hv > 0 || tinted) for (m in e.mats) m.emissive.set(.08 + hv, .04, .13 + hv * .5)
        tinted = hv > 0
    }
}

/** Port of Crystal / crystalStep. */
class Crystal(sim: Sim, val src: CrystalSrc, val dragonRef: () -> Dragon?) : Mob(sim) {
    override val b = Body(1.0, 1.0)
    var beamOn = true
    val o: Obj; val i: Obj; val c: Obj; val beam: Obj; private val beamMat: Mat
    init {
        b.x = src.x; b.y = src.y; b.z = src.z; hp = 1.0; maxHp = 1.0; aimY = 0.0; fly = true
        val e = Ent(); ent = e
        val gm = glowMat(0xd8a8ff).apply { transparent = true; opacity = .42; depthWrite = false }
        val im = glowMat(0xff70e8).apply { transparent = true; opacity = .7; depthWrite = false }
        val cm = glowMat(0xffffff)
        o = box(1.3, 1.3, 1.3, gm); i = box(.9, .9, .9, im); c = box(.4, .4, .4, cm)
        e.root.add(o); e.root.add(i); e.root.add(c); e.root.pos.set(src.x, src.y, src.z)
        beamMat = glowMat(0xff68ff).apply { transparent = true; opacity = .75; depthWrite = false }
        beam = box(.16, .16, 1.0, beamMat); beam.visible = false
        e.mats.add(gm); e.mats.add(im); e.mats.add(cm); e.mats.add(beamMat)
        sim.addRoot(e.root); sim.addRoot(beam)
    }
    override fun step(dt: Double) {
        val e = ent; val s = sim
        if (dead > 0) { e.root.visible = false; beam.visible = false; return }
        val t = s.simClock; o.rot.set(t * .9, t * 1.3, 0.0); i.rot.set(t * 1.1, -t * 1.7, t * .4); e.root.pos.y = src.y + JM.sin(t * 2 + src.a) * .18
        val dr = dragonRef()
        if (dr != null && dr.alive() && beamOn) {
            val dx = dr.b.x - b.x; val dy = dr.b.y - e.root.pos.y; val dz = dr.b.z - b.z; val L = JM.hypot(dx, dy, dz)
            beam.visible = true; beam.scale.set(1.0, 1.0, L); beam.pos.set(b.x + dx / 2, e.root.pos.y + dy / 2, b.z + dz / 2); beam.lookAt(dr.b.x, dr.b.y, dr.b.z)
            beamMat.opacity = .55 + JM.sin(t * 9 + src.a) * .25
        } else beam.visible = false
        if (!s.FAST && Math.random() < dt * 6) s.fx.sparks.add(b.x, b.y, b.z, (Math.random() - .5) * 1.4, (Math.random() - .5) * 1.4, (Math.random() - .5) * 1.4, .9, .4, 1.0, .3, .9, 0.0)
    }
}

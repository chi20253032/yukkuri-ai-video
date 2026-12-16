package com.mintplay.mcultimate.engine

import kotlin.math.max
import kotlin.math.min

val SHB = FbCol(0xfff0a0, 0xffc8f4, doubleArrayOf(1.0, .92, .6), .36, 5.2, "lev")
val WSKB = FbCol(0x17171c, 0x58586a, doubleArrayOf(.35, .35, .45), .42, 9.0, "wither")
val WBLU = FbCol(0x3a6aff, 0xb8d8ff, doubleArrayOf(.4, .65, 1.0), .8, 6.5, "wither")

/** Port of Shulker / shulkerStep. */
class Shulker(sim: Sim, x: Double, y: Double, z: Double) : Mob(sim) {
    override val b = Body(1.0, 1.0)
    var open = 0.0; var closedT = 0.0; var fireOK = false; var armed = false
    val lid: Obj
    init {
        b.x = x; b.y = y; b.z = z; hp = 15.0; maxHp = 15.0; aimY = .5; cd = 1.5; keepT = 1.4
        val e = Ent(); ent = e
        val c = Px(16, 16); c.fill(0x9a6aa8, 0, 0, 16, 16); for (q in 0 until 12) c.fill(0xb88ac4, (q * 5) % 15, (q * 7) % 15, 2, 1)
        c.fill(0xf4f0c0, 3, 6, 3, 3); c.fill(0xf4f0c0, 10, 6, 3, 3); c.fill(0x2a1030, 4, 7, 1, 2); c.fill(0x2a1030, 11, 7, 1, 2)
        val m1 = lam(0x9a6aa8, 0x1a0c22); val m2 = lam(0x7a4a88, 0x140a1a); val fm = lam(0xffffff, 0x1a0c22).also { it.map = c.tex() }
        e.mats.add(m1); e.mats.add(m2); e.mats.add(fm)
        e.root.add(box(.95, .5, .95, m2, 0.0, .25, 0.0))
        lid = box(1.0, .5, 1.0, m1, 0.0, .75, 0.0); e.root.add(lid)
        val head = Obj().apply { geo = BoxGeo(.4, .4, .4); mats = listOf(m2, m2, m2, m2, fm, m2) }; head.pos.set(0.0, .4, 0.0); e.root.add(head); e.head = head
        sim.addRoot(e.root); e.root.pos.set(x, y, z)
    }
    override fun step(dt: Double) {
        val e = ent; val s = sim; val bot = s.bot
        if (dead > 0) { dead += dt; val sc = max(.02, 1 - dead * .9); e.root.scale.set(sc, sc, sc); lid.pos.y = .75 + dead * 1.2; return }
        if (hurtT > 0) hurtT -= dt
        val d = JM.hypot(bot.b.x - b.x, bot.b.y - b.y, bot.b.z - b.z)
        if (closedT > 0) closedT -= dt
        val want = if (armed && d < 26 && !(closedT > 0)) 1.0 else 0.0
        open += (want - open) * min(1.0, dt * 4)
        lid.pos.y = .5 + .25 + open * .5; lid.rot.y = open * .9
        e.head.pos.y = .4 + open * .35; e.head.rot.y = JM.atan2(bot.b.x - b.x, bot.b.z - b.z)
        if (fireOK && open > .7) { cd -= dt; if (cd <= 0) { cd = 2.6; s.launchFireball(this, P3(b.x, b.y + .9, b.z), false, 1.0, SHB) } }
        val hv = if (hurtT > 0) .5 else 0.0
        if (hv > 0 || tinted) for (m in e.mats) m.emissive.set(.1 + hv, .05, .13)
        tinted = hv > 0
    }
}

/** Port of Wither / witherStep. */
class Wither(sim: Sim, x: Double, y: Double, z: Double) : Mob(sim) {
    override val b = Body(1.0, 3.0)
    var mode = "charge"; val t0 = sim.simT; var hpFn: ((Double) -> Double)? = null; var alt = 12.0; var R = 15.0
    var cdB = 7.0; var armor = false; var ang = 0.0; var fireOK = false; var dive = 0.0; var charged = false
    val heads = ArrayList<Obj>(); val shell: Obj; private val shellMat: Mat; private val litMats = ArrayList<Mat>()
    init {
        b.x = x; b.y = y; b.z = z; hp = 300.0; maxHp = 300.0; boss = true; aimY = 1.2; fly = true; keepT = 6.0; cd = 2.0; speed = 8.0
        val e = Ent(); ent = e
        val dk = lam(0x1e1e24, 0x0c0c12); val bn = lam(0x8a8a94, 0x2a2a34); e.mats.add(dk); e.mats.add(bn)
        val c = Px(16, 16); c.fill(0x2a2a32, 0, 0, 16, 16); for (q in 0 until 10) c.fill(0x1a1a20, (q * 7) % 14, (q * 5) % 14, 2, 2)
        c.fill(0xd8e0ff, 3, 6, 3, 2); c.fill(0xd8e0ff, 10, 6, 3, 2); c.fill(0x0a0a0e, 5, 10, 6, 3); c.fill(0xd8d8e4, 6, 11, 1, 2); c.fill(0xd8d8e4, 8, 11, 1, 2); c.fill(0xd8d8e4, 10, 11, 1, 2)
        val fm = lam(0xffffff, 0x303040).also { it.map = c.tex() }; e.mats.add(fm)
        fun bx(w: Double, h: Double, d: Double, m: Mat, px: Double, py: Double, pz: Double) = e.root.add(box(w, h, d, m, px, py, pz))
        bx(3.4, .5, .5, bn, 0.0, 2.6, 0.0); bx(.5, 2.8, .5, bn, 0.0, 1.2, 0.0)
        for (r in 0 until 3) bx(2.2 - r * .3, .22, .3, bn, 0.0, 2.0 - r * .6, .1)
        bx(.35, .9, .35, bn, 0.0, -.6, -.1); bx(.28, .8, .28, bn, 0.0, -1.3, -.2); bx(.25, .7, .25, bn, 0.0, -2.0, -.3)
        for (h in arrayOf(doubleArrayOf(0.0, 3.5, 0.0, 1.1), doubleArrayOf(-1.7, 3.2, 0.0, .85), doubleArrayOf(1.7, 3.2, 0.0, .85))) {
            val hd = Obj().apply { geo = BoxGeo(h[3], h[3], h[3]); mats = listOf(dk, dk, dk, dk, fm, dk) }; hd.pos.set(h[0], h[1], h[2]); e.root.add(hd); heads.add(hd)
        }
        shellMat = glowMat(0x6a9aff).apply { transparent = true; opacity = .28; depthWrite = false; additive = true }
        shell = box(4.6, 6.6, 2.2, shellMat, 0.0, 1.1, 0.0); shell.visible = false; e.root.add(shell)
        litMats.add(dk); litMats.add(bn); litMats.add(fm)
        e.root.scale.set(.45, .45, .45); sim.addRoot(e.root)
    }
    override fun step(dt: Double) {
        val e = ent; val s = sim; val bot = s.bot; val u = s.simT - t0
        val f = hpFn; if (f != null && dead == 0.0 && mode != "charge") hp = max(.5, f(s.simT))
        if (hurtT > 0) hurtT -= dt
        val hv = if (hurtT > 0) .3 else 0.0
        if (dead > 0) {
            dead += dt
            if (dead > 5) { e.root.visible = false; return }
            b.y -= dt * min(dead, 2.6) * 1.6; e.root.rot.z = min(.5, dead * .2) * JM.sin(dead * 20)
            if (!s.FAST && Math.random() < dt * 40) s.fx.sparks.add(b.x + (Math.random() - .5) * 3, b.y + Math.random() * 5, b.z + (Math.random() - .5) * 3, 0.0, 2 + Math.random() * 3, 0.0, .3, .4, .9, .5, 1.0, 0.0)
            e.root.pos.set(b.x, b.y, b.z); return
        }
        if (mode == "charge") {
            val k = clamp(u / 10, 0.0, 1.0); val sc = .45 + .55 * k; e.root.scale.set(sc, sc, sc); shell.visible = true; shellMat.opacity = .15 + .3 * kotlin.math.abs(JM.sin(u * (4 + k * 10)))
            e.root.pos.set(b.x, b.y + k * 2, b.z); e.root.rot.y = yaw
            val f2 = if (JM.sin(u * (6 + k * 16)) > 0) .35 else 0.0; for (m in litMats) m.emissive.set(f2 * .4, f2 * .5, f2)
            if (k >= 1) { mode = "hover"; charged = true; shell.visible = armor }
            return
        }
        var tx: Double; var ty: Double; var tz: Double; var sp = speed
        ang += dt * .42
        if (mode == "swoop") {
            dive += dt; val dd = JM.hypot(bot.b.x - b.x, bot.b.z - b.z)
            tx = bot.b.x - JM.sin(bot.yaw) * -4; tz = bot.b.z - JM.cos(bot.yaw) * -4; ty = bot.b.y + (if (dd < 9) 1.6 else 6.0); sp = 11.0
        } else { tx = bot.b.x + JM.cos(ang) * R; tz = bot.b.z + JM.sin(ang) * R; ty = bot.b.y + alt + JM.sin(s.simClock * .9) * 1.5 }
        val dx = tx - b.x; val dy = ty - b.y; val dz = tz - b.z; val dl = JM.hypot(dx, dy, dz).let { if (it == 0.0) 1.0 else it }; val st = min(dl, sp * dt)
        b.x += dx / dl * st; b.y += dy / dl * st; b.z += dz / dl * st
        val wy = JM.atan2(bot.b.x - b.x, bot.b.z - b.z); yaw += clamp(JM.angDiff(yaw, wy), -3 * dt, 3 * dt)
        e.root.pos.set(b.x, b.y, b.z); e.root.rot.set(0.0, yaw, 0.0)
        heads[0].rot.y = JM.sin(s.simClock * 1.3) * .25; heads[1].rot.y = JM.sin(s.simClock * 1.7 + 1) * .35; heads[2].rot.y = JM.sin(s.simClock * 1.5 + 2) * .35
        shell.visible = armor; if (armor) shellMat.opacity = .35 + .15 * JM.sin(s.simClock * 6)
        if (fireOK) {
            cd -= dt; cdB -= dt
            val S = e.root.scale.x
            if (cd <= 0) { cd = 2.1; val hh = heads[1 + (JM.floorI(s.simClock) % 2)]; s.launchFireball(this, P3(b.x + hh.pos.x * JM.cos(yaw) * S, b.y + hh.pos.y * S, b.z - hh.pos.x * JM.sin(yaw) * S), false, 2.0, WSKB) }
            if (cdB <= 0) { cdB = 8.5; s.launchFireball(this, P3(b.x, b.y + 3.6 * S, b.z), true, 3.0, WBLU) }
        }
        for (m in litMats) m.emissive.set(.05 + hv, .05, .08 + hv * .4)
    }
}

/** Collectible drops (elytra in its frame, the nether star). */
class Drop(val sim: Sim, val kind: String, val x: Double, val y: Double, val z: Double, col: Int? = null, sc: Double? = null) {
    val m = Obj(); var got = false; val glow = kind == "star" || kind == "elytra"
    init {
        when (kind) {
            "elytra" -> m.add(elytraMesh(sc ?: 1.6))
            "star" -> { val sm = glowMat(col ?: 0xffffe8); m.add(box(.5, .5, .12, sm)); m.add(box(.12, .5, .5, sm)); m.add(box(.5, .12, .5, sm)); val s = sc ?: 1.4; m.scale.set(s, s, s) }
            else -> { m.add(box(.4, .4, .4, glowMat(col ?: 0xffffff))); val s = sc ?: 1.0; m.scale.set(s, s, s) }
        }
        sim.addRoot(m); m.pos.set(x, y, z)
    }
    companion object {
        fun elytraMesh(sc: Double): Obj {
            val g = Obj(); val wm = lam(0xb4b8c6, 0x2a2e40).apply { doubleSide = true }
            for (sd in doubleArrayOf(-1.0, 1.0)) {
                val a = box(.7, .05, .5, wm, sd * .38, 0.0, 0.0); a.rot.z = sd * -.35; g.add(a)
                val b2 = box(.4, .05, .34, wm, sd * .82, -.17, .02); b2.rot.z = sd * -.6; g.add(b2)
            }
            g.add(box(.3, .08, .16, lam(0x6a6a78))); g.scale.set(sc, sc, sc); return g
        }
    }
}

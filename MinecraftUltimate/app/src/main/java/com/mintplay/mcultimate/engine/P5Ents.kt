package com.mintplay.mcultimate.engine

import kotlin.math.max
import kotlin.math.min

/** PART 5 entities: fish and dolphins, guardians, illagers and vexes, evoker fangs, iron golems, the warden, sculk pulses, race rings. */

fun bmesh(w: Double, h: Double, d: Double, col: Int, x: Double = 0.0, y: Double = 0.0, z: Double = 0.0, basic: Boolean = false) = box(w, h, d, if (basic) glowMat(col) else lam(col), x, y, z)

/** Flat ring (RingGeometry / TorusGeometry stand-in) built from short boxes around the local Z axis. */
fun ringMesh(r: Double, th: Double, n: Int, m: Mat): Obj {
    val g = Obj()
    for (i in 0 until n) {
        val a = i * Math.PI * 2 / n; val seg = 2 * Math.PI * r / n * 1.08
        val s = box(seg, th, th, m, Math.cos(a) * r, Math.sin(a) * r, 0.0); s.rot.z = a + Math.PI / 2; g.add(s)
    }
    return g
}

class Fish(val cx: Double, val cy: Double, val cz: Double, val r: Double, val sp: Double, col: Int, sz: Double, val ph: Double, val kind: String = "fish") {
    val root = Obj(); val tail: Obj
    init {
        val kd = kind == "dolphin"
        root.add(bmesh(.2 * sz, .22 * sz, .7 * sz, col))
        tail = bmesh(.05 * sz, .28 * sz, .2 * sz, col, 0.0, 0.0, -.42 * sz); root.add(tail)
        if (kd) { root.add(bmesh(.12 * sz, .1 * sz, .4 * sz, 0xdfe8f0, 0.0, .03 * sz, .45 * sz)); root.add(bmesh(.05 * sz, .3 * sz, .3 * sz, col, 0.0, .28 * sz, -.05 * sz)); tail.scale.set(3.0, .5, 1.0) }
    }
    fun step(clock: Double) {
        val a = clock * sp + ph; val x = cx + JM.cos(a) * r; val z = cz + JM.sin(a * .9) * r * .8; val y = cy + JM.sin(clock * .7 + ph * 2) * (if (kind == "dolphin") 3.2 else .8)
        val a2 = a + .02; val dx = JM.cos(a2) * r - JM.cos(a) * r; val dz = JM.sin(a2 * .9) * r * .8 - JM.sin(a * .9) * r * .8
        root.pos.set(x, y, z); root.rot.y = JM.atan2(dx, dz); tail.rot.y = JM.sin(clock * 9 + ph) * .5
    }
}

class Guardian(val p5: Part5, x: Double, y: Double, z: Double, val elder: Boolean) : Mob(p5) {
    override val b = Body(1.0, 1.0)
    val ph: Double; var chg = 0.0; var fireOK = false; var armed = false; var curseCd: Double? = null
    private val body: Obj; private val spikes = ArrayList<Obj>(); private val tail: Obj; val beam: Obj; private val beamMat: Mat
    init {
        b.x = x; b.y = y; b.z = z; home = P3(x, y, z)
        hp = if (elder) 80.0 else 14.0; maxHp = hp; boss = elder; aimY = 0.0; fly = true; ph = sim.rngS.next() * 6
        cd = 1.6 + sim.rngS.next() * 1.4; keepT = 1.6
        val e = Ent(); ent = e
        val c1 = if (elder) 0x9a8a78 else 0x4a8f84; val c2 = if (elder) 0x7a6a5a else 0x3a7a70
        val m1 = lam(c1, 0x0c1a18); val m2 = lam(c2, 0x0a1614); val mt = lam(if (elder) 0xe0b070 else 0xf0a050, 0x402010)
        e.mats.add(m1); e.mats.add(m2); e.mats.add(mt)
        val c = Px(16, 16); c.fill(if (elder) 0xa09080 else 0x4a9086, 0, 0, 16, 16); c.fill(0x2a5a52, 0, 0, 16, 3); c.fill(0x2a5a52, 0, 13, 16, 3)
        c.fill(0xf6f0d8, 5, 5, 6, 6); c.fill(0xe8601a, 6, 6, 4, 4); c.fill(0x101010, 7, 7, 2, 2)
        val fm = lam(0xffffff, 0x1a2a28).also { it.map = c.tex() }; e.mats.add(fm)
        body = Obj().apply { geo = BoxGeo(1.0, 1.0, 1.0); mats = listOf(m1, m1, m1, m1, fm, m1) }; e.root.add(body)
        val sp = arrayOf(doubleArrayOf(.6, 0.0, 0.0), doubleArrayOf(-.6, 0.0, 0.0), doubleArrayOf(0.0, .6, 0.0), doubleArrayOf(0.0, -.6, 0.0), doubleArrayOf(.45, .45, .3), doubleArrayOf(-.45, .45, .3), doubleArrayOf(.45, -.45, .3), doubleArrayOf(-.45, -.45, .3), doubleArrayOf(.4, 0.0, -.4), doubleArrayOf(-.4, 0.0, -.4))
        for (q in sp) { val s = box(.14, .14, .34, mt, q[0], q[1], q[2]); s.lookAt(q[0] * 3, q[1] * 3, q[2] * 3 + .01); e.root.add(s); spikes.add(s) }
        tail = box(.3, .3, .7, m2, 0.0, 0.0, -.85); e.root.add(tail)
        val s0 = if (elder) 2.4 else 1.0; e.root.scale.set(s0, s0, s0)
        beamMat = glowMat(0xbaffee).apply { transparent = true; opacity = 0.0; depthWrite = false; additive = true }
        beam = box(.09, .09, 1.0, beamMat); beam.visible = false; sim.addRoot(beam)
        sim.addRoot(e.root); e.root.pos.set(x, y, z)
    }
    override fun step(dt: Double) {
        val e = ent; val s = sim; val bot = s.bot
        if (dead > 0) {
            dead += dt; beam.visible = false; e.root.rot.z += dt * 5; e.root.rot.x += dt * 3; b.y -= dt * .9
            val sc = max(.05, (if (elder) 2.4 else 1.0) * (1 - dead * .55)); e.root.scale.set(sc, sc, sc); e.root.pos.set(b.x, b.y, b.z)
            if (!s.FAST && Math.random() < dt * 20) s.fx.debris.add(b.x, b.y, b.z, Math.random() - .5, 1.2, Math.random() - .5, .8, .95, 1.0, .2, 1.2, 2.0)
            return
        }
        if (hurtT > 0) hurtT -= dt
        val a = s.simClock * .45 + ph; val rr = if (elder) .8 else 1.5
        b.x = home.x + JM.cos(a) * rr; b.z = home.z + JM.sin(a * .8) * rr; b.y = home.y + JM.sin(s.simClock * .9 + ph) * .5
        e.root.pos.set(b.x, b.y, b.z)
        val tx = bot.b.x - b.x; val ty = bot.b.y + 1 - b.y; val tz = bot.b.z - b.z; val hd = JM.hypot(tx, tz)
        e.root.rot.set(-JM.atan2(ty, max(hd, .01)) * .5, JM.atan2(tx, tz), 0.0); e.root.rotOrder = "YXZ"
        tail.rot.y = JM.sin(s.simClock * 5 + ph) * .5
        val sc = 1 + JM.sin(s.simClock * 3 + ph) * .04; for (sp in spikes) sp.scale.set(1.0, 1.0, if (chg > 0) 1.5 else sc)
        val dist = JM.hypot(tx, ty, tz)
        if (fireOK && dist < 24) {
            if (chg > 0) {
                chg -= dt; val k = 1 - chg / (if (elder) 2.4 else 1.8)
                beam.visible = true; beamMat.opacity = .15 + k * .8
                val sx = b.x; val sy = b.y; val sz = b.z; val ex = bot.b.x; val ey = bot.b.y + 1; val ez = bot.b.z; val L = JM.hypot(ex - sx, ey - sy, ez - sz)
                beam.scale.set(1 + k * 2, 1 + k * 2, L); beam.pos.set((sx + ex) / 2, (sy + ey) / 2, (sz + ez) / 2); beam.lookAt(ex, ey, ez)
                if (chg <= 0) {
                    beam.visible = false; s.hurtBot(if (elder) 3.0 else 2.0, sx, sz); if (!s.FAST) s.fx.sparkBurst(ex, ey, ez, doubleArrayOf(.7, 1.0, .9), 20, 3.0, .2, .5)
                    cd = if (elder) 2.6 else 2.8 + s.rngS.next() * 1.2
                    if (elder && !s.FAST && s.rngS.next() < .6) p5.curseT = 1.8
                }
            } else { cd -= dt; beam.visible = false; if (cd <= 0) { chg = if (elder) 2.4 else 1.8; if (!s.FAST) s.sfx("hiss") } }
        } else beam.visible = false
        if (elder && fireOK) { curseCd = (curseCd ?: 3.0) - dt; if (curseCd!! <= 0) { curseCd = 7.0; p5.curseT = 2.2; if (!s.FAST) s.sfx("roar") } }
        val hv = if (hurtT > 0) .5 else 0.0
        if (hv > 0 || tinted) for (j in 0 until e.mats.size) e.mats[j].emissive.set(.05 + hv, .1 + hv * .2, .09 + hv * .1)
        tinted = hv > 0
    }
}

class IlgDef(val o: HumanoidOpts, val hp: Double, val speed: Double, val melee: Double, val held: String?)
val ILG = mapOf(
    "vind" to IlgDef(HumanoidOpts(0x8e8478, 0x101010, 0x4a3a30, 0x3a3a3a, 0x4a5a4a, 0x2a2a30, sleeve = 0x4a5a4a, angry = true), 26.0, 2.9, 3.0, "axe"),
    "pill" to IlgDef(HumanoidOpts(0x8e8478, 0x101010, 0x4a3a30, 0x2a2a2a, 0x6a5a40, 0x3a3a40, sleeve = 0x6a5a40, angry = true), 20.0, 2.2, 1.0, "bow"),
    "evok" to IlgDef(HumanoidOpts(0x8e8478, 0x70e0c0, 0x4a3a30, 0xe0e0e0, 0xc8c8c8, 0x606068, sleeve = 0xc8c8c8, angry = true, scale = 1.05), 40.0, 1.6, 0.0, null),
    "witch" to IlgDef(HumanoidOpts(0x9a8070, 0x101010, 0x5a3a30, 0x3a2060, 0x6a3a8a, 0x2a1a40, sleeve = 0x6a3a8a), 22.0, 2.0, 0.0, "potion"),
    "vex" to IlgDef(HumanoidOpts(0x8aa8d8, 0xff4060, 0x304060, 0x9ab8e8, 0x8aa8d8, 0x8aa8d8, sleeve = 0x8aa8d8, scale = .55), 5.0, 3.8, 2.0, "sword"))
val BOLT = FbCol(0x8a8a90, 0xdddddd, doubleArrayOf(.8, .8, .8), .14, 20.0, null)
val POTION = FbCol(0x7a30c0, 0xd8a0ff, doubleArrayOf(.7, .3, 1.0), .22, 11.0, null)

class Illager(val p5: Part5, kind0: String, x: Double, z: Double, y: Double?) : Mob(p5) {
    val d = ILG[kind0]!!
    override val b = Body(.6, if (kind0 == "vex") .8 else 1.8)
    var fireOK = true; var armed = true; var cast = 0.0; var sum = 0.0; var vexOK = false; var lord: Mob? = null
    private val vexWings = ArrayList<Obj>()
    init {
        kind = kind0; passive = false; home = P3(x, 0.0, z); boss = false
        hp = d.hp; maxHp = d.hp; cd = 1 + sim.rngS.next() * .8; speed = d.speed; keepT = 1.2
        fly = kind == "vex"; aimY = if (kind == "vex") 0.0 else 1.1
        b.x = x; b.z = z; b.y = y ?: (sim.groundY(x, z) + .05)
        val e = Models.humanoid(d.o); ent = e
        if (kind == "vex") { e.legL.visible = false; e.legR.visible = false }
        if (kind == "witch") { e.head.add(bmesh(.7, .1, .7, 0x3a2060, 0.0, .52, 0.0)); e.head.add(bmesh(.4, .3, .4, 0x3a2060, 0.0, .72, 0.0)); e.head.add(bmesh(.2, .25, .2, 0x3a2060, 0.0, .98, 0.0)) }
        if (kind == "evok") { e.head.add(bmesh(.6, .1, .6, 0xd8d8d8, 0.0, .55, 0.0)); e.armL.rot.x = -.8 }
        if (kind == "vex") for (sd in intArrayOf(-1, 1)) { val m = glowMat(0xa8c8f8).apply { transparent = true; opacity = .6 }; val w = box(.7, .04, .5, m, sd * .5, 1.4, -.1); e.root.add(w); vexWings.add(w) }
        Models.setHeld(e, d.held, 1)
        e.shadow = Models.shadow(1.1); sim.addRoot(e.root); e.shadow?.let { sim.addRoot(it) }
    }
    override fun step(dt: Double) {
        val s = sim; val t = s.bot.b; val e = ent
        if (dead > 0) { dead += dt; e.root.rot.z = min(1.5, dead * 5); if (kind == "vex") e.root.pos.y -= dt * 3; return }
        if (kbT > 0) kbT -= dt; if (hurtT > 0) hurtT -= dt
        val lo = lord; if (kind == "evok" && lo != null && !lo.alive()) hp = 0.0
        val dx = t.x - b.x; val dz = t.z - b.z; val d0 = JM.hypot(dx, dz); var moving = false
        if (kind == "vex") {
            val vy = t.y + 1.4 - b.y
            b.x += dx / max(d0, .3) * (if (d0 > 1.2) speed else 0.0) * dt; b.z += dz / max(d0, .3) * (if (d0 > 1.2) speed else 0.0) * dt; b.y += clamp(vy, -1.0, 1.0) * min(1.0, dt * 3) * 3
            b.y += JM.sin(s.simClock * 7 + home.x) * dt * .8; yaw += clamp(JM.angDiff(yaw, JM.atan2(dx, dz)), -9 * dt, 9 * dt)
            cd -= dt; if (cd <= 0 && d0 < 1.8 && fireOK) { cd = 1.3; s.hurtBot(2.0, b.x, b.z) }
            e.root.pos.set(b.x, b.y, b.z); e.root.rot.y = yaw
            val wf = JM.sin(s.simClock * 40) * .5; vexWings[0].rot.z = wf; vexWings[1].rot.z = -wf
            e.armR.rot.x = -1.2
            val hv0 = if (hurtT > 0) .55 else 0.0; if (hv0 > 0 || tinted) Models.tint(e, hv0); tinted = hv0 > 0; return
        }
        if (kbT <= 0) {
            var vx = 0.0; var vz = 0.0
            if (kind == "vind") { if (d0 > 1.2) { vx = dx / d0 * speed; vz = dz / d0 * speed; moving = true } else { cd -= dt; if (cd <= 0 && fireOK && Math.abs(b.y - t.y) < 2.4) { cd = 1.1; s.hurtBot(d.melee, b.x, b.z) } } }
            else if (kind == "pill" || kind == "witch") {
                val ideal = if (kind == "pill") 9 else 8
                if (d0 > ideal + 2) { vx = dx / d0 * speed; vz = dz / d0 * speed; moving = true } else if (d0 < ideal - 3) { vx = -dx / d0 * speed; vz = -dz / d0 * speed; moving = true }
                cd -= dt; if (cd <= 0 && fireOK && d0 < 22) { cd = if (kind == "pill") 2.3 else 3.1; s.launchFireball(this, P3(b.x, b.y + 1.4, b.z), false, if (kind == "pill") 1.5 else 2.0, if (kind == "pill") BOLT else POTION); e.armR.rot.x = -1.6 }
            } else if (kind == "evok") {
                cd -= dt
                if (fireOK && d0 < 26) {
                    if (cd <= 0) {
                        cd = 4.2; cast = 1.2; val ux = dx / max(d0, .01); val uz = dz / max(d0, .01)
                        for (q in 1..7) { val fx0 = b.x + ux * q * 1.35; val fz0 = b.z + uz * q * 1.35; val fy = s.groundY(fx0, fz0); p5.mkFang(fx0, fy, fz0, s.simT + .35 + q * .09) }
                        if (!s.FAST) s.sfx("hiss")
                    }
                    sum -= dt; if (sum <= 0 && vexOK) { sum = 11.0; for (vv in 0 until 3) { val v = p5.spawnVex(b.x + (vv - 1) * 1.4, b.y + 2.2, b.z + (if (vv % 2 != 0) 1 else -1)); v.lord = this }; if (!s.FAST) s.fx.sparkBurst(b.x, b.y + 2, b.z, doubleArrayOf(.5, .7, 1.0), 30, 3.0, .25, .7) }
                }
            }
            b.vx = vx; b.vz = vz
            if (d0 > .01) yaw += clamp(JM.angDiff(yaw, JM.atan2(dx, dz)), -8 * dt, 8 * dt)
            if ((b.hitX || b.hitZ) && b.onGround && moving) b.vy = 8.2
        } else { b.vx *= .92; b.vz *= .92 }
        b.vy -= 26 * dt; if (b.vy < -40) b.vy = -40.0; b.move(s.world, dt)
        if (b.y < -5) { b.y = s.groundY(b.x, b.z) + .5; b.vy = 0.0 }
        if (cast > 0) cast -= dt
        Models.animHumanoid(e, dt, moving && b.onGround, speed * 1.2, if (kind == "vind") "swing" else if (kind == "evok") (if (cast > 0) "work" else "idle") else "aim", s.simClock)
        if (kind == "evok" && cast > 0) { e.armL.rot.x = -2.5 + JM.sin(s.simClock * 12) * .4; e.armR.rot.x = -2.5 - JM.sin(s.simClock * 12) * .4 }
        e.root.pos.set(b.x, b.y, b.z); e.root.rot.y = yaw
        val hv = if (hurtT > 0) .55 else 0.0; if (hv > 0 || tinted) Models.tint(e, hv); tinted = hv > 0
        if (!s.FAST) e.shadow?.let { Models.placeShadow(it, s.world, b.x, b.y, b.z) }
    }
}

class Fang(val m: Obj, val x: Double, val y: Double, val z: Double, val t0: Double) { var hit = false }

class Golem(val sim: Sim, x: Double, z: Double) {
    val b = Body(1.1, 2.8); var yaw = 0.0; var cd = 0.0; var ph = 0.0; var swing = 0.0; var hold = false; var home: P3? = null
    val ent = Ent()
    init {
        b.x = x; b.z = z; b.y = sim.groundY(x, z) + .05
        val m1 = lam(0xc0c4c8); val m2 = lam(0x9a9ea4); val m3 = lam(0x4a7a40); ent.mats.add(m1); ent.mats.add(m2); ent.mats.add(m3)
        fun bx(w: Double, h: Double, d: Double, mat: Mat, px: Double, py: Double, pz: Double, par: Obj = ent.root): Obj { val mm = box(w, h, d, mat, px, py, pz); par.add(mm); return mm }
        bx(1.2, 1.1, .8, m1, 0.0, 1.65, 0.0); bx(.8, .5, .6, m2, 0.0, 1.05, 0.0)
        ent.head = bx(.6, .6, .6, m1, 0.0, 2.5, .1); bx(.14, .28, .12, m2, 0.0, 2.4, .45, ent.head); bx(.1, .1, .05, glowMat(0x201010), -.18, .1, .31, ent.head); bx(.1, .1, .05, glowMat(0x201010), .18, .1, .31, ent.head)
        fun limb(px: Double, py: Double, w: Double, h: Double, d: Double, m: Mat): Obj { val g = Obj(); g.pos.set(px, py, 0.0); bx(w, h, d, m, 0.0, -h / 2 + (if (h > 1) .15 else 0.0), 0.0, g); ent.root.add(g); return g }
        ent.armL = limb(-.85, 2.1, .4, 1.7, .45, m1); ent.armR = limb(.85, 2.1, .4, 1.7, .45, m1)
        ent.legL = limb(-.3, .9, .4, .9, .4, m2); ent.legR = limb(.3, .9, .4, .9, .4, m2)
        bx(.3, .5, .1, m3, .3, 1.7, .42); bx(.2, .4, .1, m3, -.3, 1.4, .42)
        ent.shadow = Models.shadow(1.8); sim.addRoot(ent.root); ent.shadow?.let { sim.addRoot(it) }
    }
    fun step(dt: Double) {
        val s = sim; var best: Mob? = null; var bd = 1e9
        for (m in s.mobs) { if (!m.alive() || m.passive) continue; if (!ILG.containsKey(m.kind)) continue; val dd = JM.hypot(m.b.x - b.x, m.b.z - b.z); if (dd < bd) { bd = dd; best = m } }
        var moving = false
        if (hold) { b.vx = 0.0; b.vz = 0.0 }
        else if (best != null && bd < 40) {
            val dx = best.b.x - b.x; val dz = best.b.z - b.z; val d = JM.hypot(dx, dz)
            if (d > 1.9) { b.vx = dx / d * 2.3; b.vz = dz / d * 2.3; moving = true; if ((b.hitX || b.hitZ) && b.onGround) b.vy = 8.0 }
            else { b.vx = 0.0; b.vz = 0.0; cd -= dt; if (cd <= 0) { cd = 1.1; swing = .5; s.damageMob(best, 12.0, b.x, b.z); if (!s.FAST) s.sfx("bosshit") } }
            yaw += clamp(JM.angDiff(yaw, JM.atan2(dx, dz)), -6 * dt, 6 * dt)
        } else {
            val tx = home?.x ?: b.x; val tz = home?.z ?: b.z; val hd = JM.hypot(tx - b.x, tz - b.z)
            if (hd > 2) { b.vx = (tx - b.x) / hd * 1.6; b.vz = (tz - b.z) / hd * 1.6; moving = true; yaw += clamp(JM.angDiff(yaw, JM.atan2(tx - b.x, tz - b.z)), -4 * dt, 4 * dt) } else { b.vx = 0.0; b.vz = 0.0 }
        }
        b.vy -= 26 * dt; b.move(s.world, dt)
        if (moving && b.onGround) ph += dt * 6; val sw = if (moving) JM.sin(ph) * .5 else 0.0
        ent.legL.rot.x = sw; ent.legR.rot.x = -sw
        if (swing > 0) { swing -= dt; ent.armL.rot.x = -2.2 + (.5 - swing) * 3; ent.armR.rot.x = ent.armL.rot.x }
        else { ent.armL.rot.x = -sw * .8; ent.armR.rot.x = sw * .8 }
        ent.root.pos.set(b.x, b.y, b.z); ent.root.rot.y = yaw
        if (!s.FAST) ent.shadow?.let { Models.placeShadow(it, s.world, b.x, b.y, b.z) }
    }
}

class Warden(val p5: Part5, x: Double, z: Double) : Mob(p5) {
    override val b = Body(1.0, 3.3)
    var emerge = 0.0; var mode = "sleep"; var boom = 0.0; var hit = 0.0; var chase = false; var canBoom = false; var ctl: ((Warden, Double) -> Unit)? = null
    val chest: Obj; private val chestMat: Mat; val beam: Obj; private val beamMat: Mat
    init {
        b.x = x; b.z = z; b.y = sim.groundY(x, z) + .05; boss = true; passive = false
        hp = 400.0; maxHp = 400.0; yaw = Math.PI; keepT = 2.0; cd = 2.0; speed = 4.3; aimY = 2.2
        val e = Models.humanoid(HumanoidOpts(0x0e2733, 0x3affff, 0x041016, 0x0b1d26, 0x14394a, 0x0b1d26, sleeve = 0x0e2733, angry = true, scale = 1.9)); ent = e
        chestMat = glowMat(0x3affe0); e.mats.add(chestMat)
        chest = box(.36, .4, .06, chestMat, 0.0, 1.15, .16); e.root.add(chest)
        for (sd in intArrayOf(-1, 1)) { e.head.add(bmesh(.3, .34, .06, 0x14394a, sd * .34, .3, 0.0)); e.head.add(bmesh(.07, .26, .07, 0x3affe0, sd * .42, .34, .04, true)) }
        e.head.add(bmesh(.1, .2, .1, 0x163f50, 0.0, .56, 0.0))
        e.shadow = Models.shadow(1.8); sim.addRoot(e.root); e.shadow?.let { sim.addRoot(it) }
        e.root.pos.set(x, b.y - 3.8, z)
        beamMat = glowMat(0x66fff0).apply { transparent = true; opacity = 0.0; depthWrite = false; additive = true }
        beam = box(.5, .5, 1.0, beamMat); beam.visible = false; sim.addRoot(beam)
    }
    override fun step(dt: Double) {
        val s = sim; val t = s.bot.b; val e = ent; val dx = t.x - b.x; val dz = t.z - b.z; val d = JM.hypot(dx, dz); var moving = false
        if (dead > 0) { dead += dt; e.root.pos.y -= dt * 1.2; beam.visible = false; return }
        if (hurtT > 0) hurtT -= dt
        ctl?.invoke(this, dt)
        if (mode == "sleep") { e.root.pos.set(b.x, b.y - 3.8, b.z); e.root.rot.y = yaw; beam.visible = false; return }
        if (mode == "emerge") {
            emerge += dt; val k = clamp(emerge / 3.6, 0.0, 1.0)
            e.root.pos.set(b.x, b.y - 3.8 * (1 - k * k * (3 - 2 * k)), b.z); e.root.rot.y = yaw + JM.sin(emerge * 9) * .06
            if (!s.FAST && Math.random() < dt * 30) s.fx.debris.add(b.x + (Math.random() - .5) * 1.6, b.y + .2, b.z + (Math.random() - .5) * 1.6, (Math.random() - .5) * 2, 2.5, (Math.random() - .5) * 2, .05, .2, .25, .18, .9, -6.0)
            if (k >= 1) mode = "hunt"
            return
        }
        if (mode == "hunt") {
            yaw += clamp(JM.angDiff(yaw, JM.atan2(dx, dz)), -3.5 * dt, 3.5 * dt)
            if (boom > 0) {
                boom -= dt; val k2 = 1 - boom / 1.5
                chestMat.color.set(.2 + k2 * .8, 1 - k2 * .2, .9)
                val sx = b.x; val sy = b.y + 3.6; val sz = b.z; val ex = t.x; val ey = t.y + 1; val ez = t.z; val L = JM.hypot(ex - sx, ey - sy, ez - sz)
                beam.visible = k2 > .55; if (beam.visible) { val w = 1 + JM.sin(k2 * 40) * .2; beam.scale.set(w, w, L); beam.pos.set((sx + ex) / 2, (sy + ey) / 2, (sz + ez) / 2); beam.lookAt(ex, ey, ez); beamMat.opacity = .85 }
                if (boom <= 0) {
                    beam.visible = false; chestMat.color.set(.23, 1.0, .88); s.hurtBot(6.0, b.x, b.z); p5.darkT = 2.4
                    if (!s.FAST) { s.fx.sparkBurst(ex, ey, ez, doubleArrayOf(.4, 1.0, 1.0), 70, 6.0, .3, .8); s.sfx("boom") }
                    cd = 6.5
                }
            } else {
                beam.visible = false
                if (chase && kbT <= 0) {
                    if (d > 2.2) { b.vx = dx / d * speed; b.vz = dz / d * speed; moving = true; if ((b.hitX || b.hitZ) && b.onGround) b.vy = 8.4 }
                    else { b.vx = 0.0; b.vz = 0.0; hit -= dt; if (hit <= 0) { hit = 1.5; e.armR.rot.x = -2.0; s.hurtBot(4.0, b.x, b.z) } }
                }
                cd -= dt; if (cd <= 0 && canBoom && d > 5 && d < 28) { boom = 1.5; cd = 99.0; if (!s.FAST) s.sfx("roar") }
            }
            if (kbT > 0) { kbT -= dt; b.vx *= .92; b.vz *= .92 }
            b.vy -= 26 * dt; b.move(s.world, dt)
            if (moving && b.onGround) e.phase += dt * (2.6 + speed * .9)
            val sw = if (moving) JM.sin(e.phase) * .6 else 0.0; e.legL.rot.x = sw; e.legR.rot.x = -sw; e.armL.rot.x = -1.3 + sw * .3; if (hit < 1.1) e.armR.rot.x = -1.3 - sw * .3
            e.root.pos.set(b.x, b.y, b.z); e.root.rot.y = yaw
            chest.scale.y = 1 + JM.sin(s.simClock * 6) * .12
            if (!s.FAST) e.shadow?.let { Models.placeShadow(it, s.world, b.x, b.y, b.z) }
        }
    }
}

class Pulse(val m: Obj, val mat: Mat, val t0: Double, val big: Double)
class RaceRing(val m: Obj, val mat: Mat, val x: Double, val y: Double, val z: Double, val r: Double) { var on = false; var hit = false; var t0 = 0.0 }

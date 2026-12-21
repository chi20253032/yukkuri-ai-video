package com.mintplay.mcultimate.engine

import kotlin.math.max
import kotlin.math.min

/** PART 6 entities: the echo shade, the sculk crawler and the Abyss Lord. */

/** Particle colours of the PART 6 blocks (the page's PCOL entries for ids 76..87). */
val P6COL: Map<Int, DoubleArray> = mapOf(76 to doubleArrayOf(.55, .3, .95), 77 to doubleArrayOf(.5, .95, 1.0), 78 to doubleArrayOf(.1, .08, .14), 79 to doubleArrayOf(.16, .13, .22),
    80 to doubleArrayOf(.1, .55, .6), 81 to doubleArrayOf(.75, .95, 1.0), 82 to doubleArrayOf(.3, .5, .6), 83 to doubleArrayOf(.3, .5, .6), 84 to doubleArrayOf(.3, .5, .6),
    85 to doubleArrayOf(.3, .5, .6), 86 to doubleArrayOf(.35, .28, .12), 87 to doubleArrayOf(.9, .8, .6))

/** Invisible except when an echo pulse washes over it. */
class Shade(val p6: Part6, x: Double, z: Double, y: Double?) : Mob(p6) {
    override val b = Body(.6, 1.9)
    var reveal = 0.0; var awake = false
    private val glowM: Mat
    init {
        b.x = x; b.z = z; b.y = (y ?: sim.groundY(x, z)) + .05
        hp = 14.0; maxHp = 14.0; kind = "shade"; speed = 1.7; keepT = 1.4; cd = 1.0
        val e = Models.humanoid(HumanoidOpts(0x0a0f18, 0x9af6ff, 0x0a0f18, 0x05080d, 0x0b1522, 0x060a10, sleeve = 0x0b1522, angry = true, scale = 1.05)); ent = e
        e.mats.forEach { it.transparent = true; it.opacity = .05; it.depthWrite = false }
        glowM = glowMat(0x9af6ff).apply { transparent = true }
        e.head.add(box(.36, .08, .02, glowM, 0.0, .3, .26)); e.mats.add(glowM)
        sim.addRoot(e.root)
    }
    override fun step(dt: Double) {
        val s = sim; val t = s.bot.b; val e = ent; val dx = t.x - b.x; val dz = t.z - b.z; val d = JM.hypot(dx, dz); var mv = false
        if (dead > 0) { dead += dt; e.mats.forEach { it.opacity = max(0.0, it.opacity - dt) }; e.root.pos.y += dt * .8; return }
        if (hurtT > 0) hurtT -= dt; if (reveal > 0) reveal -= dt
        if (awake && kbT <= 0) {
            if (d < 16 && d > 1.3) { b.vx = dx / d * speed; b.vz = dz / d * speed; mv = true; if ((b.hitX || b.hitZ) && b.onGround) b.vy = 7.6 }
            else { b.vx = 0.0; b.vz = 0.0; if (d <= 1.3) { cd -= dt; if (cd <= 0) { cd = 1.4; s.hurtBot(2.5, b.x, b.z); reveal = max(reveal, 1.2) } } }
            yaw += clamp(JM.angDiff(yaw, JM.atan2(dx, dz)), -6 * dt, 6 * dt)
        } else if (kbT > 0) { kbT -= dt; b.vx *= .9; b.vz *= .9 } else { b.vx = 0.0; b.vz = 0.0 }
        b.vy -= 26 * dt; b.move(s.world, dt)
        val vis = .05 + .85 * clamp(reveal / 1.2, 0.0, 1.0) + (if (hurtT > 0) .5 else 0.0)
        e.mats.forEach { it.opacity = min(.95, vis) }; glowM.opacity = min(1.0, .35 + vis)
        Models.animHumanoid(e, dt, mv && b.onGround, 1.4, "zombie", s.simClock)
        e.root.pos.set(b.x, b.y + JM.sin(s.simClock * 2 + b.x) * .05, b.z); e.root.rot.y = yaw
        if (!s.FAST && Math.random() < dt * 6) s.fx.sparks.add(b.x + (Math.random() - .5) * .6, b.y + .4 + Math.random() * 1.4, b.z + (Math.random() - .5) * .6, 0.0, .6, 0.0, .3, .8, .9, .08, .8, 0.0)
    }
}

/** A low six-legged hunter. */
class Crawler(val p6: Part6, x: Double, z: Double, y: Double?) : Mob(p6) {
    override val b = Body(.9, .6)
    var ph: Double; var leap = 0.0
    private val legs = ArrayList<Triple<Obj, Int, Int>>(); private val lit = ArrayList<Mat>()
    init {
        b.x = x; b.z = z; b.y = (y ?: sim.groundY(x, z)) + .05
        hp = 16.0; maxHp = 16.0; cd = 1.2; kind = "crawler"; speed = 2.6 + sim.rngS.next() * .5; ph = sim.rngS.next() * 6; keepT = 1.2
        val e = Ent(); ent = e; val g = e.root
        fun M(c: Int, em: Int = 0) = lam(c, em).also { lit.add(it); e.mats.add(it) }
        g.add(box(.8, .34, 1.1, M(0x0c2a30, 0x02090b), 0.0, .42, 0.0))
        g.add(box(.56, .3, .4, M(0x0f3440), 0.0, .44, .68))
        val eyeM = glowMat(0x40fff0); e.mats.add(eyeM)
        for (sd in intArrayOf(-1, 1)) g.add(box(.1, .08, .02, eyeM, sd * .14, .48, .885))
        val spotM = glowMat(0x2fd8d0); e.mats.add(spotM)
        for (p in arrayOf(doubleArrayOf(-.2, .6, -.2), doubleArrayOf(.2, .6, .15), doubleArrayOf(0.0, .6, -.4))) g.add(box(.14, .04, .14, spotM, p[0], p[1], p[2]))
        for (i in 0 until 6) { val side = if (i < 3) -1 else 1; val row = (i % 3) - 1; val lg = box(.7, .08, .08, M(0x081c20), side * .62, .32, row * .36); g.add(lg); legs.add(Triple(lg, side, row)) }
        e.shadow = Models.shadow(1.2)
        sim.addRoot(g); e.shadow?.let { sim.addRoot(it) }
    }
    override fun step(dt: Double) {
        val s = sim; val t = s.bot.b; val e = ent; val dx = t.x - b.x; val dz = t.z - b.z; val d = JM.hypot(dx, dz); var mv = false
        if (dead > 0) { dead += dt; e.root.rot.z = min(3.0, dead * 6); e.root.pos.y -= dt * .4; return }
        if (hurtT > 0) hurtT -= dt
        if (kbT > 0) { kbT -= dt; b.vx *= .9; b.vz *= .9 }
        else if (d < 22) {
            if (d > 1.4) { b.vx = dx / d * speed; b.vz = dz / d * speed; mv = true; if ((b.hitX || b.hitZ) && b.onGround) b.vy = 7.8
                leap -= dt; if (leap <= 0 && d < 5 && b.onGround) { leap = 3.5; b.vy = 7.2; b.vx *= 2; b.vz *= 2 } }
            else { b.vx = 0.0; b.vz = 0.0; cd -= dt; if (cd <= 0) { cd = 1.2; s.hurtBot(2.0, b.x, b.z) } }
            yaw += clamp(JM.angDiff(yaw, JM.atan2(dx, dz)), -7 * dt, 7 * dt)
        } else { b.vx = 0.0; b.vz = 0.0 }
        b.vy -= 26 * dt; b.move(s.world, dt)
        if (b.y < -5) { b.y = s.groundY(b.x, b.z) + .5; b.vy = 0.0 }
        if (mv) ph += dt * 14
        e.amp += ((if (mv) 1.0 else 0.0) - e.amp) * (1 - JM.exp(-dt * 10))
        for (i in 0 until 6) { val (m, side, _) = legs[i]; m.rot.z = side * (.35 + JM.sin(ph + i * 1.7) * (.05 + .3 * e.amp)); m.rot.y = JM.sin(ph + i) * (.3 * e.amp) }
        e.root.pos.set(b.x, b.y, b.z); e.root.rot.y = yaw
        val hv = if (hurtT > 0) .6 else 0.0; lit.forEach { it.emissive.set(hv, hv * .1, hv * .1) }
        if (!s.FAST) e.shadow?.let { Models.placeShadow(it, s.world, b.x, b.y, b.z) }
    }
}

/** The Abyss Lord: throne, rise, then a fight with a sonic ring, a ground slam and (phase 3) a sweeping beam. */
class Lord(val p6: Part6, x: Double, z: Double, y: Double) : Mob(p6) {
    override val b = Body(1.6, 5.2)
    var mode = "throne"; var chase = false; var boomT = 0.0; var slamT = 0.0; var beam = 0.0; var beamA = 0.0; var hide = 0.0; var rise = 0.0; var hit = 1.0
    var ringR = 0.0; var ringOn = false; var ringHit = false
    var ctl: ((Lord, Double) -> Unit)? = null
    val core: Obj; private val coreM: Mat; private val crown = Obj(); private val wings = ArrayList<Obj>(); private val wingM: Mat
    private val ring: Obj; private val ringM: Mat; private val beamO: Obj; private val beamM: Mat
    val extra = Obj()
    init {
        b.x = x; b.z = z; b.y = y; boss = true; kind = "lord"
        hp = 1200.0; maxHp = 1200.0; yaw = -Math.PI / 2; keepT = 8.0; aimY = 3.6; speed = 2.4; cd = 3.0
        val e = Models.humanoid(HumanoidOpts(0x120c22, 0xe8d0ff, 0x05030a, 0x0a0614, 0x1a1030, 0x0c0818, sleeve = 0x140c26, angry = true, scale = 2.7)); ent = e
        val rib = glowMat(0xb07cff); e.mats.add(rib)
        for (i in 0 until 4) e.root.add(box(.44, .05, .04, rib, 0.0, 1.0 + i * .13, .14))
        coreM = glowMat(0x9af6ff); core = box(.18, .18, .06, coreM, 0.0, 1.28, .16); e.root.add(core); e.mats.add(coreM)
        crown.pos.set(0.0, .75, 0.0); e.head.add(crown)
        val cm = glowMat(0x9af6ff); e.mats.add(cm)
        for (k in 0 until 7) { val a = k / 7.0 * Math.PI * 2; crown.add(box(.07, .22, .07, cm, JM.cos(a) * .38, 0.0, JM.sin(a) * .38)) }
        wingM = glowMat(0x7a4cff).apply { transparent = true; opacity = .35; doubleSide = true; depthWrite = false; additive = true }; e.mats.add(wingM)
        for (sd in intArrayOf(-1, 1)) { val w = box(1.4, 1.1, .01, wingM, sd * .75, 1.35, -.2); w.rot.y = sd * .5; e.root.add(w); wings.add(w) }
        ringM = glowMat(0x9af6ff).apply { transparent = true; opacity = 0.0; doubleSide = true; depthWrite = false; additive = true }
        ring = ringMesh(1.0, .2, 48, ringM); ring.rot.x = -Math.PI / 2; e.mats.add(ringM)
        beamM = glowMat(0xd0a0ff).apply { transparent = true; opacity = 0.0; depthWrite = false; additive = true }
        beamO = box(.7, .7, 1.0, beamM); e.mats.add(beamM)
        extra.add(ring); extra.add(beamO); sim.addRoot(extra)
        e.shadow = Models.shadow(3.2); sim.addRoot(e.root); e.shadow?.let { sim.addRoot(it) }
    }
    override fun step(dt: Double) {
        val s = p6; val t = s.bot.b; val e = ent; val dx = t.x - b.x; val dz = t.z - b.z; val d = JM.hypot(dx, dz); var mv = false
        crown.rot.y += dt * (if (mode == "throne") .6 else 2.2)
        for (i in wings.indices) { wings[i].rot.z = (if (i != 0) -1 else 1) * (.15 + JM.sin(s.simClock * 2 + i) * .12) }
        wingM.opacity = if (hide > 0) .05 else .35
        if (dead > 0) { dead += dt; e.root.pos.y = b.y - min(4.0, dead * .5); e.root.rot.z = JM.sin(dead * 7) * .08; ringM.opacity = 0.0; beamM.opacity = 0.0
            if (!s.FAST && Math.random() < dt * 40) s.fx.sparks.add(b.x + (Math.random() - .5) * 3, b.y + Math.random() * 5, b.z + (Math.random() - .5) * 3, (Math.random() - .5) * 3, 2 + Math.random() * 3, (Math.random() - .5) * 3, .6, .4, 1.0, .22, 1.2, -1.0); return }
        if (hurtT > 0) hurtT -= dt; if (hide > 0) hide -= dt
        ctl?.invoke(this, dt)
        if (mode == "throne") { e.root.pos.set(b.x, b.y, b.z); e.root.rot.y = yaw; e.legL.rot.x = -1.4; e.legR.rot.x = -1.4; e.armL.rot.x = -.4; e.armR.rot.x = -.4; val sc = 1 + JM.sin(s.simClock * 1.6) * .2; core.scale.set(sc, sc, sc); return }
        if (mode == "rise") { rise += dt; val k = clamp(rise / 5, 0.0, 1.0); e.legL.rot.x = -1.4 * (1 - k); e.legR.rot.x = e.legL.rot.x; e.armL.rot.x = -.4 - k * 1.6 * JM.sin(k * Math.PI); e.armR.rot.x = e.armL.rot.x
            e.root.pos.set(b.x, b.y + k * .4, b.z); e.root.rot.y = yaw
            if (!s.FAST && Math.random() < dt * 25) s.fx.sparks.add(b.x + (Math.random() - .5) * 4, b.y + .3, b.z + (Math.random() - .5) * 4, 0.0, 3 + Math.random() * 3, 0.0, .7, .5, 1.0, .18, 1.0, 0.0)
            if (k >= 1) mode = "fight"; return }
        yaw += clamp(JM.angDiff(yaw, JM.atan2(dx, dz)), -2.6 * dt, 2.6 * dt)
        if (kbT > 0) { kbT -= dt; b.vx *= .9; b.vz *= .9 }
        else if (chase && slamT <= 0 && boomT <= 0) {
            if (d > 4.2) { b.vx = dx / d * speed; b.vz = dz / d * speed; mv = true }
            else { b.vx = 0.0; b.vz = 0.0; hit -= dt; if (hit <= 0) { hit = 1.8; e.armR.rot.x = -2.2; s.hurtBot(3.0, b.x, b.z); s.sfx("bosshit") } }
        } else { b.vx = 0.0; b.vz = 0.0 }
        if (boomT > 0) { boomT -= dt; val sc = 1 + (1.4 - boomT) * 1.2; core.scale.set(sc, sc, sc)
            if (boomT <= 0) { ringOn = true; ringR = 1.0; ringHit = false; core.scale.set(1.0, 1.0, 1.0); if (!s.FAST) { s.sfx("boom"); s.fx.sparkBurst(b.x, b.y + 3, b.z, doubleArrayOf(.6, .95, 1.0), 80, 7.0, .3, .9) } } }
        if (ringOn) { ringR += dt * 13; val rr = ringR; ring.pos.set(b.x, b.y + .3, b.z); ring.scale.set(rr, rr, rr); ringM.opacity = max(0.0, .85 - rr / 30)
            if (!ringHit && Math.abs(d - rr) < 1 && t.y < b.y + 1.4) { ringHit = true; s.hurtBot(4.0, b.x, b.z) }
            if (rr > 30) { ringOn = false; ringM.opacity = 0.0 } }
        if (slamT > 0) { slamT -= dt; e.armL.rot.x = -2.8 + (1.2 - slamT) * 2.2; e.armR.rot.x = e.armL.rot.x
            if (slamT <= 0) { if (!s.FAST) { s.sfx("boom"); s.fx.burst(b.x, b.y + .2, b.z, doubleArrayOf(.3, .25, .45), 60, 7.0, .2, .9, -8.0) }
                s.sculkPulse(b.x, b.y, b.z, 0xb07cff, true); s.quake = max(s.quake, .8); if (d < 6.5) s.hurtBot(4.0, b.x, b.z) } }
        if (beam > 0) { beam -= dt; beamA += dt * .9; val L = 20.0; val ax = JM.sin(beamA); val az = JM.cos(beamA); val by = b.y + 1.1
            beamO.pos.set(b.x + ax * L / 2, by, b.z + az * L / 2); beamO.scale.set(1 + JM.sin(s.simClock * 30) * .15, 1.0, L); beamO.lookAt(b.x + ax * L, by, b.z + az * L); beamM.opacity = .8
            val ang = JM.atan2(dx, dz); if (Math.abs(JM.angDiff(ang, beamA)) < .08 && d < L && t.y < by + .6 && s.bot.b.onGround) s.hurtBot(3.0, b.x, b.z)
            if (!s.FAST && Math.random() < dt * 30) { val q = Math.random() * L; s.fx.sparks.add(b.x + ax * q, by, b.z + az * q, 0.0, 1.5, 0.0, .9, .7, 1.0, .16, .5, 0.0) }
        } else beamM.opacity = 0.0
        b.vy -= 26 * dt; b.move(s.world, dt)
        if (mv && b.onGround) e.phase += dt * (2.2 + speed * .8)
        val sw = if (mv) JM.sin(e.phase) * .5 else 0.0; e.legL.rot.x = sw; e.legR.rot.x = -sw
        if (slamT <= 0) { e.armL.rot.x = -.3 + sw * .3; if (hit < 1.4) e.armR.rot.x = -.3 - sw * .3 }
        e.root.pos.set(b.x, b.y, b.z); e.root.rot.y = yaw
        e.root.visible = !(hide > 0 && JM.sin(s.simClock * 40) > -.2)
        coreM.color.set(.6 + .4 * JM.sin(s.simClock * 3), .96, 1.0)
        val hv = if (hurtT > 0) .6 else 0.0; if (hv > 0 || tinted) e.mats.forEach { if (it.lambert) it.emissive.set(hv, hv * .1, hv * .1) }; tinted = hv > 0
        if (!s.FAST) e.shadow?.let { Models.placeShadow(it, s.world, b.x, b.y, b.z) }
    }
}

class Faller(val m: Obj?, val x: Double, var y: Double, val z: Double, val id: Int, val spin: Double) { var vy = 0.0 }
class Beam6(val m: Obj, val mat: Mat, val t0: Double) { var on = true }
class Sensor6(val x: Double, val y: Int, val z: Double) { var cd = 0.0; var wool = false }
class Plat(val x: Int, val z: Int) { var t0: Double? = null; var cracked = false; var gone = false }

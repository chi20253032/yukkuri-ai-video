package com.mintplay.mcultimate.engine

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

typealias Script = SequenceScope<Unit>

/** Physics body (JS Body): AABB with swept axis moves against solid blocks. */
class Body(val w: Double, val h: Double) {
    var x = 0.0; var y = 0.0; var z = 0.0; var vx = 0.0; var vy = 0.0; var vz = 0.0
    var onGround = false; var hitX = false; var hitZ = false; var inWater = false
    fun hit(W: World, x: Double, y: Double, z: Double): Boolean {
        val hw = w / 2
        val x0 = floor(x - hw).toInt(); val x1 = floor(x + hw - 1e-4).toInt(); val y0 = floor(y).toInt(); val y1 = floor(y + h - 1e-4).toInt()
        val z0 = floor(z - hw).toInt(); val z1 = floor(z + hw - 1e-4).toInt()
        for (Y in y0..y1) for (Z in z0..z1) for (X in x0..x1) if (B.SOLID[W.getB(X, Y, Z)] != 0) return true
        return false
    }
    fun move(W: World, dt: Double) {
        val mx = max(max(abs(vx), abs(vy)), abs(vz)) * dt
        val n = max(1, ceil(mx / .3).toInt()); val sd = dt / n
        hitX = false; hitZ = false; onGround = false
        for (i in 0 until n) {
            val nx = x + vx * sd; if (!hit(W, nx, y, z)) x = nx else { vx = 0.0; hitX = true }
            val nz = z + vz * sd; if (!hit(W, x, y, nz)) z = nz else { vz = 0.0; hitZ = true }
            val ny = y + vy * sd
            if (!hit(W, x, ny, z)) y = ny else { if (vy < 0) { y = floor(ny) + 1; onGround = true }; vy = 0.0 }
        }
        inWater = W.getB(floor(x).toInt(), floor(y + .5).toInt(), floor(z).toInt()) == B.WATER
    }
}

class Goal(val x: Double, val z: Double, val speed: Double, val tol: Double)
class P3(var x: Double, var y: Double, var z: Double)

class Bot {
    val b = Body(.6, 1.8)
    var yaw = 0.0; var pitch = 0.0; var goal: Goal? = null; var look: P3? = null
    var held: Any? = "axe"; var tier = 0; var work = false; var aim = false; var hp = 20.0; var healT = 0.0; var hurtT = 0.0
    var spin = false; var speed = 0.0; var kbT = 0.0; var flying = false; var elytra = false; var fp = 0.0; var lev = 0.0
    var witherT = 0.0; var boost = 0.0; var roll = 0.0; var swim = false; var swing = 0.0; var hidden = false
    lateinit var ent: Ent; var tinted = false
}

open class Mob(val sim: Sim) {
    open val b = Body(.6, 1.8)
    var kind = ""; var passive = false; var boss = false; var hp = 20.0; var maxHp = 20.0; var dead = 0.0
    var cd = .6; var kbT = 0.0; var fire = 0.0; var hurtT = 0.0; var wob = 0.0; var speed = 2.0; var yaw = 0.0
    var home = P3(0.0, 0.0, 0.0); var wt = 0.0; var tg: P3? = null; var tpT: Double? = null; var face = false; var arms = false
    var fly = false; var aimY: Double? = null; var keepT: Double? = null; var onDie: ((Mob) -> Unit)? = null
    lateinit var ent: Ent; var tinted = false
    fun alive() = dead == 0.0 && hp > 0
    open fun step(dt: Double) = sim.mobStep(this, dt)
}

class Zombie(sim: Sim, x: Double, z: Double, boss: Boolean, kind: String) : Mob(sim) {
    override val b: Body
    init {
        val R = sim.rngS
        this.kind = kind; passive = kind == "pig" || kind == "piglin" || kind == "ender" || kind == "villager"; home = P3(x, 0.0, z); wt = R.next() * 2
        this.boss = boss; hp = if (boss) 60.0 else 20.0; maxHp = hp; wob = R.next() * 6
        speed = if (boss) 1.5 else 1.7 + R.next() * .6
        b = Body(if (boss) 1.3 else if (kind == "ender") .7 else .6, if (boss) 4.4 else if (kind == "ender") 2.9 else 1.8)
        b.x = x; b.z = z; b.y = sim.groundY(x, z) + .05
        ent = Models.zombie(kind, boss)
        sim.addRoot(ent.root); ent.shadow?.let { sim.addRoot(it) }
    }
}

class Pig(val sim: Sim, x: Double, z: Double, kind: String = "pig") {
    val b = Body(.8, .8); var yaw: Double; var tx: Double? = null; var tz = 0.0; var wait: Double; var dead = 0.0; var phase = 0.0
    var box: DoubleArray? = null
    val ent: Ent
    init {
        b.x = x; b.z = z; b.y = sim.groundY(x, z) + .05; yaw = sim.rngS.next() * 6; wait = sim.rngS.next() * 3
        ent = Models.animal(kind); sim.addRoot(ent.root); ent.shadow?.let { sim.addRoot(it) }
    }
}

class Arrow(val m: Obj, val sx: Double, val sy: Double, val sz: Double, var tx: Double, var ty: Double, var tz: Double, val t0: Double, val dur: Double, val target: Mob, val aim: Double)
class Pending(val t: Double, val target: Mob, val dmg: Double, val fx: Double, val fz: Double)
class Lamp(val x: Int, val y: Int, val z: Int, val r: Double)
class Decay(val t: Double, val x: Int, val y: Int, val z: Int)

/** Camera plan output (JS {m,fov,clip,fps}). */
class Plan(val m: String, val fov: Double, val clip: Boolean = false, var fps: Boolean = false)

/**
 * Shared simulation engine (port of the page's engine: bot, mobs, pigs, arrows, path-finding, camera
 * helpers). A part subclasses it with its timeline, scenes and camera plan.
 */
abstract class Sim(val world: World, val gen: JSONObject, val fx: Fx) {
    val W = world.W; val D = world.D; val H = world.H
    var simT = 0.0; var simClock = 0.0; var DT = 1.0 / 60
    var FAST = false
    /** Trace comparison only: the random camera shake would differ between two runs. */
    var steadyCam = false
    var rngS = Mulberry(4242)
    val bot = Bot()
    val mobs = ArrayList<Mob>(); val pigs = ArrayList<Pig>(); val arrows = ArrayList<Arrow>(); val pending = ArrayList<Pending>()
    val lamps = ArrayList<Lamp>(); val decayQ = ArrayList<Decay>()
    val marks = LinkedHashMap<String, Double>()
    val inv = HashMap<String, Int>(); val stats = HashMap<String, Int>()
    var hurtFlash = 0.0; var stuckT = 0.0
    private var script: Iterator<Unit>? = null
    val roots = ArrayList<Obj>()
    val toasts = ArrayList<Pair<String, Double>>()
    var sfxHook: ((String, Any?) -> Unit)? = null
    fun sfx(n: String, a: Any? = null) { if (!FAST) sfxHook?.invoke(n, a) }

    fun addRoot(o: Obj) { roots.add(o) }
    val fireballs = ArrayList<Fireball>()
    fun launchFireball(owner: Mob?, from: P3, big: Boolean, dmg: Double, col: FbCol? = null): Fireball {
        val tgt = botEye(); val dist = JM.hypot(tgt.x - from.x, tgt.y - from.y, tgt.z - from.z); val sp = col?.sp ?: (if (big) 9.0 else 13.0)
        val g = Obj(); val sz = col?.sz ?: (if (big) .9 else .32)
        g.children.add(box(sz, sz, sz, glowMat(col?.a ?: 0xff7a1a))); g.children.add(box(sz * .6, sz * .6, sz * .6, glowMat(col?.b ?: 0xffe27a)))
        roots.add(g)
        val f = Fireball(g, from.x, from.y, from.z, tgt.x, tgt.y - .5, tgt.z, simT, max(.25, dist / sp), owner, false, big, dmg, col?.pc ?: doubleArrayOf(1.0, .5, .15), col?.eff)
        g.pos.set(from.x, from.y, from.z); fireballs.add(f)
        if (!FAST) sfx("fireball")
        return f
    }
    fun fireballStep() {
        var i = fireballs.size - 1
        while (i >= 0) {
            val f = fireballs[i]; val k = (simT - f.t0) / f.dur
            if (k < 1) {
                f.m.pos.set(lerp(f.sx, f.tx, k), lerp(f.sy, f.ty, k), lerp(f.sz, f.tz, k)); f.m.rot.x += .2; f.m.rot.y += .3
                if (!FAST && Math.random() < .7) fx.sparks.add(f.m.pos.x, f.m.pos.y, f.m.pos.z, (Math.random() - .5) * .8, (Math.random() - .5) * .8, (Math.random() - .5) * .8, f.pc[0], f.pc[1] * 1.1, f.pc[2], if (f.big) .5 else .2, .45, 0.0)
                i--; continue
            }
            roots.remove(f.m); fireballs.removeAt(i)
            val o = f.owner
            if (f.refl) {
                if (!FAST) { fx.sparkBurst(f.tx, f.ty, f.tz, doubleArrayOf(1.0, .7, .25), 60, 6.0, .4, .8); fx.burst(f.tx, f.ty, f.tz, doubleArrayOf(1.0, .5, .15), 20, 4.0, .2, .6, -3.0); sfx("bosshit") }
                if (o != null && o.alive()) damageMob(o, f.dmg, f.sx, f.sz)
            } else if (o != null && o.deflect() > 0) {
                o.useDeflect(); bot.swing = .35; botFace(f.tx, f.ty, f.tz)
                if (!FAST) { sfx("hit"); fx.sparkBurst(f.tx, f.ty, f.tz, doubleArrayOf(1.0, .9, .5), 30, 4.0, .3, .5) }
                val r = launchFireball(o, P3(f.tx, f.ty, f.tz), true, 7.0)
                r.refl = true; r.sx = f.tx; r.sy = f.ty; r.sz = f.tz; r.tx = o.b.x; r.ty = o.b.y; r.tz = o.b.z
                r.dur = max(.3, JM.hypot(r.tx - r.sx, r.ty - r.sy, r.tz - r.sz) / 16); r.t0 = simT
            } else {
                if (!FAST) { fx.sparkBurst(f.tx, f.ty, f.tz, f.pc, 40, 5.0, .35, .7); sfx("bosshit") }
                hurtBot(if (f.big) 3.0 else 2.0, f.sx, f.sz)
                if (f.eff == "lev") bot.lev = 3.0
                if (f.eff == "wither" && !(bot.healT > 0)) bot.witherT = 5.0
            }
            i--
        }
    }
    fun removeEnt(e: Ent) { roots.remove(e.root); e.shadow?.let { roots.remove(it) } }

    // ---------- world helpers ----------
    fun getB(x: Int, y: Int, z: Int) = world.getB(x, y, z)
    fun isSolid(x: Int, y: Int, z: Int) = world.isSolid(x, y, z)
    fun groundY(x0: Double, z0: Double): Double {
        val x = clamp(floor(x0), 0.0, W - 1.0).toInt(); val z = clamp(floor(z0), 0.0, D - 1.0).toInt()
        val dim = world.DIM
        if (dim >= 1) {
            var y = if (dim == 1) 52 else 60
            while (y > 1) { if (B.SOLID[world.id(x, y - 1, z)] != 0 && B.SOLID[world.id(x, y, z)] == 0) return y.toDouble(); y-- }
            return if (dim == 2) 40.0 else 30.0
        }
        return world.topY[x + W * z] + 1.0
    }
    fun standY(x0: Double, z0: Double, y0: Double): Int {
        val x = floor(x0).toInt(); val z = floor(z0).toInt(); var y = floor(y0).toInt(); var k = 0
        while (isSolid(x, y, z) && k < 8) { y++; k++ }
        while (y > 1 && !isSolid(x, y - 1, z)) y--
        return y
    }
    fun mark(k: String) { if (!marks.containsKey(k)) marks[k] = Math.round(simT * 100) / 100.0 }
    fun tq(name: String, n: Int) { if (FAST) return; toasts.add("+$n $name" to simT) }

    // ---------- bot ----------
    fun mkBot() { bot.ent = Models.bot(); addRoot(bot.ent.root); bot.ent.shadow?.let { addRoot(it) } }
    fun botReset(x: Double, z: Double) {
        val b = bot.b; b.x = x; b.z = z; b.y = groundY(x, z) + .02; b.vx = 0.0; b.vy = 0.0; b.vz = 0.0
        bot.yaw = Math.PI * .5; bot.pitch = 0.0; bot.goal = null; bot.look = null; bot.held = "axe"; bot.tier = 0; bot.work = false; bot.aim = false
        bot.hp = 20.0; bot.healT = 0.0; bot.hurtT = 0.0; bot.spin = false; bot.speed = 0.0; bot.kbT = 0.0; bot.flying = false; bot.elytra = false
        bot.fp = 0.0; bot.lev = 0.0; bot.witherT = 0.0; bot.boost = 0.0; bot.roll = 0.0; bot.swim = false
    }
    fun botTeleport(x: Double, z: Double, y: Double? = null) {
        val b = bot.b; b.x = x; b.z = z; b.y = y ?: (groundY(x, z) + .02); b.vx = 0.0; b.vy = 0.0; b.vz = 0.0
        if (!FAST) fx.burst(x, b.y + 1, z, doubleArrayOf(.6, .7, 1.0), 26, 2.5, .12, .7, -2.0)
    }
    fun botFace(x: Double, y: Double, z: Double) { bot.look = P3(x, y, z) }
    fun botEye() = P3(bot.b.x, bot.b.y + 1.62, bot.b.z)
    open fun botFlyPose(dt: Double) {
        val b = bot.b; val e = bot.ent; val lean = Math.PI / 2 - bot.fp; val sy = JM.sin(bot.yaw); val cy = JM.cos(bot.yaw); val sl = JM.sin(lean); val cl = JM.cos(lean)
        e.root.pos.set(b.x - sl * sy, b.y - cl, b.z - sl * cy)
        e.root.rot.set(lean, bot.yaw, bot.roll); e.root.rotOrder = "YXZ"
        e.legL.rot.x = .08; e.legR.rot.x = .08; e.armL.rot.x = .2; e.armR.rot.x = .2
        e.head.rot.x = -lean * .85
        Models.setHeld(e, null, 0)
        var i = 0
        for ((pv, sd) in e.wings) { pv.visible = true; pv.rot.z = sd * (.05 + JM.sin(simClock * (if (bot.boost > 0) 20 else 6) + i) * .04); i++ }
        e.shadow?.visible = false
        val tc = if (bot.hurtT > 0) .45 else 0.0; if (tc > 0 || bot.tinted) Models.tint(e, tc); bot.tinted = tc > 0; if (bot.hurtT > 0) bot.hurtT -= dt
    }
    open fun botSwimPose(dt: Double) {}
    var totemFx = 0.0
    open val hideBodyFps = false
    open fun startHeal() {
        bot.healT = 3.5; bot.witherT = 0.0
        val tot = (inv["totem"] ?: 0) > 0; if (tot) inv["totem"] = inv["totem"]!! - 1
        totemFx = 1.6
        if (!FAST) { val b = bot.b; fx.burst(b.x, b.y + 1.2, b.z, doubleArrayOf(1.0, .85, .2), 36, 3.0, .18, 1.0, -1.0); fx.sparkBurst(b.x, b.y + 1.3, b.z, doubleArrayOf(1.0, .95, .5), 50, 5.0, .3, .9)
            sfx("diamond"); toasts.add((if (tot) "不死のトーテムが発動！" else "回復のポーションを飲んだ") to simT) }
    }
    fun healTrigger() = startHeal()

    fun botStep(dt: Double) {
        val b = bot.b; val g = bot.goal; var moving = false
        if (bot.flying) { botFlyPose(dt); return }
        if (bot.swim) { botSwimPose(dt); return }
        val e = bot.ent
        e.shadow?.let { if (!it.visible) it.visible = true }
        if (e.root.rot.x != 0.0 || e.root.rot.z != 0.0) { e.root.rot.set(0.0, bot.yaw, 0.0); e.root.rotOrder = "YXZ" }
        for ((pv, sd) in e.wings) { pv.visible = bot.elytra; pv.rot.z = sd * -1.35 }
        if (bot.kbT > 0) bot.kbT -= dt
        if (g != null && bot.kbT <= 0) {
            val dx = g.x - b.x; val dz = g.z - b.z; val d = JM.hypot(dx, dz)
            if (d > (if (g.tol != 0.0) g.tol else .25)) {
                val sp = g.speed * (if (b.inWater) .6 else 1.0)
                b.vx = dx / d * sp; b.vz = dz / d * sp; moving = true; bot.speed = sp
                if (bot.look == null) bot.yaw += clamp(JM.angDiff(bot.yaw, JM.atan2(dx, dz)), -14 * dt, 14 * dt)
                if ((b.hitX || b.hitZ) && b.onGround) b.vy = 8.4
            } else { b.vx = 0.0; b.vz = 0.0 }
        } else if (bot.kbT <= 0) { b.vx *= .6; b.vz *= .6 }
        val lk = bot.look
        if (lk != null) {
            val lx = lk.x - b.x; val lz = lk.z - b.z; val ld = JM.hypot(lx, lz)
            if (ld > .01) bot.yaw += clamp(JM.angDiff(bot.yaw, JM.atan2(lx, lz)), -16 * dt, 16 * dt)
            bot.pitch = lerp(bot.pitch, JM.atan2(-(lk.y - (b.y + 1.6)), max(ld, .3)), min(1.0, dt * 10))
        } else bot.pitch = lerp(bot.pitch, 0.0, min(1.0, dt * 6))
        if (bot.spin && g == null) bot.yaw += dt * .35
        if (bot.lev > 0) { bot.lev -= dt; b.vy = lerp(b.vy, 3.4, min(1.0, dt * 5)) } else { b.vy -= 26 * dt; if (b.vy < -40) b.vy = -40.0 }
        if (b.inWater) b.vy = lerp(b.vy, 2.2, min(1.0, dt * 6))
        b.move(world, dt)
        if (b.y < -5) { b.y = groundY(b.x, b.z) + .5; b.vy = 0.0 }
        if (bot.hurtT > 0) bot.hurtT -= dt
        if (bot.healT > 0) { bot.healT -= dt; bot.witherT = 0.0; bot.hp = min(20.0, bot.hp + dt * 5) }
        else if (bot.witherT > 0) { bot.witherT -= dt; bot.hp = max(.2, bot.hp - dt * 1.6); if (bot.hp <= 2.2) healTrigger() }
        else bot.hp = min(20.0, bot.hp + dt * .25)
        val mode = if (bot.work) "work" else if (bot.swing > 0) "swing" else if (bot.aim) "aim" else "idle"
        if (bot.swing > 0) bot.swing -= dt
        Models.setHeld(e, bot.held, bot.tier)
        Models.animHumanoid(e, dt, moving && b.onGround, bot.speed, mode, simClock)
        e.root.pos.set(b.x, b.y, b.z); e.root.rot.y = if (FAST) bot.yaw else Models.turn(e, bot.yaw, dt)
        if (bot.hurtT > 0) { e.root.rotOrder = "YXZ"; e.root.rot.x = -min(bot.hurtT, .3) * .5 } else e.root.rot.x = 0.0
        e.head.rot.x = clamp(bot.pitch, -.8, .8)
        if (bot.hurtT > 0) Models.tint(e, .45) else if (bot.tinted) Models.tint(e, 0.0)
        bot.tinted = bot.hurtT > 0
        if (!FAST) e.shadow?.let { Models.placeShadow(it, world, b.x, b.y, b.z) }
    }

    // ---------- mobs ----------
    fun spawnZombie(x: Double, z: Double, boss: Boolean, kind: String = ""): Zombie {
        val m = Zombie(this, x, z, boss, kind); mobs.add(m)
        if (!FAST) fx.burst(x, groundY(x, z) + 1, z, doubleArrayOf(.4, .9, .4), if (boss) 60 else 16, if (boss) 5.0 else 2.2, .14, .8, -2.0)
        return m
    }
    fun damageMob(m: Mob, dmg: Double, fx0: Double, fz0: Double) {
        if (!m.alive()) return
        m.hp -= dmg; m.hurtT = .25
        val dx = m.b.x - fx0; val dz = m.b.z - fz0; val d = JM.hypot(dx, dz).let { if (it == 0.0) 1.0 else it }; val k = if (m.boss) 1.6 else 5.5
        m.b.vx = dx / d * k; m.b.vz = dz / d * k; if (!m.boss) m.b.vy = 4.0; m.kbT = .28
        if (!FAST) { fx.burst(m.b.x, m.b.y + (if (m.boss) 3 else 1.2).toDouble(), m.b.z, doubleArrayOf(.9, .2, .2), 8, 2.2, .1, .5, -9.0); sfx(if (m.boss) "bosshit" else "hit") }
        if (m.hp <= 0) killMob(m, true)
    }
    fun killMob(m: Mob, credit: Boolean) {
        if (m.dead != 0.0) return; m.dead = .0001; m.hp = 0.0
        if (credit) stats["kills"] = (stats["kills"] ?: 0) + 1
        m.onDie?.invoke(m)
        if (!FAST) {
            val yy = m.b.y + (if (m.boss) 3 else 1)
            fx.burst(m.b.x, yy, m.b.z, doubleArrayOf(.5, .9, .4), if (m.boss) 120 else 30, if (m.boss) 6.0 else 3.0, .16, 1.0, -4.0)
            fx.burst(m.b.x, yy, m.b.z, doubleArrayOf(.9, .9, .9), if (m.boss) 60 else 14, 2.0, .2, .9, 1.0)
            sfx(if (m.boss) "bossdie" else "zdie")
        }
    }
    open fun enderTop(): Int = 39

    fun mobStep(m: Mob, dt: Double) {
        val b = m.b; val t = bot.b
        if (m.dead != 0.0) { m.dead += dt; val k = min(1.0, m.dead * 3.2); m.ent.root.rot.z = 1.57 * k * k * (3 - 2 * k); if (m.dead > .7) m.ent.root.pos.y -= dt * .9; return }
        if (m.kbT > 0) m.kbT -= dt
        if (m.hurtT > 0) m.hurtT -= dt
        val R = rngS
        if (m.passive) {
            var mv = false
            val tg = m.tg
            if (tg == null) { m.wt -= dt; if (m.wt <= 0) { val aa = R.next() * 6.283; val rr = 1 + R.next() * 2; m.tg = P3(m.home.x + JM.cos(aa) * rr, 0.0, m.home.z + JM.sin(aa) * rr) }; b.vx = 0.0; b.vz = 0.0 }
            else {
                val qx = tg.x - b.x; val qz = tg.z - b.z; val qd = JM.hypot(qx, qz)
                if (qd < .35) { m.tg = null; m.wt = 1.5 + R.next() * 3 }
                else { b.vx = qx / qd * .9; b.vz = qz / qd * .9; mv = true; m.yaw += clamp(JM.angDiff(m.yaw, JM.atan2(qx, qz)), -5 * dt, 5 * dt); if ((b.hitX || b.hitZ) && b.onGround) b.vy = 7.5 }
            }
            if (m.kind == "ender") {
                m.tpT = (m.tpT ?: (3 + R.next() * 6)) - dt
                if (m.tpT!! <= 0) {
                    m.tpT = 5 + R.next() * 7; val ta = R.next() * 6.283; val tr = 5 + R.next() * 9; val nx = m.home.x + JM.cos(ta) * tr; val nz = m.home.z + JM.sin(ta) * tr
                    val top = enderTop()
                    if (isSolid(floor(nx).toInt(), top, floor(nz).toInt()) && !isSolid(floor(nx).toInt(), top + 1, floor(nz).toInt())) {
                        if (!FAST) fx.burst(b.x, b.y + 1.5, b.z, doubleArrayOf(.7, .25, 1.0), 24, 2.6, .14, .6, -2.0)
                        b.x = nx; b.z = nz; b.y = groundY(nx, nz) + .05; m.tg = null; m.home = P3(nx, 0.0, nz)
                        if (!FAST) { fx.burst(b.x, b.y + 1.5, b.z, doubleArrayOf(.7, .25, 1.0), 24, 2.6, .14, .6, -2.0); sfx("tp") }
                    }
                }
            }
            if (m.face) m.yaw += clamp(JM.angDiff(m.yaw, JM.atan2(t.x - b.x, t.z - b.z)), -6 * dt, 6 * dt)
            b.vy -= 26 * dt; if (b.vy < -40) b.vy = -40.0; b.move(world, dt)
            Models.animHumanoid(m.ent, dt, mv && b.onGround, 1.2, if (m.arms) "work" else "idle", simClock)
            m.ent.root.pos.set(b.x, b.y, b.z); m.ent.root.rot.y = if (FAST) m.yaw else Models.turn(m.ent, m.yaw, dt)
            val hv2 = if (m.hurtT > 0) .55 else 0.0; if (hv2 != 0.0 || m.tinted) Models.tint(m.ent, hv2); m.tinted = hv2 > 0
            if (!FAST) m.ent.shadow?.let { Models.placeShadow(it, world, b.x, b.y, b.z) }
            return
        }
        if (m.fire > 0) { m.fire -= dt; m.hp -= dt * 5; if (!FAST && Math.random() < .5) fx.burst(b.x, b.y + 1.4, b.z, doubleArrayOf(1.0, .6, .2), 2, .8, .14, .5, 3.0); if (m.hp <= 0) killMob(m, false) }
        val dx = t.x - b.x; val dz = t.z - b.z; val d = JM.hypot(dx, dz); var moving = false
        if (m.kbT <= 0) {
            val reach = if (m.boss) 3.2 else 1.15
            if (d > reach) { b.vx = dx / d * m.speed; b.vz = dz / d * m.speed; moving = true; if ((b.hitX || b.hitZ) && b.onGround) b.vy = if (m.boss) 10.0 else 8.2 }
            else { b.vx = 0.0; b.vz = 0.0; m.cd -= dt; if (m.cd <= 0 && abs(b.y - t.y) < 2.4) { m.cd = 1.1; hurtBot(if (m.boss) 5.0 else 2.0, b.x, b.z) } }
            m.yaw += clamp(JM.angDiff(m.yaw, JM.atan2(dx, dz)), -8 * dt, 8 * dt)
        } else { b.vx *= .92; b.vz *= .92 }
        b.vy -= 26 * dt; if (b.vy < -40) b.vy = -40.0
        if (b.inWater) b.vy = lerp(b.vy, 1.8, min(1.0, dt * 5))
        b.move(world, dt)
        if (b.y < -5) { b.y = groundY(b.x, b.z) + .5; b.vy = 0.0 }
        Models.animHumanoid(m.ent, dt, moving && b.onGround, m.speed * 1.2, "zombie", simClock)
        m.ent.root.pos.set(b.x, b.y, b.z); m.ent.root.rot.y = if (FAST) m.yaw else Models.turn(m.ent, m.yaw, dt)
        val hv = if (m.hurtT > 0) .55 else if (m.fire > 0) .35 else 0.0; if (hv != 0.0 || m.tinted) Models.tint(m.ent, hv); m.tinted = hv > 0
        if (!FAST) m.ent.shadow?.let { Models.placeShadow(it, world, b.x, b.y, b.z) }
        if (!FAST && m.dead == 0.0 && R.next() < dt * .12) sfx("groan")
    }
    open fun hurtBot(dmg0: Double, fx0: Double, fz0: Double) {
        if (bot.healT > 0) return
        var dmg = dmg0; val floor_ = .2
        if (bot.hp - dmg < floor_) dmg = max(0.0, bot.hp - floor_)
        bot.hp -= dmg; bot.hurtT = .3; if (bot.hp <= 2.2) healTrigger()
        val b = bot.b; val dx = b.x - fx0; val dz = b.z - fz0; val d = JM.hypot(dx, dz).let { if (it == 0.0) 1.0 else it }
        b.vx = dx / d * 3.5; b.vz = dz / d * 3.5; b.vy = 3.0; bot.kbT = .15
        hurtFlash = 1.0; sfx("hurt")
    }
    fun nearestMob(x: Double, z: Double, maxD: Double): Mob? {
        var best: Mob? = null; var bd = maxD * maxD
        for (m in mobs) { if (!m.alive()) continue; val d = (m.b.x - x) * (m.b.x - x) + (m.b.z - z) * (m.b.z - z); if (d < bd) { bd = d; best = m } }
        return best
    }
    fun aliveMobs() = mobs.count { it.alive() }
    fun mobsCleanup() {
        for (i in mobs.indices.reversed()) { val m = mobs[i]; if (m.dead > (m.keepT ?: 1.1)) { if (!FAST && !m.boss) fx.burst(m.b.x, m.b.y + .6, m.b.z, doubleArrayOf(.85, .85, .85), 14, 1.6, .16, .7, 1.5); removeEnt(m.ent); mobs.removeAt(i) } }
    }

    fun pigStep(p: Pig, dt: Double) {
        val b = p.b; var moving = false; val R = rngS
        if (p.dead != 0.0) { p.dead += dt; val s = max(.01, 1 - p.dead * 2); p.ent.root.scale.set(s, s, s); return }
        if (p.tx == null) {
            p.wait -= dt
            if (p.wait <= 0) { val a = R.next() * 6.283; val r = 2 + R.next() * 5; var tx = b.x + JM.cos(a) * r; var tz = b.z + JM.sin(a) * r
                p.box?.let { tx = clamp(tx, it[0], it[1]); tz = clamp(tz, it[2], it[3]) }; p.tx = tx; p.tz = tz }
        } else {
            val dx = p.tx!! - b.x; val dz = p.tz - b.z; val d = JM.hypot(dx, dz)
            if (d < .4) { p.tx = null; p.wait = 2 + R.next() * 4; b.vx = 0.0; b.vz = 0.0 }
            else { b.vx = dx / d * 1; b.vz = dz / d * 1; moving = true; p.yaw += clamp(JM.angDiff(p.yaw, JM.atan2(dx, dz)), -5 * dt, 5 * dt); if ((b.hitX || b.hitZ) && b.onGround) b.vy = 7.5 }
        }
        b.vy -= 26 * dt; if (b.inWater) b.vy = lerp(b.vy, 1.5, .1)
        b.move(world, dt)
        if (b.y < -5) { b.y = groundY(b.x, b.z) + .5; b.vy = 0.0 }
        if (moving) p.phase += dt * 8
        p.ent.amp += ((if (moving) .6 else 0.0) - p.ent.amp) * (1 - JM.exp(-dt * 10)); val sw = JM.sin(p.phase) * p.ent.amp
        p.ent.legs[0].rot.x = sw; p.ent.legs[3].rot.x = sw; p.ent.legs[1].rot.x = -sw; p.ent.legs[2].rot.x = -sw
        p.ent.root.pos.set(b.x, b.y, b.z); p.ent.root.rot.y = if (FAST) p.yaw else Models.turn(p.ent, p.yaw, dt)
        if (!FAST) p.ent.shadow?.let { Models.placeShadow(it, world, b.x, b.y, b.z) }
    }

    // ---------- arrows ----------
    fun fireArrow(target: Mob, dmg: Double) {
        val s = botEye(); s.y -= .2
        val tx = target.b.x; val ty = target.b.y + (target.aimY ?: (if (target.boss) 2.6 else 1.1)); val tz = target.b.z
        val dist = JM.hypot(tx - s.x, ty - s.y, tz - s.z); val flight = dist / 46
        val m = Obj()
        m.add(box(.05, .05, .9, Mat(true, hexColor(0x8a6a3a)))); m.add(box(.12, .12, .14, Mat(true, hexColor(0xdddddd)), 0.0, 0.0, .5)); m.add(box(.16, .02, .2, Mat(true, hexColor(0xffffff)), 0.0, 0.0, -.4))
        addRoot(m)
        val a = Arrow(m, s.x, s.y, s.z, tx, ty, tz, simT, max(.08, flight), target, ty - target.b.y)
        m.pos.set(s.x, s.y, s.z); m.lookAt(tx, ty, tz)
        arrows.add(a); pending.add(Pending(simT + a.dur, target, dmg, s.x, s.z))
        sfx("arrow")
    }
    fun arrowStep() {
        for (i in arrows.indices.reversed()) {
            val a = arrows[i]; val k = (simT - a.t0) / a.dur
            if (k >= 1) { roots.remove(a.m); arrows.removeAt(i); continue }
            if (a.target.fly) { a.tx = a.target.b.x; a.ty = a.target.b.y + a.aim; a.tz = a.target.b.z }
            val px = lerp(a.sx, a.tx, k); val py = lerp(a.sy, a.ty, k); val pz = lerp(a.sz, a.tz, k)
            a.m.pos.set(px, py, pz)
            if (a.target.fly) a.m.lookAt(a.tx, a.ty, a.tz)
        }
        for (j in pending.indices.reversed()) {
            val p = pending[j]
            if (simT >= p.t) { pending.removeAt(j); if (p.target.alive()) damageMob(p.target, p.dmg, p.fx, p.fz) }
        }
    }

    // ---------- path finding ----------
    fun navStand(x0: Double, z0: Double, y0: Double): Int? {
        val x = floor(x0).toInt(); val z = floor(z0).toInt()
        for (dy in 1 downTo -3) { val y = floor(y0).toInt() + dy; if (y < 1) continue
            if (isSolid(x, y - 1, z) && !isSolid(x, y, z) && !isSolid(x, y + 1, z)) return y }
        return null
    }
    fun navClear(ax: Double, az: Double, bx: Double, bz: Double, y: Double): Boolean {
        val d = JM.hypot(bx - ax, bz - az); val n = ceil(d * 3).toInt(); var cy = y
        for (i in 1..n) {
            val k = i.toDouble() / n; val x = ax + (bx - ax) * k; val z = az + (bz - az) * k
            val ny = navStand(x, z, cy) ?: return false
            var ox = -.28
            while (ox <= .28) { var oz = -.28
                while (oz <= .28) { if (isSolid(floor(x + ox).toInt(), ny, floor(z + oz).toInt()) || isSolid(floor(x + ox).toInt(), ny + 1, floor(z + oz).toInt())) return false; oz += .56 }
                ox += .56 }
            cy = ny.toDouble()
        }
        return true
    }
    fun navPath(sx: Double, sz: Double, sy: Double, tx: Double, tz: Double): List<DoubleArray>? {
        val x0 = floor(sx).toInt(); val z0 = floor(sz).toInt(); val x1 = floor(tx).toInt(); val z1 = floor(tz).toInt()
        val y0 = navStand(sx, sz, sy) ?: return null
        val R = max(24, abs(x1 - x0) + abs(z1 - z0) + 16)
        val open = ArrayList<DoubleArray>(); val came = HashMap<Long, Long>(); val g = HashMap<Long, Double>(); val Y = HashMap<Long, Int>(); var seen = 0
        fun key(x: Int, z: Int) = (x.toLong() shl 32) xor (z.toLong() and 0xffffffffL)
        fun h(x: Int, z: Int) = JM.hypot((x - x1).toDouble(), (z - z1).toDouble())
        val k0 = key(x0, z0); g[k0] = 0.0; Y[k0] = y0; open.add(doubleArrayOf(h(x0, z0), x0.toDouble(), z0.toDouble()))
        val Dd = arrayOf(doubleArrayOf(1.0, 0.0, 1.0), doubleArrayOf(-1.0, 0.0, 1.0), doubleArrayOf(0.0, 1.0, 1.0), doubleArrayOf(0.0, -1.0, 1.0),
            doubleArrayOf(1.0, 1.0, 1.414), doubleArrayOf(1.0, -1.0, 1.414), doubleArrayOf(-1.0, 1.0, 1.414), doubleArrayOf(-1.0, -1.0, 1.414))
        while (open.isNotEmpty() && seen < 9000) {
            var bi = 0; for (i in 1 until open.size) if (open[i][0] < open[bi][0]) bi = i
            val c = open.removeAt(bi); val cx = c[1].toInt(); val cz = c[2].toInt(); val ck = key(cx, cz); seen++
            if (cx == x1 && cz == z1) {
                val p = ArrayList<DoubleArray>(); var k: Long? = ck
                while (k != null) { val kx = (k shr 32).toInt(); val kz = k.toInt(); p.add(0, doubleArrayOf(kx + .5, kz + .5, Y[k]!!.toDouble())); k = came[k] }
                return p
            }
            for (j in 0 until 8) {
                val dX = Dd[j][0].toInt(); val dZ = Dd[j][1].toInt(); val nx = cx + dX; val nz = cz + dZ
                if (abs(nx - x0) > R || abs(nz - z0) > R) continue
                val yc = Y[ck]!!.toDouble()
                val ny = navStand(nx + .5, nz + .5, yc) ?: continue
                if (Dd[j][2] > 1 && (navStand(cx + dX + .5, cz + .5, yc) == null || navStand(cx + .5, cz + dZ + .5, yc) == null)) continue
                val nk = key(nx, nz); val ng = g[ck]!! + Dd[j][2] + (if (ny > Y[ck]!!) .4 else 0.0)
                if (g[nk] == null || ng < g[nk]!!) { g[nk] = ng; Y[nk] = ny; came[nk] = ck; open.add(doubleArrayOf(ng + h(nx, nz), nx.toDouble(), nz.toDouble())) }
            }
        }
        return null
    }
    fun navSmooth(p: List<DoubleArray>, sx: Double, sz: Double, sy: Double): MutableList<DoubleArray> {
        val out = ArrayList<DoubleArray>(); var cur = doubleArrayOf(sx, sz, sy); var i = 0
        while (i < p.size - 1) { var j = p.size - 1; while (j > i + 1 && !navClear(cur[0], cur[1], p[j][0], p[j][1], cur[2])) j--
            out.add(p[j]); cur = p[j]; i = j }
        if (out.isEmpty()) out.add(p.last())
        return out
    }

    class WalkOpt(val speed: Double? = null, val tol: Double? = null, val timeout: Double? = null, val y: Double? = null)

    // ---------- generator helpers ----------
    suspend fun Script.tick() = yield(Unit)
    suspend fun Script.until(T: Double) { while (simT < T) yield(Unit) }
    suspend fun Script.wait(s: Double) { var t = 0.0; while (t < s) { t += DT; yield(Unit) } }
    suspend fun Script.walkTo(x: Double, z: Double, o: WalkOpt = WalkOpt()) {
        val sp = o.speed ?: 4.4; val tol = o.tol ?: .6; val to = o.timeout ?: 22.0; var t = 0.0; val b = bot.b
        var route: MutableList<DoubleArray>? = null
        if (!bot.flying && !bot.swim && o.y == null && JM.hypot(b.x - x, b.z - z) > 1.5 && !navClear(b.x, b.z, x, z, b.y)) {
            val p = navPath(b.x, b.z, b.y, x, z); if (p != null && p.size > 1) route = navSmooth(p, b.x, b.z, b.y)
        }
        if (route != null) {
            route[route.size - 1] = doubleArrayOf(x, z, route.last()[2])
            var ok = true
            for (r in route.indices) {
                val w = route[r]; val last = r == route.size - 1; val tl = if (last) tol else .45
                bot.goal = Goal(w[0], w[1], sp, tl * .5)
                var t0 = 0.0
                while (JM.hypot(b.x - w[0], b.z - w[1]) > tl) { t += DT; t0 += DT; if (t > to || t0 > 8) { ok = false; break }; yield(Unit) }
                if (!ok) break
            }
            bot.goal = null
            if (ok || JM.hypot(b.x - x, b.z - z) <= tol) return
        }
        bot.goal = Goal(x, z, sp, tol * .5)
        while (JM.hypot(b.x - x, b.z - z) > tol) { t += DT; if (t > to) { botTeleport(x, z, o.y); break }; yield(Unit) }
        bot.goal = null
    }
    suspend fun Script.mineB(x: Int, y: Int, z: Int, dur: Double?) {
        val id = getB(x, y, z); if (id == 0 || (p1Rules.not() && id == B.LAVA)) return
        botFace(x + .5, y + .5, z + .5); bot.work = true; bot.held = if (p1Rules && id == B.LOG) "axe" else "pickaxe"
        var t = 0.0; var tick = 0.0; val d = dur ?: .6
        while (t < d) { t += DT; tick += DT; if (tick > .22) { tick = 0.0; if (!FAST) { sfx("tick"); fx.blockBurst(x, y, z, id, 3) } }; yield(Unit) }
        breakB(x, y, z); bot.work = false
    }
    class WanderOpt(val speed: Double? = null, val timeout: Double? = null, val cave: Boolean = false, val y: Double? = null)
    /** Part 1 has its own versions of a few helpers (mineB picks the axe for logs, wander walks at 2.8). */
    open val p1Rules = false
    open fun caveY(): Double = 0.0
    suspend fun Script.wander(T: Double, cx: Double, cz: Double, r: Double, o: WanderOpt = WanderOpt()) {
        while (simT < T - 2) {
            val a = rngS.next() * 6.283; val rr = r * (.3 + .7 * rngS.next()); val x = cx + JM.cos(a) * rr; val z = cz + JM.sin(a) * rr
            val y = if (o.cave) standY(x, caveY() + 3, z) + .02 /* argument order as in the JS */ else o.y
            walkTo(x, z, WalkOpt(speed = o.speed ?: (if (p1Rules) 2.8 else 2.6), tol = .7, timeout = o.timeout ?: 6.0, y = y))
            bot.spin = true; wait(.8 + rngS.next() * 1.4); bot.spin = false
        }
        until(T)
    }

    abstract fun breakB(x: Int, y: Int, z: Int): Int
    abstract fun placeB(x: Int, y: Int, z: Int, id: Int)
    abstract suspend fun Script.mainScript()

    // ---------- camera ----------
    val camP = Vec3(); val camL = Vec3()
    val cam = CamState(Vec3(40.0, 60.0, 40.0), Vec3(46.0, 27.0, 50.0), 62.0); var camFps = false
    val renderPos = Vec3(); var camKey = ""
    private var cgK = 1.0; private var cgAlt: DoubleArray? = null
    abstract fun planCam(t: Double): Plan
    /** Music mood at time t (the page's moodAt). */
    open fun moodAt(t: Double): String = "calm"
    /** Boss bar: name and remaining fraction, or null when hidden. */
    open fun bossBar(t: Double): Pair<String, Double>? = null
    /** Hotbar as the page's updateUI draws it: slot labels, tiers, counts and the selected slot. */
    class Hotbar(val labels: Array<String>, val tiers: IntArray, val counts: IntArray, val sel: Int)
    open fun hotbar(t: Double): Hotbar {
        val sel = when (val h = bot.held) { "axe" -> 0; "pickaxe" -> 1; "sword" -> 2; "bow" -> 3; "torch" -> 7; is String -> -1; else -> 3 }
        return Hotbar(arrayOf("斧", "ツルハシ", "剣", "弓", "木材", "丸石", "ガラス", "ランプ", "ダイヤ"),
            IntArray(9) { s -> if (s <= 1) bot.tier else if (s == 2) 2 else 0 },
            intArrayOf(0, 0, 0, 0, inv["planks"] ?: 0, inv["cobble"] ?: 0, inv["glass"] ?: 0, inv["lamp"] ?: 0, inv["diamond"] ?: 0), sel)
    }

    fun followPlan(dist: Double, h: Double, side: Double, look: Double, fov: Double?, key: String): Plan {
        val b = bot.b; val fx0 = JM.sin(bot.yaw); val fz0 = JM.cos(bot.yaw)
        camP.set(b.x - fx0 * dist + fz0 * side, b.y + h, b.z - fz0 * dist - fx0 * side)
        camL.set(b.x + fx0 * look, b.y + 1.3, b.z + fz0 * look)
        return Plan("follow:$key", fov ?: 66.0, clip = true)
    }
    fun fpsPlan(fov: Double?, key: String): Plan {
        val b = bot.b; val cy = JM.cos(bot.pitch)
        camP.set(b.x, b.y + 1.62, b.z)
        camL.set(b.x + JM.sin(bot.yaw) * cy * 4, b.y + 1.62 - JM.sin(bot.pitch) * 4, b.z + JM.cos(bot.yaw) * cy * 4)
        return Plan("fps:$key", fov ?: 78.0, fps = true)
    }
    fun orbitPlan(cx: Double, cy: Double, cz: Double, r: Double, h: Double, a0: Double, w: Double, t0: Double, t: Double, ly: Double, fov: Double?, clip: Boolean = false): Plan {
        val a = a0 + w * (t - t0)
        camP.set(cx + JM.cos(a) * r, cy + h, cz + JM.sin(a) * r); camL.set(cx, cy + ly, cz)
        return Plan("orbit:${jsNum(t0)}", fov ?: 62.0, clip = clip)
    }
    fun battlePlan(tx: Double, ty: Double, tz: Double, key: String, dist: Double, h: Double, side: Double): Plan {
        val b = bot.b; val dx = tx - b.x; val dz = tz - b.z; val d = JM.hypot(dx, dz).let { if (it == 0.0) 1.0 else it }; val ux = dx / d; val uz = dz / d
        camP.set(b.x - ux * dist - uz * side, b.y + h, b.z - uz * dist + ux * side)
        camL.set(lerp(b.x, tx, .55), lerp(b.y + 1.2, ty, .6), lerp(b.z, tz, .55))
        return Plan("battle:$key", 64.0, clip = true)
    }
    fun battlePlan(tg: Mob, key: String, dist: Double, h: Double, side: Double) = battlePlan(tg.b.x, tg.b.y, tg.b.z, key, dist, h, side)
    fun flyPlan(k: Double, ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double, lx: Double, ly: Double, lz: Double, fov: Double?, key: String): Plan {
        camP.set(lerp(ax, bx, k), lerp(ay, by, k), lerp(az, bz, k)); camL.set(lx, ly, lz); return Plan("fly:$key", fov ?: 60.0)
    }
    open fun camSolid(x: Int, y: Int, z: Int): Boolean { val id = getB(x, y, z); return B.SOLID[id] == 1 && id != B.LEAVES }
    fun clipCam(fx0: Double, fy0: Double, fz0: Double) {
        val dx = camP.x - fx0; val dy = camP.y - fy0; val dz = camP.z - fz0; val n = 14
        for (i in 1..n) { val k = i.toDouble() / n
            if (camSolid(floor(fx0 + dx * k).toInt(), floor(fy0 + dy * k).toInt(), floor(fz0 + dz * k).toInt())) {
                val kk = max(0.0, (i - 1.6) / n); camP.set(fx0 + dx * kk, fy0 + dy * kk, fz0 + dz * kk); return } }
    }
    fun camRescue(pl: Plan) {
        val hx = bot.b.x; val hy = bot.b.y + (if (bot.swim) .35 else 1.7); val hz = bot.b.z
        if (JM.hypot(camP.x - hx, camP.y - hy, camP.z - hz) >= 2.2) return
        fun clear(x: Double, y: Double, z: Double): Boolean { val dx = x - hx; val dy = y - hy; val dz = z - hz
            for (i in 1..12) { val k = i / 12.0; if (camSolid(floor(hx + dx * k).toInt(), floor(hy + dy * k).toInt(), floor(hz + dz * k).toInt())) return false }; return true }
        val want = JM.atan2(camP.x - hx, camP.z - hz); var best: DoubleArray? = null; var bs = 1e9
        var d = 4.0
        while (d >= 2.6 && best == null) {
            for (a in 0 until 16) for (hh in 0 until 3) {
                val ang = want + a * Math.PI / 8; val y = hy + doubleArrayOf(.6, 1.4, -.2)[hh]; val x = hx + JM.sin(ang) * d; val z = hz + JM.cos(ang) * d
                if (!clear(x, y, z)) continue; val sc = abs(JM.angDiff(want, ang)) + hh * .2; if (sc < bs) { bs = sc; best = doubleArrayOf(x, y, z) } }
            d -= .7
        }
        if (best != null) { camP.set(best[0], best[1], best[2]); camL.set(hx, hy - .3, hz) }
        else { camP.set(hx, hy - .08, hz); camL.set(hx + JM.sin(bot.yaw) * 4, hy - .2, hz + JM.cos(bot.yaw) * 4); pl.fps = true }
    }
    fun updateCamera(dt: Double, t: Double, instant: Boolean) {
        val pl = planCam(t)
        if (pl.clip) { clipCam(bot.b.x, bot.b.y + (if (bot.swim) .35 else 1.7), bot.b.z); camRescue(pl) }
        val cut = instant || pl.m != camKey; camKey = pl.m
        if (cut) { cam.pos.copy(camP); cam.look.copy(camL); cam.fov = pl.fov }
        else {
            val ks = if (pl.fps) 1.0 else 1 - JM.exp(-7 * dt); val kl = if (pl.fps) 1.0 else 1 - JM.exp(-9 * dt)
            cam.pos.lerp(camP, ks); cam.look.lerp(camL, kl); cam.fov = lerp(cam.fov, pl.fov, 1 - JM.exp(-3 * dt))
        }
        camFps = pl.fps
        val qk = shake(); val sh = hurtFlash * .12 + qk
        renderPos.copy(cam.pos)
        if (sh > 0.001 && !steadyCam) { renderPos.x += (Math.random() - .5) * sh; renderPos.y += (Math.random() - .5) * sh; if (qk > 0) renderPos.z += (Math.random() - .5) * sh * .5 }
        camGuard(dt)
        bot.ent.head.visible = !camFps; if (hideBodyFps) bot.ent.root.visible = !camFps
    }
    private fun cgRay(fx0: Double, fy0: Double, fz0: Double, px: Double, py: Double, pz: Double): Double {
        val dx = px - fx0; val dy = py - fy0; val dz = pz - fz0; val len = sqrt(dx * dx + dy * dy + dz * dz); if (len < .2) return 1.0
        val n = max(8, ceil(len * 5).toInt())
        for (i in 1..n) { val k = i.toDouble() / n; if (camSolid(floor(fx0 + dx * k).toInt(), floor(fy0 + dy * k).toInt(), floor(fz0 + dz * k).toInt())) return max(0.0, (i - 1.5) / n) }
        val O = arrayOf(doubleArrayOf(.25, 0.0, 0.0), doubleArrayOf(-.25, 0.0, 0.0), doubleArrayOf(0.0, .25, 0.0), doubleArrayOf(0.0, -.25, 0.0), doubleArrayOf(0.0, 0.0, .25), doubleArrayOf(0.0, 0.0, -.25))
        for (o in O) if (camSolid(floor(px + o[0]).toInt(), floor(py + o[1]).toInt(), floor(pz + o[2]).toInt())) return max(0.0, 1 - .3 / len)
        return 1.0
    }
    fun camGuard(dt: Double) {
        if (camFps) { cgK = 1.0; cgAlt = null; return }
        val fx0: Double; val fy0: Double; val fz0: Double; val hh = if (bot.swim) .35 else 1.6
        if (bot.hidden || camSolid(floor(bot.b.x).toInt(), floor(bot.b.y + hh).toInt(), floor(bot.b.z).toInt())) {
            fx0 = cam.look.x; fy0 = cam.look.y; fz0 = cam.look.z; if (camSolid(floor(fx0).toInt(), floor(fy0).toInt(), floor(fz0).toInt())) return
        } else { fx0 = bot.b.x; fy0 = bot.b.y + hh; fz0 = bot.b.z }
        val px = renderPos.x; val py = renderPos.y; val pz = renderPos.z
        val dx = px - fx0; val dy = py - fy0; val dz = pz - fz0; val len = sqrt(dx * dx + dy * dy + dz * dz)
        val want = cgRay(fx0, fy0, fz0, px, py, pz)
        cgK = if (want < cgK || dt == 0.0) want else min(want, cgK + (1 - cgK) * (1 - JM.exp(-2.5 * dt)))
        if (cgK >= .999) { cgAlt = null; return }
        if (len * cgK >= 1.4) { cgAlt = null; renderPos.set(fx0 + dx * cgK, fy0 + dy * cgK, fz0 + dz * cgK); return }
        val alt = cgAlt
        if (alt != null && cgRay(fx0, fy0, fz0, alt[0] + fx0, alt[1] + fy0, alt[2] + fz0) >= .999) { renderPos.set(fx0 + alt[0], fy0 + alt[1], fz0 + alt[2]); cam.look.set(fx0, fy0 - .25, fz0); return }
        val want0 = JM.atan2(dx, dz); var best: DoubleArray? = null; var bs = 1e9
        var d = 3.6
        while (d >= 1.6 && best == null) {
            for (a in 0 until 16) for (h in 0 until 3) {
                val ang = want0 + a * Math.PI / 8; val oy = doubleArrayOf(.7, 1.5, .1)[h]; val ox = JM.sin(ang) * d; val oz = JM.cos(ang) * d
                if (cgRay(fx0, fy0, fz0, fx0 + ox, fy0 + oy, fz0 + oz) < .999) continue
                val sc = abs(JM.angDiff(want0, ang)) + h * .25; if (sc < bs) { bs = sc; best = doubleArrayOf(ox, oy, oz) } }
            d -= .5
        }
        if (best != null) { cgAlt = best; renderPos.set(fx0 + best[0], fy0 + best[1], fz0 + best[2]); cam.look.set(fx0, fy0 - .25, fz0) }
        else { cgAlt = null; renderPos.set(fx0, fy0, fz0); cam.look.set(fx0 + JM.sin(bot.yaw) * 4, fy0 - .1, fz0 + JM.cos(bot.yaw) * 4) }
    }

    // ---------- reset / step ----------
    open fun resetExtra() {}
    fun resetSim() {
        world.resetToBase()
        lamps.clear(); decayQ.clear(); pending.clear(); marks.clear(); toasts.clear()
        mobs.forEach { removeEnt(it.ent) }; mobs.clear()
        pigs.forEach { removeEnt(it.ent) }; pigs.clear()
        arrows.forEach { roots.remove(it.m) }; arrows.clear()
        fireballs.forEach { roots.remove(it.m) }; fireballs.clear()
        for (k in listOf("logs", "planks", "cobble", "coal", "iron", "diamond", "glass", "lamp", "pork")) inv[k] = 0; inv["arrow"] = 64
        for (k in listOf("mined", "placed", "kills", "diamonds")) stats[k] = 0
        simT = 0.0; simClock = 0.0; rngS = Mulberry(4242); hurtFlash = 0.0
        val was = FAST; FAST = true
        resetExtra()
        script = iterator { mainScript() }
        FAST = was
    }
    open fun stepExtra(dt: Double) {}
    /** Runs right after the player moves (before the mobs), as some parts' simStep does. */
    open fun afterBot(dt: Double) {}
    /** Extra camera shake (earthquakes). */
    open fun shake(): Double = 0.0
    /** Full-screen overlays the page draws over the stage: darkness, curse tint, white flash, warp swirl, and an alert meter (-1 = hidden). */
    class Overlay(val dark: Double = 0.0, val curse: Double = 0.0, val flash: Double = 0.0, val warp: Double = 0.0, val alert: Double = -1.0)
    open fun overlay(t: Double): Overlay? = null
    /** Per-dimension sky/fog override (the page's envHook), or null. */
    open fun envHook(t: Double): Env.Hook? = null
    fun simStep(dt: Double) {
        DT = dt; simT += dt; simClock = simT
        script?.let { if (it.hasNext()) it.next() else script = null }
        botStep(dt); unstuck(dt); afterBot(dt)
        var i = 0
        while (i < mobs.size) { mobs[i].step(dt); i++ }
        if (mobs.isNotEmpty()) mobsCleanup()
        for (j in pigs.indices.reversed()) { pigStep(pigs[j], dt); if (pigs[j].dead > .7) { removeEnt(pigs[j].ent); pigs.removeAt(j) } }
        arrowStep(); decayStep(); stepExtra(dt)
        if (hurtFlash > 0) hurtFlash = max(0.0, hurtFlash - dt * 2.2)
    }
    fun decayStep() {
        for (i in decayQ.indices.reversed()) {
            val d = decayQ[i]
            if (simT >= d.t) { decayQ.removeAt(i); if (getB(d.x, d.y, d.z) == B.LEAVES) { world.setB(d.x, d.y, d.z, 0); if (!FAST) fx.burst(d.x + .5, d.y + .5, d.z + .5, doubleArrayOf(.2, .5, .2), 4, 1.5, .14, .6, -8.0) } }
        }
    }
    fun unstuck(dt: Double) {
        val b = bot.b
        if (bot.flying) {
            val fx0 = floor(b.x).toInt(); val fz0 = floor(b.z).toInt(); val fy0 = floor(b.y).toInt()
            fun bad(x: Int, y: Int, z: Int) = isSolid(x, y, z) || isSolid(x, y + 1, z)
            if (bad(fx0, fy0, fz0)) {
                var best: IntArray? = null; var bd = 1e9
                for (r in 1..6) for (dx in -r..r) for (dz in -r..r) { if (max(abs(dx), abs(dz)) != r) continue; if (!bad(fx0 + dx, fy0, fz0 + dz)) { val dd = (dx * dx + dz * dz).toDouble(); if (dd < bd) { bd = dd; best = intArrayOf(dx, 0, dz) } } }
                for (k in 1..12) if (!bad(fx0, fy0 + k, fz0)) { if (k * k * 1.5 < bd) { bd = k * k * 1.5; best = intArrayOf(0, k, 0) }; break }
                best?.let { val fr = { v: Double -> v - floor(v) }; b.x = fx0 + it[0] + fr(b.x); b.y = fy0 + it[1] + fr(b.y); b.z = fz0 + it[2] + fr(b.z) }
            }
            return
        }
        if (bot.swim) return
        val x = floor(b.x).toInt(); val y = floor(b.y + .05).toInt(); val z = floor(b.z).toInt()
        if (!(isSolid(x, y, z) || isSolid(x, y + 1, z))) { stuckT = 0.0; return }
        stuckT += dt; if (stuckT < .2) return; stuckT = 0.0
        var best: DoubleArray? = null; var bd = 1e9
        var r = 0
        while (r <= 4 && best == null) {
            for (dx in -r..r) for (dz in -r..r) {
                if (max(abs(dx), abs(dz)) != r) continue
                for (dy in -1..4) { val X = x + dx; val Y = y + dy; val Z = z + dz
                    if (!isSolid(X, Y, Z) && !isSolid(X, Y + 1, Z) && isSolid(X, Y - 1, Z)) { val d = dx * dx + dz * dz + dy * dy * .6; if (d < bd) { bd = d; best = doubleArrayOf(X + .5, Y + .02, Z + .5) } } }
            }
            r++
        }
        best?.let { b.x = it[0]; b.y = it[1]; b.z = it[2]; b.vx = 0.0; b.vz = 0.0; b.vy = 0.0 }
    }

    /** JS Number -> string as used in keys like 'orbit:'+t0. */
    fun jsNum(v: Double): String = if (v == floor(v) && abs(v) < 1e15) v.toLong().toString() else v.toString()
}

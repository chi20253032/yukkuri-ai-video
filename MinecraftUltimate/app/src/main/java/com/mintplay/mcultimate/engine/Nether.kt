package com.mintplay.mcultimate.engine

import kotlin.math.max
import kotlin.math.min

/** Tiny 2D canvas for the 16x16 face textures the page draws with fillRect. */
class Px(val w: Int, val h: Int) {
    val d = ByteArray(w * h * 4)
    fun fill(c: Int, x: Int, y: Int, ww: Int, hh: Int) {
        for (yy in y until min(h, y + hh)) for (xx in x until min(w, x + ww)) { val o = (yy * w + xx) * 4
            d[o] = (c shr 16).toByte(); d[o + 1] = (c shr 8).toByte(); d[o + 2] = c.toByte(); d[o + 3] = 255.toByte() }
    }
    fun tex() = canvasTexture(w, h, d, true)
}

fun lam(hex: Int, em: Int = 0) = Mat(true, hexColor(hex)).also { it.emissive.copy(hexColor(em)) }
fun glowMat(hex: Int) = Mat(false, hexColor(hex))

/** Port of Ghast: a floating cube that circles its home point and faces the player. */
class Ghast(sim: Sim, x: Double, y: Double, z: Double) : Mob(sim) {
    override val b = Body(4.0, 4.0)
    val hx = x; val hy = y; val hz = z; val ph: Double; var deflectLeft = 0; var cry = 0.0
    val tent = ArrayList<Obj>()
    init {
        b.x = x; b.y = y; b.z = z; hp = 20.0; maxHp = 20.0; fly = true; aimY = 0.0; ph = sim.rngS.next() * 6
        val e = Ent(); ent = e
        val c = Px(16, 16); c.fill(0xf2f2f4, 0, 0, 16, 16)
        for (q in 0 until 10) c.fill(0xcfcfd6, (q * 7) % 15, (q * 5) % 15, 1, 1)
        c.fill(0x2a2a30, 2, 5, 4, 1); c.fill(0x2a2a30, 10, 5, 4, 1); c.fill(0xa02a2a, 6, 9, 4, 3)
        val wm = lam(0xeeeeee, 0x666670); val fm = lam(0xffffff, 0x666670).also { it.map = c.tex() }
        e.mats.add(wm); e.mats.add(fm)
        val body = Obj().apply { geo = BoxGeo(4.0, 4.0, 4.0); mats = listOf(wm, wm, wm, wm, fm, wm) }; e.root.children.add(body); e.body = body
        for (i in 0 until 9) {
            val L = 1.6 + ((i * 37) % 10) / 10.0 * 1.8
            val t = box(.5, L, .5, wm, -1.4 + (i % 3) * 1.4, -2 - L / 2 + .1, -1.4 + (i / 3) * 1.4); e.root.children.add(t); tent.add(t)
        }
        sim.addRoot(e.root)
    }
    override fun step(dt: Double) {
        val e = ent; val s = sim
        if (dead > 0) { dead += dt; e.root.pos.y -= dt * 6; e.root.rot.z = min(1.4, dead * 2.2); val sc = max(.05, 1 - dead * .6); e.root.scale.set(sc, sc, sc); return }
        if (hurtT > 0) hurtT -= dt
        val a = s.simClock * .35 + ph
        b.x = hx + JM.cos(a) * 2.5; b.z = hz + JM.sin(a * .8) * 2.5; b.y = hy + JM.sin(s.simClock * 1.1 + ph) * .9
        e.root.pos.set(b.x, b.y, b.z)
        e.root.rot.y = JM.atan2(s.bot.b.x - b.x, s.bot.b.z - b.z)
        for (i in tent.indices) { val t = tent[i]; t.rot.x = JM.sin(s.simClock * 2 + i) * .15; t.rot.z = JM.cos(s.simClock * 1.7 + i * 1.3) * .15 }
        val hv = if (hurtT > 0) .5 else 0.0
        if (hv > 0 || tinted) for (m in e.mats) m.emissive.set(.4 + hv, .4 + hv * .2, .44 + hv * .2)
        tinted = hv > 0
    }
}

/** Port of Blaze: orbits an ellipse, spins its rods and shoots small fireballs once fireOK. */
class Blaze(sim: Sim, val cx: Double, val cy: Double, val cz: Double, val r: Double, val ph: Double) : Mob(sim) {
    override val b = Body(.6, 1.8)
    var deflectLeft = 0; var fireOK = false
    val rods = ArrayList<Obj>(); private val rodRing = IntArray(12); private val rodA = DoubleArray(12)
    init {
        b.x = cx; b.y = cy; b.z = cz; hp = 12.0; maxHp = 12.0; fly = true; aimY = .2; cd = 1.2 + sim.rngS.next() * 1.5
        val e = Ent(); ent = e
        val ym = lam(0xf2b020, 0x6a3a00); val hm = lam(0xf0c040, 0x704800); e.mats.add(ym); e.mats.add(hm)
        val c = Px(16, 16); c.fill(0xf0c040, 0, 0, 16, 16); c.fill(0x4a2a00, 3, 5, 3, 3); c.fill(0x4a2a00, 10, 5, 3, 3); c.fill(0x4a2a00, 5, 10, 6, 2)
        val fm = lam(0xffffff, 0x704800).also { it.map = c.tex() }; e.mats.add(fm)
        e.head = Obj().apply { geo = BoxGeo(.55, .55, .55); mats = listOf(hm, hm, hm, hm, fm, hm); pos.y = .2 }; e.root.children.add(e.head)
        for (i in 0 until 12) { val rd = box(.14, .7, .14, ym); rodRing[i] = i % 3; rodA[i] = (i / 12.0) * 6.283; e.root.children.add(rd); rods.add(rd) }
        sim.addRoot(e.root)
    }
    override fun step(dt: Double) {
        val e = ent; val s = sim
        if (dead > 0) { dead += dt; e.root.pos.y -= dt * 5; val sc = max(.05, 1 - dead * .8); e.root.scale.set(sc, sc, sc); return }
        if (hurtT > 0) hurtT -= dt
        val a = s.simClock * .55 + ph
        b.x = cx + JM.cos(a) * r * .55; b.z = cz + JM.sin(a) * r * 1.5; b.y = cy + JM.sin(s.simClock * 1.7 + ph) * .6
        e.root.pos.set(b.x, b.y, b.z); e.root.rot.y = JM.atan2(s.bot.b.x - b.x, s.bot.b.z - b.z)
        for (i in rods.indices) { val aa = rodA[i] + s.simClock * 3; val rr = .45 + rodRing[i] * .12; rods[i].pos.set(JM.cos(aa) * rr, -.25 - rodRing[i] * .35, JM.sin(aa) * rr) }
        val d = JM.hypot(s.bot.b.x - b.x, s.bot.b.z - b.z)
        cd -= dt
        if (cd <= 0 && d < 30 && fireOK) { cd = 2.3 + s.rngS.next() * 1.4; s.launchFireball(this, P3(b.x, b.y, b.z), false, 2.0) }
        val hv = if (hurtT > 0) .45 else 0.0
        if (hv > 0 || tinted) for (m in e.mats) m.emissive.set(.42 + hv, .23, 0.0)
        tinted = hv > 0
        if (!s.FAST && Math.random() < dt * 14) s.fx.sparks.add(b.x, b.y - .3, b.z, (Math.random() - .5) * .6, .8, (Math.random() - .5) * .6, 1.0, .6, .1, .18, .5, 0.0)
    }
}

class FbCol(val a: Int, val b: Int, val pc: DoubleArray, val sz: Double? = null, val sp: Double? = null, val eff: String? = null)
class Fireball(val m: Obj, var sx: Double, var sy: Double, var sz: Double, var tx: Double, var ty: Double, var tz: Double, var t0: Double, var dur: Double,
               val owner: Mob?, var refl: Boolean, val big: Boolean, val dmg: Double, val pc: DoubleArray, val eff: String?)

fun Mob.deflect(): Int = when (this) { is Ghast -> deflectLeft; is Blaze -> deflectLeft; else -> 0 }
fun Mob.useDeflect() { when (this) { is Ghast -> deflectLeft--; is Blaze -> deflectLeft-- } }

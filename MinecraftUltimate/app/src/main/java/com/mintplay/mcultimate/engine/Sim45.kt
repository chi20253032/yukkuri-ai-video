package com.mintplay.mcultimate.engine

import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/** Helpers shared by PART 4 and PART 5: lamps, drops, flattening, smooth flight paths, timed builds, flight cameras, the beacon beam. */
abstract class Sim45(world: World, gen: JSONObject, fx: Fx) : Sim(world, gen, fx) {
    val drops = ArrayList<Drop>()
    var curseT = 0.0; var darkT = 0.0
    class BQ(val x: Int, val y: Int, val z: Int, val id: Int, val lamp: Double? = null, val sx: Double? = null, val sz: Double? = null, val fn: (() -> Unit)? = null)
    val lampsExtra = ArrayList<Lamp>()
    var bcX = 0; var bcY = 0; var bcZ = 0
    private val bMat = glowMat(0x9ae8ff).apply { transparent = true; opacity = 0.0; depthWrite = false; additive = true }
    private val bInMat = glowMat(0xffffff).apply { transparent = true; opacity = 0.0; depthWrite = false; additive = true }
    val beamM: Obj = box(1.0, 200.0, 1.0, bMat).also { it.visible = false }
    val beamIn: Obj = box(.4, 200.0, .4, bInMat).also { it.visible = false }
    fun addLamp(x: Int, y: Int, z: Int, r: Double) { val l = Lamp(x, y, z, r); lampsExtra.add(l); if (world.DIM == 0) lamps.add(l) }
    fun newDrop(kind: String, x: Double, y: Double, z: Double): Drop { val d = Drop(this, kind, x, y, z); drops.add(d); return d }
    fun takeDrop(d: Drop) { d.got = true; if (!FAST) { fx.sparkBurst(d.x, d.y, d.z, doubleArrayOf(1.0, 1.0, .8), 40, 3.0, .25, .7); sfx("diamond") } }
    fun dropStep() {
        for (i in drops.indices.reversed()) {
            val d = drops[i]
            if (d.got) { roots.remove(d.m); drops.removeAt(i); continue }
            d.m.rot.y = simClock * 1.6; d.m.pos.y = d.y + JM.sin(simClock * 2.2) * .12
            if (d.glow && !FAST && Math.random() < .6) { val st = d.kind == "star"; fx.sparks.add(d.x + (Math.random() - .5) * .8, d.y + Math.random() * .6, d.z + (Math.random() - .5) * .8, 0.0, .5, 0.0, if (st) 1.0 else .6, if (st) 1.0 else .8, 1.0, .14, .8, 0.0) }
        }
    }
    fun beaconStep(on: Double) {
        if (on <= .001) { beamM.visible = false; beamIn.visible = false; return }
        val w = .62 + JM.sin(simClock * 3) * .05
        beamM.visible = true; beamIn.visible = true
        beamM.pos.set(bcX + .5, bcY + 100.0, bcZ + .5); beamIn.pos.set(bcX + .5, bcY + 100.0, bcZ + .5)
        beamM.scale.set(w, 1.0, w); beamIn.scale.set(w, 1.0, w)
        bMat.opacity = .5 * on; bInMat.opacity = .7 * on
        if (!FAST && Math.random() < .5) fx.sparks.add(bcX + .5 + (Math.random() - .5) * .7, bcY + 1 + Math.random() * 10, bcZ + .5 + (Math.random() - .5) * .7, 0.0, 2.0, 0.0, .6, .9, 1.0, .18, 1.0, 0.0)
    }
    fun flatten(x0: Int, x1: Int, z0: Int, z1: Int, Y: Int, clearTo: Int = 14) {
        for (z in z0..z1) for (x in x0..x1) {
            val t = world.topY[x + W * z]
            for (y in Y + 1..max(t, Y) + clearTo) world.rawSet(x, y, z, 0)
            for (y in max(1, t - 3) until Y) { val q = getB(x, y, z); if (q == 0 || q == B.WATER) world.rawSet(x, y, z, B.DIRT) }
            world.rawSet(x, Y, z, B.GRASS)
        }
        for (z in z0 - 1..z1 + 1) for (x in x0 - 1..x1 + 1) if (x >= 0 && z >= 0 && x < W && z < D) { world.recalcTop(x, z); world.markDirty(x, z) }
    }
    class FPath(val P: List<DoubleArray>, val S: DoubleArray, val len: Double)
    fun mkPath(pts: List<DoubleArray>): FPath {
        val P = ArrayList<DoubleArray>(); val n = pts.size
        for (i in 0 until n - 1) {
            val p0 = pts[max(0, i - 1)]; val p1 = pts[i]; val p2 = pts[i + 1]; val p3 = pts[min(n - 1, i + 2)]
            for (j in 0 until 24) {
                val t = j / 24.0; val t2 = t * t; val t3 = t2 * t; val q = DoubleArray(3)
                for (k in 0 until 3) q[k] = .5 * ((2 * p1[k]) + (-p0[k] + p2[k]) * t + (2 * p0[k] - 5 * p1[k] + 4 * p2[k] - p3[k]) * t2 + (-p0[k] + 3 * p1[k] - 3 * p2[k] + p3[k]) * t3)
                P.add(q)
            }
        }
        P.add(pts[n - 1].copyOf())
        val S = DoubleArray(P.size)
        for (i in 1 until P.size) S[i] = S[i - 1] + JM.hypot(P[i][0] - P[i - 1][0], P[i][1] - P[i - 1][1], P[i][2] - P[i - 1][2])
        return FPath(P, S, S[S.size - 1])
    }
    fun pathAt(pa: FPath, u: Double): DoubleArray {
        val S = pa.S; var lo = 0; var hi = S.size - 1
        while (hi - lo > 1) { val mid = (lo + hi) shr 1; if (S[mid] <= u) lo = mid else hi = mid }
        val k = (u - S[lo]) / max(1e-6, S[hi] - S[lo]); val a = pa.P[lo]; val b = pa.P[hi]
        return doubleArrayOf(lerp(a[0], b[0], k), lerp(a[1], b[1], k), lerp(a[2], b[2], k), b[0] - a[0], b[1] - a[1], b[2] - a[2])
    }
    fun ring(cx: Double, cz: Double, r: Double, y0: Double, y1: Double, a0: Double, a1: Double, n: Int): List<DoubleArray> =
        (0..n).map { i -> val k = i.toDouble() / n; val a = a0 + (a1 - a0) * k; doubleArrayOf(cx + JM.cos(a) * r, y0 + (y1 - y0) * k, cz + JM.sin(a) * r) }
    suspend fun Script.flyPath(pts: List<DoubleArray>, dur: Double, boosts: DoubleArray) {
        val pa = mkPath(pts); var t = 0.0; var bi = 0; var first = true
        bot.flying = true; bot.elytra = true; bot.look = null; bot.goal = null; bot.spin = false
        while (t < dur) {
            t += DT; val k = clamp(t / dur, 0.0, 1.0)
            var e = if (k < .08) k * k / (.16) * 1 else (if (k > .92) 1 - (1 - k) * (1 - k) / .16 else k - .04)
            e = clamp(e / .96, 0.0, 1.0)
            val s = pa.len * e; val p = pathAt(pa, s); val hl = JM.hypot(p[3], p[5]).let { if (it == 0.0) 1e-6 else it }
            val ty = JM.atan2(p[3], p[5])
            if (first) { bot.yaw = ty; first = false }
            val d = JM.angDiff(bot.yaw, ty); bot.yaw += clamp(d, -4 * DT, 4 * DT)
            bot.b.x = p[0]; bot.b.y = p[1]; bot.b.z = p[2]; bot.b.vx = 0.0; bot.b.vy = 0.0; bot.b.vz = 0.0
            val pitch = JM.atan2(p[4], hl); bot.fp = lerp(bot.fp, clamp(pitch, -1.2, 1.2), min(1.0, DT * 5))
            bot.roll = lerp(bot.roll, clamp(-d * 5, -.75, .75), min(1.0, DT * 4))
            while (bi < boosts.size && k >= boosts[bi]) { bot.boost = 1.3; bi++; inv["rocket"] = max(0, (inv["rocket"] ?: 0) - 1); if (!FAST) { sfx("firework"); fx.sparkBurst(bot.b.x, bot.b.y, bot.b.z, doubleArrayOf(1.0, .8, .4), 60, 4.0, .3, .7) } }
            if (bot.boost > 0) { bot.boost -= DT; if (!FAST && Math.random() < .9) fx.sparks.add(bot.b.x - JM.sin(bot.yaw) * .8, bot.b.y - .2, bot.b.z - JM.cos(bot.yaw) * .8, (Math.random() - .5) * 1.6, (Math.random() - .5) * 1.6, (Math.random() - .5) * 1.6, 1.0, .7, .3, .3, .6, 0.0) }
            yield(Unit)
        }
        bot.flying = false; bot.fp = 0.0; bot.roll = 0.0; bot.boost = 0.0
        bot.b.vx = 0.0; bot.b.vy = 0.0; bot.b.vz = 0.0
    }
    suspend fun Script.buildList(list: List<BQ>, T0: Double, T1: Double, held: Any?, reach: Double) {
        val n = list.size
        for (i in 0 until n) {
            val q = list[i]
            until(T0 + (i + .5) / n * (T1 - T0) - .25)
            val dx = q.x + .5 - bot.b.x; val dz = q.z + .5 - bot.b.z; val d = JM.hypot(dx, dz)
            if (d > reach || q.y > bot.b.y + 4.2) {
                val dd = if (d == 0.0) 1.0 else d
                val sx = q.sx ?: (q.x + .5 - dx / dd * (reach - 1.2)); val sz = q.sz ?: (q.z + .5 - dz / dd * (reach - 1.2))
                walkTo(sx, sz, WalkOpt(speed = 4.2, tol = .5, timeout = 8.0))
            }
            botFace(q.x + .5, q.y + .5, q.z + .5); bot.swing = .28; bot.held = held
            val f = q.fn; if (f != null) f() else placeB(q.x, q.y, q.z, q.id)
            q.lamp?.let { if (it != 0.0) addLamp(q.x, q.y, q.z, it) }
            wait(.15)
        }
        bot.look = null
    }
    fun cyc(t: Double, t0: Double, len: Double, n: Int) = JM.floorI((t - t0) / len) % n
    fun fl(v: Double) = JM.floorI(v).toString()
    fun aimPlan(tx: Double, ty: Double, tz: Double, key: String, dist: Double, h: Double, side: Double, fov: Double): Plan {
        val b = bot.b; val dx = tx - b.x; val dz = tz - b.z; val d = JM.hypot(dx, dz).let { if (it == 0.0) 1.0 else it }; val ux = dx / d; val uz = dz / d
        camP.set(b.x - ux * dist - uz * side, b.y + h, b.z - uz * dist + ux * side); camL.set(tx, ty, tz)
        return Plan("aim:$key", fov, clip = true)
    }
    fun aimPlan(tg: Mob, key: String, dist: Double, h: Double, side: Double, fov: Double) = aimPlan(tg.b.x, tg.b.y + (tg.aimY ?: 0.0), tg.b.z, key, dist, h, side, fov)
    fun chasePlan(key: String, dist: Double, h: Double, side: Double, look: Double, fov: Double): Plan {
        val b = bot.b; val cp = JM.cos(bot.fp); val sp = JM.sin(bot.fp); val fx0 = JM.sin(bot.yaw) * cp; val fy = sp; val fz0 = JM.cos(bot.yaw) * cp
        val rx = JM.cos(bot.yaw); val rz = -JM.sin(bot.yaw)
        camP.set(b.x - fx0 * dist + rx * side, b.y - fy * dist + h, b.z - fz0 * dist + rz * side)
        camL.set(b.x + fx0 * look, b.y + fy * look, b.z + fz0 * look)
        return Plan("ch:$key", fov, clip = true)
    }
    fun frontPlan(key: String, dist: Double, h: Double, fov: Double): Plan {
        val b = bot.b; val cp = JM.cos(bot.fp); val fx0 = JM.sin(bot.yaw) * cp; val fy = JM.sin(bot.fp); val fz0 = JM.cos(bot.yaw) * cp
        camP.set(b.x + fx0 * dist + JM.cos(bot.yaw) * 2, b.y + fy * dist + h, b.z + fz0 * dist - JM.sin(bot.yaw) * 2)
        camL.set(b.x, b.y, b.z)
        return Plan("fr:$key", fov, clip = true)
    }
    fun fpsFlight(key: String): Plan {
        val b = bot.b; val cp = JM.cos(bot.fp); val fx0 = JM.sin(bot.yaw) * cp; val fy = JM.sin(bot.fp); val fz0 = JM.cos(bot.yaw) * cp
        camP.set(b.x + fx0 * .5, b.y + .3 + fy * .5, b.z + fz0 * .5); camL.set(b.x + fx0 * 12, b.y + fy * 12 + .2, b.z + fz0 * 12)
        return Plan("ff:$key", 84.0, fps = true)
    }
}

package com.mintplay.mcultimate.engine

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/** PART 4 「エンドシティ編」: outer islands, chorus, End city and shulkers, elytra flights, base camp, village, the Wither, the beacon. */
class Part4(world: World, gen: JSONObject, fx: Fx) : Sim(world, gen, fx) {
    val TL = HashMap<String, Double>().also { m -> val o = gen.getJSONObject("TL"); o.keys().forEach { m[it] = o.getDouble(it) } }
    fun T(k: String) = TL[k]!!

    class Isle(val cx: Double, val cz: Double)
    class Tower(val cx: Int, val cz: Int, val half: Int)
    class Chorus(val x: Int, val z: Int, val h: Int)
    class BQ(val x: Int, val y: Int, val z: Int, val id: Int, val lamp: Double? = null, val sx: Double? = null, val sz: Double? = null)

    private val endO = gen.getJSONObject("END")
    val ENDCX = endO.getDouble("cx"); val ENDCZ = endO.getDouble("cz"); val ENDTOP = endO.getInt("top")
    val GATEX = endO.getJSONObject("gate").getDouble("x"); val GATEZ = endO.getJSONObject("gate").getDouble("z")
    val STAND = ENDTOP + 1.02
    private val OU = gen.getJSONObject("OUTER")
    val OTOP = OU.getInt("top")
    private fun isle(k: String) = OU.getJSONObject(k).let { Isle(it.getDouble("cx"), it.getDouble("cz")) }
    private fun tower(k: String) = OU.getJSONObject(k).let { Tower(it.getInt("cx"), it.getInt("cz"), it.getInt("half")) }
    val OA = isle("A"); val OB = isle("B"); val OC = isle("C")
    val ARRX = OU.getJSONObject("arr").getDouble("x"); val ARRZ = OU.getJSONObject("arr").getDouble("z")
    val RETX = OU.getJSONObject("ret").getDouble("x"); val RETZ = OU.getJSONObject("ret").getDouble("z")
    val T1 = tower("t1"); val T2 = tower("t2")
    val SHIPX0 = OU.getJSONObject("ship").getInt("x0")
    val ELX = OU.getJSONObject("elytra").getDouble("x"); val ELY = OU.getJSONObject("elytra").getDouble("y"); val ELZ = OU.getJSONObject("elytra").getDouble("z")
    val CHORUS = OU.getJSONArray("chorus").let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Chorus(o.getInt("x"), o.getInt("z"), o.getInt("h")) } } }
    val SHPOS = OU.getJSONArray("shulkers").let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> doubleArrayOf(o.getDouble("x"), o.getDouble("y"), o.getDouble("z")) } } }
    private fun rect(k: String) = gen.getJSONObject(k).let { intArrayOf(it.getInt("x0"), it.getInt("x1"), it.getInt("z0"), it.getInt("z1"), it.getInt("y")) }
    val FARM = rect("FARM"); val PEN = rect("PEN"); val STORE = rect("STORE")
    val PYRX = gen.getJSONObject("PYR").getInt("cx"); val PYRZ = gen.getJSONObject("PYR").getInt("cz"); val PYRY = gen.getJSONObject("PYR").getInt("y")
    val VILY = gen.getJSONObject("VIL").getInt("y")
    val ARX = gen.getJSONObject("ARENA").getInt("x"); val ARZ = gen.getJSONObject("ARENA").getInt("z")
    val VHOUSES = gen.getJSONArray("VHOUSES").let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { h -> IntArray(4) { h.getInt(it) } } } }
    private fun pts(a: JSONArray) = (0 until a.length()).map { i -> a.getJSONArray(i).let { p -> doubleArrayOf(p.getDouble(0), p.getDouble(1), p.getDouble(2)) } }
    val FLA = pts(gen.getJSONArray("FLA")); val FLB = pts(gen.getJSONArray("FLB")); val FL2 = pts(gen.getJSONArray("FL2")); val FL3 = pts(gen.getJSONArray("FL3"))
    val LAMPS0 = gen.getJSONArray("lampsBase").getJSONArray(0).let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Lamp(o.getInt("x"), o.getInt("y"), o.getInt("z"), o.getDouble("r")) } } }
    val PAD_Y = gen.getInt("PAD_Y")

    var bossRef: Mob? = null; val bossName = "ウィザー"
    val shulkers = ArrayList<Shulker>(); var wither: Wither? = null
    val drops = ArrayList<Drop>(); var starDrop: Drop? = null
    val lampsExtra = ArrayList<Lamp>()
    val villagers = ArrayList<Mob>()
    var shT2: Shulker? = null; var shT1a: Shulker? = null; var shT1b: Shulker? = null; var shShip: Shulker? = null; var shDrop: Drop? = null
    private var fightP = doubleArrayOf(0.0, 0.0, 0.0)
    var bcX = 0; var bcY = 0; var bcZ = 0
    private val bMat = glowMat(0x9ae8ff).apply { transparent = true; opacity = 0.0; depthWrite = false; additive = true }
    private val bInMat = glowMat(0xffffff).apply { transparent = true; opacity = 0.0; depthWrite = false; additive = true }
    val beamM: Obj = box(1.0, 200.0, 1.0, bMat).also { it.visible = false }
    val beamIn: Obj = box(.4, 200.0, .4, bInMat).also { it.visible = false }
    var flying = false

    override val hideBodyFps = true
    override fun camSolid(x: Int, y: Int, z: Int): Boolean = B.SOLID[getB(x, y, z)] == 1
    override fun enderTop(): Int = ENDTOP

    init { mkBot(); addRoot(beamM); addRoot(beamIn) }

    private fun inc(k: String, n: Int = 1) { inv[k] = (inv[k] ?: 0) + n }

    override fun resetExtra() {
        lampsExtra.clear(); lamps.clear(); LAMPS0.forEach { lamps.add(it) }
        bossRef = null; wither = null; shulkers.clear()
        drops.forEach { roots.remove(it.m) }; drops.clear(); starDrop = null
        shT2 = null; shT1a = null; shT1b = null; shShip = null; shDrop = null
        beamM.visible = false; beamIn.visible = false
        inv.clear()
        inv["cobble"] = 60; inv["iron"] = 6; inv["diamond"] = 5; inv["obs"] = 0; inv["eye"] = 0; inv["arrow"] = 320; inv["rocket"] = 24
        for (k in listOf("elytra", "emerald", "skull", "shell", "fruit", "star", "gold")) inv[k] = 0
        stats["crys"] = 0; stats["elytra"] = 0
        botReset(45.5, 57.5)
        dimSwitch(2)
        bot.b.y = ENDTOP + 1.02
    }

    override fun stepExtra(dt: Double) { fireballStep(); dropStep(); beaconStep(sstep(T("beam"), T("beam") + 4, simT)) }

    fun dimSwitch(d: Int) {
        world.setDim(d)
        if (d >= 2) { pigs.forEach { removeEnt(it.ent) }; pigs.clear() }
        lamps.clear()
        if (d == 2) for (o in arrayOf(intArrayOf(-1, 0), intArrayOf(1, 0), intArrayOf(0, 1), intArrayOf(0, -1))) lamps.add(Lamp(ENDCX.toInt() + o[0], ENDTOP + 3, ENDCZ.toInt() + o[1], 18.0))
        else if (d == 0) { LAMPS0.forEach { lamps.add(it) }; lampsExtra.forEach { lamps.add(it) } }
    }
    fun addLamp(x: Int, y: Int, z: Int, r: Double) { val l = Lamp(x, y, z, r); lampsExtra.add(l); if (world.DIM == 0) lamps.add(l) }

    fun spawnShulker(x: Double, y: Double, z: Double): Shulker { val s = Shulker(this, x, y, z); mobs.add(s); shulkers.add(s); if (!FAST) fx.sparkBurst(x, y + .6, z, doubleArrayOf(.9, .6, 1.0), 20, 2.0, .2, .6); return s }
    fun spawnWither(x: Double, y: Double, z: Double): Wither { val w = Wither(this, x, y, z); wither = w; mobs.add(w); if (!FAST) { fx.sparkBurst(x, y + 2, z, doubleArrayOf(.5, .6, 1.0), 140, 7.0, .5, 1.2); sfx("boom") }; return w }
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
    fun witherHp(t: Double): Double {
        if (t < T("p1")) return 300.0
        if (t < T("p2")) return lerp(300.0, 150.0, (t - T("p1")) / (T("p2") - T("p1")))
        return lerp(150.0, 1.0, clamp((t - T("p2")) / (T("die") - T("p2")), 0.0, 1.0))
    }

    override fun breakB(x: Int, y: Int, z: Int): Int {
        val id = getB(x, y, z); if (id == 0 || id == B.WATER || id == B.LAVA) return 0
        world.setB(x, y, z, 0); stats["mined"] = stats["mined"]!! + 1
        if (!FAST) { fx.blockBurst(x, y, z, id, 16); sfx("break", id) }
        if (id == B.CHORUS || id == B.CFLOWER) { if (id == B.CFLOWER) { inc("fruit"); tq("コーラスフルーツ", 1) } }
        else if (id == B.COBBLE) inc("cobble")
        return id
    }
    override fun placeB(x: Int, y: Int, z: Int, id: Int) {
        world.setB(x, y, z, id); stats["placed"] = stats["placed"]!! + 1
        if (id == B.COBBLE && (inv["cobble"] ?: 0) > 0) inc("cobble", -1)
        if (!FAST) { fx.blockBurst(x, y, z, id, 5); sfx("place") }
    }

    // ---------- world helpers ----------
    fun flatten(x0: Int, x1: Int, z0: Int, z1: Int, Y: Int, clearTo: Int = 14) {
        for (z in z0..z1) for (x in x0..x1) {
            val t = world.topY[x + W * z]
            for (y in Y + 1..max(t, Y) + clearTo) world.rawSet(x, y, z, 0)
            for (y in max(1, t - 3) until Y) { val q = getB(x, y, z); if (q == 0 || q == B.WATER) world.rawSet(x, y, z, B.DIRT) }
            world.rawSet(x, Y, z, B.GRASS)
        }
        for (z in z0 - 1..z1 + 1) for (x in x0 - 1..x1 + 1) if (x >= 0 && z >= 0 && x < W && z < D) { world.recalcTop(x, z); world.markDirty(x, z) }
    }
    fun path4(x0: Int, z0: Int, x1: Int, z1: Int): List<IntArray> {
        val out = ArrayList<IntArray>(); var x = x0; var z = z0; val dx = Math.abs(x1 - x0); val dz = Math.abs(z1 - z0); val sx = if (x1 > x0) 1 else -1; val sz = if (z1 > z0) 1 else -1
        while (x != x1 || z != z1) {
            val ex = if (dx != 0) (Math.abs(x - x0) + .5) / dx else 9.0; val ez = if (dz != 0) (Math.abs(z - z0) + .5) / dz else 9.0
            if (x == x1) z += sz else if (z == z1) x += sx else if (ex <= ez) x += sx else z += sz
            out.add(intArrayOf(x, z))
        }
        return out
    }
    fun edgeCell(cx: Double, cz: Double, tx: Double, tz: Double, Y: Int): IntArray {
        val dx = tx - cx; val dz = tz - cz; val L = JM.hypot(dx, dz); val ux = dx / L; val uz = dz / L; var last = intArrayOf(JM.floorI(cx), JM.floorI(cz))
        var s = 0.0
        while (s <= L) { val X = JM.floorI(cx + ux * s); val Z = JM.floorI(cz + uz * s); if (!isSolid(X, Y, Z)) return last; last = intArrayOf(X, Z); s += .5 }
        return last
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

    // ---------- generators ----------
    suspend fun Script.idle(T: Double) { bot.spin = true; until(T); bot.spin = false }
    suspend fun Script.bridge(sa: IntArray, sb: IntArray, Y: Int, per: Double) {
        val cells = path4(sa[0], sa[1], sb[0], sb[1])
        walkTo(sa[0] + .5, sa[1] + .5, WalkOpt(speed = 3.0, tol = .3, timeout = 10.0, y = Y + 1.02))
        for (c in cells) {
            if (!isSolid(c[0], Y, c[1])) {
                botFace(c[0] + .5, Y + .4, c[1] + .5); bot.swing = .3
                wait(per * .55); placeB(c[0], Y, c[1], B.COBBLE); wait(per * .45)
            }
            walkTo(c[0] + .5, c[1] + .5, WalkOpt(speed = 2.4, tol = .22, timeout = 4.0, y = Y + 1.02))
        }
        bot.look = null
    }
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
            placeB(q.x, q.y, q.z, q.id)
            q.lamp?.let { addLamp(q.x, q.y, q.z, it) }
            wait(.15)
        }
        bot.look = null
    }
    suspend fun Script.fightShulker(sh: Shulker, ax: Double, az: Double, y: Double, timeout: Double) {
        sh.armed = true; sh.fireOK = true; sh.cd = 1.2
        bot.held = "sword"; bot.look = null
        walkTo(ax, az, WalkOpt(speed = 2.2, tol = .5, timeout = timeout, y = y))
        var hits = 0; var hc = 0.0; var guard = 0
        while (sh.alive() && hits < 5 && guard < 60 * 30) {
            guard++
            botFace(sh.b.x, sh.b.y + .6, sh.b.z)
            hc -= DT
            val hd = JM.hypot(sh.b.x - bot.b.x, sh.b.z - bot.b.z)
            if (hc <= 0 && sh.open > .6 && !(sh.closedT > 0) && hd < 2.6 && Math.abs(sh.b.y - bot.b.y) < 2.8) {
                hc = .5; bot.swing = .35; damageMob(sh, 3.3, bot.b.x, bot.b.z); sh.closedT = 2.8; hits++
                if (!FAST) fx.sparkBurst(sh.b.x, sh.b.y + .6, sh.b.z, doubleArrayOf(1.0, .9, .6), 10, 2.5, .2, .4)
            }
            yield(Unit)
        }
        bot.goal = null
        if (sh.alive()) killMob(sh, true)
        sh.fireOK = false; inc("shell"); tq("シュルカーの殻", 1)
        bot.look = null
    }
    suspend fun Script.cutChorus(c: Chorus) {
        val top = OTOP + c.h + 1
        var y = top
        while (y >= OTOP + 1) {
            val id = getB(c.x, y, c.z)
            if (id != 0) { botFace(c.x + .5, min(y.toDouble(), bot.b.y + 2.2) + .5, c.z + .5); bot.swing = .25; breakB(c.x, y, c.z); wait(.28) }
            y--
        }
        for (dx in -1..1) for (dz in -1..1) {
            if (dx == 0 && dz == 0) continue
            for (yy in OTOP + 1..top) { val q = getB(c.x + dx, yy, c.z + dz); if (q == B.CHORUS || q == B.CFLOWER) breakB(c.x + dx, yy, c.z + dz) }
        }
    }

    // ---------- build lists ----------
    fun farmList(): Array<List<BQ>> {
        val F = FARM; val till = ArrayList<BQ>(); val wheat = ArrayList<BQ>(); val water = ArrayList<BQ>(); val deco = ArrayList<BQ>()
        for (z in F[2]..F[3]) for (x in F[0]..F[1]) {
            if (x == 35) water.add(BQ(x, F[4], z, B.WATER))
            else { till.add(BQ(x, F[4], z, B.FARML)); wheat.add(BQ(x, F[4] + 1, z, B.WHEAT)) }
        }
        for (c in arrayOf(intArrayOf(F[0] - 1, F[2] - 1), intArrayOf(F[1] + 1, F[2] - 1), intArrayOf(F[0] - 1, F[3] + 1), intArrayOf(F[1] + 1, F[3] + 1))) {
            deco.add(BQ(c[0], F[4] + 1, c[1], B.COBBLE)); deco.add(BQ(c[0], F[4] + 2, c[1], B.LAMP, 12.0))
        }
        for (c in arrayOf(intArrayOf(F[1] + 2, F[2]), intArrayOf(F[1] + 2, F[2] + 1), intArrayOf(F[1] + 2, F[2] + 2), intArrayOf(F[1] + 3, F[2]))) deco.add(BQ(c[0], F[4] + 1, c[1], B.HAY))
        return arrayOf(till, wheat, water, deco)
    }
    fun penList(): List<BQ> {
        val P = PEN; val out = ArrayList<BQ>()
        for (y in 1..2) {
            for (x in P[0]..P[1]) { if (x != 58) out.add(BQ(x, P[4] + y, P[2], B.PLANKS)); out.add(BQ(x, P[4] + y, P[3], B.PLANKS)) }
            for (z in P[2] + 1..P[3] - 1) { out.add(BQ(P[0], P[4] + y, z, B.PLANKS)); out.add(BQ(P[1], P[4] + y, z, B.PLANKS)) }
        }
        return out
    }
    fun hallList(): Array<List<BQ>> {
        val S = STORE; val sx0 = S[0]; val sx1 = S[1]; val sz0 = S[2]; val sz1 = S[3]; val sy = S[4]
        val A = ArrayList<BQ>(); val Bw = ArrayList<BQ>(); val R = ArrayList<BQ>(); val Dd = ArrayList<BQ>()
        for (z in sz0..sz1) for (x in sx0..sx1) A.add(BQ(x, sy, z, B.QUARTZ))
        fun win(x: Int, y: Int, z: Int) = (y == sy + 2 || y == sy + 3) && ((z == sz0 && (x == 36 || x == 40)) || (z == sz1 && (x == 35 || x == 41)) || (x == sx0 && (z == 33 || z == 34)) || (x == sx1 && (z == 33 || z == 34)))
        for (y in sy + 1..sy + 4) {
            for (x in sx0..sx1) for (zz in intArrayOf(sz0, sz1)) {
                if (zz == sz1 && (x == 38 || x == 39) && y <= sy + 2) continue
                Bw.add(BQ(x, y, zz, if (win(x, y, zz)) B.GLASS else B.BRICK))
            }
            for (z in sz0 + 1..sz1 - 1) for (xx in intArrayOf(sx0, sx1)) Bw.add(BQ(xx, y, z, if (win(xx, y, z)) B.GLASS else B.BRICK))
        }
        for (z in sz0..sz1) for (x in sx0..sx1) {
            val sky = x in 37..39 && z in 33..34
            R.add(BQ(x, sy + 5, z, if (sky) B.GLASS else B.PLANKS, null, clamp(x + .5, sx0 + 1.6, sx1 - .6), clamp(z + .5, sz0 + 1.6, sz1 - .6)))
        }
        R.sortWith { a, b -> val v = JM.hypot(a.x - 38.5, a.z - 34.5) - JM.hypot(b.x - 38.5, b.z - 34.5); if (v < 0) -1 else if (v > 0) 1 else 0 }
        for (x in 35..40) Dd.add(BQ(x, sy + 1, sz0 + 1, B.CHEST, null, 38.5, 34.5))
        for (d in arrayOf(intArrayOf(sx1 - 1, sz0 + 1, B.GOLDB), intArrayOf(sx1 - 1, sz0 + 2, B.GOLDB), intArrayOf(sx1 - 1, sz0 + 3, B.DIAMB), intArrayOf(sx1 - 1, sz0 + 4, B.EMERB), intArrayOf(sx1 - 2, sz0 + 1, B.IRONB), intArrayOf(sx1 - 2, sz0 + 2, B.IRONB))) Dd.add(BQ(d[0], sy + 1, d[1], d[2], null, 38.5, 34.5))
        for (c in arrayOf(intArrayOf(sx0 + 1, sz0 + 1), intArrayOf(sx0 + 1, sz1 - 1), intArrayOf(sx1 - 1, sz1 - 1))) Dd.add(BQ(c[0], sy + 4, c[1], B.LAMP, 14.0, 38.5, 34.5))
        Dd.add(BQ(sx0 + 1, sy + 1, sz0 + 3, B.CRAFT, null, 38.5, 34.5)); Dd.add(BQ(sx0 + 1, sy + 1, sz0 + 4, B.FURN, null, 38.5, 34.5))
        return arrayOf(A, Bw, R, Dd)
    }
    fun pyrList(): List<BQ> {
        val out = ArrayList<BQ>()
        val tiers = arrayOf(intArrayOf(3, B.IRONB), intArrayOf(2, B.GOLDB), intArrayOf(1, B.DIAMB))
        for ((i, t) in tiers.withIndex()) for (z in -t[0]..t[0]) for (x in -t[0]..t[0]) out.add(BQ(PYRX + x, PYRY + 1 + i, PYRZ + z, t[1]))
        return out
    }
    fun arenaLamps(): List<BQ> {
        val out = ArrayList<BQ>()
        for (i in 0 until 6) { val a = i / 6.0 * 6.283 + .3; val x = jsRound(ARX + JM.cos(a) * 10).toInt(); val z = jsRound(ARZ + JM.sin(a) * 10).toInt()
            out.add(BQ(x, 27, z, B.COBBLE)); out.add(BQ(x, 28, z, B.COBBLE)); out.add(BQ(x, 29, z, B.LAMP, 16.0)) }
        return out
    }

    // ---------- the episode ----------
    override suspend fun Script.mainScript() {
        val cx = ENDCX; val cz = ENDCZ; val OY = OTOP + 1.02
        // intro
        botTeleport(cx + 4.5, cz - 1.5, STAND)
        bot.held = "sword"; bot.tier = 2; bot.yaw = 2.4; bot.spin = true
        until(T("wander")); bot.spin = false
        wander(T("gateWalk") - 4, cx + 5, cz + 2, 6.0, WanderOpt(speed = 2.2, y = STAND))
        bot.held = "sword"
        walkTo(57.0, 84.0, WalkOpt(speed = 3.2, timeout = 30.0, y = STAND))
        walkTo(57.0, 97.0, WalkOpt(speed = 3.2, timeout = 20.0, y = STAND))
        walkTo(GATEX + .5, GATEZ - 2.5, WalkOpt(speed = 3.2, timeout = 30.0, y = STAND))
        mark("gateNear"); botFace(GATEX + .5, ENDTOP + 3.0, GATEZ + .5)
        until(T("gate")); mark("gate"); bot.look = null
        walkTo(GATEX + .5, GATEZ - .2, WalkOpt(speed = 1.6, timeout = 8.0, y = STAND))
        // arrive
        until(T("warp1")); dimSwitch(3)
        botTeleport(ARRX, ARRZ, OY); bot.yaw = .9; bot.spin = true; mark("outer")
        until(T("arrA") + 16); bot.spin = false
        wander(T("br1") - 4, OA.cx, OA.cz, 5.0, WanderOpt(speed = 2.2, y = OY))
        // bridge1
        do {
            until(T("br1") - 4)
            val sa = edgeCell(OA.cx, OA.cz, OB.cx, OB.cz, OTOP); val sb = edgeCell(OB.cx, OB.cz, OA.cx, OA.cz, OTOP)
            val n = path4(sa[0], sa[1], sb[0], sb[1]).size; bot.held = B.COBBLE
            walkTo(sa[0] + .5, sa[1] + .5, WalkOpt(speed = 3.0, tol = .3, timeout = 12.0, y = OY))
            mark("brStart"); val per = max(1.4, (T("isleB") - 4 - simT) / n - 1.2)
            bridge(sa, sb, OTOP, per)
            mark("brEnd"); bot.held = "sword"
        } while (false)
        // chorus
        do {
            until(T("isleB"))
            mark("isleB"); bot.held = "sword"
            for (e in arrayOf(intArrayOf(50, 48), intArrayOf(57, 52), intArrayOf(45, 47), intArrayOf(56, 41))) { val m = spawnZombie(e[0] + .5, e[1] + .5, false, "ender"); m.home = P3(e[0] + .5, 0.0, e[1] + .5) }
            idle(T("chorus") - 18)
            mark("endermen")
            walkTo(52.5, 47.5, WalkOpt(speed = 2.6, timeout = 12.0))
            botFace(50.5, OTOP + 2.0, 48.5)
            until(T("chorus")); bot.look = null
            val order = intArrayOf(0, 3, 6, 9)
            for (k in order.indices) {
                val c = CHORUS.getOrNull(order[k]) ?: continue
                until(T("chorus") + k * 26); bot.held = "pickaxe"
                walkTo(c.x + .5, c.z - 1.6, WalkOpt(speed = 3.0, tol = .5, timeout = 12.0))
                if (k == 0) mark("chorus0")
                cutChorus(c)
                if (k == 1) {
                    mark("eatFruit"); bot.held = "chorus"; bot.swing = .6
                    wait(1.6)
                    val tp = CHORUS[(order[k] + 4) % CHORUS.size]; botTeleport(tp.x + .5, tp.z - 1.5); if (!FAST) sfx("tp"); mark("tpDone"); bot.held = "pickaxe"
                }
            }
            until(T("chorus") + 4 * 26)
            bot.held = "sword"; val sa2 = edgeCell(OB.cx, OB.cz, OC.cx, OC.cz, OTOP)
            walkTo(sa2[0] + .5, sa2[1] + .5, WalkOpt(speed = 3.4, tol = .4, timeout = 30.0, y = OY))
        } while (false)
        // bridge2
        do {
            until(T("br2") - 6)
            val sa = edgeCell(OB.cx, OB.cz, OC.cx, OC.cz, OTOP); val sb = edgeCell(OC.cx, OC.cz, OB.cx, OB.cz, OTOP)
            val n = path4(sa[0], sa[1], sb[0], sb[1]).size; bot.held = B.COBBLE
            walkTo(sa[0] + .5, sa[1] + .5, WalkOpt(speed = 3.0, tol = .3, timeout = 12.0, y = OY))
            mark("br2Start"); val per = max(1.2, (T("isleC") - 4 - simT) / n - 1.2)
            bridge(sa, sb, OTOP, per)
            mark("br2End"); bot.held = "sword"
        } while (false)
        // city
        do {
            until(T("isleC"))
            mark("isleC"); val P = SHPOS
            shT2 = spawnShulker(P[4][0], P[4][1], P[4][2]); shT1a = spawnShulker(P[2][0], P[2][1], P[2][2]); shT1b = spawnShulker(P[3][0], P[3][1], P[3][2]); shShip = spawnShulker(P[7][0], P[7][1], P[7][2])
            for (p in arrayOf(P[0], P[1], P[5], P[6])) spawnShulker(p[0], p[1], p[2])
            walkTo(T2.cx + .5, T2.cz + T2.half + 6.0, WalkOpt(speed = 3.0, timeout = 40.0, y = OY))
            botFace(T2.cx + .5, 48.0, T2.cz + .5)
            until(T("t2") - 12); bot.look = null
            walkTo(T2.cx + .5, T2.cz + T2.half + 1.5, WalkOpt(speed = 2.2, timeout = 12.0))
            mark("t2door")
            until(T("t2"))
            walkTo(T2.cx + .5, T2.cz + .5, WalkOpt(speed = 2.0, tol = .35, timeout = 8.0))
            mark("t2in"); val z0 = T2.cz - T2.half + 1
            walkTo(75.5, 70.5, WalkOpt(speed = 2.0, tol = .3, timeout = 6.0))
            walkTo(75.5, z0 + .5, WalkOpt(speed = 1.8, tol = .3, timeout = 6.0))
            walkTo(76.5, z0 + .5, WalkOpt(speed = 1.8, tol = .3, timeout = 6.0))
            walkTo(77.5, z0 + .5, WalkOpt(speed = 1.8, tol = .3, timeout = 6.0))
            mark("t2stairs")
            until(T("sh1") - 14)
            walkTo(77.5, 70.5, WalkOpt(speed = 1.6, tol = .3, timeout = 6.0, y = 44.02))
            mark("shSee"); botFace(76.5, 45.6, 70.5)
            until(T("sh1")); mark("sh1")
            fightShulker(shT2!!, 77.5, 70.5, 44.02, 6.0)
            mark("sh1k")
            idle(T("br3") - 18)
            walkTo(76.5, 70.5, WalkOpt(speed = 2.0, tol = .3, timeout = 6.0, y = 45.02))
            walkTo(78.5, 70.5, WalkOpt(speed = 2.0, tol = .3, timeout = 6.0, y = 45.02))
            mark("bridgeOut")
            until(T("br3"))
            for (x in 80..87) walkTo(x + .5, 70.5, WalkOpt(speed = 2.4, tol = .4, timeout = 6.0, y = 45.02))
            mark("bridgeEnd")
            walkTo(89.5, 70.5, WalkOpt(speed = 2.0, tol = .35, timeout = 6.0, y = 45.02))
            mark("t1in")
            until(T("t1") + 4); bot.spin = true
            until(T("sh2") - 10); bot.spin = false
            walkTo(91.5, 70.0, WalkOpt(speed = 2.0, tol = .4, timeout = 6.0, y = 45.02))
            botFace(94.5, 46.0, 68.5)
            until(T("sh2")); mark("sh2")
            fightShulker(shT1a!!, 93.0, 69.5, 45.02, 8.0)
            mark("sh2k")
            idle(T("climb") - 10)
            walkTo(89.5, 71.5, WalkOpt(speed = 2.0, tol = .3, timeout = 8.0, y = 45.02))
            until(T("climb"))
            val zz = T1.cz + T1.half - 1
            walkTo(89.5, zz + .5, WalkOpt(speed = 1.8, tol = .3, timeout = 6.0, y = 45.02))
            for (x in 90..93) walkTo(x + .5, zz + .5, WalkOpt(speed = 1.8, tol = .3, timeout = 6.0))
            mark("climbTop")
            walkTo(93.5, zz - .5, WalkOpt(speed = 1.8, tol = .3, timeout = 6.0, y = 50.02))
            until(T("sh3") - 8); botFace(90.5, 50.6, 72.5)
            until(T("sh3")); mark("sh3")
            fightShulker(shT1b!!, 92.0, 72.4, 50.02, 8.0)
            mark("sh3k")
            idle(T("eDoor") - 14)
            walkTo(94.5, 70.5, WalkOpt(speed = 2.4, tol = .4, timeout = 6.0, y = 50.02))
            walkTo(96.5, 70.5, WalkOpt(speed = 2.4, tol = .4, timeout = 6.0, y = 50.02))
            mark("eDoor")
            until(T("shipBr"))
            for (x in 98..106) walkTo(x + .5, 70.5, WalkOpt(speed = 2.4, tol = .4, timeout = 6.0, y = 50.02))
            mark("shipBridge")
            walkTo(SHIPX0 + 2.5, 70.5, WalkOpt(speed = 2.2, tol = .4, timeout = 8.0, y = 50.02))
            mark("shipIn")
            until(T("ship") + 4); bot.spin = true
            until(T("sh4") - 10); bot.spin = false
            walkTo(SHIPX0 + 6.5, 70.5, WalkOpt(speed = 2.2, tol = .4, timeout = 8.0, y = 50.02))
            until(T("sh4")); mark("sh4")
            fightShulker(shShip!!, 113.8, 70.8, 50.02, 8.0)
            mark("sh4k")
            idle(T("chests") - 12)
            walkTo(119.0, 70.5, WalkOpt(speed = 2.4, tol = .4, timeout = 10.0, y = 50.02))
            until(T("chests"))
            mark("chests"); botFace(120.5, 50.5, 69.5); bot.swing = .5
            wait(2.4)
            tq("ダイヤモンド", 3); inc("diamond", 3); botFace(120.5, 50.5, 71.5); bot.swing = .5
            wait(2.4)
            tq("金インゴット", 6); tq("エンチャントの本", 1); inc("gold", 6); bot.look = null
            val d = newDrop("elytra", ELX, ELY, ELZ); shDrop = d
            until(T("elytra") - 12); botFace(ELX, ELY, ELZ); mark("seeElytra")
            until(T("elytra")); bot.look = null
            walkTo(118.6, 70.5, WalkOpt(speed = 1.6, tol = .3, timeout = 6.0, y = 50.02))
            takeDrop(d); inv["elytra"] = 1; stats["elytra"] = 1; mark("gotElytra"); tq("エリトラ", 1)
            idle(T("equip") - 2)
            bot.held = null; bot.elytra = true; mark("equip")
            if (!FAST) { sfx("pearl"); fx.sparkBurst(bot.b.x, bot.b.y + 1.4, bot.b.z, doubleArrayOf(.8, .85, 1.0), 50, 3.0, .25, .8) }
            bot.held = "rocket"
            until(T("equip") + 16)
            walkTo(120.4, 70.5, WalkOpt(speed = 1.6, tol = .25, timeout = 6.0, y = 50.02))
            mark("bow"); botFace(126.0, 49.0, 70.5)
        } while (false)
        // flightA
        until(T("jump") - 6); bot.held = null; bot.look = null
        botFace(126.0, 49.0, 70.5)
        until(T("jump")); mark("jump")
        flyPath(FLA, T("flightAEnd") - T("jump") - 10, doubleArrayOf(.17, .36, .5, .66, .82))
        bot.held = "sword"; bot.elytra = true; mark("landA")
        walkTo(RETX + .5, RETZ + 3.2, WalkOpt(speed = 2.4, timeout = 8.0, y = OY))
        botFace(RETX + .5, OTOP + 3.0, RETZ + .5)
        until(T("gate2") - 4); bot.look = null
        walkTo(RETX + .5, RETZ + 1.4, WalkOpt(speed = 1.6, timeout = 8.0, y = OY))
        mark("gate2")
        // main island
        until(T("warp2")); dimSwitch(2)
        botTeleport(GATEX + .5, GATEZ - 3, STAND)
        bot.yaw = Math.PI; bot.held = "rocket"; bot.elytra = true; bot.look = null
        mark("main"); botFace(cx + .5, 60.0, cz + .5)
        until(T("flightB") - 6); bot.look = null
        until(T("flightB")); mark("flightB")
        flyPath(FLB, T("flightBEnd") - T("flightB") - 6, doubleArrayOf(.05, .14, .3, .55, .75))
        mark("landB"); bot.held = "sword"
        until(T("exitWalk")); mark("exitWalk")
        walkTo(cx + 4.5, cz + .5, WalkOpt(speed = 2.4, timeout = 10.0, y = STAND))
        botFace(cx + .5, ENDTOP + 4.4, cz + .5)
        idle(T("warp3") - 10)
        bot.look = null
        walkTo(cx + 1.5, cz + .5, WalkOpt(speed = 1.6, timeout = 8.0, y = STAND))
        mark("portalStep")
        // home
        until(T("warp3"))
        dimSwitch(0); botTeleport(45.5, 58.5); bot.yaw = Math.PI; bot.held = "pickaxe"; bot.tier = 3; bot.elytra = true; bot.look = null; mark("home")
        wait(5.0); bot.held = "pickaxe"
        walkTo(36.0, 56.0, WalkOpt(speed = 3.6, timeout = 20.0))
        mark("toFarm")
        // farm
        do {
            until(T("farm") - 2)
            val F = FARM; flatten(F[0] - 2, F[1] + 4, F[2] - 2, F[3] + 2, F[4]); val L = farmList(); val T0 = T("farm"); bot.held = "pickaxe"
            walkTo(F[0] - 1.5, F[2] + .5, WalkOpt(speed = 3.6, timeout = 14.0))
            mark("farm0")
            buildList(L[0], T0 + 8, T0 + 74, "pickaxe", 3.4); mark("tilled")
            buildList(L[2], T0 + 76, T0 + 92, "bucket", 3.2); mark("watered")
            buildList(L[1], T0 + 96, T0 + 160, "emerald", 3.4); mark("planted")
            buildList(L[3], T0 + 162, T0 + T("pen") - T("farm") - 8, B.COBBLE, 3.6)
            mark("farmDone"); bot.held = "pickaxe"
        } while (false)
        // pen
        do {
            until(T("pen") - 2)
            val P = PEN; flatten(P[0] - 2, P[1] + 2, P[2] - 2, P[3] + 2, P[4])
            val L = penList().sortedWith { a, b -> val dy = a.y - b.y; if (dy != 0) dy else { val v = JM.atan2(a.z - 63.0, a.x - 58.0) - JM.atan2(b.z - 63.0, b.x - 58.0); if (v < 0) -1 else if (v > 0) 1 else 0 } }
            walkTo(P[0] - 1.5, P[2] - 1.5, WalkOpt(speed = 3.6, timeout = 20.0))
            mark("pen0")
            buildList(L, T("pen") + 6, T("pen") + 86, B.PLANKS, 3.6)
            mark("penBuilt")
            val kinds = arrayOf("cow", "cow", "cow", "sheep", "sheep", "sheep", "pig", "pig")
            walkTo(58.5, P[2] - 1.5, WalkOpt(speed = 3.0, timeout = 10.0))
            for (i in kinds.indices) {
                val p = Pig(this@Part4, 56 + i % 4 * 1.5, 62 + JM.floorI(i / 4.0) * 2.5, kinds[i]); p.box = doubleArrayOf(P[0] + 1.5, P[1] - .5, P[2] + 1.5, P[3] - .5); pigs.add(p)
                if (!FAST) fx.sparkBurst(p.b.x, p.b.y + .8, p.b.z, doubleArrayOf(1.0, 1.0, .8), 14, 2.0, .2, .6)
            }
            tq("牛 ×3", 3); tq("羊 ×3", 3); tq("豚 ×2", 2); mark("animals"); bot.look = null
            wander(T("hall") - 6, 58.0, 57.0, 3.0, WanderOpt(speed = 2.4))
        } while (false)
        // hall
        do {
            until(T("hall") - 2)
            val S = STORE; flatten(S[0] - 2, S[1] + 2, S[2] - 2, S[3] + 3, S[4]); val L = hallList(); val T0 = T("hall")
            walkTo(38.5, S[3] + 3.5, WalkOpt(speed = 3.6, timeout = 30.0)); mark("hall0")
            buildList(L[0], T0 + 6, T0 + 50, B.QUARTZ, 3.6); mark("hallFloor")
            buildList(L[1], T0 + 52, T0 + 112, B.BRICK, 3.6); mark("hallWalls")
            walkTo(38.5, S[3] + 2.0, WalkOpt(speed = 3.0, timeout = 8.0))
            walkTo(38.5, S[3] - 1.5, WalkOpt(speed = 2.4, timeout = 8.0)); mark("hallIn")
            buildList(L[2], T0 + 114, T0 + 170, B.PLANKS, 3.8); mark("hallRoof")
            buildList(L[3], T0 + 172, T0 + 205, B.CHEST, 3.8); mark("hallDeco")
            walkTo(38.5, S[3] - 1.5, WalkOpt(speed = 2.4, timeout = 8.0))
            walkTo(38.5, S[3] + 3.5, WalkOpt(speed = 3.0, timeout = 8.0))
            bot.held = "pickaxe"
        } while (false)
        // pyramid
        until(T("pyr") - 2)
        flatten(PYRX - 6, PYRX + 6, PYRZ - 6, PYRZ + 6, PYRY); val PL = pyrList()
        walkTo(PYRX + .5, PYRZ - 5.5, WalkOpt(speed = 3.8, timeout = 30.0)); mark("pyr0")
        buildList(PL, T("pyr") + 6, T("fly2") - 30, B.IRONB, 3.6)
        mark("pyrDone"); bot.held = "pickaxe"
        walkTo(PYRX + .5, PYRZ + 4.5, WalkOpt(speed = 3.0, timeout = 12.0))
        botFace(PYRX + .5, PYRY + 4.0, PYRZ + .5)
        // fly2
        until(T("fly2") - 8); bot.held = "rocket"; bot.look = null
        walkTo(46.5, 70.5, WalkOpt(speed = 3.0, timeout = 12.0))
        botFace(46.0, 40.0, 50.0)
        until(T("fly2")); mark("fly2")
        flyPath(FL2, T("village") - T("fly2") - 6, doubleArrayOf(.02, .12, .28, .45, .6, .75))
        mark("landV")
        // village
        do {
            until(T("village") - 1)
            mark("village"); val Y = VILY
            villagers.clear()
            for (v in arrayOf(doubleArrayOf(110.5, 27.5), doubleArrayOf(114.5, 27.5), doubleArrayOf(107.5, 35.2), doubleArrayOf(117.5, 35.2), doubleArrayOf(112.5, 32.5))) { val m = spawnZombie(v[0], v[1], false, "villager"); m.home = P3(v[0], 0.0, v[1]); villagers.add(m) }
            bot.held = "pickaxe"; bot.elytra = true
            idle(T("village") + 22)
            mark("villageLook")
            walkTo(112.5, 27.0, WalkOpt(speed = 2.6, timeout = 10.0, y = Y + 1.02))
            villagers[0].face = true
            walkTo(111.5, 27.5, WalkOpt(speed = 2.0, timeout = 10.0))
            botFace(villagers[0].b.x, villagers[0].b.y + 1.4, villagers[0].b.z)
            until(T("village") + 46)
            mark("trade"); bot.held = "emerald"; bot.swing = .5
            wait(1.4)
            tq("エメラルド", 4); inc("emerald", 4); bot.swing = .5
            wait(2.0)
            tq("エメラルド", 3); inc("emerald", 3); bot.look = null
            val HH = arrayOf(intArrayOf(3, 60), intArrayOf(4, 112), intArrayOf(1, 162), intArrayOf(0, 208))
            for (k in HH.indices) {
                val h = VHOUSES[HH[k][0]]; val x0 = h[0]; val hz0 = h[1]; val dd = h[3]; val hcx = x0 + 2.5; val z1 = hz0 + dd - 1
                until(T("village") + HH[k][1]); bot.held = "pickaxe"
                walkTo(hcx, z1 + 1.4, WalkOpt(speed = 3.0, timeout = 16.0, y = Y + 1.02))
                if (k == 0) mark("house0")
                walkTo(hcx, z1 - .4, WalkOpt(speed = 1.6, timeout = 8.0, y = Y + 1.02))
                walkTo(hcx, hz0 + 1.8, WalkOpt(speed = 1.6, timeout = 8.0, y = Y + 1.02))
                bot.spin = true
                wait(6.0)
                bot.spin = false; botFace(x0 + 3.5, Y + 1.6, hz0 + 1.5); bot.swing = .4
                wait(2.5)
                bot.look = null
                walkTo(hcx, z1 + 1.4, WalkOpt(speed = 2.2, timeout = 10.0, y = Y + 1.02))
            }
            until(T("village") + 232)
            walkTo(119.5, 31.5, WalkOpt(speed = 3.0, timeout = 16.0, y = Y + 1.02))
            botFace(122.0, Y + 1.0, 31.0); mark("wheatField")
            idle(T("fly3") - 20)
            walkTo(108.5, 26.5, WalkOpt(speed = 3.0, timeout = 16.0, y = Y + 1.02))
            bot.held = "rocket"; botFace(100.0, 52.0, 36.0)
        } while (false)
        // fly3
        until(T("fly3")); mark("fly3")
        flyPath(FL3, T("prep") - T("fly3") - 6, doubleArrayOf(.03, .15, .35, .55, .7))
        mark("landArena")
        // prep
        until(T("prep") - 1)
        inv["skull"] = 3; bot.held = "pickaxe"; bot.elytra = true; flatten(ARX - 13, ARX + 13, ARZ - 13, ARZ + 8, 26); mark("prep")
        idle(T("prep") + 26)
        buildList(arenaLamps(), T("prep") + 30, T("build") - 30, B.COBBLE, 3.6)
        mark("arenaLit")
        walkTo(ARX + .5, ARZ + 5.5, WalkOpt(speed = 3.0, timeout = 16.0))
        bot.held = "skull"; botFace(ARX + .5, 28.0, ARZ + .5)
        // wither
        do {
            until(T("build"))
            mark("build"); val ax = ARX; val az = ARZ
            val SS = arrayOf(intArrayOf(ax, 27, az), intArrayOf(ax, 28, az), intArrayOf(ax - 1, 28, az), intArrayOf(ax + 1, 28, az))
            val KK = arrayOf(intArrayOf(ax - 1, 29, az), intArrayOf(ax, 29, az), intArrayOf(ax + 1, 29, az))
            walkTo(ax + .5, az + 3.4, WalkOpt(speed = 3.0, timeout = 12.0))
            bot.held = B.SOUL
            for (i in SS.indices) { until(T("build") + 3 + i * 4); botFace(SS[i][0] + .5, SS[i][1] + .5, SS[i][2] + .5); bot.swing = .3; wait(.5); placeB(SS[i][0], SS[i][1], SS[i][2], B.SOUL) }
            mark("soul"); bot.held = "skull"
            for (i in KK.indices) { until(T("build") + 22 + i * 8); botFace(KK[i][0] + .5, KK[i][1] + .5, KK[i][2] + .5); bot.swing = .3; wait(.5); placeB(KK[i][0], KK[i][1], KK[i][2], B.WSKULL); inc("skull", -1); if (i == 2) mark("skull3") }
            until(T("spawn") - 5); bot.held = "bow"
            walkTo(ax + .5, az + 14.0, WalkOpt(speed = 4.0, timeout = 14.0))
            botFace(ax + .5, 29.0, az + .5)
            until(T("spawn"))
            mark("spawn"); for (c in SS + KK) world.setB(c[0], c[1], c[2], 0)
            val w = spawnWither(ax + .5, 29.8, az + .5); w.hpFn = { witherHp(it) }; w.fireOK = false; w.R = 15.0; w.alt = 11.0; bossRef = w
            if (!FAST) sfx("roar")
            until(T("spawn") + 10)
            w.fireOK = true; mark("charged"); bot.aim = true
            var cd = 0.0; var nextMove = simT; var wp = 0
            while (simT < T("p2")) {
                botFace(w.b.x, w.b.y + 1, w.b.z); cd -= DT
                if (cd <= 0 && w.mode != "charge" && JM.hypot(w.b.x - bot.b.x, w.b.z - bot.b.z) < 60) { cd = 2.0; fireArrow(w, 0.0); inc("arrow", -1) }
                if (simT >= nextMove) { nextMove = simT + 6; val aa = wp * 2.3 + 1; wp++; bot.goal = Goal(ax + JM.cos(aa) * 13, az + JM.sin(aa) * 13 + 4, 3.4, .4); if (wp == 2) mark("p1b") }
                yield(Unit)
            }
            bot.goal = null; bot.aim = false; mark("armor"); w.armor = true; w.mode = "swoop"; bot.held = "sword"; var hit = 0.0
            while (simT < T("die")) {
                val dd = JM.hypot(w.b.x - bot.b.x, w.b.z - bot.b.z); botFace(w.b.x, w.b.y - .4, w.b.z)
                bot.goal = if (dd > 3.4) Goal(w.b.x, w.b.z, 3.6, 1.5) else null
                hit -= DT
                if (hit <= 0 && dd < 5 && Math.abs(w.b.y - bot.b.y) < 6) { hit = .9; bot.swing = .35; damageMob(w, 0.0, bot.b.x, bot.b.z); if (!FAST) fx.sparkBurst(w.b.x, w.b.y + 1, w.b.z, doubleArrayOf(.5, .6, 1.0), 12, 3.0, .25, .5) }
                yield(Unit)
            }
            bot.goal = null; mark("witherDead"); val sx = w.b.x; val sz = w.b.z; killMob(w, true); w.mode = "die"; w.fireOK = false; bossRef = null
            if (!FAST) { fx.sparkBurst(w.b.x, w.b.y + 2, w.b.z, doubleArrayOf(.5, .6, 1.0), 260, 14.0, .7, 1.6); sfx("boom") }
            bot.look = null
            until(T("star"))
            mark("star"); val px = clamp(sx, ax - 6.0, ax + 6.0); val pz = clamp(sz, az - 6.0, az + 6.0); val sd = newDrop("star", px, 27.8, pz); starDrop = sd
            walkTo(px + .5, pz + 3, WalkOpt(speed = 3.0, timeout = 14.0))
            bot.held = null
            walkTo(px, pz, WalkOpt(speed = 2.0, tol = .5, timeout = 8.0))
            takeDrop(sd); inv["star"] = 1; tq("ネザースター", 1); mark("gotStar"); bot.held = "star"
            until(T("toBeacon")); bot.held = "pickaxe"
            walkTo(PYRX + .5, PYRZ - 5.0, WalkOpt(speed = 4.0, timeout = 30.0))
            mark("atPyr")
        } while (false)
        // beacon
        until(T("craft")); mark("craft"); bot.held = "star"
        walkTo(PYRX - 3.5, PYRZ + .5, WalkOpt(speed = 2.2, timeout = 10.0))
        walkTo(PYRX - 2.5, PYRZ + .5, WalkOpt(speed = 1.6, timeout = 8.0))
        walkTo(PYRX - 1.5, PYRZ + .5, WalkOpt(speed = 1.6, timeout = 8.0))
        walkTo(PYRX + .5, PYRZ + 1.5, WalkOpt(speed = 1.6, timeout = 8.0))
        mark("onPyr"); bot.swing = .5
        wait(2.0)
        tq("ビーコン", 1); inv["star"] = 0; botFace(PYRX + .5, PYRY + 4.5, PYRZ + .5)
        until(T("beam") - 6)
        placeB(PYRX, PYRY + 4, PYRZ, B.BEACON); bcX = PYRX; bcY = PYRY + 4; bcZ = PYRZ; mark("beaconPlaced"); bot.held = null
        until(T("beam"))
        mark("beam"); if (!FAST) { sfx("portal"); fx.sparkBurst(PYRX + .5, PYRY + 5.0, PYRZ + .5, doubleArrayOf(.6, .9, 1.0), 160, 8.0, .5, 1.4) }
        bot.look = null; bot.spin = true
        until(T("cele")); bot.spin = false
        walkTo(PYRX + .5, PYRZ + 5.5, WalkOpt(speed = 2.6, timeout = 12.0))
        bot.held = "rocket"
        until(T("cele") + 6)
        mark("fly4")
        val fp = ArrayList<DoubleArray>(); fp.add(doubleArrayOf(PYRX + .5, 27.05, PYRZ + 6.0)); fp.addAll(ring(PYRX + .5, PYRZ + .5, 9.0, 36.0, 64.0, 1.57, 1.57 + 6.28 * 1.5, 18))
        fp.add(doubleArrayOf(34.0, 56.0, 66.0)); fp.add(doubleArrayOf(34.0, 40.0, 74.0)); fp.add(doubleArrayOf(42.0, 31.0, 70.0)); fp.add(doubleArrayOf(50.5, 27.4, 70.5))
        flyPath(fp, T("outro") - T("cele") - 24, doubleArrayOf(.04, .2, .4, .6))
        mark("landEnd"); bot.held = null
        walkTo(PYRX + .5, PYRZ + 5.5, WalkOpt(speed = 2.4, timeout = 10.0))
        botFace(PYRX + .5, PYRY + 8.0, PYRZ + .5)
        until(T("outro"))
        bot.look = null; bot.spin = true
    }

    // ---------- camera ----------
    private fun cyc(t: Double, t0: Double, len: Double, n: Int) = JM.floorI((t - t0) / len) % n
    private fun fl(v: Double) = JM.floorI(v).toString()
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
    fun flightCam(t: Double, t0: Double): Plan {
        val i = cyc(t, t0, 9.0, 6); val c = fl((t - t0) / 54)
        if (i == 0) return chasePlan("a0$c", 6.0, 2.2, 0.0, 6.0, 72.0)
        if (i == 1) return frontPlan("a1$c", 9.0, 1.4, 62.0)
        if (i == 2) return chasePlan("a2$c", 3.6, .6, 2.6, 8.0, 76.0)
        if (i == 3) return fpsFlight("a3$c")
        if (i == 4) return orbitPlan(bot.b.x, bot.b.y, bot.b.z, 9.0, 2.5, t * .5, .45, 0.0, t, 0.0, 66.0)
        return chasePlan("a5$c", 12.0, 5.0, -3.0, 4.0, 66.0)
    }

    override fun planCam(t: Double): Plan {
        val b = bot.b
        if (bot.flying) return planFlight(t)
        if (t < T("warp1")) return planEndMain(t)
        if (t < T("br1") - 4) return planArrive(t)
        if (t < T("isleB") - 8) return planBridge(t, T("br1"), "b1")
        if (t < T("chorus") - 18) {
            if (t < T("isleB") + 12) return orbitPlan(b.x, b.y, b.z, 9.0, 3.2, t * .2, .2, 0.0, t, 1.2, 64.0)
            return followPlan(5.0, 2.6, 1.6, 3.0, 66.0, "eb" + cyc(t, T("isleB"), 14.0, 3))
        }
        if (t < T("br2") - 6) return planChorus(t)
        if (t < T("isleC") - 6) return planBridge(t, T("br2"), "b2")
        if (t < T("t2") - 12) {
            if (t < T("isleC") + 34) { val k = sstep(T("isleC") - 6, T("isleC") + 34, t); return orbitPlan(92.0, 52.0, 70.0, lerp(52.0, 36.0, k), lerp(24.0, 12.0, k), .4, .09, T("isleC") - 6, t, 6.0, 60.0) }
            return followPlan(5.0, 2.6, 1.6, 4.0, 66.0, "cc" + cyc(t, T("isleC"), 12.0, 3))
        }
        if (t < T("warp2")) return planCity(t)
        if (t < T("warp3")) return planEndMain(t)
        return planOver(t)
    }
    fun planFlight(t: Double): Plan {
        val t0 = if (t < T("flightAEnd")) T("jump") else if (t < T("warp3")) T("flightB") else if (t < T("village")) T("fly2") else if (t < T("prep")) T("fly3") else T("cele")
        if (t - t0 < 8) return chasePlan("l" + jsNum(t0), 7.0, 2.4, 2.0, 8.0, 70.0)
        return flightCam(t, t0)
    }
    fun planEndMain(t: Double): Plan {
        val b = bot.b; val cx = ENDCX; val cz = ENDCZ; val top = ENDTOP.toDouble()
        if (t < T("warp1")) {
            if (t < T("wander")) { val k = sstep(0.0, T("wander"), t); return orbitPlan(b.x, b.y, b.z, lerp(14.0, 6.0, k), lerp(8.0, 2.6, k), 2.6, .12, 0.0, t, 1.4, 62.0) }
            if (t < T("gateWalk")) { val i2 = cyc(t, T("wander"), 13.0, 3)
                if (i2 == 0) return orbitPlan(cx, top + 3, cz, 13.0, 5.0, t * .15, .14, 0.0, t, 2.0, 62.0)
                return followPlan(5.0, 2.6, if (i2 == 1) 1.6 else -1.6, 3.0, 66.0, "w" + i2 + fl((t - T("wander")) / 40)) }
            if (t < T("gate") - 14) return followPlan(5.5, 2.8, 1.4, 4.0, 66.0, "gw")
            if (t < T("gate") + 6) { val k2 = sstep(T("gate") - 14, T("gate") + 6, t); return flyPlan(k2, GATEX - 8, top + 4, GATEZ - 8, GATEX - 4, top + 3, GATEZ - 3, GATEX + .5, top + 3, GATEZ + .5, 58.0, "gate") }
            return followPlan(3.4, 1.8, 0.0, 2.4, 68.0, "gin")
        }
        if (t < T("flightB")) {
            if (t < T("warp2") + 16) return orbitPlan(b.x, b.y, b.z, 5.0, 2.0, 3.1, .2, T("warp2"), t, 1.5, 62.0)
            return followPlan(4.0, 2.2, 1.6, 3.0, 66.0, "m" + cyc(t, T("warp2"), 8.0, 2))
        }
        if (t < T("exitWalk")) return followPlan(4.5, 2.4, 1.6, 3.0, 66.0, "lb")
        if (t < T("warp3") - 12) {
            val i = cyc(t, T("exitWalk"), 12.0, 3)
            if (i == 0) return orbitPlan(cx, top + 4, cz, 12.0, 4.0, t * .2, .15, 0.0, t, 1.0, 62.0)
            if (i == 1) return followPlan(4.4, 2.4, 1.6, 3.0, 66.0, "x1")
            return orbitPlan(b.x, b.y, b.z, 6.0, 2.4, t * .3, .2, 0.0, t, 1.4, 62.0)
        }
        return followPlan(3.6, 1.8, 0.0, 2.4, 68.0, "exit")
    }
    fun planArrive(t: Double): Plan {
        val b = bot.b
        if (t < T("arrA") + 22) { val k = sstep(T("arrA"), T("arrA") + 22, t); return orbitPlan(b.x, b.y, b.z, lerp(6.0, 16.0, k), lerp(2.4, 9.0, k), .6, .16, T("warp1"), t, lerp(1.4, 3.0, k), 64.0) }
        val i = cyc(t, T("arrA") + 22, 10.0, 2)
        if (i == 0) return flyPlan(sstep(0.0, 1.0, ((t - T("arrA") - 22) % 10) / 10), b.x - 8, b.y + 4, b.z + 10, b.x - 8, b.y + 4, b.z - 4, 50.0, 44.0, 46.0, 66.0, "ar" + fl(t / 20))
        return followPlan(5.0, 2.6, 1.6, 3.0, 66.0, "aw" + fl(t / 20))
    }
    fun planBridge(t: Double, t0: Double, key: String): Plan {
        val b = bot.b; val i = cyc(t, t0 - 4, 13.0, 4); val c = fl((t - t0) / 52)
        if (i == 0) return followPlan(4.4, 2.6, 1.4, 3.0, 66.0, key + "0" + c)
        if (i == 1) return orbitPlan(b.x, b.y, b.z, 5.0, 1.8, t * .3, .3, 0.0, t, .8, 66.0)
        if (i == 2) return fpsPlan(76.0, key + "f" + c)
        return followPlan(7.0, 3.8, -3.0, 4.0, 64.0, key + "3" + c)
    }
    fun planChorus(t: Double): Plan {
        val b = bot.b; val i = cyc(t, T("chorus") - 18, 11.0, 4); val c = fl((t - T("chorus")) / 44)
        if (i == 0) return followPlan(4.6, 2.2, 1.6, 3.0, 66.0, "ch0$c")
        if (i == 1) return orbitPlan(b.x, b.y + 1, b.z, 5.5, 2.4, t * .3, .28, 0.0, t, 2.0, 64.0)
        if (i == 2) return fpsPlan(74.0, "ch2$c")
        return followPlan(7.0, 5.0, -2.5, 3.0, 62.0, "ch3$c")
    }
    fun planCity(t: Double): Plan {
        val b = bot.b
        var sh: Shulker? = null; var key = ""
        val rows = arrayOf(
            arrayOf<Any?>(T("sh1"), T("sh1") + 46, shT2, "1", doubleArrayOf(75.5, 46.3, 69.6)), arrayOf<Any?>(T("sh2"), T("sh2") + 60, shT1a, "2", doubleArrayOf(89.6, 47.4, 71.4)),
            arrayOf<Any?>(T("sh3"), T("sh3") + 60, shT1b, "3", doubleArrayOf(94.6, 52.2, 69.2)), arrayOf<Any?>(T("sh4"), T("sh4") + 50, shShip, "4", doubleArrayOf(110.2, 52.2, 68.2)))
        for (r in rows) { val s = r[2] as Shulker?; if (t >= (r[0] as Double) - 6 && t < (r[1] as Double) && s != null && s.alive()) { sh = s; key = r[3] as String; fightP = r[4] as DoubleArray } }
        if (sh != null) {
            val i = cyc(t, T("sh1"), 7.0, 3)
            if (i == 2) return fpsPlan(76.0, "sp$key")
            camP.set(fightP[0], fightP[1], fightP[2]); camL.set((b.x + sh.b.x) / 2, (b.y + sh.b.y) / 2 + .9, (b.z + sh.b.z) / 2)
            return Plan("sc$key$i", 64.0)
        }
        if (t < T("sh1") - 6) { if (t < T("t2") + 14) return followPlan(5.0, 2.8, 1.4, 4.0, 66.0, "t2a" + cyc(t, T("t2"), 12.0, 3)); return fpsPlan(78.0, "t2f") }
        if (t < T("br3") - 8) return fpsPlan(78.0, "t2g")
        if (t < T("br3") + 30) return followPlan(4.6, 2.6, 1.6, 3.4, 66.0, "t2b" + cyc(t, T("br3"), 10.0, 3))
        if (t < T("eDoor")) return followPlan(4.8, 2.6, 1.2, 3.0, 68.0, "t1" + cyc(t, T("br3"), 10.0, 3))
        if (t < T("ship") + 6) return followPlan(4.8, 2.6, 1.6, 3.4, 66.0, "sb" + cyc(t, T("eDoor"), 11.0, 3))
        if (t < T("chests") - 10) return orbitPlan(114.0, 52.0, 70.0, 16.0, 6.0, t * .1, .1, 0.0, t, 1.0, 62.0)
        if (t < T("elytra") - 6) return followPlan(3.8, 2.2, 1.4, 2.6, 68.0, "lt" + cyc(t, T("chests"), 10.0, 3))
        if (t < T("equip") - 6) {
            val d = shDrop
            if (d != null && !d.got) { camP.set(ELX - 3, ELY + 1.2, ELZ + 2.4); camL.set(ELX, ELY, ELZ); return Plan("ely", 50.0) }
            return followPlan(3.6, 2.0, 1.2, 2.4, 70.0, "gl" + cyc(t, T("elytra"), 5.0, 3))
        }
        if (t < T("jump") - 4) {
            val i = cyc(t, T("equip") - 6, 10.0, 3)
            if (i == 0) return orbitPlan(b.x, b.y + .6, b.z, 3.8, 1.6, t * .5, .5, 0.0, t, 1.0, 60.0)
            return followPlan(4.4, 2.0, 1.8, 3.0, 66.0, "eq$i")
        }
        camP.set(b.x + 8, b.y + 2.4, b.z - 6); camL.set(b.x - 2, b.y + 1.4, b.z); return Plan("bow", 56.0)
    }
    fun planOver(t: Double): Plan {
        if (t < T("farm")) {
            if (t < T("home") + 14) return orbitPlan(46.0, PAD_Y + 8.0, 52.0, lerp(26.0, 16.0, sstep(T("home"), T("home") + 14, t)), 12.0, .4, .1, T("warp3"), t, 3.0, 62.0)
            return followPlan(5.0, 2.8, 1.6, 4.0, 66.0, "ho")
        }
        if (t < T("pen")) return buildCam(t, T("farm"), 35.0, 27.0, 62.0, 15.0, 8.0)
        if (t < T("hall")) return buildCam(t, T("pen"), 58.0, 27.0, 63.0, 15.0, 8.0)
        if (t < T("pyr")) { if (t > T("hall") + 112 && t < T("hall") + 175) return roofCam(t); return buildCam(t, T("hall"), 38.5, 28.0, 34.0, 17.0, 9.0) }
        if (t < T("fly2")) return buildCam(t, T("pyr"), 46.0, 28.0, 64.0, 14.0, 7.0)
        if (t < T("fly3")) return planVillage(t)
        if (t < T("prep")) return followPlan(4.4, 2.4, 1.4, 3.0, 66.0, "p0")
        return planWither(t)
    }
    fun roofCam(t: Double): Plan {
        val b = bot.b; val i = cyc(t, T("hall") + 112, 12.0, 3); val c = fl((t - T("hall")) / 36)
        if (i == 0) { camP.set(38.5, 44.0, 34.5); camL.set(b.x, b.y + 1, b.z); return Plan("rf0$c", 60.0) }
        if (i == 1) return orbitPlan(38.5, 28.0, 34.0, 17.0, 8.0, t * .2, .14, 0.0, t, 3.0, 60.0)
        camP.set(b.x + 3, b.y + 10, b.z + 6); camL.set(b.x, b.y, b.z); return Plan("rf2$c", 58.0)
    }
    fun buildCam(t: Double, t0: Double, cx: Double, cy: Double, cz: Double, r: Double, h: Double): Plan {
        val b = bot.b; val i = cyc(t, t0, 12.0, 5); val c = fl((t - t0) / 60)
        if (i == 0) return orbitPlan(cx, cy, cz, r, h, t * .12, .13, 0.0, t, 1.0, 62.0)
        if (i == 1) return followPlan(5.0, 3.0, 2.0, 3.0, 66.0, "bd1$c")
        if (i == 2) { camP.set(b.x + 4, b.y + 13, b.z + 6); camL.set(b.x, b.y, b.z); return Plan("bd2$c", 56.0) }
        if (i == 3) return fpsPlan(74.0, "bd3$c")
        return followPlan(4.4, 2.2, -1.8, 3.0, 68.0, "bd4$c")
    }
    fun planVillage(t: Double): Plan {
        if (t < T("village") + 12 && !bot.flying) return orbitPlan(112.0, 30.0, 28.0, lerp(24.0, 12.0, sstep(T("village"), T("village") + 14, t)), lerp(12.0, 5.0, sstep(T("village"), T("village") + 14, t)), 1.2, .12, T("village"), t, 2.0, 60.0)
        val i = cyc(t, T("village"), 12.0, 4); val c = fl((t - T("village")) / 48)
        if (i == 0) return orbitPlan(112.0, 30.0, 28.0, 15.0, 6.0, t * .12, .12, 0.0, t, 2.0, 62.0)
        if (i == 1) return followPlan(4.4, 2.2, 1.4, 3.0, 66.0, "vl1$c")
        if (i == 2) return fpsPlan(72.0, "vl2$c")
        return followPlan(3.4, 1.8, -1.5, 2.6, 68.0, "vl3$c")
    }
    fun planWither(t: Double): Plan {
        val w = wither; val ax = ARX.toDouble(); val az = ARZ.toDouble(); val px = PYRX + .5; val pz = PYRZ + .5
        if (t < T("build")) return followPlan(4.6, 2.4, 1.4, 3.0, 66.0, "pr" + cyc(t, T("prep"), 13.0, 3))
        if (t < T("spawn") - 8) {
            val i = cyc(t, T("build"), 12.0, 3); val c = fl((t - T("build")) / 36)
            if (i == 0) return aimPlan(ax + .5, 28.5, az + .5, "bw$c", 5.0, 2.6, 2.2, 56.0)
            if (i == 1) return orbitPlan(ax + .5, 28.0, az + .5, 8.0, 3.4, t * .3, .25, 0.0, t, 1.2, 60.0)
            return followPlan(4.0, 2.2, 1.6, 2.4, 68.0, "bw2$c")
        }
        if (t < T("spawn") + 14) { val k = sstep(T("spawn") - 8, T("spawn") + 14, t); return orbitPlan(ax + .5, 31.0, az + .5, lerp(22.0, 13.0, k), lerp(6.0, 10.0, k), 1.2, .17, T("spawn") - 8, t, 5.0, 60.0) }
        if (t < T("p2")) {
            if (w == null) return followPlan(4.0, 2.2, 0.0, 3.0, 66.0, "wf")
            val i = cyc(t, T("spawn") + 14, 10.0, 5)
            if (i == 0) return aimPlan(w, "w0", 6.0, 2.8, 2.0, 60.0)
            if (i == 1) return orbitPlan(ax + .5, 30.0, az + .5, 26.0, 10.0, t * .15, .12, 0.0, t, 8.0, 62.0)
            if (i == 2) return fpsPlan(70.0, "w2")
            if (i == 3) return battlePlan(w, "w3", 5.0, 2.6, 2.0)
            return aimPlan(w, "w4", 9.0, 4.0, -3.0, 58.0)
        }
        if (t < T("die")) {
            if (w == null) return followPlan(4.0, 2.2, 0.0, 3.0, 66.0, "wm")
            val i = cyc(t, T("p2"), 9.0, 4)
            if (t < T("p2") + 12) return orbitPlan(w.b.x, w.b.y, w.b.z, 16.0, 5.0, 1.4, .2, T("p2"), t, 1.0, 62.0)
            if (i == 0) return aimPlan(w, "m0", 4.5, 2.2, 2.0, 62.0)
            if (i == 1) return battlePlan(w, "m1", 4.0, 2.4, -2.0)
            if (i == 2) return fpsPlan(76.0, "m2")
            return orbitPlan(w.b.x, w.b.y, w.b.z, 12.0, 3.0, t * .3, .3, 0.0, t, 1.0, 64.0)
        }
        if (t < T("star")) { val k = sstep(T("die"), T("star"), t); val dx = w?.b?.x ?: ax; val dy = w?.b?.y ?: 30.0; val dz = w?.b?.z ?: az; return orbitPlan(dx, dy, dz, lerp(14.0, 24.0, k), lerp(4.0, 12.0, k), .5, .22, T("die"), t, 1.0, 60.0) }
        if (t < T("toBeacon")) return followPlan(3.6, 2.0, 1.4, 2.6, 68.0, "st" + cyc(t, T("star"), 8.0, 3))
        if (t < T("craft")) return followPlan(5.0, 2.6, 1.6, 3.0, 66.0, "tb" + cyc(t, T("toBeacon"), 12.0, 3))
        if (t < T("beam") - 8) { val i = cyc(t, T("craft"), 10.0, 3)
            if (i == 0) return followPlan(3.6, 2.2, 1.6, 2.6, 68.0, "cr0")
            if (i == 1) return orbitPlan(px, 31.0, pz, 7.0, 3.0, t * .3, .28, 0.0, t, .6, 58.0)
            return fpsPlan(72.0, "cr2") }
        if (t < T("beam") + 26) { val k = sstep(T("beam") - 8, T("beam") + 26, t); return flyPlan(k, PYRX + 9.0, 29.0, PYRZ + 9.0, PYRX + 13.0, 36.0, PYRZ + 13.0, px, lerp(32.0, 70.0, k), pz, lerp(58.0, 66.0, k), "bm") }
        if (t < T("cele")) return orbitPlan(px, 34.0, pz, lerp(14.0, 20.0, sstep(T("beam"), T("cele"), t)), 8.0, .8, .16, T("beam"), t, 14.0, 66.0)
        if (t < T("outro")) return planFlight(t)
        return orbitPlan(px, 40.0, pz, lerp(26.0, 38.0, sstep(T("outro"), T("end"), t)), 20.0, 2.0, .05, T("outro"), t, 18.0, 64.0)
    }

    override fun hotbar(t: Double): Hotbar {
        val sel = when (val h = bot.held) { "pickaxe" -> 0; "sword" -> 1; "bow" -> 2; "torch" -> 3; "rocket" -> 5; "elytra" -> 6; "emerald", "chorus" -> 7; "skull", "star" -> 8; is String -> -1; B.OBS -> 4; else -> 3 }
        return Hotbar(arrayOf("ツルハシ", "剣", "弓", "丸石", "矢", "ロケット", "エリトラ", "エメラルド", "頭"),
            IntArray(9) { s -> if (s == 0) 3 else if (s == 1) 2 else 0 },
            intArrayOf(0, 0, 0, inv["cobble"] ?: 0, inv["arrow"] ?: 0, inv["rocket"] ?: 0, if ((inv["elytra"] ?: 0) > 0) 1 else 0, inv["emerald"] ?: 0, inv["skull"] ?: 0), sel)
    }
    override fun bossBar(t: Double): Pair<String, Double>? { val br = bossRef ?: return null; return if (br.alive()) bossName to maxOf(0.0, br.hp / br.maxHp) else null }

    override fun moodAt(t: Double): String {
        if (t < T("warp1")) return "ender"
        if (t < T("br1")) return "wonder"
        if (t < T("isleC")) return if (t < T("chorus") - 18) "calm" else "wonder"
        if (t < T("jump")) {
            if ((t >= T("sh1") - 8 && t < T("sh1") + 50) || (t >= T("sh2") - 6 && t < T("sh2") + 62) || (t >= T("sh3") - 6 && t < T("sh3") + 62) || (t >= T("sh4") - 6 && t < T("sh4") + 52)) return "battle"
            return if (t < T("t2")) "ender" else "cave"
        }
        if (t < T("warp2")) return "soar"; if (t < T("flightB")) return "ender"; if (t < T("exitWalk")) return "soar"; if (t < T("warp3")) return "ender"
        if (t < T("home") + 16) return "calm"; if (t < T("hall")) return "build"; if (t < T("fly2")) return "calm"; if (t < T("village")) return "soar"
        if (t < T("fly3")) return "calm"; if (t < T("prep")) return "soar"; if (t < T("spawn") - 10) return "night"; if (t < T("die")) return "boss"
        if (t < T("beam")) return "night"; if (t < T("outro")) return "soar"; return "victory"
    }
}

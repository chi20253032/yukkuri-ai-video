package com.mintplay.mcultimate.engine

import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/** PART 5 「海と古代都市編」: ocean monument, woodland mansion, village raid, the ancient city and the warden, the ring race. */
class Part5(world: World, gen: JSONObject, fx: Fx) : Sim45(world, gen, fx) {
    val TL = HashMap<String, Double>().also { m -> val o = gen.getJSONObject("TL"); o.keys().forEach { m[it] = o.getDouble(it) } }
    fun T(k: String) = TL[k]!!

    private val OCo = gen.getJSONObject("OC")
    val OCSEA = OCo.getDouble("sea"); val OCCX = OCo.getDouble("cx"); val OCCZ = OCo.getDouble("cz")
    val OCSPAWNS = OCo.getJSONArray("spawns").let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { p -> doubleArrayOf(p.getDouble(0), p.getDouble(1), p.getDouble(2)) } } }
    val ELX = OCo.getJSONObject("elder").getDouble("x"); val ELY = OCo.getJSONObject("elder").getDouble("y"); val ELZ = OCo.getJSONObject("elder").getDouble("z")
    private fun lampsOf(a: org.json.JSONArray) = (0 until a.length()).map { a.getJSONObject(it).let { o -> Lamp(o.getInt("x"), o.getInt("y"), o.getInt("z"), o.getDouble("r")) } }
    val OCLAMPS = lampsOf(OCo.getJSONArray("lamps"))
    val FMY = gen.getJSONObject("FM").getInt("y")
    val MANSLAMPS = gen.getJSONObject("MANS").getJSONArray("lamps").let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { l -> Lamp(l.getInt(0), l.getInt(1), l.getInt(2), l.getDouble(3)) } } }
    private val DCo = gen.getJSONObject("DC")
    val DCFY = DCo.getInt("fy"); val DCLAMPS = lampsOf(DCo.getJSONArray("lamps"))
    val DCWX = DCo.getJSONObject("warden").getDouble("x"); val DCWZ = DCo.getJSONObject("warden").getDouble("z")
    val DCAX = DCo.getJSONObject("arr").getDouble("x"); val DCAZ = DCo.getJSONObject("arr").getDouble("z")
    val SHRIEK = DCo.getJSONArray("shriekers").let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> doubleArrayOf(o.getDouble("x"), o.getDouble("y"), o.getDouble("z")) } } }
    class Sensor(val x: Double, val y: Double, val z: Double) { var cd = 0.0 }
    val SENS = DCo.getJSONArray("sens").let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Sensor(o.getDouble("x"), o.getDouble("y"), o.getDouble("z")) } } }
    val PAD = gen.getJSONObject("PAD").let { intArrayOf(it.getInt("x0"), it.getInt("x1"), it.getInt("z0"), it.getInt("z1"), it.getInt("y")) }
    val RCX = gen.getJSONObject("RACE").getDouble("cx"); val RCZ = gen.getJSONObject("RACE").getDouble("cz"); val RR = gen.getJSONObject("RACE").getDouble("R")
    val PYRX = gen.getJSONObject("PYR").getInt("cx"); val PYRZ = gen.getJSONObject("PYR").getInt("cz"); val PYRY = gen.getJSONObject("PYR").getInt("y")
    val LAMPS0 = lampsOf(gen.getJSONArray("lampsBase").getJSONArray(0))

    val critters = ArrayList<Fish>(); val guardians = ArrayList<Guardian>(); val golems = ArrayList<Golem>(); val wardens = ArrayList<Warden>()
    val fangs = ArrayList<Fang>(); val pulses = ArrayList<Pulse>(); val rings = ArrayList<RaceRing>()
    class LampPost(val x: Int, val z: Int) { var built = false }
    val LS = ArrayList<LampPost>(); private var lsPh = -1; private var sensG: Int? = null

    override val hideBodyFps = true
    override fun camSolid(x: Int, y: Int, z: Int): Boolean = B.SOLID[getB(x, y, z)] == 1

    init { mkBot(); addRoot(beamM); addRoot(beamIn) }
    private fun inc(k: String, n: Int = 1) { inv[k] = (inv[k] ?: 0) + n }

    override fun resetExtra() {
        lampsExtra.clear(); lamps.clear(); LAMPS0.forEach { lamps.add(it) }
        guardians.clear(); clearWardens()
        drops.forEach { roots.remove(it.m) }; drops.clear()
        clearCritters(); clearGolems(); clearFangs(); clearPulses(); clearRings()
        curseT = 0.0; darkT = 0.0; totemFx = 0.0; LS.clear(); lsPh = -1
        SENS.forEach { it.cd = 0.0 }
        bcX = PYRX; bcY = PYRY + 4; bcZ = PYRZ; beamM.visible = false; beamIn.visible = false
        inv.clear()
        inv["cobble"] = 60; inv["iron"] = 6; inv["diamond"] = 5; inv["arrow"] = 320; inv["rocket"] = 24; inv["elytra"] = 1
        for (k in listOf("obs", "eye", "emerald", "skull", "shell", "fruit", "star", "gold", "totem", "prism", "sponge")) inv[k] = 0
        rngS = Mulberry(5151)
        botReset(45.5, 57.5); bot.swim = false; bot.healT = 0.0
        dimSwitch(0)
    }

    override fun stepExtra(dt: Double) {
        for (g in golems) g.step(dt)
        for (c in critters) c.step(simClock)
        fireballStep(); dropStep(); fangStep(); pulseStep(); ringStep(); sensorWatch(); lampShowStep()
        for (q in rings) if (q.on && !q.hit && bot.flying && JM.hypot(bot.b.x - q.x, bot.b.y - q.y, bot.b.z - q.z) < 7) ringPass(q)
        for (i in rings.indices) if (!rings[i].on && simT >= T("rings") + i * 7.5) ringShow(rings[i])
        beaconStep(if (world.DIM == 0) 1.0 else 0.0)
        if (curseT > 0) curseT -= dt; if (darkT > 0) darkT -= dt; if (totemFx > 0) totemFx -= dt
    }

    fun dimSwitch(d: Int) {
        world.setDim(d)
        pigs.forEach { removeEnt(it.ent) }; pigs.clear()
        lamps.clear()
        when (d) { 0 -> { LAMPS0.forEach { lamps.add(it) }; lampsExtra.forEach { lamps.add(it) } }; 1 -> lamps.addAll(OCLAMPS); 2 -> lamps.addAll(DCLAMPS); 3 -> lamps.addAll(MANSLAMPS) }
    }

    // ---------- entities ----------
    fun spawnSchool(cx: Double, cy: Double, cz: Double, n: Int, r: Double) {
        val cols = intArrayOf(0xf0a030, 0xe86020, 0x60b0ff, 0xe8e0a0, 0xd04070)
        for (i in 0 until n) {
            val x = cx + (rngS.next() - .5) * 4; val y = cy + (rngS.next() - .5) * 3; val z = cz + (rngS.next() - .5) * 4; val rr = r * (.7 + rngS.next() * .6); val sp = .28 + rngS.next() * .12
            val col = cols[JM.floorI(rngS.next() * 5)]; val ph = rngS.next() * 6.28
            val c = Fish(x, y, z, rr, sp, col, 1.0, ph); addRoot(c.root); critters.add(c)
        }
    }
    fun spawnDolphin(cx: Double, cy: Double, cz: Double, r: Double, ph: Double) { val c = Fish(cx, cy, cz, r, .16, 0x7a8aa0, 3.2, ph, "dolphin"); addRoot(c.root); critters.add(c) }
    fun clearCritters() { critters.forEach { roots.remove(it.root) }; critters.clear() }
    fun spawnGuardian(x: Double, y: Double, z: Double, elder: Boolean): Guardian { val g = Guardian(this, x, y, z, elder); mobs.add(g); guardians.add(g); if (!FAST) fx.sparkBurst(x, y, z, doubleArrayOf(.7, 1.0, .9), 16, 2.0, .2, .6); return g }
    fun spawnIllager(kind: String, x: Double, z: Double, y: Double?): Illager { val m = Illager(this, kind, x, z, y); mobs.add(m); if (!FAST) fx.burst(x, (y ?: groundY(x, z)) + 1, z, doubleArrayOf(.5, .45, .4), 10, 2.0, .14, .6, -2.0); return m }
    fun spawnVex(x: Double, y: Double, z: Double): Illager { val m = Illager(this, "vex", x, z, y); m.fireOK = true; mobs.add(m); return m }
    fun spawnGolem(x: Double, z: Double, hx: Double, hz: Double): Golem { val g = Golem(this, x, z); g.home = P3(hx, 0.0, hz); golems.add(g); if (!FAST) fx.sparkBurst(x, g.b.y + 1.5, z, doubleArrayOf(1.0, 1.0, .8), 20, 2.0, .2, .5); return g }
    fun clearGolems() { golems.forEach { removeEnt(it.ent) }; golems.clear() }
    fun spawnWarden(x: Double, z: Double): Warden { val w = Warden(this, x, z); mobs.add(w); wardens.add(w); return w }
    fun wardenEmerge(w: Warden) { w.mode = "emerge"; w.emerge = 0.0; if (!FAST) { sfx("roar"); fx.sparkBurst(w.b.x, w.b.y + .5, w.b.z, doubleArrayOf(.2, .9, 1.0), 60, 5.0, .3, 1.0) } }
    fun clearWardens() { for (w in wardens) { val i = mobs.indexOf(w); if (i >= 0) { removeEnt(w.ent); roots.remove(w.beam); mobs.removeAt(i) } }; wardens.clear() }
    fun isFoe(m: Mob) = m.alive() && ILG.containsKey(m.kind)
    fun clearFoes() { for (m in ArrayList(mobs)) if (m.alive() && ILG.containsKey(m.kind)) killMob(m, true) }

    fun mkFang(x: Double, y: Double, z: Double, t0: Double) {
        val g = Obj(); g.add(bmesh(.18, .7, .18, 0xf4f0e0, -.2, .35, 0.0)); g.add(bmesh(.18, .7, .18, 0xf4f0e0, .2, .35, 0.0)); g.add(bmesh(.18, .7, .18, 0xf4f0e0, 0.0, .35, .2))
        g.pos.set(x, y - .8, z); g.visible = false; addRoot(g); fangs.add(Fang(g, x, y, z, t0))
    }
    fun fangStep() {
        for (i in fangs.indices.reversed()) {
            val f = fangs[i]; val u = simT - f.t0
            if (u < 0) continue
            if (u > 1.1) { roots.remove(f.m); fangs.removeAt(i); continue }
            f.m.visible = true; val k = if (u < .3) u / .3 else (if (u < .8) 1.0 else 1 - (u - .8) / .3); f.m.pos.y = f.y - .8 + k * .85
            if (!f.hit && u > .25 && u < .5) { f.hit = true; if (JM.hypot(bot.b.x - f.x, bot.b.z - f.z) < 1.1 && Math.abs(bot.b.y - f.y) < 1.6) hurtBot(3.0, f.x, f.z); if (!FAST) fx.burst(f.x, f.y, f.z, doubleArrayOf(.95, .95, .85), 6, 1.6, .12, .4, -6.0) }
        }
    }
    fun clearFangs() { fangs.forEach { roots.remove(it.m) }; fangs.clear() }

    fun sculkPulse(x: Double, y: Double, z: Double, col: Int, big: Boolean) {
        val mat = glowMat(col).apply { transparent = true; opacity = .8; doubleSide = true; depthWrite = false; additive = true }
        val m = ringMesh(.475, .075, 24, mat); m.rot.x = -Math.PI / 2; m.pos.set(x, y + .08, z); addRoot(m); pulses.add(Pulse(m, mat, simT, if (big) 3.0 else 1.0))
        if (!FAST) fx.sparkBurst(x, y + .5, z, doubleArrayOf(.3, .9, 1.0), if (big) 40 else 12, if (big) 4.0 else 1.5, .2, .7)
    }
    fun pulseStep() {
        for (i in pulses.indices.reversed()) { val p = pulses[i]; val k = (simT - p.t0) / (1.1 * p.big)
            if (k >= 1) { roots.remove(p.m); pulses.removeAt(i); continue }
            val s = 1 + k * 8 * p.big; p.m.scale.set(s, s, s); p.mat.opacity = .8 * (1 - k) }
    }
    fun clearPulses() { pulses.forEach { roots.remove(it.m) }; pulses.clear() }

    fun mkRing(x: Double, y: Double, z: Double, tx: Double, ty: Double, tz: Double, r: Double, col: Int): RaceRing {
        val mat = glowMat(col).apply { transparent = true; opacity = .9 }
        val g = ringMesh(r, .7, 28, mat); g.pos.set(x, y, z); g.lookAt(x + tx, y + ty, z + tz); g.visible = false; addRoot(g)
        val q = RaceRing(g, mat, x, y, z, r); rings.add(q); return q
    }
    fun ringShow(q: RaceRing) { if (q.on) return; q.on = true; q.m.visible = true; q.t0 = simT; if (!FAST) fx.sparkBurst(q.x, q.y, q.z, doubleArrayOf(.5, .95, 1.0), 50, 5.0, .3, .8) }
    fun ringPass(q: RaceRing) { if (q.hit) return; q.hit = true; q.t0 = simT; q.mat.color.copy(hexColor(0xffe060)); if (!FAST) { fx.sparkBurst(q.x, q.y, q.z, doubleArrayOf(1.0, .9, .4), 80, 7.0, .35, .9); sfx("diamond") } }
    fun ringStep() { for (i in rings.indices) { val q = rings[i]; if (!q.on) continue; val k = simT - q.t0; val s = if (q.hit) 1 + max(0.0, .5 - k) * .8 else 1 + JM.sin(simClock * 3 + i) * .03; q.m.scale.set(s, s, s); q.m.rot.z += .01 } }
    fun clearRings() { rings.forEach { roots.remove(it.m) }; rings.clear() }

    fun sensorWatch() {
        val g = JM.floorI(simT / 5)
        if (world.DIM == 2 && simT >= T("city") && g != sensG) { sensG = g; if (g % 2 == 0) sculkPulse(64.5, DCFY.toDouble(), 70.5, 0xb07cff, true) }
        if (world.DIM != 2) return
        for (s in SENS) {
            if (s.cd > 0) { s.cd -= DT; continue }
            if (Math.abs(s.x - bot.b.x) < 4.6 && Math.abs(s.z - bot.b.z) < 4.6 && Math.abs(bot.b.y - s.y) < 3) { s.cd = 7.0; sculkPulse(s.x, s.y, s.z, 0x40e0ff, false); if (!FAST) sfx("tick") }
        }
    }
    fun lampShowStep() {
        if (world.DIM != 0 || simT < T("build") + 60 || simT > T("end")) return
        val ph = JM.floorI(simT * 3)
        if (ph == lsPh) return; lsPh = ph
        for (j in LS.indices) { val p = LS[j]; if (!p.built) continue
            var on = ((ph + j) % 6) < 3; if (simT > T("raceEnd")) on = ((ph + (j and 1)) % 2) == 0
            val want = if (on) B.LAMP else B.COBBLE; if (getB(p.x, 29, p.z) != want) world.setB(p.x, 29, p.z, want) }
    }

    override fun breakB(x: Int, y: Int, z: Int): Int {
        val id = getB(x, y, z); if (id == 0 || id == B.WATER || id == B.LAVA) return 0
        world.setB(x, y, z, 0); stats["mined"] = stats["mined"]!! + 1
        if (!FAST) { fx.blockBurst(x, y, z, id, 16); sfx("break", id) }
        if (id == B.COBBLE) inc("cobble")
        return id
    }
    override fun placeB(x: Int, y: Int, z: Int, id: Int) {
        world.setB(x, y, z, id); stats["placed"] = stats["placed"]!! + 1
        if (id == B.COBBLE && (inv["cobble"] ?: 0) > 0) inc("cobble", -1)
        if (!FAST) { fx.blockBurst(x, y, z, id, 5); sfx("place") }
    }

    // ---------- swimming ----------
    var swimFast = false; private var bubT = 0.0
    override fun botSwimPose(dt: Double) {
        val b = bot.b; val e = bot.ent; val lean = Math.PI / 2 - bot.fp * .9; val sy = JM.sin(bot.yaw); val cy = JM.cos(bot.yaw); val sl = JM.sin(lean); val cl = JM.cos(lean)
        e.root.pos.set(b.x - sl * sy * .95, b.y - cl * .95, b.z - sl * cy * .95)
        e.root.rot.set(lean, bot.yaw, 0.0); e.root.rotOrder = "YXZ"
        val ph = simClock * (if (swimFast) 9.0 else 5.5)
        e.legL.rot.x = JM.sin(ph) * .55; e.legR.rot.x = -JM.sin(ph) * .55
        e.armL.rot.x = -2.7 + JM.sin(ph) * .7
        if (bot.swing > 0) { bot.swing -= dt; e.armR.rot.x = -1.6 + JM.sin(simClock * 18) * .6 } else e.armR.rot.x = -2.7 - JM.sin(ph) * .7
        e.head.rot.x = -lean * .8
        Models.setHeld(e, bot.held, bot.tier)
        for ((pv, _) in e.wings) pv.visible = false
        e.shadow?.visible = false
        if (bot.hurtT > 0) bot.hurtT -= dt
        if (bot.healT > 0) { bot.healT -= dt; bot.hp = min(20.0, bot.hp + dt * 5) } else bot.hp = min(20.0, bot.hp + dt * .25)
        val tc = if (bot.hurtT > 0) .45 else 0.0; if (tc > 0 || bot.tinted) Models.tint(e, tc); bot.tinted = tc > 0
        if (!FAST) { bubT -= dt; if (bubT <= 0) { bubT = .22 + Math.random() * .2; fx.debris.add(b.x + (Math.random() - .5) * .3, b.y + .2, b.z + (Math.random() - .5) * .3, 0.0, 1.6, 0.0, .8, .92, 1.0, .15 + Math.random() * .1, 1.6, 2.0) } }
    }
    suspend fun Script.swimPath(pts: List<DoubleArray>, dur: Double, fast: Boolean = false) {
        val pa = mkPath(pts); var t = 0.0; var first = true
        bot.swim = true; bot.flying = false; bot.elytra = false; bot.look = null; bot.goal = null; bot.spin = false; swimFast = fast
        while (t < dur) {
            t += DT; val k = clamp(t / dur, 0.0, 1.0)
            var e = if (k < .1) k * k / .2 else (if (k > .9) 1 - (1 - k) * (1 - k) / .2 else k - .05)
            e = clamp(e / .95, 0.0, 1.0)
            val p = pathAt(pa, pa.len * e); val hl = JM.hypot(p[3], p[5])
            if (hl > .02) { val ty = JM.atan2(p[3], p[5]); if (first) { bot.yaw = ty; first = false }; bot.yaw += clamp(JM.angDiff(bot.yaw, ty), -3.5 * DT, 3.5 * DT) }
            bot.b.x = p[0]; bot.b.y = p[1]; bot.b.z = p[2]; bot.b.vx = 0.0; bot.b.vy = 0.0; bot.b.vz = 0.0
            val pitch = JM.atan2(p[4], max(hl, .001)); bot.fp = lerp(bot.fp, clamp(pitch, -1.2, 1.2), min(1.0, DT * 5))
            yield(Unit)
        }
        swimFast = false
    }
    suspend fun Script.swimHold(T: Double, face: P3?, bob: Double = .12) {
        bot.swim = true; val y0 = bot.b.y; var k = 0.0
        while (simT < T) {
            k += DT; bot.b.y = y0 + JM.sin(k * 1.8) * bob
            if (face != null) { bot.yaw += clamp(JM.angDiff(bot.yaw, JM.atan2(face.x - bot.b.x, face.z - bot.b.z)), -4 * DT, 4 * DT); bot.fp = lerp(bot.fp, clamp(JM.atan2(face.y - bot.b.y, JM.hypot(face.x - bot.b.x, face.z - bot.b.z)), -1.0, 1.0), min(1.0, DT * 4)) }
            else bot.fp = lerp(bot.fp, .1, min(1.0, DT * 3))
            yield(Unit)
        }
    }
    fun swimStep(tx: Double, ty: Double, tz: Double, sp: Double, face: P3?) {
        val b = bot.b; val dx = tx - b.x; val dy = ty - b.y; val dz = tz - b.z; val d = JM.hypot(dx, dy, dz)
        if (d > .05) {
            val k = min(d, sp * DT) / d
            fun free(x: Double, y: Double, z: Double): Boolean { var ox = -.3; while (ox <= .3) { var oz = -.3; while (oz <= .3) { var oy = -.4; while (oy <= .5) { if (isSolid(JM.floorI(x + ox), JM.floorI(y + oy), JM.floorI(z + oz))) return false; oy += .45 }; oz += .6 }; ox += .6 }; return true }
            val inW = !free(b.x, b.y, b.z)
            if (inW || free(b.x + dx * k, b.y, b.z)) b.x += dx * k
            if (inW || free(b.x, b.y + dy * k, b.z)) b.y += dy * k
            if (inW || free(b.x, b.y, b.z + dz * k)) b.z += dz * k
        }
        if (face != null) { val fx0 = face.x - b.x; val fz0 = face.z - b.z; val fy = face.y - b.y
            bot.yaw += clamp(JM.angDiff(bot.yaw, JM.atan2(fx0, fz0)), -6 * DT, 6 * DT); bot.fp = lerp(bot.fp, clamp(JM.atan2(fy, JM.hypot(fx0, fz0)), -1.0, 1.0), min(1.0, DT * 5)) }
        b.vx = 0.0; b.vy = 0.0; b.vz = 0.0
    }
    suspend fun Script.swimMine(x: Int, y: Int, z: Int, d: Double) {
        val id = getB(x, y, z); if (id == 0 || id == B.WATER) return
        botFace(x + .5, y + .5, z + .5); var t = 0.0; var tk = 0.0
        while (t < d) { t += DT; tk += DT; bot.swing = .2; if (tk > .26) { tk = 0.0; if (!FAST) { sfx("tick"); fx.blockBurst(x, y, z, id, 3) } }; yield(Unit) }
        breakB(x, y, z); bot.look = null
    }
    class GOpt(val dmg: Double = 4.0, val rest: Double = 4.6, val x0: Double = 56.0, val x1: Double = 72.0, val z0: Double = 56.0, val z1: Double = 72.0)
    suspend fun Script.fightGuardian(g: Guardian, T: Double, o: GOpt = GOpt()) {
        val dmg = o.dmg; val avg = .55 + (o.rest + .4) / 3; var hits = 0; var hc = 0.0; var phaseIn = true; var pt = 0.0
        g.fireOK = true; g.armed = true; bot.held = "sword"; bot.swim = true
        while (g.alive() && simT < T) {
            val b = bot.b; val gx = g.b.x; val gy = g.b.y; val gz = g.b.z; val dx = b.x - gx; val dz = b.z - gz; val dd = JM.hypot(dx, dz).let { if (it == 0.0) 1.0 else it }; val dist = JM.hypot(dx, b.y - gy, dz)
            if (phaseIn) {
                val rr = if (g.elder) 3.6 else 1.9
                swimStep(gx + dx / dd * rr, gy - (if (g.elder) 1.2 else .1), gz + dz / dd * rr, 3.8, P3(gx, gy, gz))
                hc -= DT
                if (dist < (if (g.elder) 4.6 else 2.7) && hc <= 0) {
                    hc = .55; bot.swing = .35; hits++; val hl = max(1.0, (T - 3 - simT) / avg)
                    damageMob(g, if (hl <= 1.2) g.hp + 1 else min(g.hp - .1, max(dmg * .3, g.hp / hl)), b.x, b.z)
                    if (!FAST) fx.sparkBurst(gx, gy, gz, doubleArrayOf(.8, 1.0, .95), 8, 2.4, .18, .4)
                }
                if (hits >= 3) { hits = 0; phaseIn = false; pt = 0.0 }
            } else {
                pt += DT
                val ox = clamp(gx + dx / dd * 9, o.x0, o.x1); val oz = clamp(gz + dz / dd * 9, o.z0, o.z1)
                swimStep(ox, gy + 1.2, oz, 4.0, P3(gx, gy, gz))
                if (pt > o.rest) phaseIn = true
            }
            yield(Unit)
        }
        if (g.alive()) killMob(g, true)
        g.fireOK = false; bot.look = null
    }
    class Sp(val t: Double, val kind: String, val x: Double, val z: Double, val y: Double?, val vex: Boolean = false)
    class Rally(val x: Double, val z: Double, val y: Double? = null)
    class MOpt(val dmg: Double = 8.0, val rally: Rally? = null, val spawns: List<Sp> = emptyList(), val floorY: Double? = null, val prio: String? = null, val fit: String? = null, val fitT: Double = 0.0,
               val speed: Double = 3.9, val rect: DoubleArray? = null, val leash: Double = 18.0, val onSpawn: ((Illager) -> Unit)? = null)
    suspend fun Script.fightMelee(T: Double, o: MOpt) {
        var hc = 0.0; val sp = o.spawns.sortedBy { it.t }; var si = 0; var safe: DoubleArray? = null
        bot.held = "sword"
        while (simT < T) {
            while (si < sp.size && simT >= sp[si].t) { val s = sp[si++]; val m = spawnIllager(s.kind, s.x, s.z, s.y); if (s.vex) m.vexOK = true; o.onSpawn?.invoke(m) }
            var tg: Mob? = null; var bd = 1e9; val rc = o.rect
            for (q in mobs) { if (!isFoe(q)) continue; if (rc != null && (q.b.x < rc[0] || q.b.x > rc[1] || q.b.z < rc[2] || q.b.z > rc[3])) continue
                var d0 = JM.hypot(q.b.x - bot.b.x, q.b.z - bot.b.z) + (if (q.kind == "vex") -3 else 0) + Math.abs(q.b.y - bot.b.y) * 2; if (o.prio != null && q.kind == o.prio) d0 -= 30.0; if (d0 < bd) { bd = d0; tg = q } }
            val ra = o.rally
            if (rc != null && ra != null && (bot.b.x < rc[0] || bot.b.x > rc[1] || bot.b.z < rc[2] || bot.b.z > rc[3])) botTeleport(ra.x, ra.z, ra.y)
            if (ra != null && JM.hypot(ra.x - bot.b.x, ra.z - bot.b.z) > o.leash) botTeleport(ra.x, ra.z, ra.y)
            val fy = o.floorY
            if (fy != null) {
                if (bot.b.onGround && bot.b.y > fy - .3) safe = doubleArrayOf(bot.b.x, bot.b.z)
                val sf = safe; if (bot.b.y < fy - 2.2 && sf != null) botTeleport(sf[0], sf[1], fy + .05)
            }
            if (tg == null) { bot.goal = null; bot.look = null; if (ra != null && JM.hypot(ra.x - bot.b.x, ra.z - bot.b.z) > 2) bot.goal = Goal(ra.x, ra.z, 3.0, 1.0); yield(Unit); continue }
            val dx = tg.b.x - bot.b.x; val dz = tg.b.z - bot.b.z; val d = JM.hypot(dx, dz)
            botFace(tg.b.x, tg.b.y + 1, tg.b.z)
            if (d > 2.2 || Math.abs(tg.b.y - bot.b.y) > 2.4) bot.goal = Goal(tg.b.x, tg.b.z, o.speed, 1.5)
            else {
                bot.goal = null; hc -= DT
                if (hc <= 0) {
                    hc = .5; bot.swing = .32; var dm = o.dmg
                    if (o.fit != null && o.fit == tg.kind) { val hl = max(1.0, (o.fitT - 2 - simT) / .5); dm = if (hl <= 1.2) tg.hp + 1 else min(tg.hp - .1, max(1.2, tg.hp / hl)) }
                    damageMob(tg, dm, bot.b.x, bot.b.z); if (!FAST) fx.sparkBurst(tg.b.x, tg.b.y + 1.2, tg.b.z, doubleArrayOf(1.0, .9, .6), 8, 2.4, .15, .4)
                }
            }
            yield(Unit)
        }
        bot.goal = null; bot.look = null
    }
    fun raceY(th: Double) = 58 + 7 * JM.sin(2 * th + .5)
    fun racePts(): List<DoubleArray> {
        val pts = ArrayList<DoubleArray>()
        pts.add(doubleArrayOf(63.0, 27.6, 41.0)); pts.add(doubleArrayOf(63.0, 33.0, 41.0)); pts.add(doubleArrayOf(60.0, 40.0, 38.0))
        for (i in 0..18) { val th = -Math.PI / 2 + i * Math.PI / 6; pts.add(doubleArrayOf(RCX + JM.cos(th) * RR, raceY(th), RCZ + JM.sin(th) * RR)) }
        pts.add(doubleArrayOf(63.0, 44.0, 50.0)); pts.add(doubleArrayOf(63.0, 34.0, 44.0)); pts.add(doubleArrayOf(63.0, 29.0, 41.5))
        return pts
    }
    private fun cmp(v: Double) = if (v < 0) -1 else if (v > 0) 1 else 0

    // ---------- the episode ----------
    override suspend fun Script.mainScript() {
        // intro
        mark("home"); bot.held = "pickaxe"; bot.tier = 3; bot.elytra = false
        wait(4.0)
        kotlin.run {
            val tour = arrayOf(doubleArrayOf(46.0, 60.0), doubleArrayOf(36.0, 56.0), doubleArrayOf(34.0, 50.0), doubleArrayOf(46.0, 57.5), doubleArrayOf(58.0, 56.0), doubleArrayOf(62.0, 56.0), doubleArrayOf(44.0, 42.0), doubleArrayOf(38.0, 40.0), doubleArrayOf(46.0, 60.0)); var i = 0
            while (simT < T("beach") - 8) { val q = tour[i % tour.size]; i++; walkTo(q[0] + .5, q[1] + .5, WalkOpt(speed = 3.2, timeout = 14.0)); bot.spin = true; wait(1.4); bot.spin = false }
        }
        walkTo(46.5, 69.0, WalkOpt(speed = 3.2, timeout = 12.0))
        mark("beach"); bot.held = "emerald"
        until(T("beach") + 10); botFace(46.5, 31.0, 64.5); bot.work = true
        wait(5.0); bot.work = false; bot.look = null
        wander(T("warpO") - 2, 46.0, 70.0, 5.0, WanderOpt(speed = 2.4))
        // ocean
        until(T("warpO"))
        val sea = OCSEA
        dimSwitch(1); clearCritters(); bot.swim = true; bot.held = "sword"; bot.tier = 3; bot.b.x = 20.0; bot.b.z = 60.0; bot.b.y = sea - .5; bot.yaw = Math.PI * .4
        spawnSchool(40.0, sea - 6, 44.0, 10, 5.0); spawnSchool(28.0, 26.0, 36.0, 12, 6.0); spawnSchool(30.0, 30.0, 42.0, 9, 6.0); spawnSchool(50.0, 22.0, 52.0, 10, 6.0)
        spawnDolphin(30.0, sea - 3, 54.0, 10.0, 0.0); spawnDolphin(30.0, sea - 3, 54.0, 10.0, 3.0); spawnSchool(88.0, 22.0, 86.0, 12, 8.0); spawnSchool(100.0, 24.0, 40.0, 10, 7.0); mark("surf")
        fun p(x: Double, y: Double, z: Double) = doubleArrayOf(x, y, z)
        fun here() = p(bot.b.x, bot.b.y, bot.b.z)
        swimPath(listOf(p(20.0, sea - .5, 60.0), p(27.0, sea - .5, 56.0), p(34.0, sea - .5, 50.0), p(38.0, sea - .5, 46.0)), T("dive") - T("surf") - 1.5)
        mark("dive")
        swimPath(listOf(p(38.0, sea - .5, 46.0), p(36.0, 38.0, 42.0), p(32.0, 29.0, 38.0), p(28.0, 25.0, 37.0)), T("reef") - T("dive"), true)
        mark("reef")
        kotlin.run {
            val ring = ArrayList<DoubleArray>(); ring.add(p(28.0, 25.0, 37.0))
            for (i in 0..10) { val a = i / 10.0 * Math.PI * 2 + .6; ring.add(p(26 + JM.cos(a) * (9 + JM.sin(i.toDouble()) * 1.5), 24 + JM.sin(i * 1.3) * 2.5, 34 + JM.sin(a) * (9 + JM.cos(i.toDouble()) * 1.5))) }
            swimPath(ring, T("mon") - T("reef") - 2)
        }
        mark("mon")
        swimPath(listOf(p(26.0, 26.0, 30.0), p(38.0, 28.0, 40.0), p(46.0, 24.0, 50.0), p(49.0, 18.0, 60.0), p(52.0, 13.8, 64.0)), T("enter") - T("mon") - 2)
        swimHold(T("enter"), P3(OCCX, 14.0, OCCZ), .08)
        mark("enter")
        swimPath(listOf(p(52.0, 13.8, 64.0), p(56.0, 13.8, 64.0), p(60.0, 13.8, 64.5)), T("hall") - T("enter"))
        mark("hall"); val gs = OCSPAWNS.map { q -> val g = spawnGuardian(q[0], q[1] + .5, q[2], false); g.hp = 34.0; g.maxHp = 34.0; g }
        swimPath(listOf(p(60.0, 13.8, 64.5), p(59.6, 14.4, 61.5), p(59.8, 14.6, 59.6), p(61.2, 14.9, 58.9), p(62.5, 15.0, 58.6), p(64.0, 15.0, 59.2)), T("g1") - T("hall") - 4)
        swimHold(T("g1"), P3(gs[0].b.x, gs[0].b.y, gs[0].b.z), .1)
        mark("g1")
        fightGuardian(gs[0], T("g2") - 8)
        swimPath(listOf(here(), p(64.0, 14.5, 59.4), p(67.5, 14.6, 59.5)), max(1.5, T("g2") - simT - 1))
        mark("g2")
        fightGuardian(gs[1], T("g3") - 8)
        until(T("g3") - 4); mark("g3")
        fightGuardian(gs[2], T("g4") - 8)
        until(T("g4") - 2); mark("g4")
        fightGuardian(gs[3], T("sponge") - 18, GOpt(dmg = 4.6))
        fightGuardian(gs[4], T("sponge") - 4, GOpt(dmg = 6.0))
        inc("prism", 6); tq("プリズマリンの欠片", 6)
        swimPath(listOf(here(), p(68.0, 13.8, 60.0), p(69.2, 13.6, 59.4)), max(2.0, T("sponge") - simT))
        mark("sponge"); bot.held = "pickaxe"
        kotlin.run {
            val sp = ArrayList<IntArray>(); for (yy in 12..14) for (zz in 57 downTo 55) for (xx in 71..73) sp.add(intArrayOf(xx, yy, zz))
            val sorted = sp.sortedWith { a, b -> Math.abs(a[0] - 70) + Math.abs(a[2] - 59) - Math.abs(b[0] - 70) - Math.abs(b[2] - 59) }
            var si = 0
            while (simT < T("treasure") - 12 && si < sorted.size) {
                val q = sorted[si++]
                if (getB(q[0], q[1], q[2]) != B.SPONGE) continue
                val tx = clamp(q[0] - 1.6, 69.0, 71.0); val tz = clamp(q[2] + 1.6, 59.3, 60.0); val t0 = simT
                while (simT < t0 + .9) { swimStep(tx, q[1] + .4, tz, 3.0, P3(q[0] + .5, q[1] + .5, q[2] + .5)); yield(Unit) }
                swimMine(q[0], q[1], q[2], .7); inc("sponge"); tq("スポンジ", 1)
            }
        }
        bot.look = null
        swimPath(listOf(here(), p(69.4, 13.8, 63.0), p(69.4, 13.8, 69.6), p(64.5, 13.8, 69.6), p(64.5, 13.8, 67.5)), max(3.0, T("treasure") - simT + 8))
        mark("treasure")
        swimPath(listOf(p(64.5, 13.8, 67.5), p(64.5, 14.2, 65.5)), max(2.0, T("gold") - simT - 6))
        until(T("gold") - 2)
        mark("gold")
        kotlin.run {
            val gl = arrayOf(intArrayOf(64, 14, 64), intArrayOf(63, 14, 64), intArrayOf(64, 14, 63), intArrayOf(63, 14, 63), intArrayOf(64, 13, 64), intArrayOf(63, 13, 64), intArrayOf(64, 13, 63), intArrayOf(63, 13, 63))
            for (i in gl.indices) {
                val gq = gl[i]; val t1 = simT
                var px = if (gq[0] == 64) 65.4 else 63.6; var pz = if (gq[2] == 64) 65.4 else 62.6
                if (i % 2 == 1 && gq[0] == 63) { px = 62.6; pz = if (gq[2] == 64) 65.2 else 62.6 }
                if (gq[2] == 63 && gq[0] == 64) { px = 65.4; pz = 62.7 }
                while (simT < t1 + .7) { swimStep(px, gq[1] + .45, pz, 3.2, P3(gq[0] + .5, gq[1] + .5, gq[2] + .5)); yield(Unit) }
                swimMine(gq[0], gq[1], gq[2], 1.1); inc("gold"); tq("金ブロック", 1)
                until(T("gold") + 3 + (i + 1) * (T("up") - T("gold") - 16) / gl.size)
            }
        }
        bot.held = "sword"; mark("up")
        swimPath(listOf(here(), p(64.5, 14.0, 67.0), p(64.5, 16.0, 68.4), p(64.5, 21.0, 68.4), p(64.5, 22.5, 66.0)), max(8.0, T("elder") - simT - 10))
        val el = spawnGuardian(ELX, ELY, ELZ, true); el.hp = 150.0; el.maxHp = 150.0; el.home.x = ELX; el.home.z = ELZ; mark("elder")
        swimHold(T("elder") + 8, P3(el.b.x, el.b.y, el.b.z), .1)
        fightGuardian(el, T("elderK") - 4, GOpt(dmg = 4.0, x0 = 59.5, x1 = 68.5, z0 = 59.5, z1 = 68.5, rest = 3.4))
        if (el.alive()) killMob(el, true); mark("elderK"); curseT = 0.0; drops.add(Drop(this@Part5, "prism", ELX, ELY - .5, ELZ, 0x70ffd8, 1.6)); inc("prism", 4); tq("海の心", 1)
        wait(3.0)
        for (d in ArrayList(drops)) if (d.kind == "prism") takeDrop(d); mark("rise")
        swimPath(listOf(here(), p(64.5, 19.0, 66.5), p(64.5, 16.5, 68.4), p(64.5, 13.8, 69.4), p(59.4, 13.8, 69.4), p(58.0, 13.8, 64.5), p(52.0, 13.8, 64.0), p(47.0, 20.0, 64.0), p(43.0, 32.0, 64.0), p(41.0, 44.0, 62.0), p(40.0, sea - .45, 60.0)), T("warpF") - 4 - simT)
        bot.swim = true
        swimHold(T("warpF"), null, .15)
        // mansion
        until(T("warpF"))
        val Y = FMY; val gy = Y + 1.02
        dimSwitch(3); clearCritters(); bot.swim = false; bot.b.y = gy; bot.held = "sword"; bot.tier = 3; bot.hp = max(bot.hp, 20.0)
        botTeleport(64.5, 118.5, world.topY[64 + W * 118] + 1.02); bot.yaw = Math.PI; mark("forest")
        kotlin.run {
            val wp = arrayOf(doubleArrayOf(64.5, 112.0), doubleArrayOf(64.5, 104.0), doubleArrayOf(63.5, 98.0), doubleArrayOf(64.5, 92.0), doubleArrayOf(64.5, 86.0), doubleArrayOf(64.5, 81.0))
            val f = T("forest"); val tt = doubleArrayOf(f + 14, f + 30, f + 48, f + 66, f + 84, T("mans") - 2)
            for (i in wp.indices) {
                walkTo(wp[i][0], wp[i][1], WalkOpt(speed = 2.4, timeout = 22.0, y = world.topY[JM.floorI(wp[i][0]) + W * JM.floorI(wp[i][1])] + 1.02))
                if (i == 1 || i == 3) bot.spin = true
                until(min(tt[i], T("mans") - 2)); bot.spin = false
            }
        }
        mark("mans"); botFace(64.5, gy + 4, 70.0)
        until(T("mIn") - 6); bot.look = null
        walkTo(64.5, 78.5, WalkOpt(speed = 2.6, timeout = 8.0))
        until(T("mIn")); mark("mIn")
        walkTo(64.5, 72.5, WalkOpt(speed = 2.6, timeout = 10.0, y = gy))
        walkTo(64.5, 66.5, WalkOpt(speed = 2.2, timeout = 10.0, y = gy))
        bot.spin = true
        until(T("m1") - 2); bot.spin = false; mark("m1")
        val m1 = T("m1")
        fightMelee(T("m2") - 2, MOpt(dmg = 8.0, rally = Rally(64.5, 66.5), spawns = listOf(Sp(m1, "vind", 63.0, 57.0, gy), Sp(m1 + .4, "vind", 66.0, 57.0, gy), Sp(m1 + 14, "pill", 64.0, 54.0, gy), Sp(m1 + 30, "vind", 60.0, 58.0, gy), Sp(m1 + 30.5, "vind", 68.0, 58.0, gy), Sp(m1 + 46, "pill", 62.0, 55.0, gy), Sp(m1 + 46.5, "vind", 66.0, 55.0, gy))))
        clearFoes(); bot.goal = null
        walkTo(60.5, 63.5, WalkOpt(speed = 3.2, timeout = 8.0, y = gy)); mark("m2")
        walkTo(57.5, 63.5, WalkOpt(speed = 2.8, timeout = 6.0, y = gy))
        walkTo(54.5, 63.5, WalkOpt(speed = 2.8, timeout = 6.0, y = gy))
        val m2 = T("m2")
        fightMelee(T("m3") - 2, MOpt(dmg = 8.0, rally = Rally(54.5, 63.5), spawns = listOf(Sp(m2 + 3, "vind", 52.5, 62.5, gy), Sp(m2 + 3.4, "vind", 52.5, 65.0, gy), Sp(m2 + 16, "witch", 52.5, 63.5, gy), Sp(m2 + 30, "vind", 54.0, 61.5, gy), Sp(m2 + 44, "pill", 52.5, 62.5, gy), Sp(m2 + 50, "vind", 52.5, 65.0, gy))))
        clearFoes(); bot.goal = null
        walkTo(58.0, 63.5, WalkOpt(speed = 3.2, timeout = 8.0, y = gy))
        walkTo(66.0, 63.5, WalkOpt(speed = 3.2, timeout = 8.0, y = gy)); mark("m3")
        walkTo(70.5, 63.5, WalkOpt(speed = 2.8, timeout = 6.0, y = gy))
        walkTo(75.5, 63.5, WalkOpt(speed = 2.8, timeout = 8.0, y = gy))
        val m3 = T("m3")
        fightMelee(T("stairs") - 2, MOpt(dmg = 8.0, rally = Rally(75.5, 63.5), spawns = listOf(Sp(m3 + 3, "vind", 76.5, 62.0, gy), Sp(m3 + 3.4, "vind", 76.5, 65.0, gy), Sp(m3 + 18, "pill", 76.5, 64.0, gy), Sp(m3 + 34, "witch", 76.5, 63.0, gy), Sp(m3 + 34.5, "vind", 74.5, 62.0, gy), Sp(m3 + 52, "vind", 76.5, 65.0, gy), Sp(m3 + 56, "pill", 76.5, 62.0, gy))))
        clearFoes(); bot.goal = null; mark("stairs")
        walkTo(70.5, 64.5, WalkOpt(speed = 3.2, timeout = 10.0, y = gy))
        walkTo(61.0, 66.0, WalkOpt(speed = 3.2, timeout = 10.0, y = gy))
        walkTo(58.5, 71.8, WalkOpt(speed = 2.8, timeout = 10.0, y = gy))
        bot.spin = true; wait(3.0); bot.spin = false
        walkTo(58.5, 64.4, WalkOpt(speed = 2.5, timeout = 16.0, y = Y + 7.05))
        until(T("bridge") - 6)
        walkTo(59.5, 64.5, WalkOpt(speed = 2.4, timeout = 6.0, y = Y + 7.05))
        mark("bridge"); val gy2 = Y + 7.02
        walkTo(63.0, 64.5, WalkOpt(speed = 2.2, timeout = 8.0, y = gy2))
        val br = T("bridge")
        fightMelee(T("evoker") - 2, MOpt(dmg = 8.0, floorY = Y + 6.8, rally = Rally(64.0, 64.5), spawns = listOf(Sp(br + 4, "vind", 70.5, 64.5, gy2), Sp(br + 4.5, "vind", 70.5, 63.5, gy2), Sp(br + 22, "pill", 70.5, 64.5, gy2), Sp(br + 38, "vind", 58.5, 60.5, gy2), Sp(br + 44, "pill", 70.5, 63.5, gy2))))
        clearFoes(); bot.goal = null
        walkTo(70.5, 64.5, WalkOpt(speed = 3.0, timeout = 8.0, y = gy2))
        walkTo(73.5, 63.5, WalkOpt(speed = 2.4, timeout = 8.0, y = gy2))
        mark("evoker"); var ev: Illager? = null
        val evt = T("evoker")
        fightMelee(T("evK") - 1, MOpt(dmg = 7.0, prio = "evok", fit = "evok", fitT = T("evK"), floorY = Y + 6.8, speed = 3.6, rally = Rally(73.8, 63.5),
            spawns = listOf(Sp(evt, "evok", 76.5, 63.5, gy2, true), Sp(evt + 8, "vind", 74.5, 62.0, gy2), Sp(evt + 40, "vind", 74.5, 65.0, gy2)), onSpawn = { m -> if (m.kind == "evok") { ev = m; m.vexOK = true; m.keepT = 3.0 } }))
        mark("evK"); val ex = ev?.b?.x ?: 76.0; val ez = ev?.b?.z ?: 63.5
        for (q in ArrayList(mobs)) if (q.kind == "vex" || isFoe(q)) killMob(q, true)
        clearFangs(); bot.goal = null; bot.look = null; val td = Drop(this@Part5, "totem", ex, gy2 + .6, ez, 0xffd24a, 1.5); drops.add(td); tq("不死のトーテム", 1)
        walkTo(ex, ez, WalkOpt(speed = 3.0, timeout = 8.0, y = gy2))
        takeDrop(td); inc("totem")
        until(T("loot")); mark("loot")
        walkTo(75.5, 61.6, WalkOpt(speed = 2.8, timeout = 6.0, y = gy2))
        walkTo(75.5, 58.6, WalkOpt(speed = 2.8, timeout = 6.0, y = gy2))
        walkTo(75.8, 56.9, WalkOpt(speed = 2.4, timeout = 6.0, y = gy2))
        botFace(76.5, gy2 + .5, 56.5)
        wait(2.0); inc("emerald", 7); tq("エメラルド", 7)
        wait(2.4); inc("gold", 4); tq("金のインゴット", 4); inc("diamond", 2); tq("ダイヤモンド", 2); bot.look = null
        until(T("loot") + 32)
        walkTo(75.5, 61.6, WalkOpt(speed = 3.0, timeout = 6.0, y = gy2))
        walkTo(70.5, 64.5, WalkOpt(speed = 3.0, timeout = 8.0, y = gy2))
        walkTo(58.8, 64.5, WalkOpt(speed = 3.0, timeout = 10.0, y = gy2))
        mark("exitM")
        until(T("exitM") - 2)
        walkTo(58.5, 71.8, WalkOpt(speed = 3.0, timeout = 12.0, y = gy))
        walkTo(64.5, 74.0, WalkOpt(speed = 3.0, timeout = 8.0, y = gy))
        walkTo(64.5, 82.0, WalkOpt(speed = 3.2, timeout = 12.0))
        walkTo(64.5, 90.0, WalkOpt(speed = 3.2, timeout = 12.0))
        bot.spin = true
        until(T("warpV")); bot.spin = false
        // raid
        until(T("warpV"))
        dimSwitch(0); clearCritters(); bot.swim = false; bot.held = "sword"; bot.tier = 3; botTeleport(104.5, 36.5); bot.yaw = 0.0; mark("village")
        val cx = 112.5; val cz = 26.5
        kotlin.run {
            val tour = arrayOf(doubleArrayOf(108.0, 32.0), doubleArrayOf(104.0, 26.0), doubleArrayOf(110.0, 22.0), doubleArrayOf(118.0, 26.0), doubleArrayOf(119.0, 32.0), doubleArrayOf(112.0, 29.0))
            var i = 0
            while (i < tour.size && simT < T("prepR") - 10) { walkTo(tour[i][0] + .5, tour[i][1] + .5, WalkOpt(speed = 2.8, timeout = 14.0)); bot.spin = true; wait(3.0); bot.spin = false; i++ }
        }
        mark("prepR")
        until(T("prepR"))
        for (gp in arrayOf(intArrayOf(108, 28), intArrayOf(117, 28))) {
            val gx = gp[0]; val gz = gp[1]
            val bl = listOf(BQ(gx - 1, 29, gz, B.IRONB), BQ(gx, 29, gz, B.IRONB), BQ(gx + 1, 29, gz, B.IRONB), BQ(gx, 30, gz, B.IRONB), BQ(gx, 31, gz, B.HAY))
            walkTo(gx + .5, gz - 2.5, WalkOpt(speed = 3.0, timeout = 10.0))
            buildList(bl, simT + .5, simT + 9, B.IRONB, 4.0)
            bot.held = "sword"; for (q in bl) world.rawSet(q.x, q.y, q.z, 0)
            for (z in gz - 1..gz + 1) for (x in gx - 2..gx + 2) if (x >= 0 && z >= 0 && x < W && z < D) { world.recalcTop(x, z); world.markDirty(x, z) }
            spawnGolem(gx + .5, gz - 1.0, gx + .5, gz - 2.0); tq("アイアンゴーレム", 1)
            wait(3.0)
        }
        walkTo(cx, cz, WalkOpt(speed = 3.0, timeout = 12.0))
        bot.held = "sword"
        until(T("horn")); mark("horn"); if (!FAST) { sfx("roar"); toasts.add("襲撃！ 凶兆の旗を持つキャプテンを倒した" to simT) }
        until(T("w1") - 3)
        fun N(t: Double, k: String, x: Double, z0: Double, v: Boolean = false): Sp { val z = max(19.0, z0 + 13); return Sp(t, k, x, z, groundY(x, z), v) }
        class W(val dt: Double, val k: String, val x: Double, val z: Double, val v: Boolean = false)
        suspend fun Script.wave(T0: Double, T1: Double, list: List<W>) = fightMelee(T1 - 2, MOpt(dmg = 8.0, rally = Rally(cx, cz), rect = doubleArrayOf(101.0, 123.0, 19.0, 34.0), prio = "vind", spawns = list.map { N(T0 + it.dt, it.k, it.x, it.z, it.v) }))
        mark("w1")
        wave(T("w1"), T("w2"), listOf(W(0.0, "vind", 104.0, 8.0), W(.5, "vind", 112.0, 6.0), W(1.0, "vind", 120.0, 8.0), W(8.0, "pill", 108.0, 5.0), W(8.5, "pill", 116.0, 5.0), W(40.0, "vind", 106.0, 6.0), W(40.5, "vind", 118.0, 6.0), W(70.0, "pill", 112.0, 5.0), W(72.0, "vind", 104.0, 7.0), W(100.0, "vind", 120.0, 7.0), W(104.0, "pill", 112.0, 5.0)))
        clearFoes(); mark("w2")
        wave(T("w2"), T("w3"), listOf(W(0.0, "vind", 102.0, 8.0), W(.4, "vind", 108.0, 6.0), W(.8, "vind", 116.0, 6.0), W(1.2, "vind", 122.0, 8.0), W(10.0, "pill", 106.0, 5.0), W(10.5, "pill", 112.0, 4.0), W(11.0, "pill", 118.0, 5.0), W(40.0, "witch", 112.0, 5.0), W(60.0, "vind", 104.0, 7.0), W(60.5, "vind", 120.0, 7.0), W(62.0, "pill", 112.0, 5.0), W(96.0, "vind", 108.0, 6.0), W(96.5, "vind", 116.0, 6.0), W(110.0, "witch", 108.0, 5.0), W(130.0, "vind", 112.0, 5.0)))
        clearFoes(); mark("w3")
        wave(T("w3"), T("rvK"), listOf(W(0.0, "vind", 102.0, 8.0), W(.4, "vind", 108.0, 6.0), W(.8, "vind", 116.0, 6.0), W(1.2, "vind", 122.0, 8.0), W(8.0, "pill", 106.0, 5.0), W(8.5, "pill", 112.0, 4.0), W(9.0, "pill", 118.0, 5.0), W(9.5, "witch", 112.0, 6.0), W(30.0, "vind", 104.0, 7.0), W(30.5, "vind", 120.0, 7.0), W(34.0, "witch", 108.0, 5.0), W(50.0, "evok", 112.0, 4.0, true), W(80.0, "vind", 106.0, 6.0), W(80.5, "vind", 118.0, 6.0), W(84.0, "pill", 112.0, 5.0), W(120.0, "vind", 104.0, 6.0), W(120.5, "vind", 120.0, 6.0), W(140.0, "vind", 112.0, 6.0)))
        for (q in ArrayList(mobs)) if (q.alive() && q.kind == "vex") killMob(q, true)
        clearFoes(); clearFangs(); mark("rvK")
        wait(3.0)
        bot.goal = null; bot.look = null; bot.held = "emerald"; mark("hero")
        until(T("hero"))
        if (!FAST) toasts.add("村の英雄の効果を獲得！" to simT); inc("emerald", 24); tq("エメラルド", 24)
        kotlin.run {
            var fw = 0
            while (simT < T("warpC") - 4) {
                if (!FAST && JM.floorI(simT * .33) != fw) { fw = JM.floorI(simT * .33); val a = rngS.next(); val bb = rngS.next(); val c = rngS.next(); val r1 = rngS.next(); val r2 = rngS.next(); val r3 = rngS.next(); fx.sparkBurst(cx + (a - .5) * 20, 34 + bb * 8, cz + (c - .5) * 16, doubleArrayOf(r1, .6 + r2 * .4, .5 + r3 * .5), 70, 6.0, .35, 1.1); sfx("firework") }
                yield(Unit)
            }
        }
        // ancient city
        until(T("warpC"))
        dimSwitch(2); clearCritters(); bot.swim = false; bot.held = "torch"; bot.tier = 0; bot.hp = max(bot.hp, 20.0); botTeleport(DCAX, DCAZ, DCFY + .02); bot.yaw = Math.PI * .5
        val w0 = spawnWarden(DCWX, DCWZ); w0.mode = "sleep"; mark("city")
        wait(10.0)
        mark("avenue")
        for (q in arrayOf(doubleArrayOf(22.0, 2615.0), doubleArrayOf(30.0, 2640.0), doubleArrayOf(40.0, 2670.0), doubleArrayOf(52.0, 2705.0), doubleArrayOf(60.0, 2735.0), doubleArrayOf(64.5, 2755.0))) {
            walkTo(q[0], 64.5, WalkOpt(speed = 1.3, timeout = 40.0)); bot.spin = true; until(max(simT, q[1])); bot.spin = false
        }
        botFace(64.5, DCFY + 4.0, 71.0)
        until(T("hallC") - 8); bot.look = null
        walkTo(30.5, 64.5, WalkOpt(speed = 3.0, timeout = 30.0)); mark("hallC")
        walkTo(30.5, 46.5, WalkOpt(speed = 1.8, timeout = 20.0))
        walkTo(30.5, 43.2, WalkOpt(speed = 1.4, timeout = 10.0))
        walkTo(30.5, 41.8, WalkOpt(speed = 1.2, timeout = 10.0))
        botFace(30.5, DCFY + .5, 40.5)
        until(T("lootC")); mark("lootC")
        wait(2.0); inc("diamond", 3); tq("ダイヤモンド", 3)
        wait(2.0); inc("emerald", 5); tq("エメラルド", 5)
        wait(2.0); tq("エンチャントの本", 1); bot.look = null
        wait(4.0)
        walkTo(30.5, 45.0, WalkOpt(speed = 1.6, timeout = 10.0))
        walkTo(30.5, 63.5, WalkOpt(speed = 2.0, timeout = 20.0))
        walkTo(56.0, 64.5, WalkOpt(speed = 2.0, timeout = 30.0))
        until(T("shriek") - 12)
        walkTo(63.0, 61.5, WalkOpt(speed = 1.2, timeout = 20.0)); mark("shriek")
        until(T("shriek"))
        kotlin.run { val sh = SHRIEK[2]; for (k in 0 until 4) { sculkPulse(sh[0], sh[1], sh[2], 0x9ae8ff, true); darkT = 3.0; if (!FAST) sfx("roar"); until(simT + 4.2) } }
        until(T("wardenUp"))
        mark("wardenUp"); val w = wardens[0]; wardenEmerge(w); w.chase = false; w.canBoom = false; w.speed = 2.4
        w.ctl = { m, _ -> val t = simT; val d = JM.hypot(bot.b.x - m.b.x, bot.b.z - m.b.z)
            val des = if (t < T("chase")) 30.0 else if (t < T("boom")) lerp(30.0, 9.0, (t - T("chase")) / (T("boom") - T("chase"))) else lerp(9.0, 2.0, clamp((t - T("boom")) / (T("escape") - 4 - T("boom")), 0.0, 1.0))
            if (t < T("escape") - 4) { m.speed = clamp(.6 + (d - des) * .8, 0.0, 4.6); m.chase = t >= T("chase") && m.mode == "hunt" } }
        until(T("chase"))
        mark("chase"); bot.held = "torch"
        for (q in arrayOf(doubleArrayOf(58.0, 3000.0), doubleArrayOf(54.0, 3014.0), doubleArrayOf(50.0, 3028.0), doubleArrayOf(46.0, 3042.0), doubleArrayOf(42.0, 3056.0))) {
            walkTo(q[0], 64.5, WalkOpt(speed = 1.3, timeout = 20.0)); until(max(simT, q[1] - 3))
        }
        until(T("boom") - 1.5)
        mark("boom"); w.canBoom = true; w.cd = 0.0
        until(T("boom") + 3); w.canBoom = false
        walkTo(40.0, 64.5, WalkOpt(speed = 1.6, timeout = 12.0))
        while (simT < T("escape") - 6) yield(Unit)
        mark("totem"); bot.goal = null
        while (simT < T("escape") - 3 && JM.hypot(bot.b.x - w.b.x, bot.b.z - w.b.z) > 2.6) yield(Unit)
        if (bot.healT <= 0) hurtBot(40.0, w.b.x, w.b.z)
        w.chase = false; w.ctl = { m, _ -> m.chase = false }; val stunEnd = T("escape") + 8
        until(T("escape"))
        mark("escape"); bot.held = "cobble"
        walkTo(16.0, 64.5, WalkOpt(speed = 4.4, timeout = 14.0))
        walkTo(12.5, 64.5, WalkOpt(speed = 3.4, timeout = 6.0))
        w.ctl = { m, _ -> if (simT >= stunEnd) { m.speed = 2.4; m.chase = true } }
        val wall = ArrayList<BQ>(); for (y in DCFY..DCFY + 3) for (z in 62..66) wall.add(BQ(14, y, z, B.COBBLE, null, 12.5, 64.5)); mark("sealB")
        buildList(wall, simT + .3, simT + 8.5, B.COBBLE, 4.2)
        inc("cobble", 20); mark("seal"); bot.held = "torch"; bot.look = null
        while (simT < T("seal") + 4) yield(Unit)
        w.chase = false; w.canBoom = false
        walkTo(11.0, 64.5, WalkOpt(speed = 1.6, timeout = 10.0))
        bot.spin = true
        until(T("warpH") - 12)
        bot.spin = false; bot.held = "emerald"; botFace(11.0, DCFY + 10.0, 64.5); bot.swing = .4; if (!FAST) sfx("hiss")
        until(T("warpH")); bot.look = null
        // build and race
        until(T("warpH"))
        dimSwitch(0); clearCritters(); clearWardens(); bot.swim = false; bot.held = "pickaxe"; bot.tier = 3; bot.elytra = true; bot.hp = max(bot.hp, 20.0); botTeleport(46.5, 56.5); bot.yaw = Math.PI; mark("home")
        wait(10.0)
        val P = PAD; val PY = P[4]
        flatten(44, P[1] + 3, 36, 46, PY)
        for (i in 0 until 12) { val th0 = -Math.PI / 2 + i * Math.PI / 6; mkRing(RCX + JM.cos(th0) * RR, raceY(th0), RCZ + JM.sin(th0) * RR, -JM.sin(th0), 0.0, JM.cos(th0), 6.5, 0x62e8ff) }
        mark("build")
        walkTo(44.5, 41.5, WalkOpt(speed = 3.4, timeout = 20.0))
        val L = ArrayList<BQ>(); for (x in 44..59) for (z in 40..42) L.add(BQ(x, PY, z, B.QUARTZ))
        val Ls = L.sortedWith { a, b -> if (a.x != b.x) a.x - b.x else a.z - b.z }
        val LP = ArrayList<BQ>()
        var px = 45; while (px <= 58) { for (zz in intArrayOf(38, 44)) { val x = px; val rec = LampPost(x, zz); LS.add(rec)
            LP.add(BQ(x, PY + 1, zz, B.COBBLE)); LP.add(BQ(x, PY + 2, zz, B.COBBLE)); LP.add(BQ(x, PY + 3, zz, B.LAMP, 12.0, fn = { world.setB(x, PY + 3, zz, B.LAMP); addLamp(x, PY + 3, zz, 12.0); rec.built = true; if (!FAST) sfx("place") })) }; px += 3 }
        val LPs = LP.sortedWith { a, b -> if (a.x != b.x) a.x - b.x else if (a.z != b.z) a.z - b.z else a.y - b.y }
        val T0 = T("build")
        buildList(Ls, T0 + 4, T0 + 40, B.QUARTZ, 3.6); mark("corr")
        buildList(LPs, T0 + 44, T0 + 95, B.COBBLE, 3.8); mark("lamps")
        val PL = ArrayList<BQ>(); for (z in P[2]..P[3]) for (x in P[0]..P[1]) PL.add(BQ(x, PY, z, if ((x + z) % 2 != 0) B.QUARTZ else B.IRONB))
        val PLs = PL.sortedWith { a, b -> cmp(JM.hypot(a.x - 60.0, a.z - 41.0) - JM.hypot(b.x - 60.0, b.z - 41.0)) }
        walkTo(59.5, 41.5, WalkOpt(speed = 3.0, timeout = 10.0))
        buildList(PLs, T0 + 98, T0 + 128, B.IRONB, 3.8)
        mark("pad")
        val G = ArrayList<BQ>(); for (c in arrayOf(intArrayOf(P[0], P[2]), intArrayOf(P[1], P[2]))) for (q in 1..3) G.add(BQ(c[0], PY + q, c[1], B.QUARTZ))
        for (x in P[0]..P[1]) G.add(BQ(x, PY + 4, P[2], if (x == 63) B.LAMP else B.QUARTZ, if (x == 63) 14.0 else 0.0))
        walkTo(63.5, P[2] + 2.5, WalkOpt(speed = 3.0, timeout = 10.0))
        buildList(G, T0 + 132, T0 + 160, B.QUARTZ, 3.8); mark("gate")
        walkTo(63.5, P[2] + 3.5, WalkOpt(speed = 3.0, timeout = 10.0))
        bot.held = "rocket"; mark("rings")
        until(T("race") - 6); bot.held = "elytra"; bot.look = null
        until(T("race")); mark("race")
        flyPath(racePts(), T("raceEnd") - T("race") - 2, doubleArrayOf(.05, .2, .35, .5, .65, .8))
        mark("raceEnd"); bot.elytra = false; botTeleport(63.5, 41.5, PY + 1.02); bot.yaw = Math.PI; bot.held = "emerald"
        until(T("cele")); mark("cele")
        kotlin.run {
            var fw = 0
            while (simT < T("outro")) {
                val k = JM.floorI(simT * .5)
                if (!FAST && k != fw) { fw = k; val a = rngS.next(); val bb = rngS.next(); val c = rngS.next(); val r1 = rngS.next(); val r2 = rngS.next(); val r3 = rngS.next(); fx.sparkBurst(RCX + (a - .5) * 60, 50 + bb * 20, RCZ + (c - .5) * 60, doubleArrayOf(r1, .5 + r2 * .5, .6 + r3 * .4), 80, 7.0, .4, 1.2); sfx("firework") }
                bot.spin = true; yield(Unit)
            }
        }
        bot.spin = false; mark("outro")
        walkTo(55.0, 41.5, WalkOpt(speed = 2.4, timeout = 12.0))
        wander(T("end"), 52.0, 41.5, 3.0, WanderOpt(speed = 2.0))
    }

    // ---------- camera ----------
    fun foeNear(maxD: Double): Mob? {
        var best: Mob? = null; var bd = maxD * maxD
        for (m in mobs) { if (!m.alive()) continue; val d = (m.b.x - bot.b.x) * (m.b.x - bot.b.x) + (m.b.z - bot.b.z) * (m.b.z - bot.b.z) + (m.b.y - bot.b.y) * (m.b.y - bot.b.y); if (d < bd) { bd = d; best = m } }
        return best
    }
    fun flightCam(t: Double, t0: Double): Plan {
        val i = cyc(t, t0, 9.0, 6); val kk = fl((t - t0) / 54)
        if (i == 0) return chasePlan("a0$kk", 6.0, 2.2, 0.0, 6.0, 72.0)
        if (i == 1) return frontPlan("a1$kk", 9.0, 1.4, 62.0)
        if (i == 2) return chasePlan("a2$kk", 3.6, .6, 2.6, 8.0, 76.0)
        if (i == 3) return fpsFlight("a3$kk")
        if (i == 4) return orbitPlan(bot.b.x, bot.b.y, bot.b.z, 9.0, 2.5, t * .5, .45, 0.0, t, 0.0, 66.0, true)
        return chasePlan("a5$kk", 12.0, 5.0, -3.0, 4.0, 66.0)
    }
    fun landCam(t: Double, t0: Double, pre: String): Plan {
        val i = cyc(t, t0, 12.0, 5); val kk = pre + fl((t - t0) / 60)
        if (i == 0) return followPlan(5.0, 2.4, 1.6, 3.0, 66.0, pre + "a" + kk)
        if (i == 1) return orbitPlan(bot.b.x, bot.b.y, bot.b.z, 8.0, 2.6, t * .3, .25, 0.0, t, 1.2, 62.0, true)
        if (i == 2) return followPlan(3.6, 1.6, -1.4, 4.0, 64.0, pre + "c" + kk)
        if (i == 3) return orbitPlan(bot.b.x, bot.b.y, bot.b.z, 14.0, 6.0, t * .2 + 2, .15, 0.0, t, 1.0, 58.0, true)
        return fpsPlan(78.0, pre + "f" + kk)
    }
    fun fightCam(t: Double, t0: Double, pre: String, tg: Mob): Plan {
        val i = cyc(t, t0, 10.0, 4); val kk = pre + fl((t - t0) / 40)
        if (i == 0) return battlePlan(tg, kk + "a", 5.5, 2.4, 1.8)
        if (i == 1) return aimPlan(tg, kk + "b", 7.0, 2.2, -2.6, 58.0)
        if (i == 2) return orbitPlan((bot.b.x + tg.b.x) / 2, bot.b.y, (bot.b.z + tg.b.z) / 2, 10.0, 3.2, t * .4, .35, 0.0, t, 1.2, 62.0, true)
        return followPlan(3.8, 1.8, 1.4, 2.0, 66.0, kk + "d")
    }
    fun swimCam(t: Double, t0: Double): Plan {
        val i = cyc(t, t0, 11.0, 5); val kk = fl((t - t0) / 55)
        if (i == 0) return chasePlan("s0$kk", 6.0, 1.6, 0.0, 6.0, 70.0)
        if (i == 1) return frontPlan("s1$kk", 8.0, 1.2, 62.0)
        if (i == 2) return orbitPlan(bot.b.x, bot.b.y, bot.b.z, 8.0, 1.4, t * .4, .35, 0.0, t, 0.0, 64.0, true)
        if (i == 3) return chasePlan("s3$kk", 4.0, .4, 3.0, 7.0, 76.0)
        return chasePlan("s4$kk", 12.0, 4.0, -4.0, 3.0, 64.0)
    }
    override fun planCam(t: Double): Plan {
        val b = bot.b
        if (bot.flying) return flightCam(t, T("race"))
        when (world.DIM) {
            1 -> {
                val g = foeNear(14.0)
                if (g is Guardian && g.fireOK && t >= T("g1") - 6 && t < T("up")) return fightCam(t, T("g1") - 6, "g", g)
                if (g is Guardian && g.elder) return fightCam(t, T("elder"), "e", g)
                if (t >= T("sponge") && t < T("up") - 4) return orbitPlan(b.x, b.y, b.z, 5.5, 1.6, t * .5, .3, 0.0, t, 0.0, 66.0, true)
                return swimCam(t, T("surf"))
            }
            3 -> {
                val tg = foeNear(16.0)
                if (tg != null && t >= T("m1") - 4) return fightCam(t, T("m1") - 4, "m", tg)
                if (t < T("mIn")) return landCam(t, T("forest"), "fo")
                return landCam(t, T("mIn"), "mi")
            }
            2 -> {
                val w = wardens.firstOrNull()
                if (w != null && w.mode != "sleep" && t < T("seal") + 6 && t >= T("wardenUp")) {
                    val i = cyc(t, T("wardenUp"), 9.0, 3)
                    if (i == 0) return aimPlan(w, "w0", 9.0, 3.2, 3.0, 64.0)
                    if (i == 1) return followPlan(4.0, 1.8, 1.4, 3.0, 68.0, "w1" + fl(t / 27))
                    return orbitPlan((b.x + w.b.x) / 2, b.y, (b.z + w.b.z) / 2, max(9.0, JM.hypot(b.x - w.b.x, b.z - w.b.z)), 3.5, t * .4, .4, 0.0, t, 1.4, 62.0)
                }
                if (t >= T("seal") - 10 && t < T("warpH")) return followPlan(3.8, 1.7, 1.4, 2.0, 66.0, "sl" + fl(t / 20))
                return landCam(t, T("city"), "ci")
            }
        }
        val tg = foeNear(22.0)
        if (tg != null && t >= T("w1") - 6 && t < T("hero")) return fightCam(t, T("w1") - 6, "r", tg)
        if (t >= T("race")) return orbitPlan(63.5, 32.0, 41.5, lerp(26.0, 14.0, sstep(T("cele"), T("end"), t)), lerp(12.0, 6.0, sstep(T("cele"), T("end"), t)), t * .18, .12, 0.0, t, 4.0, 60.0)
        if (t >= T("rings") && t < T("race")) return landCam(t, T("rings"), "rn")
        if (t >= T("build")) return landCam(t, T("build"), "bu")
        if (t >= T("village")) return landCam(t, T("village"), "vi")
        if (t < T("warpO") - 3) {
            val i = cyc(t, 0.0, 14.0, 3)
            if (i == 0) return orbitPlan(46.0, 28.0, 56.0, 13.0, 6.0, t * .15, .12, 0.0, t, 1.5, 60.0, true)
            if (i == 1) return orbitPlan(bot.b.x, bot.b.y, bot.b.z, 9.0, 3.2, t * .3, .2, 0.0, t, 1.2, 62.0, true)
            return orbitPlan(bot.b.x, bot.b.y, bot.b.z, 16.0, 8.0, t * .2 + 2, -.13, 0.0, t, 1.0, 56.0, true)
        }
        return landCam(t, 0.0, "in")
    }

    override fun overlay(t: Double) = Overlay(dark = clamp(darkT / 1.2, 0.0, 1.0) * .88, curse = clamp(curseT / 1.2, 0.0, 1.0) * .9)

    override fun hotbar(t: Double): Hotbar {
        val sel = when (bot.held) { "pickaxe" -> 0; "sword" -> 1; "bow" -> 2; "torch" -> 3; "rocket" -> 5; "elytra" -> 6; "emerald", "chorus" -> 7; "skull", "star" -> 8; is String -> -1; B.OBS -> 4; else -> 3 }
        return Hotbar(arrayOf("ツルハシ", "剣", "弓", "丸石", "矢", "ロケット", "エリトラ", "エメラルド", "頭"),
            IntArray(9) { s -> if (s == 0) 3 else if (s == 1) 2 else 0 },
            intArrayOf(0, 0, 0, inv["cobble"] ?: 0, inv["arrow"] ?: 0, inv["rocket"] ?: 0, if ((inv["elytra"] ?: 0) > 0) 1 else 0, inv["emerald"] ?: 0, inv["skull"] ?: 0), sel)
    }

    /** Not in the web version: the elder guardian and the evokers get a health bar like the bosses of the other parts. */
    override fun bossBar(t: Double): Pair<String, Double>? {
        val m = mobs.firstOrNull { it.alive() && (it is Guardian && it.elder && t >= T("elder") || it is Illager && it.kind == "evok") } ?: return null
        return (if (m is Guardian) "エルダーガーディアン" else "エヴォーカー") to max(0.0, m.hp / m.maxHp)
    }
    override fun moodAt(t: Double): String {
        val k = listOf("beach" to "calm", "warpO" to "build", "g1-6" to "wonder", "sponge" to "battle", "elder" to "cave", "elderK" to "boss", "warpF" to "wonder", "mIn" to "night", "m1" to "cave",
            "bridge" to "battle", "evoker" to "cave", "evK" to "boss", "exitM" to "calm", "horn" to "calm", "w3" to "battle", "rvK" to "boss", "warpC" to "victory", "shriek" to "cave", "seal" to "boss",
            "warpH" to "ender", "race-30" to "build", "raceEnd" to "soar")
        for ((key, mood) in k) { val lim = when (key) { "g1-6" -> T("g1") - 6; "race-30" -> T("race") - 30; else -> T(key) }; if (t < lim) return mood }
        return "victory"
    }
}

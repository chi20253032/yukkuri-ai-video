package com.mintplay.mcultimate.engine

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/** PART 6 「深淵の門」: back into the ancient city, the warden rematch, the echo gate, three abyss layers and the Abyss Lord. */
class Part6(world: World, gen: JSONObject, fx: Fx) : Sim45(world, gen, fx) {
    val TL = HashMap<String, Double>().also { m -> val o = gen.getJSONObject("TL"); o.keys().forEach { m[it] = o.getDouble(it) } }
    fun T(k: String) = TL[k]!!

    private fun lampsOf(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it).let { o -> Lamp(o.getInt("x"), o.getInt("y"), o.getInt("z"), o.getDouble("r")) } }
    private fun pts(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }
    val LAMPS0 = lampsOf(gen.getJSONArray("lampsBase").getJSONArray(0))
    val PYRX = gen.getJSONObject("PYR").getInt("cx"); val PYRZ = gen.getJSONObject("PYR").getInt("cz"); val PYRY = gen.getJSONObject("PYR").getInt("y")
    private val DCo = gen.getJSONObject("DC")
    val DCFY = DCo.getInt("fy"); val DCSY = DCo.getInt("sy"); val DCLAMPS = lampsOf(DCo.getJSONArray("lamps"))
    val DCAX = DCo.getJSONObject("arr").getDouble("x"); val DCAZ = DCo.getJSONObject("arr").getDouble("z")
    val CATHX = DCo.getJSONObject("cath").getDouble("cx"); val CATHZ = DCo.getJSONObject("cath").getDouble("cz")
    val SHRIEK = pts(DCo.getJSONArray("shriekers")).map { doubleArrayOf(it.getDouble("x"), it.getDouble("y"), it.getDouble("z")) }
    val SENS = pts(DCo.getJSONArray("sens")).map { Sensor6(it.getDouble("x"), it.getInt("y"), it.getDouble("z")) }
    val SCHESTS = pts(DCo.getJSONArray("sChests")).map { intArrayOf(it.getInt("x"), it.getInt("y"), it.getInt("z")) }
    val SLOTS = pts(DCo.getJSONArray("shardSlots")).map { intArrayOf(it.getInt("x"), it.getInt("y"), it.getInt("z")) }
    private val A1o = gen.getJSONObject("A1")
    val A1LAMPS = lampsOf(A1o.getJSONArray("lamps")); val A1AX = A1o.getJSONObject("arr").getDouble("x"); val A1AZ = A1o.getJSONObject("arr").getDouble("z")
    val A1G = A1o.getJSONObject("gate").let { intArrayOf(it.getInt("x"), it.getInt("y"), it.getInt("z")) }
    private val A2o = gen.getJSONObject("A2")
    val A2Y = A2o.getInt("y"); val A2LAMPS = lampsOf(A2o.getJSONArray("lamps"))
    val A2AX = A2o.getJSONObject("arr").getDouble("x"); val A2AZ = A2o.getJSONObject("arr").getDouble("z")
    val A2GX = A2o.getJSONObject("gate").getInt("x"); val A2GZ = A2o.getJSONObject("gate").getInt("z")
    val A2PATH = A2o.getJSONArray("path").let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { doubleArrayOf(it.getDouble(0), it.getDouble(1)) } } }
    val A2PLAT = pts(A2o.getJSONArray("plat")).map { Plat(it.getInt("x"), it.getInt("z")) }
    val A2SHADES = pts(A2o.getJSONArray("shades")).map { doubleArrayOf(it.getDouble("x"), it.getDouble("z")) }
    val A2PSX = A2o.getJSONObject("platStart").getDouble("x"); val A2PSZ = A2o.getJSONObject("platStart").getDouble("z")
    val A2SOCK = pts(A2o.getJSONArray("sockets")).map { intArrayOf(it.getInt("x"), it.getInt("y"), it.getInt("z")) }
    private val A3o = gen.getJSONObject("A3")
    val A3Y = A3o.getInt("y"); val A3AX = A3o.getJSONObject("arr").getDouble("x"); val A3AZ = A3o.getJSONObject("arr").getDouble("z")
    val ARX = A3o.getJSONObject("ar").getInt("x"); val ARZ = A3o.getJSONObject("ar").getInt("z"); val ARR = A3o.getJSONObject("ar").getInt("r")
    val A3LAMPS = lampsOf(A3o.getJSONArray("lamps")); val A3BOSS = lampsOf(A3o.getJSONArray("lampsBoss"))

    // ---------- state ----------
    var alertV = 0.0; var vibT = 0.0; var sneakOn = false; var quake = 0.0; var heartT = 0.0; var lastPing = -99.0
    private var sensG = -1
    private var safeX = 0.0; private var safeY = 0.0; private var safeZ = 0.0; private var safeD = -1
    var bossRef: Mob? = null; var bossName = "ウォーデン"; var lord: Lord? = null
    val wardens = ArrayList<Warden>(); val pulses = ArrayList<Pulse>(); val rings = ArrayList<RaceRing>()
    val fallers = ArrayList<Faller>(); val beams = ArrayList<Beam6>()

    override val hideBodyFps = true
    override fun camSolid(x: Int, y: Int, z: Int): Boolean = B.SOLID[getB(x, y, z)] == 1

    init { mkBot(); addRoot(beamM); addRoot(beamIn) }
    private fun inc(k: String, n: Int = 1) { inv[k] = (inv[k] ?: 0) + n }

    override fun resetExtra() {
        lamps.clear(); LAMPS0.forEach { lamps.add(it) }
        bossRef = null; bossName = "ウォーデン"
        lord?.let { roots.remove(it.extra) }; lord = null
        wardens.forEach { roots.remove(it.beam) }; wardens.clear()
        drops.forEach { roots.remove(it.m) }; drops.clear()
        clearPulses(); clearRings(); clearFallers(); clearBeams()
        curseT = 0.0; darkT = 0.0; totemFx = 0.0; alertV = 0.0; vibT = 0.0; sneakOn = false; quake = 0.0; sensG = -1; heartT = 0.0; lastPing = -99.0; safeD = -1
        SENS.forEach { it.cd = 0.0; it.wool = false }
        A2PLAT.forEach { it.t0 = null; it.cracked = false; it.gone = false }
        bcX = PYRX; bcY = PYRY + 4; bcZ = PYRZ; beamM.visible = false; beamIn.visible = false
        inv.clear()
        for (k in listOf("cobble", "iron", "diamond", "obs", "eye", "arrow", "rocket", "elytra", "emerald", "skull", "shell", "fruit", "star", "gold", "totem", "prism", "sponge", "wool", "shard", "compass", "core", "potion")) inv[k] = 0
        inv["cobble"] = 60; inv["iron"] = 6; inv["diamond"] = 5; inv["arrow"] = 320; inv["rocket"] = 24; inv["elytra"] = 1; inv["emerald"] = 12
        rngS = Mulberry(6161)
        botReset(46.5, 57.5); bot.swim = false; bot.healT = 0.0; bot.aim = false
        dimSwitch(0)
    }

    /** Netherite armour: every hit is softened. */
    override fun hurtBot(dmg0: Double, fx0: Double, fz0: Double) = super.hurtBot(dmg0 * .45, fx0, fz0)

    override fun afterBot(dt: Double) {
        safetyNet()
        val e = bot.ent
        if (sneakOn && !bot.flying) { e.root.pos.y -= .18; e.body.rot.x = .35; e.head.pos.z = .12 }
        else if (e.body.rot.x != 0.0) { e.body.rot.x = 0.0; e.head.pos.z = 0.0 }
    }
    /** A fall off an island brings Mint back to the last safe ground. */
    private fun safetyNet() {
        val d = world.DIM
        if (d == 0 || d == 2 || bot.flying) { safeD = -1; return }
        val b = bot.b
        if (b.onGround && b.y > 14 && isSolid(JM.floorI(b.x), JM.floorI(b.y) - 1, JM.floorI(b.z))) { safeX = b.x; safeY = b.y; safeZ = b.z; safeD = d }
        if (safeD == d && b.y < safeY - 7) { botTeleport(safeX, safeZ, safeY + .02); if (!FAST) fx.sparkBurst(b.x, b.y + 1, b.z, doubleArrayOf(.6, .9, 1.0), 30, 3.0, .2, .7) }
    }

    override fun stepExtra(dt: Double) {
        fireballStep(); dropStep(); pulseStep(); ringStep(); sensorWatch(dt); fallerStep(dt); beamStep(); platStep()
        for (q in rings) if (q.on && !q.hit && bot.flying && JM.hypot(bot.b.x - q.x, bot.b.y - q.y, bot.b.z - q.z) < 6) ringPass(q)
        beaconStep(if (world.DIM == 0) 1.0 else 0.0)
        if (curseT > 0) curseT -= dt; if (darkT > 0) darkT -= dt; if (totemFx > 0) totemFx -= dt; if (quake > 0) quake = max(0.0, quake - dt * .6)
        if ((simT >= T("hall") && simT < T("lordUp")) || (simT >= T("p2") && simT < T("p3"))) { heartT -= dt; if (heartT <= 0) { heartT = 2.6; darkT = max(darkT, 1.3); sfx("heart") } }
    }

    fun dimSwitch(d: Int) {
        world.setDim(d)
        pigs.forEach { removeEnt(it.ent) }; pigs.clear()
        clearFallers(); clearBeams()
        lamps.clear()
        when (d) {
            0 -> lamps.addAll(LAMPS0); 1 -> lamps.addAll(A1LAMPS); 2 -> lamps.addAll(DCLAMPS); 3 -> lamps.addAll(A2LAMPS)
            else -> { lamps.addAll(A3LAMPS); if (simT < T("p2") || simT >= T("p3")) lamps.addAll(A3BOSS) }
        }
    }
    fun addLampHere(x: Int, y: Int, z: Int, r: Double) { lamps.add(Lamp(x, y, z, r)) }

    // ---------- blocks ----------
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
        if (id == B.WOOLW && (inv["wool"] ?: 0) > 0) inc("wool", -1)
        if (!FAST) { fx.blockBurst(x, y, z, id, 5); sfx("place") }
    }
    private fun setB(x: Int, y: Int, z: Int, id: Int) = world.setB(x, y, z, id)

    // ---------- sculk pulses, rings, the warden ----------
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
    fun spawnWarden(x: Double, z: Double): Warden { val w = Warden(this, x, z); mobs.add(w); wardens.add(w); return w }
    fun wardenEmerge(w: Warden) { w.mode = "emerge"; w.emerge = 0.0; if (!FAST) { sfx("roar"); fx.sparkBurst(w.b.x, w.b.y + .5, w.b.z, doubleArrayOf(.2, .9, 1.0), 60, 5.0, .3, 1.0) } }
    fun clearWardens() { for (w in wardens) { val i = mobs.indexOf(w); if (i >= 0) { removeEnt(w.ent); roots.remove(w.beam); mobs.removeAt(i) } }; wardens.clear() }

    // ---------- city sensors, the alert meter, footstep vibrations ----------
    fun sensorWatch(dt: Double) {
        if (world.DIM != 2) { alertV = max(0.0, alertV - dt * .05); return }
        val g = JM.floorI(simT / 5); if (g != sensG) { sensG = g; if (g % 2 == 0) sculkPulse(64.5, DCFY.toDouble(), 70.5, 0xb07cff, true) }
        alertV = max(0.0, alertV - dt * .012)
        val rad = if (sneakOn) 2.6 else 4.6
        for (s in SENS) {
            if (s.cd > 0) { s.cd -= dt; continue }
            if (s.wool || getB(JM.floorI(s.x), s.y, JM.floorI(s.z)) != B.SENSOR) continue
            if (Math.abs(s.x - bot.b.x) < rad && Math.abs(s.z - bot.b.z) < rad && Math.abs(bot.b.y - s.y) < 3) { s.cd = 7.0; sculkPulse(s.x, s.y.toDouble(), s.z, 0x40e0ff, false); alertV = min(1.0, alertV + .12); sfx("tick") }
        }
        val mv = JM.hypot(bot.b.vx, bot.b.vz)
        if (mv > .5 && !sneakOn && bot.b.onGround) { vibT -= dt; if (vibT <= 0) { vibT = .55; if (!FAST) sculkPulse(bot.b.x, JM.floorI(bot.b.y) - .02, bot.b.z, 0x2a6a80, false) } }
    }
    fun coverSensor(s: Sensor6) { placeB(JM.floorI(s.x), s.y, JM.floorI(s.z), B.WOOLW); s.wool = true }

    // ---------- falling blocks, light beams ----------
    fun spawnFaller(x: Int, y: Int, z: Int, id: Int) {
        val c = P6COL[id] ?: doubleArrayOf(.3, .3, .35)
        val m = if (FAST) null else box(.98, .98, .98, Mat(true, Vec3(c[0], c[1], c[2]))).also { it.pos.set(x + .5, y + .5, z + .5); addRoot(it) }
        fallers.add(Faller(m, x + .5, y + .5, z + .5, id, (rngS.next() - .5) * 4))
    }
    fun fallerStep(dt: Double) {
        for (i in fallers.indices.reversed()) { val f = fallers[i]; f.vy -= 22 * dt; f.y += f.vy * dt
            f.m?.let { it.pos.set(f.x, f.y, f.z); it.rot.x += f.spin * dt; it.rot.z += f.spin * .7 * dt }
            val hitB = isSolid(JM.floorI(f.x), JM.floorI(f.y - .5), JM.floorI(f.z))
            if (hitB || f.y < 1) {
                if (!FAST) { fx.blockBurst(JM.floorI(f.x), JM.floorI(f.y), JM.floorI(f.z), f.id, 18); if (JM.hypot(f.x - bot.b.x, f.z - bot.b.z) < 14) sfx("break_stone") }
                if (JM.hypot(f.x - bot.b.x, f.z - bot.b.z) < 1.2 && Math.abs(f.y - bot.b.y - 1) < 1.5) hurtBot(2.0, f.x, f.z)
                f.m?.let { roots.remove(it) }; fallers.removeAt(i) }
        }
    }
    fun clearFallers() { fallers.forEach { f -> f.m?.let { roots.remove(it) } }; fallers.clear() }
    fun mkBeam(x: Double, y: Double, z: Double, h: Double, col: Int, w: Double) {
        val mat = glowMat(col).apply { transparent = true; opacity = 0.0; depthWrite = false; additive = true; doubleSide = true }
        val m = box(w * 2, h, w * 2, mat); m.pos.set(x, y + h / 2, z); addRoot(m); beams.add(Beam6(m, mat, simT))
    }
    fun beamStep() { for (i in beams.indices) { val q = beams[i]; val k = simT - q.t0
        q.mat.opacity = if (q.on) min(.75, k * .6) * (.8 + .2 * JM.sin(simClock * 9 + i)) else max(0.0, q.mat.opacity - .02)
        val s = 1 + .15 * JM.sin(simClock * 5 + i); q.m.scale.x = s; q.m.scale.z = s } }
    fun clearBeams() { beams.forEach { roots.remove(it.m) }; beams.clear() }

    // ---------- crumbling light platforms ----------
    fun platStep() {
        if (world.DIM != 3 || A2PLAT.isEmpty()) return
        for (p in A2PLAT) {
            if (p.gone) continue
            val t0 = p.t0
            if (t0 == null) { if (Math.abs(bot.b.x - p.x - .5) < 1.7 && Math.abs(bot.b.z - p.z - .5) < 1.7 && Math.abs(bot.b.y - A2Y - 1) < .6) p.t0 = simT; continue }
            val k = simT - t0
            if (k > .9 && !p.cracked) { p.cracked = true; fillPlat(p, B.CRACK); sfx("tick") }
            if (k > 2.1 && !p.gone) {
                val on = Math.abs(bot.b.x - p.x - .5) < 1.6 && Math.abs(bot.b.z - p.z - .5) < 1.6; if (on) continue
                p.gone = true; fillPlat(p, 0)
                for (dz in -1..1) for (dx in -1..1) if (rngS.next() < .55) spawnFaller(p.x + dx, A2Y, p.z + dz, B.LIGHTP)
            }
        }
    }
    private fun fillPlat(p: Plat, id: Int) { for (dz in -1..1) for (dx in -1..1) setB(p.x + dx, A2Y, p.z + dz, id) }

    // ---------- mobs ----------
    fun spawnShade(x: Double, z: Double, y: Double?): Shade { val m = Shade(this, x, z, y); mobs.add(m); return m }
    fun spawnCrawler(x: Double, z: Double, y: Double?): Crawler { val m = Crawler(this, x, z, y); mobs.add(m); if (!FAST) fx.burst(x, (y ?: groundY(x, z)) + .5, z, doubleArrayOf(.1, .5, .55), 20, 2.4, .14, .7, -4.0); return m }
    fun spawnLord(x: Double, z: Double, y: Double): Lord { val l = Lord(this, x, z, y); lord = l; mobs.add(l); return l }
    fun echoPing(r: Double) {
        sculkPulse(bot.b.x, JM.floorI(bot.b.y) - .02, bot.b.z, 0x9af6ff, true); sfx("pearl")
        for (m in mobs) if (m is Shade && m.alive() && JM.hypot(m.b.x - bot.b.x, m.b.z - bot.b.z) < r) { m.reveal = 3.2; m.awake = true }
    }
    fun clearFoes() { for (m in ArrayList(mobs)) if (m.alive() && !m.boss) killMob(m, true) }
    fun fitDmg(m: Mob, target: Double, Tend: Double, interval: Double): Double {
        val hl = max(1.0, (Tend - 1.5 - simT) / interval); val left = m.hp - target
        if (left <= 0) return 0.0
        return if (hl <= 1.2) left + (if (target <= 0) 1 else 0) else min(left - .05, max(.5, left / hl))
    }
    fun nearFoe(maxD: Double, kinds: List<String>? = null): Mob? {
        var best: Mob? = null; var bd = maxD
        for (m in mobs) { if (!m.alive() || m.passive) continue; if (kinds != null && m.kind !in kinds) continue
            val d = JM.hypot(m.b.x - bot.b.x, m.b.z - bot.b.z) + Math.abs(m.b.y - bot.b.y) * 2; if (d < bd) { bd = d; best = m } }
        return best
    }

    // ---------- fights ----------
    class FOpt(val range: Double = 20.0, val kinds: List<String>? = null, val quit: Boolean = false, val rally: DoubleArray? = null, val safeY: Double? = null, val speed: Double = 3.6, val dmg: Double = 7.0)
    suspend fun Script.fightMobs(T: Double, o: FOpt) {
        var hc = 0.0; bot.held = "sword"
        while (simT < T) {
            val tg = nearFoe(o.range, o.kinds)
            if (tg == null) { bot.goal = null; bot.look = null; if (o.quit) break
                val r = o.rally; if (r != null && JM.hypot(r[0] - bot.b.x, r[1] - bot.b.z) > 1.5) bot.goal = Goal(r[0], r[1], 2.6, 1.0); yield(Unit); continue }
            val dx = tg.b.x - bot.b.x; val dz = tg.b.z - bot.b.z; val d = JM.hypot(dx, dz)
            botFace(tg.b.x, tg.b.y + .8, tg.b.z)
            if (d > 1.9) bot.goal = Goal(tg.b.x, tg.b.z, o.speed, 1.4)
            else { bot.goal = null; hc -= DT; if (hc <= 0) { hc = .5; bot.swing = .32; if (tg is Shade) tg.reveal = max(tg.reveal, 1.4); damageMob(tg, o.dmg, bot.b.x, bot.b.z); if (!FAST) fx.sparkBurst(tg.b.x, tg.b.y + .8, tg.b.z, doubleArrayOf(.6, .95, 1.0), 8, 2.4, .15, .4) } }
            val sy = o.safeY; val r = o.rally; if (sy != null && r != null && bot.b.y <= sy) botTeleport(r[0], r[1], r[2])
            yield(Unit)
        }
        bot.goal = null; bot.look = null
    }
    suspend fun Script.wardenRound(w: Warden, T: Double, target: Double, mode: String) {
        var hc = 0.0
        while (simT < T && w.alive()) {
            if (mode == "bow") {
                bot.held = "bow"; bot.aim = true; botFace(w.b.x, w.b.y + 2.4, w.b.z); hc -= DT
                if (hc <= 0) { hc = 1.25; val dm = fitDmg(w, target, T, 1.25); if (dm > 0) fireArrow(w, dm) }
            } else {
                bot.aim = false; bot.held = "sword"
                val dx = w.b.x - bot.b.x; val dz = w.b.z - bot.b.z; val d = JM.hypot(dx, dz); botFace(w.b.x, w.b.y + 2.2, w.b.z)
                if (d > 2.6) bot.goal = Goal(w.b.x, w.b.z, 4.2, 2.2)
                else { bot.goal = null; hc -= DT; if (hc <= 0) { hc = .7; bot.swing = .34; val dm2 = fitDmg(w, target, T, .7); if (dm2 > 0) damageMob(w, dm2, bot.b.x, bot.b.z); if (!FAST) fx.sparkBurst(w.b.x, w.b.y + 2, w.b.z, doubleArrayOf(.4, 1.0, .95), 10, 2.6, .2, .4) }
                    if (bot.swing > .3 && rngS.next() < .06) bot.goal = Goal(bot.b.x - dx / d * 4, bot.b.z - dz / d * 4, 5.0, .6) }
            }
            yield(Unit)
        }
        bot.aim = false; bot.goal = null; bot.look = null
    }
    suspend fun Script.lordRound(m: Lord, T: Double, target: Double, bowEvery: Double, avg: Double) {
        var hc = 0.0; var orbitA = 0.0; var mode = "melee"; var mt = 0.0
        while (simT < T && m.alive()) {
            mt += DT
            if (mt > bowEvery) { mt = 0.0; mode = if (mode == "melee") "bow" else "melee" }
            val dx = m.b.x - bot.b.x; val dz = m.b.z - bot.b.z; val d = JM.hypot(dx, dz)
            if (bot.b.onGround && ((m.ringOn && Math.abs(d - m.ringR) < 2.2 && m.ringR < d) || (m.beam > 0 && Math.abs(JM.angDiff(JM.atan2(-dx, -dz), m.beamA)) < .3))) bot.b.vy = 8.4
            if (m.hide > 0) { bot.goal = null; botFace(m.b.x, m.b.y + 3, m.b.z); yield(Unit); continue }
            if (mode == "bow") {
                orbitA += DT * .35; val R = 12.0; var cx = m.b.x + JM.sin(orbitA) * R; var cz = m.b.z + JM.cos(orbitA) * R
                if (JM.hypot(cx - ARX, cz - ARZ) > ARR - 3) { cx = ARX + (cx - ARX) * .7; cz = ARZ + (cz - ARZ) * .7 }
                bot.goal = Goal(cx, cz, 3.2, .8); bot.held = "bow"; bot.aim = true; botFace(m.b.x, m.b.y + 3.5, m.b.z)
                hc -= DT; if (hc <= 0) { hc = 1.1; val dm = fitDmg(m, target, T, avg); if (dm > 0) fireArrow(m, dm * .9) }
            } else {
                bot.aim = false; bot.held = "sword"; botFace(m.b.x, m.b.y + 3, m.b.z)
                if (d > 3.4) bot.goal = Goal(m.b.x, m.b.z, 4.4, 3.0)
                else { bot.goal = null; hc -= DT; if (hc <= 0) { hc = .6; bot.swing = .34; val dm2 = fitDmg(m, target, T, avg); if (dm2 > 0) damageMob(m, dm2, bot.b.x, bot.b.z); if (!FAST) fx.sparkBurst(m.b.x, m.b.y + 2.6, m.b.z, doubleArrayOf(.8, .6, 1.0), 12, 3.0, .22, .45) }
                    if (rngS.next() < .012) { val ux = -dz / d; val uz = dx / d; val sd = if (rngS.next() < .5) 1 else -1; bot.goal = Goal(bot.b.x + ux * 5 * sd - dx / d * 2, bot.b.z + uz * 5 * sd - dz / d * 2, 5.4, .6) } }
            }
            yield(Unit)
        }
        bot.aim = false; bot.goal = null; bot.look = null
    }
    suspend fun Script.lordPhase2(m: Lord, T: Double, target: Double) {
        var hc = 0.0; var nextPing = simT + .5; bot.held = "sword"
        m.ctl = { mm, _ -> mm.hide = if (simT - lastPing > 3.2) 1.0 else 0.0; mm.chase = simT - lastPing < 3.2; if (simT - lastPing > 3.2) { mm.b.vx *= .5; mm.b.vz *= .5 } }
        while (simT < T && m.alive()) {
            if (simT >= nextPing) { nextPing = simT + 5.5; echoPing(30.0); lastPing = simT }
            val sh = nearFoe(6.0, listOf("shade")) as Shade?
            if (sh != null && sh.awake && sh.reveal > 0) {
                val d = JM.hypot(sh.b.x - bot.b.x, sh.b.z - bot.b.z); botFace(sh.b.x, sh.b.y + 1, sh.b.z)
                if (d > 1.9) bot.goal = Goal(sh.b.x, sh.b.z, 3.6, 1.4) else { bot.goal = null; hc -= DT; if (hc <= 0) { hc = .5; bot.swing = .32; damageMob(sh, 6.0, bot.b.x, bot.b.z) } }
            } else if (m.hide <= 0) {
                val ld = JM.hypot(m.b.x - bot.b.x, m.b.z - bot.b.z); botFace(m.b.x, m.b.y + 3, m.b.z)
                if (ld > 3.4) bot.goal = Goal(m.b.x, m.b.z, 4.6, 3.0) else { bot.goal = null; hc -= DT; if (hc <= 0) { hc = .55; bot.swing = .34; val dm = fitDmg(m, target, T, 1.9); if (dm > 0) damageMob(m, dm, bot.b.x, bot.b.z); if (!FAST) fx.sparkBurst(m.b.x, m.b.y + 2.6, m.b.z, doubleArrayOf(.8, .6, 1.0), 12, 3.0, .22, .45) } }
            } else { bot.goal = null; bot.look = null }
            yield(Unit)
        }
        m.ctl = null; m.hide = 0.0; bot.goal = null; bot.look = null
    }
    fun lordAI(phase: Int): (Lord, Double) -> Unit = { m, dt ->
        m.cd -= dt
        if (m.cd <= 0 && m.boomT <= 0 && m.slamT <= 0 && m.beam <= 0) {
            val d = JM.hypot(bot.b.x - m.b.x, bot.b.z - m.b.z); val r = rngS.next()
            if (phase == 3 && r < .4) { m.beam = 6.0; m.beamA = JM.atan2(bot.b.x - m.b.x, bot.b.z - m.b.z) - 1.2; m.cd = 10.0; sfx("roar") }
            else if (d < 7 && r < .75) { m.slamT = 1.2; m.cd = if (phase == 3) 5.0 else 7.0 }
            else { m.boomT = 1.4; m.cd = if (phase == 3) 6.0 else 8.5; sfx("roar") }
        }
        m.speed = if (phase == 3) 3.1 else 2.4
    }

    // ---------- scene generators ----------
    private fun path4(x0: Int, z0: Int, x1: Int, z1: Int): List<IntArray> {
        val out = ArrayList<IntArray>(); var x = x0; var z = z0; val dx = Math.abs(x1 - x0); val dz = Math.abs(z1 - z0); val sx = if (x1 > x0) 1 else -1; val sz = if (z1 > z0) 1 else -1
        while (x != x1 || z != z1) {
            val ex = if (dx != 0) (Math.abs(x - x0) + .5) / dx else 9.0; val ez = if (dz != 0) (Math.abs(z - z0) + .5) / dz else 9.0
            if (x == x1) z += sz else if (z == z1) x += sx else if (ex <= ez) x += sx else z += sz
            out.add(intArrayOf(x, z))
        }
        return out
    }
    suspend fun Script.walkBridge(x0: Int, z0: Int, x1: Int, z1: Int, Y: Int, id: Int, T0: Double, T1: Double) {
        val cells = path4(x0, z0, x1, z1); val n = cells.size
        bot.held = id
        for (i in 0 until n) {
            val c = cells[i]
            until(T0 + (i + .5) / n * (T1 - T0) - .2)
            if (getB(c[0], Y, c[1]) == 0) { botFace(c[0] + .5, Y + .5, c[1] + .5); bot.swing = .3; placeB(c[0], Y, c[1], id) }
            val prev = if (i > 0) cells[i - 1] else intArrayOf(x0, z0)
            walkTo(prev[0] + .5, prev[1] + .5, WalkOpt(speed = 2.0, tol = .35, timeout = 4.0))
        }
        bot.look = null
    }
    suspend fun Script.buildList6(list: List<IntArray>, id: Int, sx: Double, sz: Double, T0: Double, T1: Double, reach: Double) {
        val n = list.size
        for (i in 0 until n) {
            val q = list[i]
            until(T0 + (i + .5) / n * (T1 - T0) - .25)
            val d = JM.hypot(q[0] + .5 - bot.b.x, q[2] + .5 - bot.b.z)
            if (d > reach || q[1] > bot.b.y + 4.2) walkTo(sx, sz, WalkOpt(speed = 4.2, tol = .5, timeout = 8.0))
            botFace(q[0] + .5, q[1] + .5, q[2] + .5); bot.swing = .28; bot.held = id
            placeB(q[0], q[1], q[2], id)
            wait(.15)
        }
        bot.look = null
    }
    suspend fun Script.mazeWalk(T: Double) {
        val P = A2PATH; var i = 0; var nextPing = simT + 1
        sneakOn = true; bot.held = "sword"
        while (simT < T) {
            if (simT >= nextPing) { nextPing = simT + 6; echoPing(15.0); lastPing = simT }
            val tg = nearFoe(6.0, listOf("shade")) as Shade?
            if (tg != null && tg.awake && navClear(bot.b.x, bot.b.z, tg.b.x, tg.b.z, bot.b.y)) { fightMobs(min(T, simT + 14), FOpt(kinds = listOf("shade"), quit = true, range = 7.0, speed = 2.8, dmg = 5.0)); continue }
            if (i < P.size) {
                val c = P[i]; val tl = T - simT; val left = P.size - i; val sp = clamp(5 / max(1.0, tl / left - 1.5), 1.1, 2.6)
                walkTo(c[0], c[1], WalkOpt(speed = sp, tol = .45, timeout = 16.0))
                i++
                if (i % 4 == 0) { bot.spin = false; botFace(c[0] + 3, A2Y + 1.6, c[1]); wait(1.2); bot.look = null }
            } else { bot.goal = null; yield(Unit) }
        }
        sneakOn = false; bot.goal = null; bot.look = null
    }
    suspend fun Script.platWalk(T: Double) {
        val P = A2PLAT; val n = P.size; val t0 = simT
        for (i in 0 until n) {
            val p = P[i]; until(t0 + (i + .5) / n * (T - t0) - 1.2)
            walkTo(p.x + .5, p.z + .5, WalkOpt(speed = 2.4, tol = .3, timeout = 10.0))
            if (i % 5 == 2) { botFace(p.x + 6.0, A2Y - 6.0, p.z.toDouble()); wait(.8); bot.look = null }
        }
    }
    suspend fun Script.arenaCollapse(T: Double) {
        var ring = ARR
        while (simT < T) {
            quake = max(quake, .6)
            for (k in 0 until 3) { val a = rngS.next() * 6.283; val rr = ARR + 1 + rngS.next() * 1.5; val x = JM.floorI(ARX + JM.cos(a) * rr); val z = JM.floorI(ARZ + JM.sin(a) * rr); val y = A3Y + 8 + JM.floorI(rngS.next() * 28)
                if (getB(x, y, z) != 0) { setB(x, y, z, 0); spawnFaller(x, y, z, B.VOIDBR) } }
            if (rngS.next() < .25 && ring > 9) {
                for (q in 0 until 40) { val a2 = q / 40.0 * 6.283; val fx0 = JM.floorI(ARX + JM.cos(a2) * ring); val fz0 = JM.floorI(ARZ + JM.sin(a2) * ring)
                    if (getB(fx0, A3Y, fz0) != 0) { setB(fx0, A3Y, fz0, 0); if (q % 3 == 0) spawnFaller(fx0, A3Y, fz0, B.VOIDST) } }
                ring -= 1
            }
            wait(.35)
        }
    }
    suspend fun Script.plazaCollapse(T: Double) {
        while (simT < T) {
            quake = max(quake, .7)
            val a = rngS.next() * 6.283; val rr = 4 + rngS.next() * 14; val x = JM.floorI(64 + JM.cos(a) * rr); val z = JM.floorI(62 + JM.sin(a) * rr * .8); var y = DCFY + 1
            while (y < H - 2 && getB(x, y, z) == 0) y++
            if (y < H - 2 && y > DCFY + 3) { setB(x, y, z, 0); spawnFaller(x, y - 1, z, B.DEEP) }
            wait(.28)
        }
    }
    fun spiralPts(): List<DoubleArray> {
        val out = arrayListOf(doubleArrayOf(ARX + .5, A3Y + 3.5, ARZ + .5), doubleArrayOf(ARX + 4.0, A3Y + 6.0, ARZ + 2.0)); val turns = 5.5; val n = 44
        for (i in 0..n) { val k = i.toDouble() / n; val a = k * turns * 6.283; val r = lerp(6.0, 13.0, min(1.0, k * 3)) * (1 - sstep(.85, 1.0, k) * .7)
            out.add(doubleArrayOf(ARX + JM.cos(a) * r, lerp(A3Y + 8.0, 64.0, k), ARZ + JM.sin(a) * r)) }
        out.add(doubleArrayOf(ARX.toDouble(), 72.0, ARZ - 6.0)); out.add(doubleArrayOf(ARX - 8.0, 78.0, ARZ - 14.0))
        return out
    }

    // ---------- the episode ----------
    private fun face(x: Double, y: Double, z: Double) = botFace(x, y, z)
    override suspend fun Script.mainScript() {
        // intro
        mark("home"); bot.held = "pickaxe"; bot.tier = 3; bot.elytra = true
        wait(6.0)
        kotlin.run { val tour = listOf(doubleArrayOf(46.5, 61.0), doubleArrayOf(54.0, 56.0), doubleArrayOf(62.0, 48.0), doubleArrayOf(63.5, 41.5), doubleArrayOf(52.0, 41.5), doubleArrayOf(46.5, 57.5)); var i = 0
            while (simT < T("prep") - 10) { val q = tour[i % tour.size]; i++; walkTo(q[0], q[1], WalkOpt(speed = 2.8, timeout = 16.0)); bot.spin = true; wait(3.0); bot.spin = false } }
        face(PYRX + .5, PYRY + 5.0, PYRZ + .5)
        // prep
        until(T("wool") - 4); bot.look = null; mark("prep")
        walkTo(58.5, 58.0, WalkOpt(speed = 3.0, timeout = 16.0))
        face(58.5, 27.0, 63.0); bot.work = true; bot.held = "shears"
        wait(8.0)
        bot.work = false; inc("wool", 24); tq("白い羊毛", 24); bot.look = null
        wander(T("craftW") - 6, 58.0, 57.0, 3.0, WanderOpt(speed = 2.0))
        walkTo(45.5, 51.5, WalkOpt(speed = 3.0, timeout = 20.0))
        face(42.5, 27.5, 48.5); bot.work = true; bot.held = "pickaxe"
        wait(10.0)
        bot.work = false; tq("松明", 32); bot.look = null
        wander(T("brew") - 6, 45.5, 51.0, 2.0, WanderOpt(speed = 1.6))
        face(43.5, 27.5, 48.5); bot.work = true
        wait(12.0)
        bot.work = false; inc("potion", 7); tq("暗視のポーション", 3); tq("回復のポーション", 4)
        wait(8.0)
        tq("金のリンゴ", 3); bot.look = null
        wander(T("gear") - 10, 45.5, 51.0, 2.0, WanderOpt(speed = 1.6))
        walkTo(38.5, 38.5, WalkOpt(speed = 3.2, timeout = 24.0))
        face(38.5, 27.5, 33.5); bot.work = true
        wait(6.0)
        bot.work = false; inv["totem"] = 1; tq("不死のトーテム", 1); inc("arrow", 64); tq("矢", 64)
        wait(6.0)
        bot.held = "sword"; bot.tier = 3; tq("ダイヤの剣", 1); bot.look = null
        wander(T("beacon") - 10, 38.5, 40.0, 3.0, WanderOpt(speed = 1.8))
        walkTo(46.5, 60.5, WalkOpt(speed = 3.0, timeout = 24.0))
        mark("beacon"); face(PYRX + .5, PYRY + 6.0, PYRZ + .5); bot.held = "torch"
        until(T("warpC") - 20); bot.look = null; bot.spin = true
        until(T("warpC") - 4); bot.spin = false; sfx("portal")
        // city
        until(T("warpC"))
        dimSwitch(2); bot.held = "torch"; bot.tier = 3; bot.hp = 20.0; botTeleport(DCAX, DCAZ, DCFY + .02); bot.yaw = Math.PI * .5; mark("city")
        wait(6.0)
        walkTo(12.6, 64.5, WalkOpt(speed = 1.6, timeout = 12.0))
        mark("wall"); bot.held = "pickaxe"
        kotlin.run { val wl = ArrayList<IntArray>(); var y = DCFY + 3; while (y >= DCFY) { for (z in 62..66) wl.add(intArrayOf(14, y, z)); y-- }
            for (c in wl) { mineB(c[0], c[1], c[2], .9); wait(.4) } }
        walkTo(16.5, 64.5, WalkOpt(speed = 1.4, timeout = 10.0))
        until(T("sneak"))
        mark("sneak"); sneakOn = true; bot.held = B.WOOLW
        suspend fun Script.coverAll(cover: List<Sensor6>, Tend: Double, pause: Double) {
            val T0 = simT; var k = 0
            for (s in cover) {
                until(T0 + k * ((Tend - T0) / cover.size))
                walkTo(s.x, if (s.z < 64) s.z + 2 else s.z - 2, WalkOpt(speed = if (pause > 1.1) 1.3 else 1.4, timeout = 30.0))
                face(s.x, s.y + .5, s.z); bot.swing = .3; coverSensor(s); k++
                wait(pause)
                bot.look = null
            }
        }
        coverAll(SENS.filter { it.y == DCFY && it.x < 42 }.sortedBy { it.x }, T("miss") - 30, 1.2)
        walkTo(43.5, 64.5, WalkOpt(speed = 1.3, timeout = 30.0))
        until(T("miss") - 6)
        walkTo(46.5, 61.6, WalkOpt(speed = 1.2, timeout = 12.0))
        until(T("miss"))
        mark("miss"); val sh0 = SHRIEK[0]; sculkPulse(46.5, DCFY.toDouble(), 60.5, 0x40e0ff, false)
        wait(1.5)
        sculkPulse(sh0[0], sh0[1], sh0[2], 0x9ae8ff, true); darkT = 3.0; alertV = .66; sfx("roar")
        wait(4.0)
        bot.held = "torch"
        walkTo(40.5, 55.2, WalkOpt(speed = 2.6, timeout = 14.0))
        mark("hide"); face(46.0, DCFY + 1.5, 62.0)
        while (simT < T("calm")) { alertV = max(.25, alertV - DT * .004); yield(Unit) }
        mark("calm"); bot.look = null; bot.held = B.WOOLW
        coverAll(SENS.filter { it.y == DCFY && it.x >= 42 && it.x < 70 && !it.wool }.sortedBy { it.x }, T("plaza") - 12, 1.0)
        walkTo(64.5, 66.5, WalkOpt(speed = 1.4, timeout = 30.0))
        until(T("plaza"))
        mark("plaza"); bot.held = "torch"; face(64.5, DCFY + 4.0, 70.5)
        until(T("sector") - 30); bot.look = null
        walkTo(32.5, 64.5, WalkOpt(speed = 1.5, timeout = 40.0))
        // sector
        until(T("sector")); mark("sector")
        walkTo(32.5, 72.0, WalkOpt(speed = 1.4, timeout = 20.0))
        walkTo(32.5, 86.0, WalkOpt(speed = 1.4, timeout = 30.0))
        walkTo(32.5, 95.0, WalkOpt(speed = 1.3, timeout = 20.0))
        until(T("lib")); mark("lib"); face(40.0, DCSY + 3.0, 110.0)
        wait(12.0); bot.look = null; bot.spin = true
        wait(10.0); bot.spin = false
        until(T("chests"))
        kotlin.run { val cs = listOf(doubleArrayOf(38.5, 97.4, 0.0, 3.0), doubleArrayOf(22.5, 102.7, 4.0, 2.0), doubleArrayOf(26.5, 111.3, 0.0, 2.0), doubleArrayOf(48.5, 117.3, 2.0, 2.0), doubleArrayOf(44.5, 119.7, 5.0, 1.0), doubleArrayOf(57.5, 102.7, 3.0, 2.0))
            val T0 = simT; var k = 0; bot.held = "torch"
            for (c in cs) {
                until(T0 + k * ((T("crystal") - 20 - T0) / cs.size))
                walkTo(c[0], c[1], WalkOpt(speed = 1.4, timeout = 40.0))
                val ch = SCHESTS[c[2].toInt()]; face(ch[0] + .5, ch[1] + .5, ch[2] + .5)
                wait(2.5)
                inc("shard", c[3].toInt()); tq("エコーシャード", c[3].toInt()); sfx("chime"); k++
                wait(3.0); bot.look = null
            } }
        until(T("crystal") - 16)
        walkTo(33.5, 110.4, WalkOpt(speed = 1.4, timeout = 30.0))
        until(T("crystal"))
        mark("crystal"); bot.held = "pickaxe"
        for (c in listOf(intArrayOf(32, DCSY, 112), intArrayOf(33, DCSY + 1, 113), intArrayOf(33, DCSY, 113), intArrayOf(34, DCSY + 2, 114), intArrayOf(34, DCSY + 1, 114), intArrayOf(34, DCSY, 114))) {
            mineB(c[0], c[1], c[2], 2.2); if (!FAST) fx.sparkBurst(c[0] + .5, c[1] + .5, c[2] + .5, doubleArrayOf(.5, .95, 1.0), 30, 3.0, .25, .8); wait(6.0) }
        inc("shard", 8); tq("エコーシャード", 8); bot.held = "torch"
        wander(T("compass") - 20, 33.0, 108.0, 3.0, WanderOpt(speed = 1.3))
        walkTo(40.5, 98.6, WalkOpt(speed = 1.4, timeout = 30.0))
        until(T("compass"))
        mark("compass"); face(40.5, DCSY + .5, 100.5); bot.work = true
        wait(8.0)
        bot.work = false; inc("shard", -8); inv["compass"] = 1; tq("回復コンパス", 1); sfx("diamond")
        wait(6.0)
        bot.held = "compass"; face(64.5, DCFY + 3.0, 70.5)
        until(T("backC")); bot.look = null; bot.held = "torch"
        walkTo(32.5, 94.0, WalkOpt(speed = 1.6, timeout = 30.0))
        walkTo(32.5, 72.0, WalkOpt(speed = 1.8, timeout = 30.0))
        walkTo(32.5, 64.5, WalkOpt(speed = 1.8, timeout = 20.0))
        walkTo(76.0, 64.5, WalkOpt(speed = 1.8, timeout = 50.0))
        walkTo(92.0, 64.5, WalkOpt(speed = 1.6, timeout = 30.0))
        // the warden rematch
        until(T("cath")); mark("cath"); sneakOn = false; val fy = DCFY.toDouble()
        walkTo(100.5, 64.5, WalkOpt(speed = 1.2, timeout = 20.0))
        face(CATHX + .5, fy + 1, CATHZ + .5)
        until(T("wUp") - 12)
        val w = spawnWarden(CATHX + .5, CATHZ + .5); w.mode = "sleep"; w.hp = 500.0; w.maxHp = 500.0; for (k in 0 until 4) sculkPulse(CATHX + .5, fy, CATHZ + .5, 0x9ae8ff, true); darkT = 2.0
        until(T("wUp"))
        mark("wUp"); wardenEmerge(w); bossRef = w; bossName = "ウォーデン"; w.speed = 3.2; w.canBoom = false
        w.ctl = { m, _ -> val onLedge = bot.b.y > DCFY + 3; m.chase = !onLedge && simT > T("wR1") - 4; m.canBoom = simT > T("wR1") }
        until(T("wR1") - 6)
        walkTo(103.5, 47.6, WalkOpt(speed = 4.4, timeout = 10.0))
        if (bot.b.y < fy + 5) botTeleport(100.5, 50.5, fy + 6.02)
        wardenRound(w, T("wR2"), 400.0, "bow")
        botTeleport(103.5, 54.5, fy + .02)
        wardenRound(w, T("wR3") - 8, 330.0, "melee")
        walkTo(115.5, 47.6, WalkOpt(speed = 4.6, timeout = 10.0))
        if (bot.b.y < fy + 5) botTeleport(118.5, 50.5, fy + 6.02)
        wardenRound(w, T("wR4"), 240.0, "bow")
        botTeleport(115.5, 54.5, fy + .02)
        wardenRound(w, T("wR5") - 8, 170.0, "melee")
        walkTo(115.5, 81.4, WalkOpt(speed = 4.6, timeout = 10.0))
        if (bot.b.y < fy + 5) botTeleport(118.5, 78.5, fy + 6.02)
        wardenRound(w, T("wR6"), 90.0, "bow")
        botTeleport(115.5, 74.5, fy + .02)
        wardenRound(w, T("wTotem") - 4, 40.0, "melee")
        w.canBoom = true; w.boom = 1.5; w.cd = 99.0; bot.hp = min(bot.hp, 5.0)
        until(T("wTotem"))
        mark("wTotem"); bot.healT = 0.0; hurtBot(40.0, w.b.x, w.b.z); w.canBoom = false
        wardenRound(w, T("wK"), 0.0, "melee")
        if (w.alive()) killMob(w, true); mark("wK"); tq("スカルクの心臓", 1); bot.held = "sword"; sfx("diamond")
        wait(4.0); bot.spin = true
        wait(8.0); bot.spin = false; bot.held = "torch"
        walkTo(109.5, 60.5, WalkOpt(speed = 2.0, timeout = 12.0))
        face(109.5, fy, 64.5); bot.work = true
        wait(6.0); bot.work = false; bot.look = null
        wander(T("gateWalk"), 104.0, 64.0, 5.0, WanderOpt(speed = 1.6))
        // the gate
        until(T("gateWalk")); mark("gateWalk"); clearWardens()
        walkTo(80.0, 64.5, WalkOpt(speed = 2.4, timeout = 30.0))
        walkTo(64.5, 67.6, WalkOpt(speed = 2.2, timeout = 30.0))
        until(T("shards"))
        mark("shards"); SLOTS.forEach { setB(it[0], it[1], it[2], B.REINF) }
        buildList6(SLOTS, B.ECHO, 64.5, 67.6, T("shards") + 2, T("ignite") - 6, 6.0)
        inc("shard", -8); tq("エコーシャード", -8)
        until(T("ignite"))
        mark("ignite"); SLOTS.forEach { mkBeam(it[0] + .5, it[1].toDouble(), it[2] + .5, 26.0, 0x9af6ff, .25) }; sfx("portal"); quake = .3; addLampHere(64, DCFY + 3, 70, 15.0)
        while (simT < T("ignite") + 60) { quake = max(quake, .2 + (simT - T("ignite")) / 120); if (!FAST && Math.random() < .2) fx.sparkBurst(64.5, DCFY + 3.5, 70.5, doubleArrayOf(.6, .4, 1.0), 10, 3.0, .2, .8); yield(Unit) }
        for (x in 62..66) for (y in DCFY + 1..DCFY + 6) setB(x, y, 70, B.ABYSSP)
        mkBeam(64.5, DCFY + 1.0, 70.5, 30.0, 0xb07cff, 2.2); if (!FAST) { sfx("boom"); fx.sparkBurst(64.5, DCFY + 4.0, 70.5, doubleArrayOf(.7, .5, 1.0), 160, 9.0, .4, 1.4) }
        until(T("collapse")); mark("collapse")
        plazaCollapse(T("open"))
        quake = .2; mark("open")
        walkTo(64.5, 68.8, WalkOpt(speed = 1.4, timeout = 10.0))
        face(64.5, DCFY + 3.5, 71.0)
        until(T("through")); bot.look = null
        walkTo(64.5, 70.6, WalkOpt(speed = 1.2, timeout = 8.0, y = DCFY + .02))
        // abyss layer 1
        until(T("warpA1"))
        dimSwitch(1); clearBeams(); bot.held = "torch"; bot.elytra = true; botTeleport(A1AX, A1AZ, 25.02); bot.yaw = Math.PI * .5; mark("a1")
        wait(8.0); bot.spin = true
        wait(30.0); bot.spin = false; face(60.0, 50.0, 60.0)
        until(T("bridge1") - 6); bot.look = null
        walkTo(22.5, 63.5, WalkOpt(speed = 2.0, timeout = 12.0))
        mark("bridge1")
        walkBridge(22, 63, 31, 59, 24, B.VOIDBR, T("bridge1") + 4, T("bridge1") + 70)
        walkTo(36.5, 58.5, WalkOpt(speed = 2.2, timeout = 20.0))
        until(T("crawl1"))
        mark("crawl1"); for (p in listOf(40 to 54, 33 to 62, 39 to 62)) spawnCrawler(p.first + .5, p.second + .5, 25.0)
        wait(40.0)
        for (p in listOf(32 to 56, 40 to 60, 36 to 63)) spawnCrawler(p.first + .5, p.second + .5, 25.0)
        fightMobs(T("broken") - 10, FOpt(rally = doubleArrayOf(36.5, 58.5, 25.02), safeY = 20.0))
        walkTo(41.5, 60.5, WalkOpt(speed = 2.0, timeout = 12.0))
        until(T("broken")); mark("broken")
        walkBridge(41, 60, 51, 68, 24, B.VOIDBR, T("broken") + 3, T("isleC") - 6)
        walkTo(56.5, 70.5, WalkOpt(speed = 2.2, timeout = 20.0))
        mark("isleC")
        until(T("crawl2"))
        for (p in listOf(52 to 66, 60 to 74, 61 to 66, 52 to 74)) spawnCrawler(p.first + .5, p.second + .5, 25.0)
        fightMobs(T("glide") - 12, FOpt(rally = doubleArrayOf(56.5, 70.5, 25.02), safeY = 20.0))
        walkTo(59.5, 70.5, WalkOpt(speed = 2.0, timeout = 10.0))
        bot.held = "rocket"; face(80.0, 32.0, 74.0)
        until(T("glide"))
        mark("glide"); bot.look = null
        flyPath(listOf(doubleArrayOf(60.0, 25.6, 70.5), doubleArrayOf(66.0, 29.0, 74.0), doubleArrayOf(76.0, 32.0, 78.0), doubleArrayOf(90.0, 33.0, 76.0), doubleArrayOf(100.0, 32.0, 66.0), doubleArrayOf(100.0, 31.0, 50.0), doubleArrayOf(90.0, 30.0, 44.0), doubleArrayOf(82.0, 28.5, 50.0), doubleArrayOf(84.5, 27.6, 56.5)),
            T("isleD") - T("glide") - 2, doubleArrayOf(.05, .35, .65))
        mark("isleD"); bot.held = "sword"; botTeleport(84.5, 56.5, 27.02); bot.yaw = Math.PI
        until(T("crawl3"))
        mark("crawl3"); for (p in listOf(78 to 52, 90 to 52, 84 to 62, 80 to 60)) spawnCrawler(p.first + .5, p.second + .5, 27.0)
        wait(30.0)
        for (p in listOf(88 to 62, 78 to 56, 90 to 58)) spawnCrawler(p.first + .5, p.second + .5, 27.0)
        fightMobs(T("bridge2") - 12, FOpt(rally = doubleArrayOf(84.5, 56.5, 27.02), safeY = 22.0))
        walkTo(91.5, 57.5, WalkOpt(speed = 2.0, timeout = 12.0))
        until(T("bridge2")); mark("bridge2")
        walkBridge(91, 57, 101, 64, 26, B.VOIDBR, T("bridge2") + 4, T("gate1") - 14)
        walkTo(109.5, 66.5, WalkOpt(speed = 2.0, timeout = 20.0))
        until(T("gate1"))
        mark("gate1"); face(A1G[0] + 4.5, A1G[1] + 4.0, A1G[2] + .5)
        for (y in A1G[1] + 2..A1G[1] + 6) for (z in A1G[2] - 2..A1G[2] + 2) setB(A1G[0] + 4, y, z, B.ABYSSP)
        mkBeam(A1G[0] + 4.5, A1G[1] + 1.0, A1G[2] + .5, 20.0, 0xb07cff, 1.6); sfx("portal")
        until(T("warpA2") - 12); bot.look = null
        walkTo(112.6, 66.5, WalkOpt(speed = 1.2, timeout = 10.0, y = A1G[1] + 1.02))
        // abyss layer 2
        until(T("warpA2"))
        dimSwitch(3); clearBeams(); clearFoes(); bot.held = "sword"; botTeleport(A2AX, A2AZ, A2Y + 1.02); bot.yaw = Math.PI * .5; mark("maze")
        A2SHADES.forEach { spawnShade(it[0], it[1], A2Y + 1.0) }
        wait(10.0)
        walkTo(9.5, 64.5, WalkOpt(speed = 1.4, timeout = 12.0))
        mazeWalk(T("plat") - 6)
        walkTo(A2PSX - .5, A2PSZ + .5, WalkOpt(speed = 1.6, timeout = 14.0))
        until(T("plat"))
        mark("plat"); clearFoes(); bot.held = "torch"
        platWalk(T("gate2") - 8)
        walkTo(A2GX - 1.5, A2GZ + .5, WalkOpt(speed = 2.0, timeout = 16.0))
        until(T("gate2"))
        mark("gate2")
        buildList6(A2SOCK, B.ECHO, A2GX + .5, A2GZ + .5, T("gate2") + 20, T("gate2") + 70, 6.0)
        inc("shard", -4); tq("エコーシャード", -4); A2SOCK.forEach { mkBeam(it[0] + .5, it[1].toDouble(), it[2] + .5, 20.0, 0x9af6ff, .22) }; sfx("portal")
        wait(24.0)
        for (y in A2Y + 2..A2Y + 6) for (z in A2GZ - 2..A2GZ + 2) setB(A2GX + 3, y, z, B.ABYSSP)
        if (!FAST) { sfx("boom"); fx.sparkBurst(A2GX + 3.5, A2Y + 4.0, A2GZ + .5, doubleArrayOf(.7, .5, 1.0), 120, 8.0, .35, 1.2) }; quake = .4
        until(T("warpA3") - 10)
        walkTo(A2GX + 3.6, A2GZ + .5, WalkOpt(speed = 1.2, timeout = 9.0, y = A2Y + 1.02))
        // abyss layer 3
        until(T("warpA3"))
        dimSwitch(4); clearBeams(); clearFoes(); bot.held = "torch"; botTeleport(A3AX, A3AZ, A3Y + 1.02); bot.yaw = Math.PI * .5; mark("murals"); spawnLord(ARX + .5, ARZ + .5, A3Y + 3.0)
        wait(10.0)
        kotlin.run { val mx = intArrayOf(6, 16, 26, 36, 46, 56); val T0 = simT; var k = 0
            for (x in mx) {
                until(T0 + k * ((T("hall") - 14 - T0) / mx.size))
                walkTo(x + .5, 64.5, WalkOpt(speed = 1.3, timeout = 30.0))
                face(x + .5, A3Y + 3.5, 59.0); wait(18.0)
                face(x + .5, A3Y + 3.5, 70.0); wait(14.0)
                bot.look = null; k++
            } }
        until(T("hall")); mark("hall")
        walkTo(67.5, 64.5, WalkOpt(speed = 1.0, timeout = 40.0))
        bot.spin = true; wait(30.0); bot.spin = false
        walkTo(74.0, 64.5, WalkOpt(speed = .9, timeout = 30.0))
        until(T("arena")); mark("arena"); bot.held = "sword"
        walkTo(80.5, 64.5, WalkOpt(speed = 1.0, timeout = 30.0))
        face(ARX + .5, A3Y + 5.0, ARZ + .5)
        // the lord
        until(T("lordUp"))
        val L = lord!!
        mark("lordUp"); L.mode = "rise"; bossRef = L; bossName = "深淵の主"; quake = 1.0; if (!FAST) { sfx("roar"); fx.sparkBurst(L.b.x, L.b.y + 3, L.b.z, doubleArrayOf(.7, .5, 1.0), 160, 8.0, .35, 1.3) }
        until(T("p1"))
        mark("p1"); bot.look = null; L.chase = true; L.ctl = lordAI(1)
        lordRound(L, T("p2"), 800.0, 26.0, .9)
        mark("p2"); L.ctl = null; L.boomT = 0.0; L.slamT = 0.0
        A3BOSS.forEach { setB(it.x, it.y, it.z, B.VOIDBR) }; lamps.clear(); lamps.addAll(A3LAMPS); darkT = 3.0
        for (k in 0 until 6) { val a = k / 6.0 * 6.283; val sh = spawnShade(ARX + JM.cos(a) * 12, ARZ + JM.sin(a) * 12, A3Y + 1.0); sh.awake = true }
        lordPhase2(L, T("p3") - 12, 400.0)
        clearFoes()
        until(T("p3"))
        mark("p3"); A3BOSS.forEach { setB(it.x, it.y, it.z, B.SOULL); lamps.add(it) }; L.ctl = lordAI(3); L.chase = true; L.ent.root.scale.set(3.1, 3.1, 3.1); quake = 1.0; sfx("roar")
        lordRound(L, T("lordK"), 0.0, 30.0, .9)
        if (L.alive()) killMob(L, true); mark("lordK"); L.ctl = null; quake = 1.2; bot.held = "sword"; sfx("bossdie")
        wait(8.0); bot.spin = true
        until(T("core") - 4); bot.spin = false
        // escape
        until(T("core")); mark("core")
        walkTo(ARX - 3.5, ARZ + .5, WalkOpt(speed = 2.4, timeout = 14.0))
        face(ARX + .5, A3Y + 3.5, ARZ + .5); bot.work = true
        wait(4.0)
        bot.work = false; inv["core"] = 1; inv["star"] = 1; bot.held = "star"; tq("深淵の核", 1); if (!FAST) { sfx("diamond"); fx.sparkBurst(ARX + .5, A3Y + 4.0, ARZ + .5, doubleArrayOf(.6, .95, 1.0), 120, 6.0, .3, 1.2) }
        until(T("collapse2"))
        mark("collapse2"); val sp = spiralPts()
        kotlin.run { var i = 3; while (i < sp.size - 2) { val p = sp[i]; val q = sp[i + 1]; mkRing(p[0], p[1], p[2], q[0] - p[0], q[1] - p[1], q[2] - p[2], 3.2, 0xffd25a); i += 4 } }
        for (q in rings) ringShow(q)
        arenaCollapse(T("fly") - 6)
        walkTo(ARX + .5, ARZ - 1.5, WalkOpt(speed = 3.0, timeout = 8.0))
        bot.held = "rocket"
        until(T("fly")); mark("fly")
        flyPath(sp, T("top") - T("fly"), doubleArrayOf(.02, .15, .3, .45, .6, .75, .9))
        mark("top")
        until(T("warpS"))
        // epilogue
        dimSwitch(0); clearRings(); clearFallers(); clearFoes(); bot.held = "star"; bot.elytra = true; botTeleport(63.5, 41.5, 27.02); bot.yaw = Math.PI; mark("homeS"); quake = 0.0
        wait(10.0); face(120.0, 40.0, 41.5)
        wait(20.0); bot.look = null
        walkTo(46.5, 60.5, WalkOpt(speed = 2.2, timeout = 30.0))
        face(PYRX + .5, PYRY + 6.0, PYRZ + .5)
        until(T("outro")); bot.look = null; mark("outro")
        wander(T("end") - 30, 46.5, 58.0, 4.0, WanderOpt(speed = 1.8))
        bot.held = "star"; face(46.5, 70.0, 40.0)
        until(T("end"))
        while (true) yield(Unit)
    }

    // ---------- camera ----------
    private fun aim6(tg: Mob, key: String, dist: Double, h: Double, side: Double, fov: Double): Plan {
        val b = bot.b; val dx = tg.b.x - b.x; val dz = tg.b.z - b.z; val d = JM.hypot(dx, dz).let { if (it == 0.0) 1.0 else it }; val ux = dx / d; val uz = dz / d
        camP.set(b.x - ux * dist - uz * side, b.y + h, b.z - uz * dist + ux * side); camL.set(tg.b.x, tg.b.y + (tg.aimY ?: 1.0), tg.b.z)
        return Plan("aim:$key", fov, clip = true)
    }
    private fun fixedPlan(key: String, px: Double, py: Double, pz: Double, lx: Double, ly: Double, lz: Double, fov: Double): Plan { camP.set(px, py, pz); camL.set(lx, ly, lz); return Plan("fx:$key", fov) }
    private fun fi(v: Double) = JM.floorI(v).toString()
    fun flightCam(t: Double, t0: Double): Plan {
        val ix = cyc(t, t0, 9.0, 6); val kk = fi((t - t0) / 54)
        return when (ix) {
            0 -> chasePlan("a0$kk", 6.0, 2.2, 0.0, 6.0, 72.0); 1 -> frontPlan("a1$kk", 9.0, 1.4, 62.0); 2 -> chasePlan("a2$kk", 3.6, .6, 2.6, 8.0, 76.0); 3 -> fpsFlight("a3$kk")
            4 -> orbitPlan(bot.b.x, bot.b.y, bot.b.z, 9.0, 2.5, t * .5, .45, 0.0, t, 0.0, 66.0, true); else -> chasePlan("a5$kk", 12.0, 5.0, -3.0, 4.0, 66.0)
        }
    }
    fun landCam(t: Double, t0: Double, pre: String): Plan {
        val ix = cyc(t, t0, 12.0, 5); val kk = pre + fi((t - t0) / 60)
        return when (ix) {
            0 -> followPlan(5.0, 2.4, 1.6, 3.0, 66.0, pre + "a" + kk); 1 -> orbitPlan(bot.b.x, bot.b.y, bot.b.z, 8.0, 2.6, t * .3, .25, 0.0, t, 1.2, 62.0, true)
            2 -> followPlan(3.6, 1.6, -1.4, 4.0, 64.0, pre + "c" + kk); 3 -> orbitPlan(bot.b.x, bot.b.y, bot.b.z, 14.0, 6.0, t * .2 + 2, .15, 0.0, t, 1.0, 58.0, true)
            else -> fpsPlan(78.0, pre + "f" + kk)
        }
    }
    fun sneakCam(t: Double, t0: Double, pre: String): Plan {
        val ix = cyc(t, t0, 10.0, 4); val kk = pre + fi((t - t0) / 40)
        return when (ix) {
            0 -> followPlan(3.2, 1.2, 1.1, 4.0, 64.0, kk + "a"); 1 -> orbitPlan(bot.b.x, bot.b.y, bot.b.z, 5.0, 1.0, t * .18, .15, 0.0, t, .8, 58.0, true)
            2 -> fpsPlan(80.0, kk + "f"); else -> followPlan(6.0, 3.2, -2.0, 3.0, 60.0, kk + "d")
        }
    }
    fun fightCam(t: Double, t0: Double, pre: String, tg: Mob): Plan {
        val ix = cyc(t, t0, 10.0, 4); val kk = pre + fi((t - t0) / 40)
        return when (ix) {
            0 -> battlePlan(tg, kk + "a", 5.5, 2.4, 1.8); 1 -> aim6(tg, kk + "b", 7.0, 2.2, -2.6, 58.0)
            2 -> orbitPlan((bot.b.x + tg.b.x) / 2, bot.b.y, (bot.b.z + tg.b.z) / 2, 10.0, 3.2, t * .4, .35, 0.0, t, 1.2, 62.0, true); else -> followPlan(3.8, 1.8, 1.4, 2.0, 66.0, kk + "d")
        }
    }
    fun bossCam(t: Double, t0: Double, pre: String, tg: Mob): Plan {
        val ix = cyc(t, t0, 9.0, 5); val kk = pre + fi((t - t0) / 45)
        return when (ix) {
            0 -> aim6(tg, kk + "a", 8.0, 2.6, 3.0, 62.0)
            1 -> orbitPlan((bot.b.x + tg.b.x) / 2, bot.b.y, (bot.b.z + tg.b.z) / 2, max(11.0, JM.hypot(bot.b.x - tg.b.x, bot.b.z - tg.b.z) + 4), 4.5, t * .25, .25, 0.0, t, 2.0, 60.0, true)
            2 -> battlePlan(tg, kk + "c", 6.0, 2.2, -2.0); 3 -> fixedPlan(kk + "w", ARX - 16.0, A3Y + 12.0, ARZ + 10.0, tg.b.x, tg.b.y + 3, tg.b.z, 58.0)
            else -> followPlan(4.0, 1.8, 1.4, 2.0, 66.0, kk + "e")
        }
    }
    override fun planCam(t: Double): Plan {
        val b = bot.b
        if (bot.flying) return flightCam(t, T("glide"))
        when (world.DIM) {
            2 -> {
                val w = wardens.getOrNull(0)
                if (w != null && w.mode != "sleep" && w.alive() && t >= T("wUp") && t < T("wK") + 2) {
                    if (t < T("wUp") + 8) return fixedPlan("wu", CATHX - 14, DCFY + 6.0, CATHZ + 6, w.b.x, DCFY + 2.0, w.b.z, 56.0)
                    return fightCam(t, T("wUp"), "w", w)
                }
                if (t >= T("shards") && t < T("through")) {
                    val ix = cyc(t, T("shards"), 11.0, 4); val kk = "g" + fi((t - T("shards")) / 44)
                    if (t >= T("ignite") && t < T("collapse")) { val k = sstep(T("ignite"), T("collapse"), t); return orbitPlan(64.5, DCFY + 4.0, 70.5, 13 - k * 3, 4 + k * 3, t * .2, .2, 0.0, t, 1.0, 60.0, true) }
                    return when (ix) { 0 -> fixedPlan(kk + "a", 64.5, DCFY + 3.0, 60.5, 64.5, DCFY + 3.5, 70.0, 60.0); 1 -> followPlan(4.0, 1.8, 1.4, 3.0, 64.0, kk + "b")
                        2 -> orbitPlan(64.5, DCFY + 2.0, 68.0, 10.0, 4.0, t * .25, .2, 0.0, t, 1.0, 60.0, true); else -> fpsPlan(78.0, kk + "f") }
                }
                if (t >= T("sneak") && t < T("sector")) return sneakCam(t, T("sneak"), "sn")
                if (t >= T("sector") && t < T("backC")) return landCam(t, T("sector"), "se")
                return landCam(t, T("city"), "ci")
            }
            1 -> {
                val tg = nearFoe(14.0)
                if (tg != null && t >= T("a1") && t < T("warpA2")) return fightCam(t, T("crawl1"), "c", tg)
                if (t < T("a1") + 40) { val ix1 = cyc(t, T("a1"), 13.0, 3)
                    if (ix1 == 0) return orbitPlan(b.x, b.y + 2, b.z, 10.0, 4.0, t * .12, .1, 0.0, t, 3.0, 64.0, true)
                    if (ix1 == 1) return fixedPlan("a1l", b.x - 6, b.y + 3, b.z + 6, b.x + 20, b.y + 22, b.z - 4, 70.0)
                    return followPlan(4.0, 1.6, 1.4, 6.0, 66.0, "a1f") }
                return landCam(t, T("a1"), "a1")
            }
            3 -> {
                val tg = nearFoe(10.0, listOf("shade"))
                if (tg is Shade && tg.reveal > 0) return fightCam(t, T("maze"), "s", tg)
                if (t >= T("plat") && t < T("gate2")) { val c = cyc(t, T("plat"), 9.0, 3); val k27 = fi(t / 27)
                    return if (c == 0) orbitPlan(b.x, b.y, b.z, 9.0, 4.0, t * .2, .15, 0.0, t, 0.0, 62.0, true) else if (c == 1) followPlan(5.0, 3.0, 1.0, 3.0, 66.0, "pl$k27") else fixedPlan("plw$k27", b.x - 8, A2Y + 10.0, b.z + 12, b.x, b.y, b.z, 60.0) }
                if (t < T("gate2")) return sneakCam(t, T("maze"), "mz")
                return landCam(t, T("gate2"), "g2")
            }
            4 -> {
                val L = lord
                if (L != null && t >= T("lordUp") - 6 && t < T("lordK") + 3) { if (L.dead > 0) return orbitPlan(L.b.x, L.b.y, L.b.z, 14.0, 5.0, t * .2, .1, 0.0, t, 3.0, 58.0, true); return bossCam(t, T("lordUp"), "l", L) }
                if (t >= T("lordK") + 3 && t < T("fly")) return landCam(t, T("lordK"), "cl")
                if (t >= T("murals") && t < T("hall")) {
                    val mi = cyc(t, T("murals"), 10.0, 3); val mk = "mu" + fi(t / 30)
                    if (mi == 0) return followPlan(3.6, 1.5, 1.2, 3.0, 62.0, mk + "a")
                    if (mi == 1) { val wz = if (JM.floorI(t / 30) % 2 != 0) 69.0 else 59.0; return fixedPlan(mk + "w", b.x + 2.5, A3Y + 3.0, if (wz == 69.0) 60.6 else 68.4, b.x, A3Y + 3.2, wz, 64.0) }
                    return fpsPlan(76.0, mk + "f")
                }
                return sneakCam(t, T("hall"), "h")
            }
        }
        if (t >= T("warpS")) return if (t < T("outro")) landCam(t, T("warpS"), "ep") else { val k = sstep(T("outro"), T("end"), t); orbitPlan(PYRX.toDouble(), PYRY + 3.0, PYRZ.toDouble(), lerp(18.0, 26.0, k), lerp(6.0, 10.0, k), t * .12, .1, 0.0, t, 3.0, 58.0) }
        if (t < T("prep") - 4) { val ix0 = cyc(t, 0.0, 14.0, 3)
            if (ix0 == 0) return orbitPlan(46.0, 28.0, 56.0, 13.0, 6.0, t * .15, .12, 0.0, t, 1.5, 60.0, true)
            if (ix0 == 1) return orbitPlan(b.x, b.y, b.z, 9.0, 3.2, t * .3, .2, 0.0, t, 1.2, 62.0, true)
            return orbitPlan(b.x, b.y, b.z, 16.0, 8.0, t * .2 + 2, -.13, 0.0, t, 1.0, 56.0, true) }
        return landCam(t, T("prep"), "pr")
    }
    override fun shake() = quake * .35

    // ---------- HUD, music, sky ----------
    override fun bossBar(t: Double): Pair<String, Double>? { val br = bossRef ?: return null; return if (br.alive()) bossName to max(0.0, br.hp / br.maxHp) else null }
    private fun warpAt(t: Double): Double { var m = 0.0; for (k in listOf("warpC", "warpA1", "warpA2", "warpA3", "warpS")) m = max(m, 1 - sstep(0.0, 3.4, Math.abs(t - T(k)))); return m }
    private fun flashAt(t: Double): Double {
        fun f(c: Double, a: Double, b: Double, s: Double) = clamp(1 - Math.abs(t - c) / (if (t < c) a else b), 0.0, 1.0) * s
        return maxOf(f(T("ignite") + 60, .8, 2.4, .9), f(T("wK"), .6, 1.4, .6), f(T("lordK"), .8, 2.6, .95), f(T("p3"), .5, 1.2, .7))
    }
    override fun overlay(t: Double): Overlay {
        val aOn = world.DIM == 2 && t >= T("city") && t < T("cath")
        return Overlay(dark = clamp(darkT / 1.2, 0.0, 1.0) * .88, curse = clamp(curseT / 1.2, 0.0, 1.0) * .9, flash = flashAt(t), warp = warpAt(t), alert = if (aOn) alertV else -1.0)
    }
    private fun abyssLight(): Double { val t = simT; if (t >= T("p2") && t < T("p3")) return .25; if (t >= T("p3") && t < T("lordK")) return .55; return 1.0 }
    override fun envHook(t: Double): Env.Hook? = when (world.DIM) {
        1 -> { val p = .5 + .5 * JM.sin(t * .07); Env.Hook(true, 0.0, doubleArrayOf(.06 + .02 * p, .02, .12 + .03 * p), doubleArrayOf(.02, .07, .09), doubleArrayOf(.035, .03, .08), 24.0, 120.0, doubleArrayOf(.28, .25, .4), .06) }
        3 -> Env.Hook(true, 0.0, doubleArrayOf(.0, .02, .05), doubleArrayOf(.01, .05, .06), doubleArrayOf(.012, .035, .045), 6.0, 64.0, doubleArrayOf(.17, .22, .27), .05)
        4 -> { val lit = abyssLight(); Env.Hook(true, 0.0, doubleArrayOf(.04 * lit, .0, .07 * lit), doubleArrayOf(.02, .01 + .03 * lit, .05), doubleArrayOf(.02, .012, .04), 10.0, lerp(46.0, 100.0, lit), doubleArrayOf(.12 + .14 * lit, .1 + .1 * lit, .2 + .16 * lit), .045) }
        else -> null
    }
    override fun hotbar(t: Double): Hotbar {
        val h = bot.held
        val sel = when { h is Int -> 4; h == "compass" -> 7; h == "pickaxe" -> 0; h == "sword" -> 1; h == "bow" -> 2; h == "torch" -> 3; h == "rocket" -> 5; h == "elytra" -> 6; h == "shard" || h == "emerald" -> 7; h == "star" -> 8; else -> -1 }
        return Hotbar(arrayOf("ツルハシ", "剣", "弓", "松明", "羊毛", "ロケット", "エリトラ", "シャード", "深淵の核"),
            IntArray(9) { s -> if (s == 0) 3 else if (s == 1) 2 else 0 },
            intArrayOf(0, 0, 0, 0, inv["wool"] ?: 0, inv["rocket"] ?: 0, if ((inv["elytra"] ?: 0) > 0) 1 else 0, inv["shard"] ?: 0, inv["core"] ?: 0), sel)
    }
    override fun moodAt(t: Double): String {
        val k = listOf("prep" to "calm", "warpC" to "build", "miss" to "deep", "calm" to "cave", "sector" to "deep", "cath" to "cave", "wUp" to "deep", "wK" to "boss", "shards" to "victory",
            "warpA1" to "gate", "crawl1" to "abyss", "broken" to "battle", "glide" to "abyss", "isleD" to "soar", "bridge2" to "battle", "warpA2" to "abyss", "plat" to "ender",
            "gate2" to "abyss", "warpA3" to "gate", "lordUp" to "deep", "lordK" to "lord", "collapse2" to "gate", "warpS" to "rise")
        for ((key, mood) in k) if (t < T(key)) return mood
        return "victory"
    }
}

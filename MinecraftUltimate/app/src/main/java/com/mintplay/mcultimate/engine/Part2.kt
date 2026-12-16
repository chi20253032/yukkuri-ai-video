package com.mintplay.mcultimate.engine

import org.json.JSONObject

/** Ender eye thrown at the end of PART 2 (port of Eye / eyeStep). */
class Eye(val sx: Double, val sy: Double, val sz: Double, dx0: Double, dz0: Double, val t0: Double, val m: Obj, val range: Double = 30.0) {
    val dx: Double; val dz: Double
    init { val l = JM.hypot(dx0, dz0); dx = dx0 / l; dz = dz0 / l; m.pos.set(sx, sy, sz) }
    fun pos(t: Double): P3 {
        val u = t - t0; val rise = sstep(0.0, 1.4, u) * 6; val trv = sstep(1.2, 6.0, u) * range; val fall = if (u > 6) sstep(6.0, 7.4, u) * 7 else 0.0
        return P3(sx + dx * trv, sy + rise + JM.sin(sstep(1.2, 6.0, u) * 3.14) * 2.5 - fall, sz + dz * trv)
    }
}

/** PART 2 「ネザー編」: obsidian, the portal, the Nether, ghast, fortress, blazes, bartering, ender eyes. */
class Part2(world: World, gen: JSONObject, fx: Fx) : Sim(world, gen, fx) {
    val TL = HashMap<String, Double>().also { m -> val o = gen.getJSONObject("TL"); o.keys().forEach { m[it] = o.getDouble(it) } }
    fun T(k: String) = TL[k]!!
    private val nether = gen.getJSONObject("NETHER")
    val NZ = gen.getInt("NZ")
    val ARRX = nether.getJSONObject("arr").getDouble("x"); val ARRZ = nether.getJSONObject("arr").getDouble("z")
    val SPX = nether.getJSONObject("sp").getDouble("x"); val SPZ = nether.getJSONObject("sp").getDouble("z")
    val GOLD = nether.getJSONArray("gold").let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> XYZ(o.getInt("x"), o.getInt("y"), o.getInt("z")) } } }
    val NLAMPS = nether.getJSONArray("lamps").let { a -> (0 until a.length()).map { a.getJSONArray(it).let { q -> Lamp(q.getInt(0), q.getInt(1), q.getInt(2), q.getDouble(3)) } } }
    val LAMPS0 = gen.getJSONArray("lampsBase").getJSONArray(0).let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Lamp(o.getInt("x"), o.getInt("y"), o.getInt("z"), o.getDouble("r")) } } }
    val PIGSPAWN = gen.getJSONArray("PIGSPAWN").let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> o.getDouble("x") to o.getDouble("z") } } }
    private val obsit = gen.getJSONObject("OBSIT")
    val OX0 = obsit.getInt("x0"); val OX1 = obsit.getInt("x1"); val OZ0 = obsit.getInt("z0"); val OZ1 = obsit.getInt("z1")
    val PZ = gen.getJSONObject("OBSPORTAL").getInt("z")
    val TOWX = gen.getJSONObject("TOWER").getDouble("x"); val TOWZ = gen.getJSONObject("TOWER").getDouble("z"); val PAD_Y = gen.getInt("PAD_Y")

    var bossRef: Mob? = null; var ghastRef: Ghast? = null; var bossName = "ガスト"; var eyeRef: Eye? = null
    val eyes = ArrayList<Eye>()

    init { mkBot() }

    override fun resetExtra() {
        bossRef = null; ghastRef = null; eyeRef = null
        eyes.forEach { roots.remove(it.m) }; eyes.clear()
        lamps.clear(); LAMPS0.forEach { lamps.add(it) }
        inv.clear()
        for (k in listOf("obs", "flint", "rod", "pearl", "gold", "eye")) inv[k] = 0
        inv["cobble"] = 64; inv["iron"] = 9; inv["diamond"] = 5; inv["arrow"] = 64
        stats["rods"] = 0; stats["pearls"] = 0
        for ((x, z) in PIGSPAWN) pigs.add(Pig(this, x, z))
        botReset(45.5, 57.5)
    }

    override fun stepExtra(dt: Double) { fireballStep(); eyeStep() }

    fun eyeStep() {
        for (i in eyes.indices.reversed()) {
            val e = eyes[i]; val u = simT - e.t0
            if (u > 7.5) { roots.remove(e.m); eyes.removeAt(i); if (eyeRef === e) eyeRef = null; if (!FAST) fx.sparkBurst(e.m.pos.x, e.m.pos.y, e.m.pos.z, doubleArrayOf(.3, 1.0, .6), 50, 4.0, .3, .9); continue }
            val p = e.pos(simT); e.m.pos.set(p.x, p.y, p.z); e.m.rot.y += .1
            if (!FAST && Math.random() < .8) fx.sparks.add(p.x, p.y, p.z, (Math.random() - .5) * .8, (Math.random() - .5) * .8, (Math.random() - .5) * .8, .3, 1.0, .6, .5, .9, 0.0)
        }
    }

    fun dimSwitch(d: Int) {
        world.setDim(d)
        if (d == 1) { pigs.forEach { removeEnt(it.ent) }; pigs.clear() }
        lamps.clear()
        (if (d == 1) NLAMPS else LAMPS0).forEach { lamps.add(it) }
    }

    fun steam(x: Int, y: Int, z: Int) { if (!FAST) { fx.burst(x + .5, y + .6, z + .5, doubleArrayOf(.9, .9, .95), 10, 2.0, .22, .9, 3.0); sfx("hiss") } }
    fun spawnGhast(x: Double, y: Double, z: Double): Ghast { val g = Ghast(this, x, y, z); mobs.add(g); if (!FAST) { fx.sparkBurst(x, y, z, doubleArrayOf(1.0, .8, .8), 60, 6.0, .4, 1.0); sfx("ghast") }; return g }
    fun spawnBlaze(cx: Double, cy: Double, cz: Double, r: Double, ph: Double): Blaze { val m = Blaze(this, cx, cy, cz, r, ph); mobs.add(m); if (!FAST) fx.sparkBurst(cx + r, cy, cz, doubleArrayOf(1.0, .7, .2), 30, 4.0, .3, .7); return m }
    fun nearestFlyer(): Mob? { var best: Mob? = null; var bd = 1e9; for (m in mobs) if (m.fly && m.alive()) { val d = JM.hypot(m.b.x - bot.b.x, m.b.z - bot.b.z); if (d < bd) { bd = d; best = m } }; return best }
    private fun inc(k: String, n: Int = 1) { inv[k] = (inv[k] ?: 0) + n }

    override fun breakB(x: Int, y: Int, z: Int): Int {
        val id = getB(x, y, z); if (id == 0 || id == B.WATER || id == B.LAVA) return 0
        world.setB(x, y, z, 0); stats["mined"] = stats["mined"]!! + 1
        if (!FAST) { fx.blockBurst(x, y, z, id, 16); sfx("break", id) }
        when (id) { B.OBS -> { inc("obs"); tq("黒曜石", 1) }; B.GOLDORE -> { inc("gold"); tq("金", 1) }; B.COBBLE -> inc("cobble") }
        return id
    }
    override fun placeB(x: Int, y: Int, z: Int, id: Int) {
        world.setB(x, y, z, id); stats["placed"] = stats["placed"]!! + 1
        if (id == B.COBBLE && inv["cobble"]!! > 0) inc("cobble", -1)
        if (id == B.OBS && inv["obs"]!! > 0) inc("obs", -1)
        if (!FAST) { fx.blockBurst(x, y, z, id, 5); sfx("place") }
    }

    override suspend fun Script.mainScript() {
        val Y = 30.02
        // recap
        botReset(45.5, 57.5); bot.tier = 3; bot.held = "pickaxe"; bot.spin = true; until(20.0)
        bot.spin = false; walkTo(44.5, 56.0, WalkOpt(speed = 2.2, timeout = 8.0)); wander(T("obs"), 45.0, 57.0, 5.0, WanderOpt(speed = 2.2))
        // obsidian
        do {
            until(T("obs"))
            walkTo(37.5, 56.2, WalkOpt(speed = 4.2, timeout = 16.0))
            walkTo(37.5, 59.2, WalkOpt(speed = 2.4, timeout = 8.0))
            mark("pit"); botFace(37.5, 25.5, 61.5)
            until(T("craftB")); inv["iron"] = 9; bot.held = "bucket"
            until(T("craftB") + 12); mark("bucket"); inv["iron"] = 6; bot.held = "water"
            until(T("pour")); mark("pour")
            val order = ArrayList<IntArray>(); for (x in OX0..OX1) for (z in OZ0..OZ1) order.add(intArrayOf(x, z))
            for (i in order.indices) {
                val c = order[i]
                bot.goal = Goal(c[0] + .5, 59.3, 2.5, .2); botFace(c[0] + .5, 25.6, c[1] + .5); bot.swing = .3; world.setB(c[0], 26, c[1], B.WATER)
                wait(.45)
                world.setB(c[0], 25, c[1], B.OBS); world.setB(c[0], 26, c[1], 0); steam(c[0], 25, c[1])
                wait(.55)
                if (i == 0) mark("obs0")
            }
            bot.goal = null; bot.look = null; mark("obsFormed")
            until(T("mine"))
            bot.held = "pickaxe"
            val seq = arrayOf(intArrayOf(36, 60), intArrayOf(37, 60), intArrayOf(38, 60), intArrayOf(39, 60), intArrayOf(37, 61), intArrayOf(38, 61))
            for (k in seq.indices) {
                walkTo(seq[k][0] + .5, 59.4, WalkOpt(speed = 2.8, tol = .35, timeout = 6.0))
                mineB(seq[k][0], 25, seq[k][1], 6.0); if (k == 0) mark("obs1")
                wait(.5)
            }
            walkTo(35.5, 59.5, WalkOpt(speed = 3.0, timeout = 8.0))
            walkTo(35.5, 63.6, WalkOpt(speed = 3.0, timeout = 8.0))
            for (k in 0 until 4) { walkTo(36 + k + .5, 63.5, WalkOpt(speed = 2.8, tol = .35, timeout = 6.0)); mineB(36 + k, 25, 62, 6.0); wait(.5) }
            bot.look = null; mark("obsDone")
            wander(T("portal"), 38.0, 66.0, 5.0, WanderOpt(speed = 2.6))
        } while (false)
        // portal
        do {
            until(T("portal"))
            walkTo(49.5, 44.5, WalkOpt(speed = 4.4, timeout = 14.0))
            walkTo(49.5, 42.3, WalkOpt(speed = 2.4, timeout = 8.0))
            mark("portalStart"); bot.held = B.OBS
            val frame = arrayOf(intArrayOf(49, 27), intArrayOf(50, 27), intArrayOf(48, 28), intArrayOf(48, 29), intArrayOf(48, 30), intArrayOf(51, 28), intArrayOf(51, 29), intArrayOf(51, 30), intArrayOf(49, 31), intArrayOf(50, 31))
            val T0 = T("portal") + 14; val span = T("flint") - 4 - T0
            for (i in frame.indices) {
                until(T0 + i.toDouble() / frame.size * span)
                val f = frame[i]
                bot.goal = Goal(clamp(f[0] + .5, 48.5, 50.5), 42.3, 3.0, .2); botFace(f[0] + .5, f[1] + .5, PZ + .5); bot.swing = .3; placeB(f[0], f[1], PZ, B.OBS)
                if (i == 0) mark("frame1"); if (i == 4) mark("frameHalf")
            }
            bot.goal = null; mark("frameDone")
            until(T("flint")); inv["flint"] = 1; bot.held = "flint"
            until(T("flint") + 13); mark("flintMade")
            until(T("lit") - 4); botFace(49.5, 28.5, PZ + .5)
            wait(1.5)
            bot.swing = .4; if (!FAST) { fx.sparkBurst(49.5, 27.7, PZ + .5, doubleArrayOf(1.0, .7, .3), 40, 3.0, .3, .6); sfx("ignite") }
            until(T("lit")); mark("lit")
            for (y in 28..30) {
                for (x in 49..50) world.setB(x, y, PZ, B.PORTAL)
                if (!FAST) fx.sparkBurst(50.0, y + .5, PZ + .5, doubleArrayOf(.7, .3, 1.0), 26, 3.0, .3, .8)
                wait(.5)
            }
            if (!FAST) sfx("portal"); mark("portalOn"); bot.look = null; bot.held = "pickaxe"
            wander(T("dimIn") - 9, 49.5, 45.0, 2.5, WanderOpt(speed = 2.4))
            walkTo(49.5, 43.2, WalkOpt(speed = 2.4, timeout = 6.0))
            mark("toGate")
            walkTo(49.5, 40.5, WalkOpt(speed = 1.6, timeout = 8.0))
            until(T("dimIn"))
            dimSwitch(1); mark("inNether")
        } while (false)
        // nether arrival and the bridge
        do {
            botTeleport(ARRX, ARRZ, Y); bot.yaw = Math.PI * .5; bot.held = "torch"; bot.spin = true; until(T("arrive") + 14)
            bot.spin = false; mark("lookAround")
            wander(T("arrive") + 46, 29.0, NZ.toDouble(), 4.5, WanderOpt(speed = 2.2, y = Y)); mark("walkOut")
            walkTo(40.5, NZ + .5, WalkOpt(speed = 2.4, timeout = 14.0, y = Y)); mark("road")
            walkTo(48.5, NZ + .5, WalkOpt(speed = 2.4, timeout = 14.0, y = Y))
            until(T("bridge") - 14); mark("riverEdge")
            walkTo(50.5, NZ + .5, WalkOpt(speed = 1.6, timeout = 8.0, y = Y)); bot.held = B.COBBLE
            until(T("bridge")); mark("bridge0")
            for (x in 51..65) {
                botFace(x + .5, 29.5, NZ + .5); wait(2.1); bot.swing = .3; placeB(x, 29, NZ, B.COBBLE); wait(.3)
                walkTo(x + .5, NZ + .5, WalkOpt(speed = 2.4, tol = .3, timeout = 4.0, y = Y))
                if (x == 58) mark("bridgeHalf")
            }
            bot.look = null; mark("bridgeEnd")
        } while (false)
        // ghast
        do {
            until(T("ghast") - 4)
            bot.held = "sword"; val g = spawnGhast(76.0, 43.0, 58.0); g.deflectLeft = 2; bossRef = g; ghastRef = g; bossName = "ガスト"; mark("ghastSpawn"); botFace(76.0, 43.0, 58.0)
            until(T("ghast") + 12); mark("fb1"); launchFireball(g, P3(g.b.x, g.b.y, g.b.z), true, 3.0)
            until(T("ghast") + 30); mark("fb2"); launchFireball(g, P3(g.b.x, g.b.y, g.b.z), true, 3.0)
            until(T("ghast") + 55); bot.held = "bow"; bot.aim = true; mark("bowOut")
            var cd = 0.0; var fb3 = false
            while (g.alive() && simT < T("ghastEnd") - 8) {
                botFace(g.b.x, g.b.y, g.b.z); cd -= DT; if (cd <= 0) { cd = 3.0; fireArrow(g, .8) }
                if (!fb3 && simT >= T("ghast") + 66) { fb3 = true; mark("fb3"); launchFireball(g, P3(g.b.x, g.b.y, g.b.z), true, 3.0) }
                yield(Unit)
            }
            if (g.alive()) killMob(g, true); mark("ghastDead"); bot.aim = false; bot.look = null; bossRef = null; bot.held = "torch"
            until(T("trek"))
        } while (false)
        // trek
        do {
            until(T("trek"))
            for (p in arrayOf(doubleArrayOf(80.5, 62.5), doubleArrayOf(84.5, 69.5), doubleArrayOf(86.5, 63.5))) spawnZombie(p[0], p[1], false, "pig")
            walkTo(70.5, NZ + .5, WalkOpt(speed = 3.0, timeout = 12.0, y = Y))
            mark("piglinSee")
            wander(T("gold") - 10, 73.0, NZ.toDouble(), 3.5, WanderOpt(speed = 2.2, y = Y))
            walkTo(75.5, 68.6, WalkOpt(speed = 2.6, timeout = 10.0, y = Y))
            until(T("gold"))
            bot.held = "pickaxe"; val gl = GOLD.sortedBy { it.x }
            for (k in gl.indices) {
                val o = gl[k]
                walkTo(o.x + .5, 68.7, WalkOpt(speed = 2.8, tol = .35, timeout = 6.0, y = Y))
                mineB(o.x, o.y, o.z, 2.6); if (k == 0) mark("gold1")
                wait(.7)
            }
            bot.look = null; mark("goldDone")
            until(T("fort") - 6)
            walkTo(89.5, NZ + .5, WalkOpt(speed = 3.0, timeout = 12.0, y = Y))
            mark("fortSee")
        } while (false)
        // fort
        do {
            until(T("fort"))
            walkTo(95.5, NZ + .5, WalkOpt(speed = 2.4, timeout = 10.0, y = Y)); mark("fortIn")
            walkTo(104.5, NZ + .5, WalkOpt(speed = 2.2, timeout = 10.0, y = Y)); mark("hall")
            bot.spin = true; wait(6.0); bot.spin = false
            walkTo(109.5, NZ + .5, WalkOpt(speed = 2.0, timeout = 8.0, y = Y))
            walkTo(112.6, NZ + .5, WalkOpt(speed = 1.6, timeout = 8.0, y = Y))
            mark("spawnerSee"); botFace(115.5, 32.0, 66.5)
            until(T("blaze"))
        } while (false)
        // blaze
        do {
            until(T("blaze"))
            bot.held = "bow"; bot.aim = true
            val waves = arrayOf(doubleArrayOf(2.0, T("blaze"), T("blaze") + 44), doubleArrayOf(3.0, T("blaze") + 48, T("blaze") + 102), doubleArrayOf(3.0, T("blaze") + 106, T("blazeEnd") - 2))
            var cd = 0.0
            for (w in 0 until 3) {
                until(waves[w][1])
                val list = ArrayList<Blaze>()
                for (i in 0 until waves[w][0].toInt()) {
                    val bz = spawnBlaze(SPX, 34.4 + i * .5, SPZ, 3.4, i * 2.1 + w); bz.fireOK = true
                    bz.onDie = { inc("rod"); stats["rods"] = (stats["rods"] ?: 0) + 1; tq("ブレイズロッド", 1) }
                    list.add(bz)
                }
                mark("w${w + 1}"); bossName = "ブレイズ"; bossRef = list[0]
                while (simT < waves[w][2]) {
                    val alive = list.filter { it.alive() }
                    if (alive.isEmpty()) break
                    bossRef = alive[0]; val tg = alive[0]; botFace(tg.b.x, tg.b.y, tg.b.z); cd -= DT; if (cd <= 0) { cd = 1.3; fireArrow(tg, 1.5) }
                    yield(Unit)
                }
                list.forEach { if (it.alive()) killMob(it, true) }; mark("w${w + 1}End"); bossRef = null; bot.look = null; if (w == 0) mark("rods2")
            }
            mark("rodsDone"); bot.aim = false; bot.look = null; bossRef = null; bot.held = "torch"
            until(T("barter") - 12)
            walkTo(109.5, NZ + .5, WalkOpt(speed = 2.4, timeout = 8.0, y = Y))
            walkTo(103.5, NZ + .5, WalkOpt(speed = 2.6, timeout = 8.0, y = Y))
        } while (false)
        // barter
        do {
            until(T("barter") - 4)
            val ps = arrayOf(doubleArrayOf(100.5, 63.5), doubleArrayOf(100.5, 68.5), doubleArrayOf(105.5, 65.5)).map { p ->
                val z = spawnZombie(p[0], p[1], false, "piglin"); z.b.y = 30.05; z.face = true; z.home = P3(p[0], 0.0, p[1]); z }
            mark("piglinsMeet")
            until(T("barter"))
            bot.held = "gold"
            val trades = listOf("エンダーパール" to 4, "砂利" to 12, "エンダーパール" to 3, "火打石" to 6, "エンダーパール" to 5, "エンダーパール" to 2)
            val T0 = T("barter") + 4; val span = T("pearlsEnd") - 8 - T0
            for (i in trades.indices) {
                until(T0 + i.toDouble() / trades.size * span)
                val pg = ps[i % 3]
                walkTo(pg.b.x - 1.9, pg.b.z, WalkOpt(speed = 2.6, tol = .4, timeout = 6.0, y = Y))
                botFace(pg.b.x, pg.b.y + 1.2, pg.b.z); bot.swing = .3; if (inv["gold"]!! > 0) inc("gold", -1); if (!FAST) { sfx("place"); toasts.add("-1 金のインゴット" to simT) }; pg.arms = true
                wait(2.2)
                pg.arms = false; val tr = trades[i]
                if (tr.first == "エンダーパール") {
                    inc("pearl", tr.second); stats["pearls"] = (stats["pearls"] ?: 0) + tr.second
                    if (!FAST) { sfx("pearl"); fx.sparkBurst(bot.b.x, bot.b.y + 1.4, bot.b.z, doubleArrayOf(.3, 1.0, .8), 30, 3.0, .25, .7) }
                    tq("エンダーパール", tr.second); if (inv["pearl"]!! >= 1) mark("pearl1")
                } else tq(tr.first, tr.second)
                if (i == 0) mark("trade1")
                wait(.5)
            }
            bot.look = null; mark("pearlsDone")
            until(T("warpBack") - 1)
        } while (false)
        // return
        do {
            until(T("warpBack"))
            mobs.forEach { if (it.alive()) killMob(it, false) }; stats["kills"] = maxOf(0, stats["kills"]!!)
            botTeleport(27.5, NZ + .5, Y); bot.yaw = -Math.PI * .5; bot.held = "torch"; mark("backAtGate")
            until(T("warpBack") + 9)
            walkTo(24.5, NZ - .6, WalkOpt(speed = 2.4, timeout = 8.0, y = Y)); mark("gateB")
            walkTo(24.5, 64.4, WalkOpt(speed = 1.6, timeout = 6.0, y = Y))
            until(T("dimOut"))
            dimSwitch(0); botTeleport(49.5, 42.2, 27.02); bot.yaw = 0.0; bot.held = "pickaxe"; mark("overworld")
            wait(3.0)
            walkTo(47.0, 47.0, WalkOpt(speed = 3.2, timeout = 10.0))
            walkTo(45.5, 54.5, WalkOpt(speed = 3.2, timeout = 10.0)); mark("toHouse")
            walkTo(42.5, 50.0, WalkOpt(speed = 2.8, timeout = 10.0))
            until(T("eyes") - 2); botFace(42.5, 28.5, 48.5); mark("atTable")
            until(T("eyes")); bot.held = "rod"
            until(T("eyes") + 16); mark("powder")
            until(T("eyes") + 26); inv["rod"] = 0; inv["eye"] = inv["pearl"]!!; inv["pearl"] = 0; bot.held = "eye"; mark("eyesMade")
            until(T("eyeEnd")); bot.look = null
            walkTo(45.5, 54.5, WalkOpt(speed = 3.0, timeout = 8.0))
            walkTo(45.5, 59.5, WalkOpt(speed = 3.0, timeout = 8.0))
            bot.look = null
        } while (false)
        // throw
        until(T("throwE") - 2); botFace(bot.b.x + 8, 46.0, bot.b.z - 36); bot.held = "eye"
        until(T("throwE"))
        for (k in 0 until 2) {
            bot.swing = .4; val b = bot.b
            val m = Obj(); m.children.add(box(.8, .8, .8, glowMat(0x2fe08a))); m.children.add(box(.3, .3, .3, glowMat(0x0c2a1c))); roots.add(m)
            val e = Eye(b.x, b.y + 1.7, b.z, .45 + k * .12, -1.8, simT, m); eyes.add(e); eyeRef = e; inc("eye", -1); mark("throw$k"); if (!FAST) sfx("pearl")
            wait(20.0)
        }
        bot.look = null; mark("thrown")
        until(T("teaser")); bot.spin = true; bot.held = "eye"
        wander(T("end") + 4, 46.0, 60.0, 4.0, WanderOpt(speed = 2.0))
    }

    override fun planCam(t: Double): Plan {
        val b = bot.b
        if (t < T("obs")) return orbitPlan(48.0, 30.0, 52.0, lerp(48.0, 22.0, t / T("obs")), lerp(30.0, 12.0, t / T("obs")), -.6, .06, 0.0, t, 4.0, 60.0)
        if (t < T("craftB")) return followPlan(5.0, 2.6, 0.0, 3.0, 66.0, "o1")
        if (t < T("pour")) return orbitPlan(b.x, b.y, b.z, 4.0, 1.8, 0.0, .25, T("craftB"), t, 1.2, 58.0)
        if (t < T("mine")) return orbitPlan(38.0, 26.0, 61.5, 7.5, 4.5, .6, .12, T("pour"), t, 0.0, 62.0)
        if (t < T("obsEnd")) { val ix = Math.floorMod(JM.floorI((t - T("mine")) / 18), 3)
            if (ix == 0) return followPlan(3.6, 2.0, 1.6, 2.2, 68.0, "om0")
            if (ix == 1) return followPlan(2.8, 2.6, -1.8, 1.6, 70.0, "om1")
            return orbitPlan(b.x, b.y, b.z, 4.4, 2.2, t * .2, .2, 0.0, t, 1.0, 64.0, true) }
        if (t < T("portal") + 14) return followPlan(5.0, 2.6, 0.0, 3.0, 66.0, "p1")
        if (t < T("flint")) return orbitPlan(49.5, 29.0, 41.0, 9.5, 4.5, .9, .1, T("portal") + 14, t, 1.0, 62.0, true)
        if (t < T("flint") + 13) return orbitPlan(b.x, b.y, b.z, 3.6, 1.6, 0.0, .3, T("flint"), t, 1.2, 58.0)
        if (t < T("lit") + 2) return orbitPlan(49.5, 29.0, 41.0, 5.8, 2.4, 1.2, .12, T("flint") + 13, t, .9, 64.0, true)
        if (t < T("dimIn") - 9) return orbitPlan(49.5, 29.5, 40.5, 8.0, 3.2, -.4, -.15, T("lit"), t, 1.0, 62.0, true)
        if (t < T("dimIn") + 3) return followPlan(3.4, 1.8, 0.0, 2.5, 66.0, "enter")
        if (world.DIM == 1) {
            if (t < T("arrive") + 14) return orbitPlan(24.5, 32.0, 66.0, 11.0, 4.0, .2, .12, T("dimIn"), t, 1.5, 62.0, true)
            if (t < T("arrive") + 46) { val k = sstep(T("arrive") + 14, T("arrive") + 46, t); return flyPlan(k, 28.0, 36.0, 58.0, 48.0, 44.0, 78.0, 62.0, 27.0, 66.0, 64.0, "sea") }
            if (t < T("bridge") - 14) return followPlan(5.0, 2.4, 2.0, 3.0, 68.0, "nw")
            if (t < T("bridge")) { val k = sstep(T("bridge") - 14, T("bridge"), t); return flyPlan(k, 40.0, 36.0, 58.0, 46.0, 33.0, 62.0, 58.0, 28.0, 66.0, 64.0, "river") }
            if (t < T("ghast") - 6) { val jx = Math.floorMod(JM.floorI((t - T("bridge")) / 20), 3)
                if (jx == 0) return followPlan(4.2, 2.2, 2.2, 3.0, 66.0, "br0")
                if (jx == 1) return orbitPlan(b.x, b.y, b.z, 6.0, 2.6, t * .15, .15, 0.0, t, 1.0, 64.0, true)
                return fpsPlan(76.0, "br2") }
            val gr = ghastRef
            if (t < T("ghastEnd") + 4 && gr != null) {
                val cuts = arrayOf(marks["fb1"], marks["fb2"], marks["fb3"]); var ci = -1
                for (q in 0 until 3) { val c = cuts[q]; if (c != null && t >= c - 1 && t < c + 6) ci = q }
                if (ci >= 0 && gr.alive()) {
                    val dx = b.x - gr.b.x; val dz = b.z - gr.b.z; val d = JM.hypot(dx, dz).let { if (it == 0.0) 1.0 else it }
                    camP.set(gr.b.x + dx / d * 13 + dz / d * 4, gr.b.y - 2, gr.b.z + dz / d * 13 - dx / d * 4); camL.set(gr.b.x, gr.b.y, gr.b.z); return Plan("gc$ci", 58.0)
                }
                return if (gr.alive()) battlePlan(gr, "g", 5.2, 3.2, 1.2) else battlePlan(76.0, 43.0, 58.0, "g", 5.2, 3.2, 1.2)
            }
            if (t < T("fort")) return followPlan(5.0, 2.6, 2.0, 3.0, 66.0, "tr" + JM.floorI((t - T("trek")) / 22))
            if (t < T("blaze")) {
                val h = marks["hall"]
                if (h == null || t < h) return followPlan(4.4, 2.2, 1.5, 3.0, 68.0, "fo")
                if (t < h + 7) return orbitPlan(104.5, 31.0, 66.5, 7.0, 3.5, 0.0, .35, h, t, 2.0, 66.0, true)
                return followPlan(3.8, 2.2, 1.6, 3.0, 68.0, "fo2")
            }
            if (t < T("blazeEnd")) {
                val f = nearestFlyer()
                if (f != null) { val bi = Math.floorMod(JM.floorI((t - T("blaze")) / 16), 2); return battlePlan(f, "b$bi", if (bi == 1) 4.2 else 3.2, 2.8 - bi * .6, if (bi == 1) -1.6 else 1.6) }
                return orbitPlan(SPX, 32.5, SPZ, 5.0, 2.4, 2.4, .2, T("blaze"), t, 1.2, 64.0, true)
            }
            if (t < T("pearlsEnd")) {
                var pg: Mob? = null; var pd = 1e9
                for (m in mobs) if (m.kind == "piglin" && m.alive()) { val d2 = JM.hypot(m.b.x - b.x, m.b.z - b.z); if (d2 < pd) { pd = d2; pg = m } }
                val q = JM.floorI((t - T("barter")) / 14)
                if (pg != null) return battlePlan(pg, "bt" + Math.floorMod(q, 3), 3.2, 2.1, if (Math.floorMod(q, 2) == 1) 1.8 else -1.8)
                return followPlan(4.2, 2.2, 1.5, 3.0, 66.0, "bt0")
            }
            return followPlan(4.4, 2.2, 1.5, 3.0, 66.0, "back")
        }
        if (t < T("home")) return followPlan(4.6, 2.4, 1.5, 3.0, 66.0, "hm0")
        if (t < T("eyes") - 2) return followPlan(4.2, 2.4, 0.0, 3.0, 66.0, "hm1")
        if (t < T("eyeEnd")) return orbitPlan(b.x, b.y, b.z, 3.6, 2.2, t * .18, .2, 0.0, t, 1.0, 66.0, true)
        if (t < T("throwE") - 2) return followPlan(4.4, 2.4, 0.0, 3.0, 66.0, "ho")
        if (t < T("teaser")) {
            val ee = eyeRef
            if (ee != null) { val p = ee.m.pos; camP.set(p.x - ee.dx * 9 + ee.dz * 3.5, p.y + 2.2, p.z - ee.dz * 9 - ee.dx * 3.5); camL.set(p.x, p.y, p.z); return Plan("eye" + (if (ee.t0 > 1120) 1 else 0), 58.0) }
            camP.set(b.x - JM.sin(bot.yaw) * 5, b.y + 2.8, b.z - JM.cos(bot.yaw) * 5); camL.set(b.x + JM.sin(bot.yaw) * 20, b.y + 9, b.z + JM.cos(bot.yaw) * 20); return Plan("eye0", 64.0, clip = true)
        }
        if (t < T("outro")) { val k = sstep(T("teaser"), T("outro"), t); return orbitPlan(TOWX, PAD_Y + 16.0, TOWZ, lerp(24.0, 46.0, k), lerp(14.0, 26.0, k), .6, .07, T("teaser"), t, lerp(6.0, 2.0, k), 64.0) }
        return orbitPlan(TOWX, PAD_Y + 16.0, TOWZ, 46.0, 26.0, 1.2, .05, T("outro"), t, 2.0, 64.0)
    }

    override fun hotbar(t: Double): Hotbar {
        val sel = when (val h = bot.held) { "pickaxe" -> 0; "sword" -> 1; "bow" -> 2; "torch" -> 3; "flint", "bucket", "water" -> 5; "rod" -> 6; "pearl", "eye" -> 7; "gold" -> 8; is String -> -1; B.OBS -> 4; else -> 3 }
        val eyesOn = t >= T("eyes") + 30
        return Hotbar(arrayOf("ツルハシ", "剣", "弓", "丸石", "黒曜石", "火打石", "ロッド", if (eyesOn) "アイ" else "パール", "金"),
            IntArray(9) { s -> if (s == 0) 3 else if (s == 1) 2 else 0 },
            intArrayOf(0, 0, 0, inv["cobble"] ?: 0, inv["obs"] ?: 0, inv["flint"] ?: 0, inv["rod"] ?: 0, if (eyesOn) inv["eye"] ?: 0 else inv["pearl"] ?: 0, inv["gold"] ?: 0), sel)
    }

    override fun bossBar(t: Double): Pair<String, Double>? { val br = bossRef ?: return null; return if (br.alive()) bossName to maxOf(0.0, br.hp / br.maxHp) else null }

    override fun moodAt(t: Double): String {
        if (t < T("obs")) return "calm"; if (t < T("portal")) return "build"; if (t < T("dimIn")) return "wonder"
        if (world.DIM == 1) {
            if (t < T("ghast") - 6) return "nether"; if (t < T("ghastEnd")) return "battle"; if (t < T("blaze")) return "nether"
            if (t < T("blazeEnd")) return "boss"; if (t < T("barter")) return "nether"; if (t < T("warpBack")) return "build"; return "calm"
        }
        if (t < T("eyes")) return "calm"; if (t < T("teaser")) return "wonder"; return "victory"
    }
}

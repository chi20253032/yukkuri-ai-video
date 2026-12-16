package com.mintplay.mcultimate.engine

import org.json.JSONObject

/** PART 3 「エンド編」: eyes of ender, the stronghold, the End portal, crystals and the Ender Dragon. */
class Part3(world: World, gen: JSONObject, fx: Fx) : Sim(world, gen, fx) {
    val TL = HashMap<String, Double>().also { m -> val o = gen.getJSONObject("TL"); o.keys().forEach { m[it] = o.getDouble(it) } }
    fun T(k: String) = TL[k]!!
    val END: EndInfo = gen.getJSONObject("END").let { o ->
        val cr = o.getJSONArray("crystals")
        EndInfo(o.getDouble("cx"), o.getDouble("cz"), o.getInt("top"), (0 until cr.length()).map { i -> cr.getJSONObject(i).let { c -> CrystalSrc(c.getDouble("x"), c.getDouble("y"), c.getDouble("z"), c.getDouble("a")) } })
    }
    private val sh = gen.getJSONObject("SH")
    val SHSX = sh.getInt("sx"); val SHZS = sh.getInt("zs"); val SHN = sh.getInt("N"); val SHTOP = sh.getInt("top")
    val ARRX = gen.getJSONObject("ARR").getDouble("x"); val ARRZ = gen.getJSONObject("ARR").getDouble("z")
    val STAND = gen.getDouble("STAND")
    val LAMPS0 = gen.getJSONArray("lampsBase").getJSONArray(0).let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Lamp(o.getInt("x"), o.getInt("y"), o.getInt("z"), o.getDouble("r")) } } }
    val PIGSPAWN = gen.getJSONArray("PIGSPAWN").let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> o.getDouble("x") to o.getDouble("z") } } }
    val TOWX = gen.getJSONObject("TOWER").getDouble("x"); val TOWZ = gen.getJSONObject("TOWER").getDouble("z"); val PAD_Y = gen.getInt("PAD_Y")

    class LastKill(val t: Double, val x: Double, val y: Double, val z: Double, val id: Int)

    var bossRef: Mob? = null; val bossName = "エンダードラゴン"; var eyeRef: Eye? = null
    val eyes = ArrayList<Eye>()
    val crystals = ArrayList<Crystal>()
    var dragon: Dragon? = null; var curCrystal: Crystal? = null
    var lastKill = LastKill(-99.0, 0.0, 0.0, 0.0, -1)
    private val beamMat = glowMat(0xe6c8ff).apply { transparent = true; opacity = 0.0; depthWrite = false; additive = true }
    val deathBeam: Obj = box(1.0, 90.0, 1.0, beamMat).also { it.visible = false }

    init { mkBot(); addRoot(deathBeam) }

    override fun resetExtra() {
        bossRef = null; eyeRef = null; curCrystal = null; lastKill = LastKill(-99.0, 0.0, 0.0, 0.0, -1)
        dragon = null; clearCrystals()
        eyes.forEach { roots.remove(it.m) }; eyes.clear()
        deathBeam.visible = false
        lamps.clear(); LAMPS0.forEach { lamps.add(it) }
        inv.clear()
        inv["cobble"] = 49; inv["iron"] = 6; inv["diamond"] = 5; inv["obs"] = 0; inv["eye"] = 10; inv["arrow"] = 160
        stats["crys"] = 0
        for ((x, z) in PIGSPAWN) pigs.add(Pig(this, x, z))
        botReset(45.5, 57.5)
    }

    override fun stepExtra(dt: Double) {
        for (c in crystals) c.step(dt)
        fireballStep(); eyeStep()
        val bo = sstep(T("death") + 2, T("death") + 5, simT) * (1 - sstep(T("dEnd"), T("dEnd") + 6, simT)) * .6
        val d = dragon
        if (d != null && bo > .001) {
            deathBeam.visible = true; deathBeam.pos.set(d.b.x, d.b.y + 40, d.b.z)
            val wv = 1.6 + JM.sin(simT * 7) * .3; val g = wv * (1 + sstep(T("death") + 5, T("death") + 30, simT) * 1.2)
            deathBeam.scale.set(g, 1.0, g); beamMat.opacity = bo
        } else deathBeam.visible = false
    }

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
        if (d == 2) { pigs.forEach { removeEnt(it.ent) }; pigs.clear() }
        lamps.clear()
        if (d == 2) for (o in arrayOf(intArrayOf(-1, 0), intArrayOf(1, 0), intArrayOf(0, 1), intArrayOf(0, -1))) lamps.add(Lamp(END.cx.toInt() + o[0], END.top + 3, END.cz.toInt() + o[1], 18.0))
        else LAMPS0.forEach { lamps.add(it) }
    }

    fun spawnCrystals() {
        clearCrystals()
        for (src in END.crystals) { val c = Crystal(this, src) { dragon }; c.onDie = { crystalDie(it as Crystal) }; crystals.add(c) }
    }
    fun clearCrystals() { for (c in crystals) { roots.remove(c.ent.root); roots.remove(c.beam) }; crystals.clear() }
    fun crystalDie(m: Crystal) {
        m.src.alive = false
        if (!FAST) { fx.sparkBurst(m.b.x, m.b.y, m.b.z, doubleArrayOf(1.0, .6, 1.0), 140, 10.0, .7, 1.2); fx.sparkBurst(m.b.x, m.b.y, m.b.z, doubleArrayOf(1.0, 1.0, 1.0), 50, 16.0, .4, .6); fx.burst(m.b.x, m.b.y, m.b.z, doubleArrayOf(.6, .3, .9), 50, 7.0, .3, 1.0, -6.0); sfx("boom") }
    }
    fun crystalsLeft(): Int = crystals.count { it.alive() }
    fun spawnDragon(x: Double, y: Double, z: Double): Dragon { val d = Dragon(this, x, y, z, END); dragon = d; mobs.add(d); return d }
    fun hpCurve(t: Double): Double {
        val left = crystalsLeft()
        if (t < T("crysEnd")) return 200.0 - (10 - left) * 3
        if (t < T("perch")) return lerp(170.0, 64.0, sstep(T("air"), T("perch"), t))
        return lerp(64.0, 1.0, clamp((t - T("perch")) / (T("death") - T("perch")), 0.0, 1.0))
    }
    private fun inc(k: String, n: Int = 1) { inv[k] = (inv[k] ?: 0) + n }
    private fun newEye(x: Double, y: Double, z: Double, dx: Double, dz: Double, range: Double): Eye {
        val m = Obj(); m.children.add(box(.8, .8, .8, glowMat(0x2fe08a))); m.children.add(box(.3, .3, .3, glowMat(0x0c2a1c))); roots.add(m)
        return Eye(x, y, z, dx, dz, simT, m, range)
    }

    override fun breakB(x: Int, y: Int, z: Int): Int {
        val id = getB(x, y, z); if (id == 0 || id == B.WATER || id == B.LAVA) return 0
        world.setB(x, y, z, 0); stats["mined"] = stats["mined"]!! + 1
        if (!FAST) { fx.blockBurst(x, y, z, id, 16); sfx("break", id) }
        when (id) { B.OBS -> { inc("obs"); tq("黒曜石", 1) }; B.GOLDORE -> { inc("gold"); tq("金", 1) }; B.COBBLE -> inc("cobble") }
        return id
    }
    override fun placeB(x: Int, y: Int, z: Int, id: Int) {
        world.setB(x, y, z, id); stats["placed"] = stats["placed"]!! + 1
        if (id == B.COBBLE && (inv["cobble"] ?: 0) > 0) inc("cobble", -1)
        if (id == B.OBS && (inv["obs"] ?: 0) > 0) inc("obs", -1)
        if (!FAST) { fx.blockBurst(x, y, z, id, 5); sfx("place") }
    }

    override suspend fun Script.mainScript() {
        val Y = 10.02
        // recap
        botReset(45.5, 57.5); bot.tier = 3; bot.held = "eye"; bot.spin = true; until(22.0); bot.spin = false
        wander(T("track") - 4, 45.5, 56.0, 4.0, WanderOpt(speed = 2.2)); bot.held = "eye"
        walkTo(46.5, 46.5, WalkOpt(speed = 3.4, timeout = 14.0)); botFace(48.0, 34.0, 18.0)
        // track
        do {
            val TX = 48.0; val TZ = 18.5; val starts = doubleArrayOf(T("thr1"), T("thr2"), T("thr3")); val ranges = doubleArrayOf(14.0, 9.0, 5.6)
            for (k in 0 until 3) {
                until(starts[k] - 3); botFace(TX, bot.b.y + 3, TZ); bot.held = "eye"
                until(starts[k])
                val b = bot.b; val dx = TX - b.x; val dz = TZ - b.z; val dl = JM.hypot(dx, dz)
                val e = newEye(b.x, b.y + 1.7, b.z, dx, dz, ranges[k]); eyes.add(e); eyeRef = e; inc("eye", -1); bot.swing = .4; mark("throw$k"); if (!FAST) sfx("pearl")
                wait(7.8)
                val ex = b.x + dx / dl * ranges[k]; val ez = b.z + dz / dl * ranges[k]
                if (k < 2) walkTo(ex, ez, WalkOpt(speed = 3.4, tol = .8, timeout = 10.0))
                else { walkTo(TX, TZ, WalkOpt(speed = 2.6, tol = .7, timeout = 10.0)); inc("eye"); mark("found") }
            }
            bot.look = null; bot.spin = true
            until(T("dig") - 18)
            bot.spin = false; bot.held = "pickaxe"
            walkTo(SHSX + .5, SHZS + 3.5, WalkOpt(speed = 3.6, timeout = 16.0))
            walkTo(SHSX + .5, SHZS + .5, WalkOpt(speed = 2.2, timeout = 8.0))
            mark("stairTop")
        } while (false)
        // dig
        val sx = SHSX
        do {
            until(T("dig"))
            mark("digStart"); bot.held = "pickaxe"
            val cellT = (T("hall") - T("dig") - 14) / (SHN + 1)
            for (i in 0 until SHN) {
                until(T("dig") + 2 + i * cellT)
                val zn = SHZS - i - 1; val Yi = SHTOP + 1 - i; val ys = intArrayOf(Yi + 1, Yi, Yi - 1)
                for (j in 0 until 3) if (getB(sx, ys[j], zn) != 0) mineB(sx, ys[j], zn, minOf(1.4, cellT / 3.4))
                if (i == 0) mark("dig1"); if (i == 6) mark("dig7"); if (i == 12) mark("dig13")
                walkTo(sx + .5, zn + .5, WalkOpt(speed = 2.4, tol = .3, timeout = 5.0, y = Yi - 1 + .02))
            }
            bot.look = null; bot.work = false
            until(T("hall") - 8)
            walkTo(sx + .5, 20.6, WalkOpt(speed = 2.4, timeout = 8.0, y = Y))
            mark("hallIn")
        } while (false)
        // stronghold
        do {
            until(T("hall") - 2); bot.held = "torch"; bot.spin = true
            until(T("hall") + 8); bot.spin = false
            walkTo(48.5, 18.5, WalkOpt(speed = 2.2, timeout = 8.0, y = Y)); mark("hallMid"); bot.spin = true
            wait(8.0); bot.spin = false
            until(T("lib") - 14)
            walkTo(48.5, 14.5, WalkOpt(speed = 2.4, timeout = 8.0, y = Y)); mark("corridor")
            walkTo(48.5, 10.5, WalkOpt(speed = 2.0, timeout = 8.0, y = Y)); mark("lib")
            walkTo(41.5, 10.6, WalkOpt(speed = 2.4, timeout = 10.0, y = Y)); mark("libW"); bot.spin = true
            wait(5.0); bot.spin = false
            walkTo(55.5, 10.6, WalkOpt(speed = 2.6, timeout = 14.0, y = Y)); mark("libE"); bot.spin = true
            wait(5.0); bot.spin = false
            while (simT < T("room") - 16) {
                val lx = 40 + rngS.next() * 16
                walkTo(lx, 10.6, WalkOpt(speed = 2.4, timeout = 10.0, y = Y))
                botFace(lx + (rngS.next() - .5) * 6, 11.0, 8.5); bot.swing = .3
                wait(3 + rngS.next() * 3)
                bot.look = null
            }
            until(T("room") - 10)
            walkTo(48.5, 10.0, WalkOpt(speed = 2.6, timeout = 8.0, y = Y)); botFace(48.5, 11.0, 2.0)
            walkTo(48.5, 8.2, WalkOpt(speed = 1.8, timeout = 8.0, y = Y)); mark("door")
            walkTo(48.5, 7.4, WalkOpt(speed = 1.8, timeout = 8.0, y = Y)); mark("roomIn"); bot.look = null
            until(T("room"))
        } while (false)
        // portal room
        do {
            until(T("room")); bot.spin = true
            until(T("ins") - 14); bot.spin = false; mark("frames")
            val plan = arrayOf(doubleArrayOf(47.5, 7.4, 47.0, 6.0), doubleArrayOf(48.5, 7.4, 48.0, 6.0), doubleArrayOf(51.4, 7.4), doubleArrayOf(51.4, 4.5, 50.0, 4.0), doubleArrayOf(51.4, 5.5, 50.0, 5.0),
                doubleArrayOf(51.4, 1.4), doubleArrayOf(49.5, 1.4, 49.0, 2.0), doubleArrayOf(47.5, 1.4, 47.0, 2.0), doubleArrayOf(44.6, 1.4), doubleArrayOf(44.6, 3.5, 46.0, 3.0), doubleArrayOf(44.6, 4.5, 46.0, 4.0))
            var n = 0; val total = 8; val T0 = T("ins"); val span = T("lit") - 12 - T0
            for (p in plan) {
                if (p.size == 2) { walkTo(p[0], p[1], WalkOpt(speed = 2.8, tol = .4, timeout = 6.0, y = Y)); continue }
                until(T0 + n.toDouble() / total * span)
                walkTo(p[0], p[1], WalkOpt(speed = 2.8, tol = .35, timeout = 6.0, y = Y))
                botFace(p[2] + .5, 10.5, p[3] + .5); bot.held = "eye"; bot.swing = .3
                wait(1.2)
                val fx0 = p[2].toInt(); val fz0 = p[3].toInt()
                world.setB(fx0, 10, fz0, B.FRAMEEYE); inc("eye", -1); stats["placed"] = stats["placed"]!! + 1
                if (!FAST) { sfx("pearl"); fx.sparkBurst(fx0 + .5, 11.2, fz0 + .5, doubleArrayOf(.3, 1.0, .6), 24, 2.4, .25, .7) }
                n++; if (n == 1) mark("eyeIn1"); if (n == 4) mark("eyeIn4"); if (n == 7) mark("eyeIn7"); if (n == 8) mark("eyeIn8")
            }
            bot.look = null
            walkTo(44.6, 5.5, WalkOpt(speed = 2.4, timeout = 6.0, y = Y))
            walkTo(44.6, 7.4, WalkOpt(speed = 2.4, timeout = 6.0, y = Y))
            walkTo(48.5, 7.4, WalkOpt(speed = 2.4, timeout = 8.0, y = Y))
            botFace(48.5, 10.5, 4.5)
            until(T("lit"))
            for (z in 3..5) for (x in 47..49) world.setB(x, 10, z, B.ENDPORTAL)
            if (!FAST) { fx.sparkBurst(48.5, 11.0, 4.5, doubleArrayOf(.7, .4, 1.0), 120, 7.0, .5, 1.4); sfx("portal") }
            mark("lit"); bot.look = null; bot.held = "sword"
            until(T("lit") + 14); mark("stepIn")
            walkTo(48.5, 6.8, WalkOpt(speed = 1.8, timeout = 6.0, y = Y))
            walkTo(48.5, 4.5, WalkOpt(speed = 1.6, timeout = 8.0, y = Y))
        } while (false)
        // the End
        val cx = END.cx; val cz = END.cz
        do {
            until(T("dimEnd"))
            dimSwitch(2); botTeleport(ARRX, ARRZ, STAND); bot.yaw = 2.25; bot.held = "sword"; bot.spin = true; bot.aim = false
            spawnCrystals()
            for (c in crystals) c.onDie = { m -> val cm = m as Crystal; crystalDie(cm); stats["kills"] = stats["kills"]!! - 1
                lastKill = LastKill(simT, cm.b.x, cm.b.y, cm.b.z, END.crystals.indexOf(cm.src)); stats["crys"] = 10 - crystalsLeft() }
            val dr = spawnDragon(cx + 36, 52.0, cz); dr.yaw = 0.0; dr.hpFn = { hpCurve(it) }; dr.speed = 13.0
            for (q in 0 until 6) { val ea = q * 1.047 + .35; spawnZombie(cx + JM.cos(ea) * 16, cz + JM.sin(ea) * 16, false, "ender") }
            mark("inEnd")
            wander(T("roar") - 5, ARRX + 3, ARRZ - 3, 3.0, WanderOpt(speed = 2.0, y = STAND))
            bot.spin = false; botFace(cx, 52.0, cz)
            until(T("roar")); mark("roar"); bossRef = dr; if (!FAST) sfx("roar")
            until(T("crys") - 3)
            bot.look = null; bot.held = "bow"; bot.aim = true; mark("bowReady")
            val CORDER = intArrayOf(3, 4, 5, 6, 7, 8, 9, 0, 1, 2); val cT = (T("crysEnd") - T("crys") - 8) / 10
            for (q in 0 until 10) {
                val id = CORDER[q]; val cr = crystals[id]; val a = END.crystals[id].a
                until(T("crys") + q * cT)
                if (q == 0) mark("c0"); if (q == 4) mark("c4"); if (q == 9) mark("c9")
                if (q % 3 == 2) { dr.mode = "strafe"; dr.state = 0; dr.fbOn = true; dr.fbT = 1.5; dr.alt = 46.0 } else { dr.mode = "orbit"; dr.fbOn = false; dr.alt = 52.0 }
                bot.look = null
                walkTo(cx + JM.cos(a) * 15, cz + JM.sin(a) * 15, WalkOpt(speed = 3.6, tol = .5, timeout = 14.0, y = STAND))
                curCrystal = cr; var tries = 0
                while (cr.alive() && tries < 3) {
                    var tw = 0.0
                    while (tw < 2.1) { botFace(cr.b.x, cr.b.y, cr.b.z); tw += DT; yield(Unit) }
                    fireArrow(cr, 1.0); inc("arrow", -1); tries++
                    wait(1.3)
                }
                if (cr.alive()) killMob(cr, true); stats["crys"] = 10 - crystalsLeft(); if (q == 0) mark("c0k"); if (q == 9) mark("c9k")
            }
            bot.look = null
            until(T("air"))
            mark("air"); dr.mode = "strafe"; dr.state = 0; dr.fbOn = true; dr.alt = 44.0; dr.speed = 15.0; dr.fbT = 3.0
            var cd = 0.0; var nextMove = simT; var wp = 0
            while (simT < T("perch") - 8) {
                botFace(dr.b.x, dr.b.y, dr.b.z); cd -= DT
                if (cd <= 0 && JM.hypot(dr.b.x - bot.b.x, dr.b.z - bot.b.z) < 70) { cd = 2.2; fireArrow(dr, 0.0); inc("arrow", -1) }
                if (simT >= nextMove) { nextMove = simT + 7; val aa = wp * 2.1 + 1; wp++; bot.goal = Goal(cx + JM.cos(aa) * 11, cz + JM.sin(aa) * 11, 2.8, .4) }
                if (wp == 3) mark("air3")
                yield(Unit)
            }
            bot.goal = null
            until(T("perch"))
            mark("perch"); dr.mode = "perch"; dr.fbOn = false; bot.aim = false; bot.held = "sword"
            walkTo(cx + JM.cos(3.6) * 13.6, cz + JM.sin(3.6) * 13.6, WalkOpt(speed = 3.4, timeout = 16.0, y = STAND))
            mark("melee0"); var hit = 0.0; var fbt = 5.0
            while (simT < T("death")) {
                val fx1 = JM.sin(dr.yaw); val fz1 = JM.cos(dr.yaw); val hx = dr.b.x + fx1 * 11.7; val hy = dr.b.y + .6; val hz = dr.b.z + fz1 * 11.7
                botFace(hx, hy, hz); hit -= DT
                if (hit <= 0) { hit = .95; bot.swing = .35; damageMob(dr, 0.0, bot.b.x, bot.b.z); if (!FAST) fx.sparkBurst(hx, hy, hz, doubleArrayOf(.9, .5, 1.0), 10, 3.0, .25, .5) }
                fbt -= DT
                if (fbt <= 0) { fbt = 7.0; if (simT < T("perch") + 36) mark("breath" + JM.floorI((simT - T("perch")) / 7)); launchFireball(dr, P3(hx, hy, hz), true, 3.0, DRB) }
                yield(Unit)
            }
            mark("dragonDead"); killMob(dr, true); dr.mode = "die"; bossRef = null; bot.aim = false
            var burst2 = false
            while (simT < T("dEnd")) {
                botFace(dr.b.x, dr.b.y, dr.b.z)
                if (!FAST && Math.random() < .9) { val px = dr.b.x + (Math.random() - .5) * 6; val py = dr.b.y + (Math.random() - .5) * 2; val pz = dr.b.z + (Math.random() - .5) * 6
                    fx.sparks.add(px, py, pz, (bot.b.x - px) * .3, (bot.b.y + 1.5 - py) * .3 + 1, (bot.b.z - pz) * .3, .5, 1.0, .3, .35, 2.2, 0.0) }
                if (!burst2 && simT >= T("death") + 6) { burst2 = true; mark("boom"); if (!FAST) { fx.sparkBurst(dr.b.x, dr.b.y, dr.b.z, doubleArrayOf(1.0, .8, 1.0), 260, 16.0, .8, 1.6); sfx("boom") } }
                yield(Unit)
            }
            bot.look = null; bot.held = "sword"
            until(T("egg"))
            mark("egg"); val ix = cx.toInt(); val iz = cz.toInt(); world.setB(ix, END.top + 4, iz, B.EGG)
            for (ex in -1..1) for (ez in -1..1) if (ex != 0 || ez != 0) world.setB(ix + ex, END.top + 1, iz + ez, B.ENDPORTAL)
            if (!FAST) { sfx("portal"); fx.sparkBurst(cx + .5, END.top + 3.0, cz + .5, doubleArrayOf(.8, .5, 1.0), 120, 6.0, .5, 1.4) }
            walkTo(cx + 6.5, cz - 1.5, WalkOpt(speed = 3.0, timeout = 12.0, y = STAND))
            botFace(cx + .5, END.top + 4.5, cz + .5); mark("eggLook")
            until(T("exit")); mark("exitWalk")
            walkTo(cx + 3.4, cz + .5, WalkOpt(speed = 2.2, timeout = 8.0, y = STAND))
            walkTo(cx + 1.3, cz + .5, WalkOpt(speed = 1.6, timeout = 8.0, y = STAND))
            bot.look = null
        } while (false)
        // return
        until(T("dimBack"))
        mobs.forEach { removeEnt(it.ent) }; mobs.clear(); dragon = null; clearCrystals(); dimSwitch(0)
        botTeleport(45.5, 58.5); bot.yaw = Math.PI; bot.held = "pickaxe"; bot.aim = false; bot.look = null; mark("home")
        wait(4.0)
        walkTo(45.5, 54.5, WalkOpt(speed = 3.0, timeout = 10.0)); mark("toHouse")
        until(T("outro") - 6)
        walkTo(52.0, 54.0, WalkOpt(speed = 2.6, timeout = 10.0))
        until(T("outro")); bot.spin = true; bot.held = "eye"
        wander(T("end") + 4, 50.0, 55.0, 4.0, WanderOpt(speed = 2.0))
    }

    fun aimPlan(tg: Mob, key: String, dist: Double, h: Double, side: Double, fov: Double): Plan {
        val b = bot.b; val dx = tg.b.x - b.x; val dz = tg.b.z - b.z; val d = JM.hypot(dx, dz).let { if (it == 0.0) 1.0 else it }; val ux = dx / d; val uz = dz / d
        camP.set(b.x - ux * dist - uz * side, b.y + h, b.z - uz * dist + ux * side); camL.set(tg.b.x, tg.b.y, tg.b.z)
        return Plan("aim:$key", fov, clip = true)
    }
    fun dragonChase(d: Dragon, key: String, back: Double, h: Double, side: Double, fov: Double = 62.0): Plan {
        val f = JM.sin(d.yaw); val g = JM.cos(d.yaw)
        camP.set(d.b.x - f * back + g * side, d.b.y + h, d.b.z - g * back - f * side); camL.set(d.b.x + f * 5, d.b.y, d.b.z + g * 5)
        return Plan("dc:$key", fov)
    }
    private fun ix(v: Double, n: Int) = JM.floorI(v) % n  // JS % keeps the sign

    override fun planCam(t: Double): Plan {
        val b = bot.b
        if (world.DIM == 2) return planEnd(t)
        if (t >= T("dimBack")) return planOver(t)
        if (t < T("track")) return orbitPlan(46.0, 32.0, 52.0, lerp(44.0, 18.0, t / T("track")), lerp(26.0, 10.0, t / T("track")), -.6, .06, 0.0, t, 4.0, 60.0)
        if (t < T("thr1") - 4) return followPlan(5.0, 2.6, 0.0, 3.0, 66.0, "t0")
        if (t < T("dig") - 18) {
            val ee = eyeRef
            if (ee != null) { val p = ee.m.pos; camP.set(p.x - ee.dx * 9 + ee.dz * 3.5, p.y + 2.2, p.z - ee.dz * 9 - ee.dx * 3.5); camL.set(p.x, p.y, p.z); return Plan("eye" + Math.round(ee.t0), 58.0) }
            val fd = marks["found"]
            if (fd != null && t > fd - 1) return orbitPlan(b.x, b.y, b.z, 5.0, 2.4, t * .15, .2, 0.0, t, 1.2, 62.0)
            return followPlan(5.0, 2.6, 1.6, 3.0, 66.0, "t" + ix((t - T("thr1")) / 14, 3))
        }
        if (t < T("dig")) return followPlan(4.6, 2.4, 1.4, 3.0, 66.0, "ts")
        if (t < T("hall") - 8) {
            val i = ix((t - T("dig")) / 13, 4)
            if (t < T("dig") + 12) return orbitPlan(b.x, b.y, b.z, 5.5, 3.0, .4, .18, T("dig"), t, 1.0, 64.0, true)
            val sd = doubleArrayOf(4.4, 7.5, 3.2)[i % 3]
            return followPlan(sd, sd + 1.7, 0.0, 3.0, 66.0, "d" + i % 3)
        }
        if (t < T("lib") - 14) {
            if (t < T("hall") + 16) return orbitPlan(48.5, 12.0, 18.5, 5.2, 1.6, -1.6, .22, T("hall") - 8, t, .4, 68.0, true)
            val i = ix((t - T("hall")) / 12, 3)
            if (i == 0) return followPlan(3.8, 2.0, 1.4, 3.0, 68.0, "h0")
            if (i == 1) return orbitPlan(48.5, 11.5, 18.5, 6.2, 2.2, t * .2, .2, 0.0, t, 1.2, 66.0, true)
            return followPlan(3.0, 1.7, -1.3, 3.0, 70.0, "h2")
        }
        if (t < T("room") - 10) {
            val i = ix((t - T("lib")) / 11, 3)
            if (i == 0) return followPlan(3.6, 1.9, 1.4, 3.0, 68.0, "l0")
            if (i == 1) return orbitPlan(b.x, b.y, b.z, 3.8, 1.8, t * .25, .22, 0.0, t, 1.2, 68.0, true)
            return followPlan(3.0, 1.7, -1.2, 2.6, 70.0, "l2")
        }
        if (t < T("ins") - 14) { val k = sstep(T("room") - 10, T("ins") - 14, t); return flyPlan(k, 43.0, 13.0, 7.4, 53.0, 13.6, 7.2, 48.0, 10.8, 3.6, 66.0, "rm") }
        if (t < T("lit") - 12) {
            val i = ix((t - T("ins")) / 10, 3); val c = JM.floorI((t - T("ins")) / 30)
            if (i == 0) return followPlan(3.8, 2.8, 1.4, 2.2, 62.0, "i0$c")
            if (i == 1) { val k = sstep(0.0, 1.0, (((t - T("ins")) % 30) - 10) / 10); return flyPlan(k, 44.0, 15.0, 7.4, 52.0, 15.0, 7.4, 48.0, 10.2, 3.6, 62.0, "i1$c") }
            return orbitPlan(48.5, 11.0, 4.5, 6.4, 3.4, c * 1.3, .18, T("ins") + 20, t, 0.0, 62.0, true)
        }
        if (t < T("lit") + 14) { val k = sstep(T("lit") - 12, T("lit") + 14, t); return flyPlan(k, 48.0, 11.8, 8.0, 48.0, 17.0, 6.0, 48.0, 10.8, 4.4, 54.0, "lit") }
        if (t < T("dimEnd") - 8) return followPlan(3.6, 2.0, 1.2, 2.6, 66.0, "ps")
        return followPlan(3.4, 1.8, 0.0, 2.4, 68.0, "enter")
    }
    fun planOver(t: Double): Plan {
        if (t < T("home") + 16) return followPlan(4.6, 2.4, 1.5, 3.0, 66.0, "hm0")
        if (t < T("outro")) { val k = sstep(T("home") + 16, T("outro"), t); return orbitPlan(TOWX, PAD_Y + 12.0, TOWZ, lerp(20.0, 34.0, k), lerp(10.0, 18.0, k), .6, .08, T("home") + 16, t, 2.0, 62.0) }
        return orbitPlan(TOWX, PAD_Y + 16.0, TOWZ, 40.0, 22.0, 1.2, .05, T("outro"), t, 2.0, 64.0)
    }
    fun planEnd(t: Double): Plan {
        val b = bot.b; val d = dragon; val cx = END.cx; val cz = END.cz; val top = END.top.toDouble()
        if (t >= T("dimBack") - 1) return followPlan(3.6, 1.8, 0.0, 2.4, 66.0, "exit")
        if (t < T("dimEnd") + 14) return orbitPlan(b.x, b.y, b.z, 5.0, 1.8, 3.4, .22, T("dimEnd"), t, 1.4, 62.0)
        if (t < T("roar") - 1) { val k = sstep(T("dimEnd") + 14, T("roar") - 1, t); return flyPlan(k, 42.0, 50.0, 92.0, 70.0, 58.0, 98.0, cx, 46.0, cz, 64.0, "arr") }
        if (t < T("crys") - 3) {
            if (d == null) return followPlan(4.0, 2.0, 0.0, 3.0, 66.0, "e")
            val i = ix((t - T("roar")) / 9, 3)
            if (i == 0) return dragonChase(d, "r0", 22.0, 5.0, 7.0)
            if (i == 1) return orbitPlan(cx, top + 6, cz, 44.0, 17.0, .4, .1, T("roar"), t, 6.0, 62.0)
            return aimPlan(d, "r2", 6.0, 2.6, 2.4, 60.0)
        }
        if (t < T("crysEnd")) {
            val lk = lastKill
            if (t >= lk.t && t - lk.t < 3.4) {
                val ox = lk.x - cx; val oz = lk.z - cz; val ol = JM.hypot(ox, oz).let { if (it == 0.0) 1.0 else it }
                camP.set(lk.x + ox / ol * 16, lk.y + 3, lk.z + oz / ol * 16); camL.set(lk.x, lk.y, lk.z); return Plan("ex" + lk.id, 56.0)
            }
            val i = ix((t - T("crys")) / 8, 4); val cc = curCrystal
            if (cc != null && i == 0) return aimPlan(cc, "c0", 5.0, 2.4, 1.6, 58.0)
            if (cc != null && i == 1) return fpsPlan(66.0, "cf")
            if (i == 2) return followPlan(4.2, 2.2, 2.0, 3.0, 66.0, "c2")
            if (d != null && d.alive()) return dragonChase(d, "c3", 24.0, 6.0, 9.0, 64.0)
            return followPlan(4.2, 2.2, -2.0, 3.0, 66.0, "c4")
        }
        if (t < T("perch")) {
            if (d == null || !d.alive()) return followPlan(4.0, 2.0, 0.0, 3.0, 66.0, "a")
            val dd = JM.hypot(d.b.x - b.x, d.b.z - b.z)
            if (dd < 26 && JM.floorI(t) % 2 == 0 && d.state == 0) return aimPlan(d, "near", 5.0, 2.4, 1.8, 62.0)
            val i = ix((t - T("air")) / 10, 5)
            if (i == 0) return aimPlan(d, "a0", 5.0, 2.4, 1.5, 60.0)
            if (i == 1) return dragonChase(d, "a1", 26.0, 7.0, 9.0, 64.0)
            if (i == 2) return fpsPlan(70.0, "a2")
            if (i == 3) return orbitPlan(b.x, b.y, b.z, 8.0, 3.4, t * .2, .15, 0.0, t, 5.0, 62.0)
            return aimPlan(d, "a4", 9.0, 4.0, -3.0, 58.0)
        }
        if (t < T("death")) {
            if (d == null || !d.alive()) return followPlan(4.0, 2.0, 0.0, 3.0, 66.0, "m")
            val i = ix((t - T("perch")) / 10, 4)
            if (t < T("perch") + 18) return orbitPlan(cx, top + 5, cz, 26.0, 11.0, 2.2, .12, T("perch"), t, 2.0, 62.0)
            if (i == 0) return aimPlan(d, "m0", 4.5, 2.2, 2.0, 60.0)
            if (i == 1) return orbitPlan(cx, top + 4, cz, 18.0, 5.0, t * .2, .17, 0.0, t, 2.0, 64.0)
            if (i == 2) return fpsPlan(74.0, "m2")
            val f = JM.sin(d.yaw); val g = JM.cos(d.yaw)
            camP.set(d.b.x + f * 19 + g * 4, d.b.y + 2.4, d.b.z + g * 19 - f * 4); camL.set(d.b.x + f * 11.7, d.b.y + .8, d.b.z + g * 11.7); return Plan("head", 56.0)
        }
        if (t < T("death") + 8 && d != null) return orbitPlan(d.b.x, d.b.y, d.b.z, 26.0, 7.0, 1.2, .18, T("death"), t, 1.0, 60.0)
        if (t < T("dEnd")) { val k = sstep(T("death") + 8, T("dEnd"), t); return orbitPlan(cx, top + 10, cz, lerp(28.0, 16.0, k), lerp(9.0, 16.0, k), 2.4, .1, T("death") + 8, t, lerp(10.0, 22.0, k), 62.0) }
        if (t < T("exit")) return orbitPlan(cx, top + 3.5, cz, 9.0, 3.6, .4, .16, T("dEnd"), t, .6, 60.0)
        return followPlan(4.4, 2.4, 1.4, 3.0, 66.0, "x")
    }

    override fun hotbar(t: Double): Hotbar {
        val sel = when (bot.held) { "pickaxe" -> 0; "sword" -> 1; "bow" -> 2; "torch" -> 3; "eye" -> 5; else -> -1 }
        return Hotbar(arrayOf("ツルハシ", "剣", "弓", "丸石", "矢", "アイ", "黒曜石", "パール", "金"),
            IntArray(9) { s -> if (s == 0) 3 else if (s == 1) 2 else 0 },
            intArrayOf(0, 0, 0, inv["cobble"] ?: 0, inv["arrow"] ?: 0, inv["eye"] ?: 0, inv["obs"] ?: 0, inv["pearl"] ?: 0, inv["gold"] ?: 0), sel)
    }

    override fun bossBar(t: Double): Pair<String, Double>? { val br = bossRef ?: return null; return if (br.alive()) bossName to maxOf(0.0, br.hp / br.maxHp) else null }

    override fun moodAt(t: Double): String {
        if (t < T("track")) return "calm"; if (t < T("dig")) return "wonder"; if (t < T("room")) return "cave"; if (t < T("dimEnd")) return "wonder"
        if (world.DIM == 2) {
            if (t < T("crys")) return "ender"; if (t < T("crysEnd")) return "battle"; if (t < T("death")) return "boss"
            if (t < T("egg")) return "victory"; return "wonder"
        }
        if (t < T("outro")) return "calm"; return "victory"
    }
}

package com.mintplay.mcultimate.engine

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

class XYZ(val x: Int, val y: Int, val z: Int, val id: Int = 0, val i: Int = 0)
class Tree(val x: Int, val z: Int, val y0: Int, val h: Int)

/** PART 1 「生き延びろ、二十分」: timeline, scenes, camera plan (port of the part's director). */
class Part1(world: World, gen: JSONObject, fx: Fx) : Sim(world, gen, fx) {
    val TL = HashMap<String, Double>().also { m -> val o = gen.getJSONObject("TL"); o.keys().forEach { m[it] = o.getDouble(it) } }
    fun T(k: String) = TL[k]!!
    private fun list(k: String) = gen.getJSONArray(k).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    val TREES = list("TREES").map { Tree(it.getInt("x"), it.getInt("z"), it.getInt("y0"), it.getInt("h")) }
    val PIGSPAWN = list("PIGSPAWN").map { it.getDouble("x") to it.getDouble("z") }
    val DIAS = list("DIAS").map { XYZ(it.getInt("x"), it.getInt("y"), it.getInt("z")) }
    val IRONS = list("IRONS").map { XYZ(it.getInt("x"), it.getInt("y"), it.getInt("z")) }
    val COALS = list("COALS").map { XYZ(it.getInt("x"), it.getInt("y"), it.getInt("z")) }
    val SIDEORES = list("SIDEORES").map { XYZ(it.getInt("x"), it.getInt("y"), it.getInt("z"), it.getInt("id"), it.getInt("i")) }
    private val mine = gen.getJSONObject("MINE")
    val MX0 = mine.getInt("x0"); val MZ = mine.getInt("z"); val MY0 = mine.getInt("y0"); val MN = mine.getInt("N")
    val MCX = mine.getInt("cx"); val MCY = mine.getInt("cy"); val MCZ = mine.getInt("cz")
    private val house = gen.getJSONObject("HOUSE")
    val HX0 = house.getInt("x0"); val HX1 = house.getInt("x1"); val HZ0 = house.getInt("z0"); val HZ1 = house.getInt("z1")
    val HCX = house.getDouble("cx"); val HCZ = house.getDouble("cz")
    val TOWX = gen.getJSONObject("TOWER").getInt("x"); val TOWZ = gen.getJSONObject("TOWER").getInt("z")
    val PAD_Y = gen.getInt("PAD_Y"); val SEA = gen.getInt("SEA")
    val MTX = gen.getJSONObject("MT").getDouble("x"); val MTZ = gen.getJSONObject("MT").getDouble("z")
    var bossRef: Mob? = null; var towerTop: P3? = null

    override val p1Rules = true

    init { mkBot() }

    override fun caveY() = MCY.toDouble()

    override fun resetExtra() {
        bossRef = null; towerTop = null
        for ((x, z) in PIGSPAWN) pigs.add(Pig(this, x, z))
        botReset(40.5, 50.5)
    }

    // ---------- world edits ----------
    override fun breakB(x: Int, y: Int, z: Int): Int {
        val id = getB(x, y, z); if (id == 0 || id == B.WATER) return 0
        world.setB(x, y, z, 0); stats["mined"] = stats["mined"]!! + 1
        if (!FAST) { fx.blockBurst(x, y, z, id, 16); sfx("break", id) }
        fun inc(k: String) { inv[k] = inv[k]!! + 1 }
        when (id) {
            B.LOG -> { inc("logs"); tq("原木", 1) }
            B.STONE, B.COBBLE -> { inc("cobble"); tq("丸石", 1) }
            B.COAL -> { inc("coal"); tq("石炭", 1) }
            B.IRON -> { inc("iron"); tq("鉄鉱石", 1) }
            B.DIAMOND -> { inc("diamond"); stats["diamonds"] = stats["diamonds"]!! + 1; tq("ダイヤモンド", 1); sfx("diamond") }
        }
        return id
    }
    override fun placeB(x: Int, y: Int, z: Int, id: Int) {
        world.setB(x, y, z, id); stats["placed"] = stats["placed"]!! + 1
        val key = when (id) { B.PLANKS -> "planks"; B.COBBLE -> "cobble"; B.GLASS -> "glass"; B.LAMP -> "lamp"; else -> null }
        if (key != null && inv[key]!! > 0) inv[key] = inv[key]!! - 1
        if (!FAST) { fx.blockBurst(x, y, z, id, 5); sfx("place") }
    }
    fun queueDecay(tr: Tree) {
        val ty = tr.y0 + tr.h
        for (dx in -3..3) for (dz in -3..3) for (dy in -3..2) {
            val X = tr.x + dx; val Y = ty + dy; val Z = tr.z + dz
            if (getB(X, Y, Z) == B.LEAVES) decayQ.add(Decay(simT + .6 + rngS.next() * 3.6, X, Y, Z))
        }
    }

    // ---------- helpers ----------
    fun treeOrder(): List<Tree> {
        val left = TREES.toMutableList(); val out = ArrayList<Tree>(); var cx = bot.b.x; var cz = bot.b.z
        while (left.isNotEmpty()) {
            var bi = 0; var bd = 1e9
            for (i in left.indices) { val d = JM.hypot(left[i].x - cx, left[i].z - cz); if (d < bd) { bd = d; bi = i } }
            val t = left.removeAt(bi); out.add(t); cx = t.x.toDouble(); cz = t.z.toDouble()
        }
        return out
    }
    fun randomLand(cx: Double, cz: Double, r0: Double, r1: Double, angMin: Double, angMax: Double): Pair<Double, Double> {
        for (k in 0 until 60) {
            val a = lerp(angMin, angMax, rngS.next()); val r = lerp(r0, r1, rngS.next()); val x = cx + JM.cos(a) * r; val z = cz + JM.sin(a) * r
            if (x < 4 || z < 4 || x > W - 4 || z > D - 4) continue
            val ty = world.topY[floor(x).toInt() + W * floor(z).toInt()]
            if (ty > SEA + 1 && getB(floor(x).toInt(), ty + 1, floor(z).toInt()) == 0 && JM.hypot(x - MTX, z - MTZ) > 24) return x to z
        }
        return (cx + r1 * .6) to (cz + r1 * .6)
    }
    fun findStand(o: XYZ, cx: Double, cz: Double): P3 {
        val dx = cx - o.x; val dz = cz - o.z; val d = JM.hypot(dx, dz).let { if (it == 0.0) 1.0 else it }; val ux = dx / d; val uz = dz / d
        var r = 1.3
        while (r <= 4.6) {
            val x = o.x + .5 + ux * r; val z = o.z + .5 + uz * r; val y = standY(x, (o.y + 1).toDouble(), z) /* JS passes (x, y, z) to standY(x, z, y0) */
            if (!isSolid(floor(x).toInt(), y, floor(z).toInt()) && !isSolid(floor(x).toInt(), y + 1, floor(z).toInt()) && abs(y - o.y) < 4) return P3(x, y + .02, z)
            r += .5
        }
        return P3(cx, standY(cx, MCY + 3.0, cz) + .02, cz)
    }
    class HB(val x: Int, val y: Int, val z: Int, val id: Int, val w: Double, val ph: String)
    fun houseBlocks(): List<HB> {
        val out = ArrayList<HB>(); val per = ArrayList<Triple<Int, Int, Double>>()
        for (z in HZ0..HZ1) for (x in HX0..HX1) out.add(HB(x, PAD_Y, z, B.PLANKS, .55, "floor"))
        for (z in HZ0..HZ1) for (x in HX0..HX1) if (x == HX0 || x == HX1 || z == HZ0 || z == HZ1) per.add(Triple(x, z, JM.atan2(z - HCZ, x - HCX)))
        per.sortBy { it.third }
        fun isWin(x: Int, y: Int, z: Int) = (y == 28 || y == 29) && ((z == HZ0 && (x == 43 || x == 47)) || (z == HZ1 && (x == 43 || x == 47)) || (x == HX0 && z == 50) || (x == HX1 && z == 50))
        val glass = ArrayList<HB>()
        for (y in 27..30) for ((px, pz, _) in per) {
            if (px == 45 && pz == HZ1 && y <= 28) continue
            if (isWin(px, y, pz)) { glass.add(HB(px, y, pz, B.GLASS, 1.2, "glass")); continue }
            out.add(HB(px, y, pz, B.PLANKS, .85, if (y == 27) "wall1" else if (y == 30) "wall4" else "wall"))
        }
        fun rh(z: Int) = 31 + min(z - HZ0, HZ1 - z)
        for (z in HZ0..HZ1) for (x in HX0..HX1) out.add(HB(x, rh(z), z, B.PLANKS, 1.0, "roof"))
        for (gx in intArrayOf(HX0, HX1)) for (z in HZ0 + 1..HZ1 - 1) for (y in 31 until rh(z)) out.add(HB(gx, y, z, B.PLANKS, .8, "gable"))
        return out + glass
    }

    suspend fun Script.pigPunch() {
        var p: Pig? = null
        for (q in pigs) if (q.dead == 0.0 && (p == null || JM.hypot(q.b.x - bot.b.x, q.b.z - bot.b.z) < JM.hypot(p.b.x - bot.b.x, p.b.z - bot.b.z))) p = q
        if (p == null) return
        mark("pig")
        walkTo(p.b.x, p.b.z, WalkOpt(speed = 5.0, tol = 1.4, timeout = 12.0))
        for (k in 0 until 3) { botFace(p.b.x, p.b.y + .5, p.b.z); bot.swing = .3; if (!FAST) { sfx("hit"); fx.burst(p.b.x, p.b.y + .6, p.b.z, doubleArrayOf(1.0, .6, .65), 6, 2.0, .12, .5, -8.0) }; wait(.5) }
        p.dead = .0001; inv["pork"] = inv["pork"]!! + 1; tq("生の豚肉", 1)
        if (!FAST) fx.burst(p.b.x, p.b.y + .6, p.b.z, doubleArrayOf(.95, .55, .6), 24, 3.0, .16, .8, -8.0)
        bot.look = null
    }

    suspend fun Script.wave(idx: Int, n: Int, gap: Double, T0: Double, T1: Double) {
        until(T0)
        var spawned = 0; var next = T0 + .5; var cd = 0.0; val doorX = 45.5; val doorZ = 56.2
        bot.held = "sword"; bot.tier = 2; mark("w$idx")
        while (simT < T1) {
            if (spawned < n && simT >= next) { val (px, pz) = randomLand(HCX, HCZ, 24.0, 34.0, 0.0, 6.283); spawnZombie(px, pz, false); spawned++; next += gap * (.8 + rngS.next() * .4) }
            val m = nearestMob(bot.b.x, bot.b.z, 11.0)
            cd -= DT
            if (m != null) {
                val d = JM.hypot(m.b.x - bot.b.x, m.b.z - bot.b.z)
                bot.look = P3(m.b.x, m.b.y + 1, m.b.z)
                if (d > 2.3) bot.goal = Goal(m.b.x, m.b.z, 5.0, 1.8)
                else { bot.goal = null; if (cd <= 0) { cd = .5; bot.swing = .3; sfx("swing"); damageMob(m, 7.0, bot.b.x, bot.b.z) } }
            } else {
                val far = nearestMob(bot.b.x, bot.b.z, 60.0)
                bot.look = far?.let { P3(it.b.x, it.b.y + 1, it.b.z) }
                val hd = JM.hypot(doorX - bot.b.x, doorZ - bot.b.z)
                bot.goal = if (hd > 1) Goal(doorX, doorZ, 4.6, .8) else null
                if (spawned >= n && aliveMobs() == 0) { mark("w${idx}End"); break }
            }
            yield(Unit)
        }
        for (mm in mobs) if (mm.alive() && !mm.boss) killMob(mm, true)
        bot.goal = null; bot.look = null
    }

    override suspend fun Script.mainScript() {
        // intro
        botReset(40.5, 50.5); bot.spin = true; until(18.0)
        bot.spin = false; walkTo(44.5, 50.5, WalkOpt(speed = 2.4, timeout = 8.0))
        wander(T("wood"), 46.0, 50.0, 5.0, WanderOpt(speed = 2.2)); bot.spin = false; mark("wood")
        // wood
        do {
            val order = treeOrder(); var pigN = 0
            for (ti in order.indices) {
                val tr = order[ti]
                if (simT > T("craft") - 16) break
                mark("tree$ti")
                val b = bot.b; val dx = b.x - (tr.x + .5); val dz = b.z - (tr.z + .5); val d = JM.hypot(dx, dz).let { if (it == 0.0) 1.0 else it }
                walkTo(tr.x + .5 + dx / d * 1.7, tr.z + .5 + dz / d * 1.7, WalkOpt(speed = 4.2, timeout = 18.0))
                for (k in 0 until tr.h) { mineB(tr.x, tr.y0 + k, tr.z, .8); if (k == 0) mark("log$ti") }
                queueDecay(tr)
                if ((ti == 2 || ti == 7) && pigN < 2) { pigN++; pigPunch() }
            }
            mark("woodEnd"); bot.look = null; bot.goal = null; bot.work = false
            wander(T("craft") - 8, 46.0, 52.0, 10.0, WanderOpt(speed = 3.0))
            walkTo(46.5, 56.5, WalkOpt(speed = 3.4, timeout = 10.0))
            bot.held = B.CRAFT; botFace(47.5, 27.5, 58.5); bot.swing = .3; placeB(47, 27, 58, B.CRAFT); mark("table")
            until(T("craft"))
            inv["logs"] = 56; botFace(47.5, 27.8, 58.5)
            wait(3.0)
            inv["logs"] = 0; inv["planks"] = 224; inv["glass"] = 12; inv["lamp"] = 12; bot.held = "pickaxe"; bot.tier = 0
            until(T("house"))
            bot.look = null
        } while (false)
        // craft (house building)
        do {
            until(T("house"))
            val bl = houseBlocks(); var tot = 0.0; var curPh = ""
            for (q in bl) tot += q.w
            val T0 = T("house") + 5; val span = T("houseEnd") - 4 - T0; var acc = 0.0
            bot.held = B.PLANKS
            for (q in bl) {
                until(T0 + acc / tot * span)
                acc += q.w
                if (q.ph != curPh) { curPh = q.ph; mark("ph_$curPh") }
                var dx = q.x + .5 - HCX; var dz = q.z + .5 - HCZ; var d = JM.hypot(dx, dz)
                if (d < .01) { dx = 0.0; dz = 1.0; d = 1.0 }
                bot.goal = Goal(HCX + dx / d * 7.6, HCZ + dz / d * 7.6, 6.0, .4)
                botFace(q.x + .5, q.y + .5, q.z + .5); bot.swing = .2; placeB(q.x, q.y, q.z, q.id)
            }
            mark("houseBuilt"); bot.look = null; bot.goal = null
            walkTo(45.5, 54.6, WalkOpt(speed = 4.6, timeout = 14.0))
            walkTo(45.5, 51.5, WalkOpt(speed = 3.4, timeout = 8.0))
            mark("decoStart")
            val deco = arrayOf(intArrayOf(42, 27, 48, B.CRAFT), intArrayOf(43, 27, 48, B.FURN), intArrayOf(45, 27, 48, B.BOOK), intArrayOf(45, 28, 48, B.BOOK),
                intArrayOf(48, 27, 48, B.CHEST), intArrayOf(46, 27, 52, B.WOOLR), intArrayOf(47, 27, 52, B.WOOLR), intArrayOf(48, 27, 52, B.WOOLW))
            for (dd in deco) {
                botFace(dd[0] + .5, dd[1] + .5, dd[2] + .5); bot.held = dd[3]
                wait(1.3)
                bot.swing = .3; placeB(dd[0], dd[1], dd[2], dd[3])
                wait(.9)
            }
            bot.look = null; mark("decoEnd")
            walkTo(45.5, 56.5, WalkOpt(speed = 4.2, timeout = 12.0))
            wander(T("mine"), 46.0, 57.0, 6.0, WanderOpt(speed = 2.6))
        } while (false)
        // staircase mine
        do {
            until(T("mine"))
            bot.tier = 1; bot.held = "pickaxe"
            walkTo(62.5, MZ + .5, WalkOpt(speed = 5.0, timeout = 16.0))
            walkTo(MX0 + .5, MZ + .5, WalkOpt(speed = 4.2, timeout = 20.0))
            mark("mineStart")
            val z = MZ; val N = MN; var lampN = 0
            for (i in 1..N) {
                val cx = MX0 + i; val fy = MY0 - i; bot.goal = null
                for (dy in 1 downTo 0) if (getB(cx, fy + dy, z) != 0) mineB(cx, fy + dy, z, .75)
                if (getB(cx, fy + 2, z) != 0) breakB(cx, fy + 2, z)
                walkTo(cx + .5, z + .5, WalkOpt(speed = 2.6, tol = .4, timeout = 6.0, y = fy + .02))
                for (o in SIDEORES) if (o.i == i && getB(o.x, o.y, o.z) == o.id) { mark(if (o.id == B.COAL) "coal1" else "iron1"); mineB(o.x, o.y, o.z, 1.0) }
                if (i >= 7 && (i - 7) % 4 == 0) {
                    val side = if (lampN % 2 == 0) -1 else 1; val lx = cx; val ly = fy + 1; val lz = z + side
                    if (getB(lx, ly, lz) == B.STONE) {
                        botFace(lx + .5, ly + .5, lz + .5); bot.swing = .3
                        wait(.3)
                        placeB(lx, ly, lz, B.LAMP); lamps.add(Lamp(lx, ly, lz, 12.0)); mark("lamp1")
                        wait(.5)
                    }
                    lampN++
                }
                if (i == 6 || i == 12 || i == 18) mark("step$i")
            }
            mark("stairsEnd"); bot.look = null
        } while (false)
        // cave, ores and diamonds
        do {
            val cx = MCX.toDouble(); val cz = MCZ.toDouble()
            fun fl(x: Double, z: Double) = standY(x, MCY + 3.0, z) + .02
            until(T("cave"))
            bot.goal = null; bot.work = false
            walkTo(cx - 6.5, cz + .5, WalkOpt(speed = 3.2, timeout = 14.0, y = fl(cx - 6.5, cz + .5)))
            mark("caveIn"); bot.held = "torch"
            val lp = arrayOf(doubleArrayOf(cx - 7, cz - 3), doubleArrayOf(cx - 2, cz + 5), doubleArrayOf(cx + 4, cz - 4))
            for (q in 0 until 2) {
                val px = lp[q][0]; val pz = lp[q][1]; val py = standY(px, MCY + 3.0, pz)
                walkTo(px + .5, pz + .5, WalkOpt(speed = 3.4, timeout = 7.0, y = py + .02))
                botFace(px + .5, py - .5, pz + 1.5); bot.swing = .3
                wait(.3)
                placeB(px.toInt(), py, pz.toInt() + 1, B.LAMP); lamps.add(Lamp(px.toInt(), py, pz.toInt() + 1, 14.0))
                wait(.6)
            }
            mark("caveLit")
            val targets = (COALS + IRONS).sortedBy { it.x }; bot.held = "pickaxe"
            for (k in targets.indices) {
                val o = targets[k]
                if (getB(o.x, o.y, o.z) == 0) continue
                val sp = findStand(o, cx, cz)
                walkTo(sp.x, sp.z, WalkOpt(speed = 3.4, tol = .7, timeout = 8.0, y = sp.y))
                mineB(o.x, o.y, o.z, 1.0)
                if (k == 0) mark("ore1")
                if (simT > T("dia") - 18) break
            }
            mark("oresDone"); bot.look = null; bot.held = "torch"
            wander(T("dia") - 12, cx, cz, 6.5, WanderOpt(speed = 2.4, cave = true))
            bot.held = "pickaxe"; bot.tier = 2
            val d0 = DIAS.getOrNull(0) ?: XYZ((cx + 9).toInt(), MCY, cz.toInt()); val st0 = findStand(d0, cx, cz)
            walkTo(st0.x, st0.z, WalkOpt(speed = 2.4, timeout = 12.0, y = st0.y))
            until(T("dia"))
            mark("diaSee")
            for (k in DIAS.indices) {
                val dd = DIAS[k]
                if (getB(dd.x, dd.y, dd.z) == 0) continue
                val st = findStand(dd, cx, cz)
                if (JM.hypot(st.x - bot.b.x, st.z - bot.b.z) > 1.6) walkTo(st.x, st.z, WalkOpt(speed = 3.0, tol = .7, timeout = 6.0, y = st.y))
                mineB(dd.x, dd.y, dd.z, 1.3)
                mark("dia$k")
                wait(.8)
            }
            mark("diaGot"); bot.look = null; bot.goal = null; bot.held = "pickaxe"
            wander(T("craftD"), cx, cz, 4.0, WanderOpt(speed = 2.4, cave = true))
            bot.tier = 3; inv["iron"] = max(inv["iron"]!!, 3); mark("craftD"); bot.spin = true
            until(T("back"))
            bot.spin = false
        } while (false)
        // back home
        do {
            until(T("back")); bot.held = "pickaxe"
            walkTo(MX0 + MN + .5, MZ + .5, WalkOpt(speed = 4.2, timeout = 16.0, y = MY0 - MN + .02)); mark("stairsBottom")
            walkTo(MX0 - .5, MZ + .5, WalkOpt(speed = 4.8, timeout = 36.0, y = MY0 + .02)); mark("outside")
            walkTo(62.5, MZ + .5, WalkOpt(speed = 5.4, timeout = 12.0))
            walkTo(45.5, 56.5, WalkOpt(speed = 5.4, timeout = 22.0)); mark("home")
            wander(T("night"), 46.0, 57.0, 5.0, WanderOpt(speed = 3.0))
        } while (false)
        // night
        do {
            until(T("night"))
            walkTo(45.5, 50.5, WalkOpt(speed = 4.6, timeout = 12.0))
            mark("inHouse"); bot.held = B.LAMP
            val spots = arrayOf(intArrayOf(42, 30, 48), intArrayOf(48, 30, 48), intArrayOf(42, 30, 52), intArrayOf(48, 30, 52), intArrayOf(43, 27, 55), intArrayOf(47, 27, 55))
            for (i in spots.indices) {
                val s = spots[i]
                if (i == 4) walkTo(45.5, 56.5, WalkOpt(speed = 4.6, timeout = 8.0))
                botFace(s[0] + .5, s[1] + .5, s[2] + .5)
                wait(.5)
                bot.swing = .3; placeB(s[0], s[1], s[2], B.LAMP); lamps.add(Lamp(s[0], s[1], s[2], 13.0)); if (i == 0) mark("lamp1n")
                wait(1.4)
            }
            bot.look = null
            walkTo(45.5, 56.2, WalkOpt(speed = 4.6, timeout = 10.0))
            mark("lamps"); bot.held = "sword"; bot.tier = 2
            wander(T("w1"), 45.5, 56.0, 3.0, WanderOpt(speed = 2.0))
            wave(1, 4, 3.4, T("w1"), T("w2") - 5)
            wave(2, 7, 3.0, T("w2"), T("w3") - 5)
            wave(3, 10, 2.5, T("w3"), T("dawn") - 6)
            mark("wavesDone"); bot.spin = true
            until(T("dawn"))
            bot.spin = false
            for (k in 0 until 4) { val (px, pz) = randomLand(HCX, HCZ, 10.0, 15.0, 0.0, 6.283); val zz = spawnZombie(px, pz, false); zz.fire = 9.0 }
            bot.look = null
        } while (false)
        // tower
        do {
            until(T("tower"))
            bot.held = B.COBBLE; val cx = TOWX; val cz = TOWZ
            walkTo(cx + .5, cz + .5, WalkOpt(speed = 5.0, timeout = 16.0))
            botTeleport(cx + .5, cz + .5, PAD_Y + 1.02); mark("towerStart")
            val layers = 16; val perLayer = (T("towerEnd") - 14 - (T("tower") + 6)) / layers
            val ring = ArrayList<IntArray>(); for (dx in -1..1) for (dz in -1..1) if (dx != 0 || dz != 0) ring.add(intArrayOf(dx, dz))
            for (L in 0 until layers) {
                val y = PAD_Y + 1 + L; val t0 = simT; if (L == 4 || L == 8 || L == 12) mark("layer$L")
                for (r in ring) {
                    botFace(cx + .5 + r[0], y + .5, cz + .5 + r[1]); bot.swing = .15; placeB(cx + r[0], y, cz + r[1], B.COBBLE)
                    wait(min(.22, perLayer * .12))
                }
                bot.look = null; bot.b.x = cx + .5; bot.b.z = cz + .5; bot.b.vx = 0.0; bot.b.vz = 0.0; bot.b.vy = 8.6
                wait(.36)
                placeB(cx, y, cz, B.COBBLE)
                until(t0 + perLayer)
            }
            wait(.4)
            mark("platform"); val top = PAD_Y + 1 + layers
            val plat = ArrayList<IntArray>(); for (dx in -2..2) for (dz in -2..2) if (max(abs(dx), abs(dz)) == 2) plat.add(intArrayOf(dx, dz))
            for (p in plat) { botFace(cx + .5 + p[0], top - .5, cz + .5 + p[1]); bot.swing = .15; placeB(cx + p[0], top - 1, cz + p[1], B.COBBLE); wait(.12) }
            for (p in plat) {
                val rx = p[0]; val rz = p[1]; val corner = abs(rx) == 2 && abs(rz) == 2
                botFace(cx + .5 + rx, top + .5, cz + .5 + rz); bot.swing = .15; placeB(cx + rx, top, cz + rz, if (corner) B.LAMP else B.PLANKS)
                if (corner) lamps.add(Lamp(cx + rx, top, cz + rz, 16.0))
                wait(.12)
            }
            bot.look = null; towerTop = P3(cx + .5, top + .02, cz + .5); mark("towerBuilt"); bot.spin = true
            until(T("boss"))
            bot.spin = false
        } while (false)
        // boss
        do {
            until(T("boss"))
            bot.held = "bow"; bot.aim = true; bot.spin = false
            var cd = 0.0; var spawned = 0; var next = T("boss") + 4; val total = 16
            val (bx, bz) = randomLand(TOWX.toDouble(), TOWZ.toDouble(), 24.0, 28.0, .9, 2.2)
            val boss = spawnZombie(bx, bz, true); bossRef = boss; mark("bossSpawn")
            while (simT < T("bossEnd")) {
                if (spawned < total && simT >= next) {
                    val south = spawned % 2 == 0
                    val (px, pz) = randomLand(TOWX.toDouble(), TOWZ.toDouble(), 18.0, 26.0, if (south) .7 else -2.4, if (south) 2.4 else -.7)
                    spawnZombie(px, pz, false); spawned++; next += 1.5 + rngS.next() * .9
                }
                var tg: Mob? = null
                if (boss.alive() && JM.hypot(boss.b.x - bot.b.x, boss.b.z - bot.b.z) < 42) tg = boss
                if (tg == null) tg = nearestMob(bot.b.x, bot.b.z, 42.0)
                cd -= DT
                if (tg != null) { botFace(tg.b.x, tg.b.y + (if (tg.boss) 2.5 else 1.0), tg.b.z); if (cd <= 0) { cd = .6; fireArrow(tg, 2.6) } } else bot.look = null
                if (boss.alive() && boss.hp <= 30) mark("boss50")
                if (simT > T("bossEnd") - 9 && boss.alive() && boss.hp > 14) boss.hp = max(14.0, boss.hp - DT * 6)
                yield(Unit)
            }
            for (m in mobs.toList()) if (m.alive() && !m.boss) killMob(m, true)
            if (boss.alive()) killMob(boss, true)
            mark("bossDead"); bot.aim = false; bot.look = null
        } while (false)
        // victory
        do {
            until(T("victory"))
            bot.held = B.DIAMOND; bot.spin = true; var next = simT; var jump = simT + 1
            val cols = arrayOf(doubleArrayOf(1.0, .4, .4), doubleArrayOf(.4, 1.0, .5), doubleArrayOf(.5, .7, 1.0), doubleArrayOf(1.0, .9, .4), doubleArrayOf(1.0, .5, 1.0))
            while (simT < T("end") + 5) {
                if (simT >= next && !FAST) {
                    val a = rngS.next() * 6.283; val r = 6 + rngS.next() * 16
                    val c = cols[floor(rngS.next() * 5).toInt()]
                    fx.sparkBurst(TOWX + JM.cos(a) * r, PAD_Y + 22 + rngS.next() * 14, TOWZ + JM.sin(a) * r, c, 70, 9.0, .34, 1.5); sfx("firework")
                }
                if (simT >= next) next = simT + .55 + rngS.next() * .5
                if (simT >= jump && bot.b.onGround) { bot.b.vy = 7.4; jump = simT + 1.3 }
                yield(Unit)
            }
        } while (false)
    }

    override fun planCam(t: Double): Plan {
        val b = bot.b
        if (t < T("wood") - 6) return orbitPlan(46.0, 27.0, 50.0, lerp(58.0, 28.0, t / 34), lerp(34.0, 13.0, t / 34), -.9, .07, 0.0, t, 2.0, 60.0)
        if (t < T("wood") + 36) return followPlan(5.4, 2.6, 0.0, 3.0, 66.0, "w1")
        if (t < T("wood") + 50) return fpsPlan(80.0, "w2")
        if (t < T("wood") + 90) return followPlan(4.6, 2.2, 2.0, 2.0, 68.0, "w3")
        if (t < T("craft") - 30) return followPlan(6.2, 3.2, -2.0, 3.0, 64.0, "w4")
        if (t < T("craft") - 12) return fpsPlan(78.0, "w5")
        if (t < T("house")) return orbitPlan(b.x, b.y, b.z, 4.6, 1.7, 0.0, .25, T("craft") - 12, t, 1.1, 58.0)
        if (t < T("house") + 60) return orbitPlan(HCX, 29.0, HCZ, 15.0, 7.0, -.6, .1, T("house"), t, -1.0, 62.0)
        if (t < T("house") + 130) return orbitPlan(HCX, 28.0, HCZ, 11.5, 12.0, 2.4, -.12, T("house") + 60, t, 0.0, 66.0)
        if (t < T("houseEnd") - 25) return orbitPlan(HCX, 29.0, HCZ, 17.0, 9.0, .3, .1, T("house") + 130, t, -1.0, 60.0)
        if (t < T("houseEnd") + 4) { val k = sstep(T("houseEnd") - 25, T("houseEnd") + 4, t); camP.set(lerp(33.0, 58.0, k), lerp(31.0, 36.0, k), lerp(66.0, 72.0, k)); camL.set(HCX, 29.0, HCZ); return Plan("fly:house", 58.0) }
        val ds = marks["decoStart"]
        if (ds != null && t >= ds && t < (marks["decoEnd"] ?: (T("houseEnd") + 40))) return orbitPlan(HCX, 27.0, HCZ, 3.6, 2.4, .4, .2, ds, t, .4, 70.0)
        if (t < T("mine") + 10) return followPlan(5.0, 2.6, 0.0, 3.0, 66.0, "m0")
        if (t < T("cave") - 6) return followPlan(3.2, 1.7, 0.0, 2.5, 70.0, "m1")
        if (t < T("cave") + 30) return followPlan(3.6, 1.9, 1.0, 3.0, 70.0, "c1")
        if (t < T("dia") - 16) return followPlan(4.0, 2.0, -1.2, 3.0, 68.0, "c2")
        if (t < T("dia") + 6) return fpsPlan(74.0, "dia")
        if (t < T("craftD") - 8) return orbitPlan(b.x, b.y, b.z, 3.2, 1.5, 2.2, .22, T("dia") + 6, t, 1.2, 62.0)
        if (t < T("back")) return followPlan(3.6, 1.8, 0.0, 2.5, 68.0, "cd")
        if (t < T("night")) return followPlan(5.0, 2.6, 0.0, 4.0, 68.0, "b1")
        if (t < T("w1")) return orbitPlan(HCX, 28.0, HCZ, 16.0, 6.0, .7, .06, T("night"), t, 1.0, 62.0)
        if (t < T("dawn") - 8) {
            val ph = (t - T("w1")) % 42
            if (ph < 28) {
                val m = nearestMob(b.x, b.z, 30.0); val fx0 = JM.sin(bot.yaw); val fz0 = JM.cos(bot.yaw)
                camP.set(b.x - fx0 * 6.5, b.y + 3.6, b.z - fz0 * 6.5)
                if (m != null) camL.set(lerp(b.x, m.b.x, .35), b.y + 1.2, lerp(b.z, m.b.z, .35)) else camL.set(b.x + fx0 * 3, b.y + 1.2, b.z + fz0 * 3)
                return Plan("battle", 68.0, clip = true)
            }
            return orbitPlan(b.x, b.y, b.z, 7.5, 3.0, t * .4, .35, 0.0, t, 1.0, 64.0)
        }
        if (t < T("tower")) return orbitPlan(HCX, 28.0, HCZ, 32.0, 12.0, 2.2, .05, T("dawn") - 8, t, 0.0, 58.0)
        if (t < T("towerEnd") - 10) return orbitPlan(b.x, b.y, b.z, 10.0, 5.0, .4, .15, T("tower"), t, 1.6, 64.0)
        if (t < T("boss")) { val kk = sstep(T("towerEnd") - 10, T("boss"), t); return orbitPlan(TOWX.toDouble(), PAD_Y + 14.0, TOWZ.toDouble(), lerp(9.0, 24.0, kk), lerp(8.0, 18.0, kk), .9, .14, T("towerEnd") - 10, t, 4.0, 62.0) }
        if (t < T("boss") + 20) return orbitPlan(TOWX.toDouble(), PAD_Y + 15.0, TOWZ.toDouble(), 26.0, 14.0, 2.6, -.06, T("boss"), t, 0.0, 60.0)
        if (t < T("bossEnd") - 8) {
            val bb = bossRef?.takeIf { it.alive() } ?: nearestMob(b.x, b.z, 50.0); var ux = 1.0; var uz = 0.0
            if (bb != null) { val vx = TOWX - bb.b.x; val vz = TOWZ - bb.b.z; val vl = JM.hypot(vx, vz).let { if (it == 0.0) 1.0 else it }; ux = vx / vl; uz = vz / vl }
            camP.set(TOWX + ux * 10, PAD_Y + 21.0, TOWZ + uz * 10)
            if (bb != null) camL.set(lerp(b.x, bb.b.x, .5), lerp(b.y + 1, bb.b.y + 2, .5), lerp(b.z, bb.b.z, .5)) else camL.set(b.x, b.y + 1, b.z)
            return Plan("shoulder", 56.0)
        }
        if (t < T("victory") + 2) {
            val br = bossRef
            return orbitPlan(br?.b?.x ?: TOWX.toDouble(), br?.b?.y ?: PAD_Y.toDouble(), br?.b?.z ?: TOWZ.toDouble(), 15.0, 5.0, -.4, .35, T("bossEnd") - 8, t, 2.5, 60.0)
        }
        val k2 = sstep(T("victory"), T("end"), t)
        return orbitPlan(TOWX.toDouble(), PAD_Y + 16.0, TOWZ.toDouble(), lerp(20.0, 42.0, k2), lerp(14.0, 34.0, k2), .4, .08, T("victory"), t, lerp(8.0, 2.0, k2), 64.0)
    }

    override fun hotbar(t: Double) = super.hotbar(t).let { h -> h.tiers[2] = if (t >= T("craftD")) 3 else 2; h }

    override fun bossBar(t: Double): Pair<String, Double>? { val br = bossRef ?: return null; return if (br.alive() && t >= T("boss") + 4) "ゾンビキング" to maxOf(0.0, br.hp / br.maxHp) else null }

    override fun moodAt(t: Double): String = when {
        t < T("house") -> "calm"; t < T("houseEnd") -> "build"; t < T("mine") + 8 -> "calm"
        t < T("dia") - 18 -> "cave"; t < T("back") -> "wonder"; t < T("night") -> "calm"
        t < T("w1") - 4 -> "night"; t < T("dawn") - 6 -> "battle"; t < T("tower") -> "calm"
        t < T("boss") -> "build"; t < T("bossEnd") + 1 -> "boss"; else -> "victory"
    }
}

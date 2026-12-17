package com.mintplay.mcultimate.engine

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import java.io.File

/** Runs a part's simulation on the JVM and writes a trace (set -Dpart=p2 -Dstep=5 -Dfrom=0 -Dto=1200). */
class TraceTest {
    @Test fun trace() {
        val part = System.getProperty("part") ?: return
        val step = (System.getProperty("step") ?: "5").toDouble()
        val from = (System.getProperty("from") ?: "0").toDouble()
        val a = File("src/main/assets/native")
        val pn = part.removePrefix("p").toInt()
        val world = File(a, "$part.muw").inputStream().use { World.load(it) }.also { it.part = pn }
        for (d in 1..4) File(a, "$part.d$d.muw").takeIf { it.exists() }?.inputStream()?.use { world.loadDim(d, it) }
        val gen = JSONObject(File(a, "$part.gen.json").readText())
        val endT = (System.getProperty("to") ?: JSONObject(File(a, "$part.meta.json").readText()).getDouble("end").toString()).toDouble()
        val f = Fx(Particles(10, false), Particles(10, true))
        val t: Sim = when (pn) { 2 -> Part2(world, gen, f); 3 -> Part3(world, gen, f); 4 -> Part4(world, gen, f); 5 -> Part5(world, gen, f); 6 -> Part6(world, gen, f); else -> Part1(world, gen, f) }
        val arr = JSONArray(); t.resetSim(); t.FAST = true; var next = from
        while (t.simT < endT) { t.simStep(1.0 / 60)
            if (t.simT >= next) { next += step; t.updateCamera(0.0, t.simT, true)
                arr.put(JSONObject().put("t", t.simT).put("bx", t.bot.b.x).put("by", t.bot.b.y).put("bz", t.bot.b.z).put("yaw", t.bot.yaw)
                    .put("mobs", t.mobs.size).put("cx", t.renderPos.x).put("cy", t.renderPos.y).put("cz", t.renderPos.z).put("fov", t.cam.fov)
                    .put("key", t.camKey).put("mined", t.stats["mined"]).put("placed", t.stats["placed"]).put("hp", t.bot.hp).put("hurt", t.hurtFlash).put("fb", t.fireballs.size).put("my", t.mobs.joinToString(",") { "%.4f/%.4f/%.4f".format(it.b.x, it.b.y, it.b.z) }).put("vx", t.bot.b.vx).put("kb", t.bot.kbT).put("dyaw", t.mobs.firstOrNull()?.yaw ?: 0.0).put("dst", (t.mobs.firstOrNull() as? Dragon)?.state ?: 0).put("dp", (t.mobs.firstOrNull() as? Dragon)?.pitch ?: 0.0).put("yb", (t.mobs.firstOrNull()?.yaw ?: 0.0).toRawBits().toString()).put("mx", t.mobs.firstOrNull()?.b?.x ?: 0.0).put("mz", t.mobs.firstOrNull()?.b?.z ?: 0.0).put("mby", t.mobs.firstOrNull()?.b?.y ?: 0.0)) } }
        File(System.getProperty("out") ?: "/tmp/trace_$part.json").writeText(arr.toString())
    }
}

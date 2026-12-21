package com.mintplay.mcultimate.engine

import org.json.JSONObject
import org.junit.Test
import java.io.File

/** Restoring a saved moment and playing on must give exactly the states of the uninterrupted run. */
class RewindTest {
    private fun key(t: Sim) = "%.9f/%.9f/%.9f/%d/%d/%s/%d/%d".format(t.bot.b.x, t.bot.b.y, t.bot.b.z, t.mobs.size, t.world.DIM, t.mobs.joinToString(",") { "%.7f:%.7f:%.4f".format(it.b.x, it.b.z, it.hp) }, t.stats["mined"], t.world.blocks.contentHashCode())
    @Test fun run() {
        val part = System.getProperty("part") ?: return; if (System.getProperty("every") == null) return
        val a = File("src/main/assets/native"); val pn = part.removePrefix("p").toInt()
        val world = File(a, "$part.muw").inputStream().use { World.load(it) }.also { it.part = pn }
        for (d in 1..4) File(a, "$part.d$d.muw").takeIf { it.exists() }?.inputStream()?.use { world.loadDim(d, it) }
        val gen = JSONObject(File(a, "$part.gen.json").readText()); val end = JSONObject(File(a, "$part.meta.json").readText()).getDouble("end")
        val t = Parts.make(pn, world, gen, Fx(Particles(10, false), Particles(10, true)))
        val rw = Rewind(System.getProperty("every")!!.toDouble()); val ref = HashMap<Int, String>(); t.steadyCam = true; t.resetSim(); t.FAST = true
        var step = 0; var copyNs = 0L; val t0 = System.nanoTime()
        while (t.simT < end) { t.simStep(1.0 / 60); step++; val n = System.nanoTime(); rw.offer(t); copyNs += System.nanoTime() - n; if (step % 600 == 0) ref[step] = key(t); check(rw.error == null) { "t=${t.simT} ${rw.error}" } }
        println("$part ran in ${(System.nanoTime() - t0) / 1000000} ms, ${rw.count} saves, ${copyNs / 1000000} ms saving")
        rw.skipped.forEach { println("skipped $it") }
        fun mb(): Long { System.gc(); return (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576 }; Thread.sleep(500); println("$part heap with saves ${mb()} MB")
        var checks = 0; var T = end - 5
        while (T > rw.every) {   // backwards, as a viewer would jump
            val n = System.nanoTime(); val s = rw.restore(T)!!; val ms = (System.nanoTime() - n) / 1000000; var k = Math.round(s.simT * 60).toInt(); val from = s.simT
            while (s.simT < minOf(from + 60, end)) { s.simStep(1.0 / 60); k++; ref[k]?.let { check(it == key(s)) { "$part differs at ${s.simT} after restore from $from\n$it\n${key(s)}" }; checks++ } }
            if (T > end - 6) println("restore $ms ms"); T -= rw.every
        }
        System.gc(); println("$part $checks checks equal, heap ${(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576} MB")
    }
}

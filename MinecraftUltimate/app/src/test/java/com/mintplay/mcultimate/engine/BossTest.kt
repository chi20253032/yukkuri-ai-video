package com.mintplay.mcultimate.engine

import org.json.JSONObject
import org.junit.Test
import java.io.File

/** Lists every boss entrance and defeat the player would react to. */
class BossTest {
    @Test fun run() {
        val part = System.getProperty("part") ?: return; if (System.getProperty("boss") == null) return
        val a = File("src/main/assets/native"); val pn = part.removePrefix("p").toInt()
        val world = File(a, "$part.muw").inputStream().use { World.load(it) }.also { it.part = pn }
        for (d in 1..4) File(a, "$part.d$d.muw").takeIf { it.exists() }?.inputStream()?.use { world.loadDim(d, it) }
        val t = Parts.make(pn, world, JSONObject(File(a, "$part.gen.json").readText()), Fx(Particles(10, false), Particles(10, true)))
        val end = JSONObject(File(a, "$part.meta.json").readText()).getDouble("end"); t.steadyCam = true; t.resetSim(); t.FAST = true; var was: String? = null; var frac = 0.0
        while (t.simT < end) { t.simStep(1.0 / 60); val b = t.bossBar(t.simT)
            if (b?.first != was) println("\n$part ${"%.2f".format(t.simT)} ${was ?: "-"} (${"%.3f".format(frac)}) -> ${b?.first ?: "-"}  mobs " + t.mobs.joinToString { "${it.javaClass.simpleName} hp=${it.hp}/${it.maxHp} dead=${it.dead}" }.take(160))
            was = b?.first; frac = b?.second ?: 0.0 }
    }
}

package com.mintplay.mcultimate

import android.app.Activity
import android.graphics.Bitmap
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import com.mintplay.mcultimate.engine.*
import com.mintplay.mcultimate.engine.Models
import com.mintplay.mcultimate.engine.Obj
import com.mintplay.mcultimate.engine.Env
import com.mintplay.mcultimate.engine.World
import com.mintplay.mcultimate.engine.WorldRenderer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

/**
 * Native (no WebView) world viewer. Normal launch shows the part's world with a slow orbit and the
 * day cycle. With extra "bake"=true it renders the fixed check views to PNG files and exits.
 */
class NativeViewerActivity : Activity() {
    private lateinit var view: GLSurfaceView
    private var seekT = 0.0
    private var traceMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val part = intent.getStringExtra("part") ?: "p1"
        val bake = intent.getBooleanExtra("bake", false)
        view = GLSurfaceView(this)
        view.setEGLContextClientVersion(3)
        view.setEGLConfigChooser(8, 8, 8, 8, 24, 0)
        seekT = intent.getFloatExtra("seek", 0f).toDouble(); traceMode = intent.getBooleanExtra("trace", false)
        view.setRenderer(R(part, bake))
        setContentView(view)
    }

    override fun onResume() { super.onResume(); view.onResume() }
    override fun onPause() { super.onPause(); view.onPause() }

    private inner class R(val part: String, val bake: Boolean) : GLSurfaceView.Renderer {
        lateinit var wr: WorldRenderer; lateinit var env: Env; val cam = CamState()
        var endT = 1200.0; var w = 1; var h = 1; val t0 = SystemClock.uptimeMillis()
        var done = false
        var sim: com.mintplay.mcultimate.engine.Sim? = null
        var fx: Fx? = null; var acc = 0.0; var last = 0L

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            val pn = part.removePrefix("p").toInt()
            env = Env(pn)
            val world = assets.open("native/$part.muw").use { World.load(it) }.also { it.part = pn }
            val meta = JSONObject(assets.open("native/$part.meta.json").bufferedReader().readText())
            val tk = meta.getJSONArray("tkeys")
            env.tkeys = Array(tk.length()) { i -> tk.getJSONArray(i).let { doubleArrayOf(it.getDouble(0), it.getDouble(1)) } }
            endT = meta.getDouble("end")
            wr = WorldRenderer(assets, world, env); wr.init()
            wr.pixelRatio = minOf(resources.displayMetrics.density.toDouble(), 1.75)
            if (!bake && pn == 1) {
                val gen = JSONObject(assets.open("native/$part.gen.json").bufferedReader().readText())
                val f = Fx(Particles(1500, false), Particles(1500, true)); fx = f
                if (traceMode) {
                    val t = Part1(world, gen, f); val arr = JSONArray(); t.resetSim(); t.FAST = true; var next = 0.0
                    while (t.simT < endT) { t.simStep(1.0 / 60)
                        if (t.simT >= next) { next += 5; t.updateCamera(0.0, t.simT, true)
                            arr.put(JSONObject().put("t", t.simT).put("bx", t.bot.b.x).put("by", t.bot.b.y).put("bz", t.bot.b.z).put("yaw", t.bot.yaw)
                                .put("mobs", t.mobs.size).put("cx", t.renderPos.x).put("cy", t.renderPos.y).put("cz", t.renderPos.z).put("fov", t.cam.fov)
                                .put("key", t.camKey).put("mined", t.stats["mined"]).put("placed", t.stats["placed"])) } }
                    val dir = File(getExternalFilesDir(null), "m1"); dir.mkdirs(); File(dir, "trace.json").writeText(arr.toString()); File(dir, "done").writeText("1")
                    runOnUiThread { finish() }; return
                }
                sim = com.mintplay.mcultimate.engine.Part1(world, gen, f).also { it.resetSim(); it.FAST = true; while (it.simT < seekT) it.simStep(1.0 / 60); it.FAST = false; wr.rebuildDirty(99999); it.updateCamera(0.0, it.simT, true) }
            }
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) { w = width; h = height }

        override fun onDrawFrame(gl: GL10?) {
            if (bake) { if (!done) { done = true; bakeViews(); runOnUiThread { finish() } }; return }
            val s = (SystemClock.uptimeMillis() - t0) / 1000.0
            val sm = sim
            if (sm != null) {
                val now = SystemClock.uptimeMillis(); val dt = if (last == 0L) 0.0 else minOf((now - last) / 1000.0, .25); last = now
                acc += dt; val STEP = 1.0 / 60
                while (acc >= STEP) { acc -= STEP; sm.simStep(STEP); sm.updateCamera(STEP, sm.simT, false) }
                if (sm.simT > endT + 5) { sm.resetSim(); sm.updateCamera(0.0, 0.0, true) }
                val ff = fx!!; ff.debris.update(dt); ff.sparks.update(dt)
                wr.rebuildDirty(3)
                val b = sm.bot.b; val sk = sm.world.skyAt(kotlin.math.floor(b.x).toInt(), kotlin.math.floor(b.y + 1).toInt(), kotlin.math.floor(b.z).toInt())
                val tr = lerp(14.0, 4.0, env.day * sk); val tr2 = if (sm.camFps) tr * 1.2 else tr
                val L = wr.lights
                L[0] = b.x.toFloat(); L[1] = (b.y + 1.6).toFloat(); L[2] = b.z.toFloat(); L[3] = tr2.toFloat()
                wr.ents.torchPos.set(b.x, b.y + 1.6, b.z); wr.ents.torchDist = maxOf(tr2, 1.0); wr.ents.torchI = if (tr2 > 6) 1.3 else .3
                env.apply(sm.simT, 0, sm.renderPos.y, 0.0, sk)
                val rp = sm.renderPos
                val ls = sm.lamps.sortedBy { (it.x - rp.x) * (it.x - rp.x) + (it.y - rp.y) * (it.y - rp.y) + (it.z - rp.z) * (it.z - rp.z) }
                for (j in 0 until 7) { val o = (j + 1) * 4
                    if (j < ls.size) { val q = ls[j]; L[o] = (q.x + .5f); L[o + 1] = (q.y + .5f); L[o + 2] = (q.z + .5f); L[o + 3] = q.r.toFloat() }
                    else { L[o] = 0f; L[o + 1] = 0f; L[o + 2] = 0f; L[o + 3] = 0f } }
                val c = CamState(sm.renderPos, sm.cam.look, sm.cam.fov)
                wr.render(c, sm.simT, s, w, h, sm.roots, listOf(ff.debris, ff.sparks))
                return
            }
            val t = (s * 8) % endT
            val a = s * .05
            cam.pos.set(64 + cos(a) * 70, 52.0, 64 + sin(a) * 70); cam.look.set(64.0, 22.0, 64.0); cam.fov = 70.0
            env.apply(t, 0)
            wr.render(cam, t, s, w, h)
        }

        /** Renders each check view at 960x540 with 4x MSAA and saves it as PNG. */
        fun bakeViews() {
            val out = File(getExternalFilesDir(null), "m1").apply { mkdirs() }
            val VW = 960; val VH = 540
            val ids = IntArray(2); glGenFramebuffers(2, ids, 0)
            val rb = IntArray(3); glGenRenderbuffers(3, rb, 0)
            glBindRenderbuffer(GL_RENDERBUFFER, rb[0]); glRenderbufferStorageMultisample(GL_RENDERBUFFER, 4, GL_RGBA8, VW, VH)
            glBindRenderbuffer(GL_RENDERBUFFER, rb[1]); glRenderbufferStorageMultisample(GL_RENDERBUFFER, 4, GL_DEPTH_COMPONENT24, VW, VH)
            glBindRenderbuffer(GL_RENDERBUFFER, rb[2]); glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, VW, VH)
            glBindFramebuffer(GL_FRAMEBUFFER, ids[0])
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, rb[0])
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, rb[1])
            glBindFramebuffer(GL_FRAMEBUFFER, ids[1])
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, rb[2])
            val px = ByteBuffer.allocateDirect(VW * VH * 4)
            fun shoot(name: String, t: Double, roots: List<Obj>) {
                glBindFramebuffer(GL_FRAMEBUFFER, ids[0])
                wr.pixelRatio = 1.0
                wr.render(cam, t, 0.0, VW, VH, roots)
                glBindFramebuffer(GL_READ_FRAMEBUFFER, ids[0]); glBindFramebuffer(GL_DRAW_FRAMEBUFFER, ids[1])
                glBlitFramebuffer(0, 0, VW, VH, 0, 0, VW, VH, GL_COLOR_BUFFER_BIT, GL_NEAREST)
                glBindFramebuffer(GL_READ_FRAMEBUFFER, ids[1])
                px.position(0); glReadPixels(0, 0, VW, VH, GL_RGBA, GL_UNSIGNED_BYTE, px)
                val flipped = ByteBuffer.allocate(VW * VH * 4); val row = ByteArray(VW * 4)
                for (y in VH - 1 downTo 0) { px.position(y * VW * 4); px.get(row); flipped.put(row) }
                flipped.position(0)
                val bm = Bitmap.createBitmap(VW, VH, Bitmap.Config.ARGB_8888); bm.copyPixelsFromBuffer(flipped)
                File(out, "$name.png").outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Log.i("MU-M1", "view $name")
            }
            fun setCam(v: JSONObject) {
                val p = v.getJSONArray("p"); val l = v.getJSONArray("l")
                cam.pos.set(p.getDouble(0), p.getDouble(1), p.getDouble(2))
                cam.look.set(l.getDouble(0), l.getDouble(1), l.getDouble(2)); cam.fov = v.getDouble("fov")
            }
            val views = JSONArray(assets.open("native/$part.m1views.json").bufferedReader().readText())
            wr.lights.fill(0f); wr.ents.torchI = 0.0
            for (i in 0 until views.length()) {
                val v = views.getJSONObject(i); setCam(v); val t = v.getDouble("t")
                env.apply(t, 0); shoot(v.getString("name"), t, emptyList())
            }
            // M2 entity scenes
            val sc = JSONObject(assets.open("native/$part.m2scene.json").bufferedReader().readText())
            val roots = ArrayList<Obj>(); val ents = sc.getJSONArray("ents")
            for (i in 0 until ents.length()) {
                val e = ents.getJSONObject(i); val kind = e.optString("kind", "")
                val ent = when (e.getString("t")) {
                    "bot" -> Models.bot()
                    "zombie" -> Models.zombie(kind, e.optBoolean("boss", false))
                    else -> Models.animal(kind)
                }
                val x = e.getDouble("x"); val y = e.getDouble("y"); val z = e.getDouble("z")
                ent.root.pos.set(x + .5, y, z + .5); ent.root.rot.y = e.getDouble("yaw")
                e.optJSONArray("held")?.let { Models.setHeld(ent, it.getString(0), it.getInt(1)) }
                if (e.getString("t") != "pig") { ent.phase = e.getDouble("phase"); Models.animHumanoid(ent, 0.0, true, 0.0, e.optString("mode", ""), e.optDouble("clock", 0.0)) }
                roots.add(ent.root); ent.shadow?.let { Models.placeShadow(it, wr.world, x + .5, y + .5, z + .5); roots.add(it) }
            }
            val vs = sc.getJSONArray("views")
            for (i in 0 until vs.length()) {
                val v = vs.getJSONObject(i); setCam(v); val t = v.getDouble("t")
                wr.lights.fill(0f); wr.ents.torchI = 0.0
                if (v.optBoolean("torch", false)) {
                    val p = cam.pos; wr.lights[0] = p.x.toFloat(); wr.lights[1] = p.y.toFloat(); wr.lights[2] = p.z.toFloat(); wr.lights[3] = 12f
                    wr.ents.torchPos.copy(p); wr.ents.torchDist = 12.0; wr.ents.torchI = 1.3
                }
                env.apply(t, 0); shoot(v.getString("name"), t, roots)
            }
            glBindFramebuffer(GL_FRAMEBUFFER, 0)
            File(out, "done").writeText("ok")
        }
    }
}

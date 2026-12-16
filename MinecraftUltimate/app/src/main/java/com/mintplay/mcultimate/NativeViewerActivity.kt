package com.mintplay.mcultimate

import android.app.Activity
import android.graphics.Bitmap
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import com.mintplay.mcultimate.engine.CamState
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val part = intent.getStringExtra("part") ?: "p1"
        val bake = intent.getBooleanExtra("bake", false)
        view = GLSurfaceView(this)
        view.setEGLContextClientVersion(3)
        view.setEGLConfigChooser(8, 8, 8, 8, 24, 0)
        view.setRenderer(R(part, bake))
        setContentView(view)
    }

    override fun onResume() { super.onResume(); view.onResume() }
    override fun onPause() { super.onPause(); view.onPause() }

    private inner class R(val part: String, val bake: Boolean) : GLSurfaceView.Renderer {
        lateinit var wr: WorldRenderer; lateinit var env: Env; val cam = CamState()
        var endT = 1200.0; var w = 1; var h = 1; val t0 = SystemClock.uptimeMillis()
        var done = false

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            val pn = part.removePrefix("p").toInt()
            env = Env(pn)
            val world = assets.open("native/$part.world.gz").use { World.load(it) }.also { it.part = pn }
            val meta = JSONObject(assets.open("native/$part.meta.json").bufferedReader().readText())
            val tk = meta.getJSONArray("tkeys")
            env.tkeys = Array(tk.length()) { i -> tk.getJSONArray(i).let { doubleArrayOf(it.getDouble(0), it.getDouble(1)) } }
            endT = meta.getDouble("end")
            wr = WorldRenderer(assets, world, env); wr.init()
            wr.pixelRatio = minOf(resources.displayMetrics.density.toDouble(), 1.75)
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) { w = width; h = height }

        override fun onDrawFrame(gl: GL10?) {
            if (bake) { if (!done) { done = true; bakeViews(); runOnUiThread { finish() } }; return }
            val s = (SystemClock.uptimeMillis() - t0) / 1000.0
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
            val views = JSONArray(assets.open("native/$part.m1views.json").bufferedReader().readText())
            val px = ByteBuffer.allocateDirect(VW * VH * 4)
            for (i in 0 until views.length()) {
                val v = views.getJSONObject(i)
                val p = v.getJSONArray("p"); val l = v.getJSONArray("l")
                cam.pos.set(p.getDouble(0), p.getDouble(1), p.getDouble(2))
                cam.look.set(l.getDouble(0), l.getDouble(1), l.getDouble(2)); cam.fov = v.getDouble("fov")
                val t = v.getDouble("t")
                env.apply(t, 0)
                glBindFramebuffer(GL_FRAMEBUFFER, ids[0])
                wr.pixelRatio = 1.0
                wr.render(cam, t, 0.0, VW, VH)
                glBindFramebuffer(GL_READ_FRAMEBUFFER, ids[0]); glBindFramebuffer(GL_DRAW_FRAMEBUFFER, ids[1])
                glBlitFramebuffer(0, 0, VW, VH, 0, 0, VW, VH, GL_COLOR_BUFFER_BIT, GL_NEAREST)
                glBindFramebuffer(GL_READ_FRAMEBUFFER, ids[1])
                px.position(0); glReadPixels(0, 0, VW, VH, GL_RGBA, GL_UNSIGNED_BYTE, px)
                val flipped = ByteBuffer.allocate(VW * VH * 4); val row = ByteArray(VW * 4)
                for (y in VH - 1 downTo 0) { px.position(y * VW * 4); px.get(row); flipped.put(row) }
                flipped.position(0)
                val bm = Bitmap.createBitmap(VW, VH, Bitmap.Config.ARGB_8888); bm.copyPixelsFromBuffer(flipped)
                File(out, v.getString("name") + ".png").outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Log.i("MU-M1", "view " + v.getString("name"))
            }
            glBindFramebuffer(GL_FRAMEBUFFER, 0)
            File(out, "done").writeText("ok")
        }
    }
}

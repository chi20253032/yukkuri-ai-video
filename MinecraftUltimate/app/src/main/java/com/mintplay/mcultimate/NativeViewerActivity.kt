package com.mintplay.mcultimate

import android.app.Activity
import android.graphics.Bitmap
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.View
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
class NativeViewerActivity : Activity(), PlayerHost {
    private lateinit var view: GLSurfaceView
    private var seekT = 0.0
    private var traceMode = false
    private var snapMode = false
    private var audio: NativeAudio? = null
    private var hud: HudView? = null; private var info: InfoView? = null; private var ctl: PlayerControls? = null; private val pset by lazy { PlayerSettings(this) }; private var narr: Narrator? = null; private var ui: EpisodeUi? = null
    val hs = HudState()
    @Volatile var playing = true
    val freeCam = FreeCam(); private val records by lazy { Records(this) }
    @Volatile private var photoReq = false
    /** Playback rate for the long-run check (extra "rate"). */
    private var rate = 1.0
    private var shots: List<Double> = emptyList()
    @Volatile var seekReq = -1.0
    private var partId = "p1"
    private val prefs by lazy { getSharedPreferences("native_resume", MODE_PRIVATE) }

    override fun seekTo(t: Double) { val u = ui ?: return; hs.seekP = 0f; hs.seeking = true; seekReq = t.coerceIn(0.0, u.end - 1); narr?.stop() }
    override fun togglePlay() = setPlay(!playing)
    override fun setPlay(on: Boolean) { playing = on; hs.playing = on; if (!on) narr?.stop() }
    override fun setFreeCam(on: Boolean) { if (on) { freeCam.enter(); records.flag("freecam"); achieve() } else freeCam.on = false; hs.freeCam = on }
    override fun orbit(dx: Double, dy: Double) = freeCam.rotate(dx, dy)
    override fun zoomCam(k: Double) = freeCam.zoom(k)
    override fun panCam(dx: Double, dy: Double) = freeCam.pan(dx, dy)
    override fun setPhoto(on: Boolean) { if (on) { setPlay(false); if (!freeCam.on) freeCam.enter() } else freeCam.on = hs.freeCam; hs.photo = on }
    override fun shoot() { photoReq = true }
    private fun achieve() { for (a in records.check()) runOnUiThread { ctl?.showToast("実績解除  " + a.name, 3200) } }
    override fun exitPlayer() = finish()
    private val partNum get() = partId.removePrefix("p").toIntOrNull() ?: 1
    override val nextLabel get() = if (partNum < Parts.LAST) "次のパートへ" else "ライブラリへ"
    override fun openNext() {
        prefs.edit().putFloat(partId, 0f).apply()
        if (partNum < Parts.LAST) startActivity(android.content.Intent(this, NativeViewerActivity::class.java).putExtra("part", "p${partNum + 1}"))
        finish()
    }
    /** Render resolution follows the quality setting; the surface is scaled up by the compositor. */
    private fun applyQuality() {
        if (!::view.isInitialized) return
        val k = if (hs.autoLow && pset.autoQ && pset.quality == 1) .7f else PlayerSettings.SCALE[pset.quality.coerceIn(0, 2)]
        val w = view.width; val h = view.height
        if (w > 0 && h > 0) { if (k >= .99f) view.holder.setSizeFromLayout() else view.holder.setFixedSize((w * k).toInt(), (h * k).toInt()) }
    }
    override fun settingsChanged() {
        audio?.musicOn = pset.music; audio?.sfxOn = pset.sfx; narr?.enabled = pset.voice; narr?.rate = pset.speed
        if (!pset.voice) narr?.stop()
        if (!pset.autoQ) hs.autoLow = false
        applyQuality(); hs.showFps = pset.showFps; hs.bossFx = pset.bossFx; hud?.capSize = pset.capSize; hud?.capBg = pset.capBg; info?.capSize = pset.capSize; info?.capBg = pset.capBg
        hud?.capOn = pset.caps; hud?.objsOn = pset.objs; info?.capOn = pset.caps; info?.objsOn = pset.objs
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val c = ctl ?: return super.dispatchKeyEvent(event)
        if (event.keyCode == android.view.KeyEvent.KEYCODE_HOME || event.keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN) return super.dispatchKeyEvent(event)
        if (event.action == android.view.KeyEvent.ACTION_DOWN) return c.key(event.keyCode) || super.dispatchKeyEvent(event)
        if (event.action == android.view.KeyEvent.ACTION_UP && event.keyCode == android.view.KeyEvent.KEYCODE_BACK) return true
        return super.dispatchKeyEvent(event)
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { val c = ctl; if (c == null) super.onBackPressed() else c.key(android.view.KeyEvent.KEYCODE_BACK) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val part = intent.getStringExtra("part") ?: "p1"
        val bake = intent.getBooleanExtra("bake", false)
        view = GLSurfaceView(this)
        view.setEGLContextClientVersion(3)
        view.setEGLConfigChooser(8, 8, 8, 8, 24, 0)
        seekT = intent.getFloatExtra("seek", 0f).toDouble(); traceMode = intent.getBooleanExtra("trace", false); snapMode = intent.getBooleanExtra("snap", false); rate = intent.getFloatExtra("rate", 1f).toDouble()
        // measuring only (never saved): fixed quality and a chosen set of effects
        if (intent.hasExtra("q")) { pset.quality = intent.getIntExtra("q", 1); pset.autoQ = false; intent.getStringExtra("fx")?.let { pset.fxReflect = 'r' in it; pset.fxRays = 's' in it; pset.fxAo = 'a' in it } }
        shots = intent.getStringExtra("shots")?.split(',')?.mapNotNull { it.toDoubleOrNull() }?.sorted() ?: emptyList()
        partId = part
        view.preserveEGLContextOnPause = true
        view.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or2, ob -> if (r - l != or2 - ol || b - t != ob - ot) view.post { applyQuality() } }
        view.setRenderer(R(part, bake))
        val uiFile = "native/$part.ui.json"
        if (!bake && !traceMode && shots.isEmpty() && assets.list("native")!!.contains("$part.ui.json")) {
            val u = EpisodeUi(JSONObject(assets.open(uiFile).bufferedReader().readText())); ui = u
            var resumeAt = -1.0
            if (!intent.hasExtra("seek")) { val r = prefs.getFloat(part, 0f).toDouble(); if (r > 5 && r < u.end - 15) { seekT = r; resumeAt = r } }
            hs.seeking = true; hs.t = seekT; if (intent.getBooleanExtra("scene", false)) { records.flag("scene") }
            narr = Narrator(this); audio = NativeAudio(this, part + "_")
            val hv = HudView(this, u, hs); hud = hv
            val ep = Catalog.all.firstOrNull { it.id == part }
            val pc = PlayerControls(this, u, hs, pset, if (ep != null) "${ep.chip}  ${ep.title}" else part, this); ctl = pc
            if (resumeAt > 0) { setPlay(false); pc.prompt = PlayerControls.Prompt.RESUME; pc.resumeT = resumeAt }
            val iv = InfoView(this, u, hs, if (ep != null) "${ep.chip}  ${ep.title}" else part); info = iv
            val root = PlayerLayout(this, listOf(view, hv), iv, pc, hv)
            settingsChanged()
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
            if (android.os.Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
            setContentView(root)
        } else setContentView(view)
    }

    override fun onResume() { super.onResume(); view.onResume() }
    override fun onPause() { super.onPause(); view.onPause(); narr?.stop(); audio?.stopMusic(); if (ui != null) prefs.edit().putFloat(partId, (if (hs.seeking && seekReq >= 0) seekReq else hs.t).toFloat()).putString("last", partId).apply() }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); android.util.Log.i("MU", "trim $level") }
    override fun onDestroy() { super.onDestroy(); narr?.shutdown(); audio?.release() }

    /** Gives an effect a source (the nearest mob for mob sounds, else the player) and turns it into volume and pan. */
    private fun placeSfx(sm: com.mintplay.mcultimate.engine.Sim, n: String, a: Any?) {
        val au = audio ?: return
        val mobSound = n in setOf("groan", "hiss", "roar", "ghast", "fireball", "bosshit", "zdie", "bossdie", "arrow")
        val b = sm.bot.b; var sx = b.x; var sy = b.y + 1; var sz = b.z
        if (mobSound) sm.mobs.minByOrNull { (it.b.x - b.x) * (it.b.x - b.x) + (it.b.z - b.z) * (it.b.z - b.z) }?.let { sx = it.b.x; sy = it.b.y + 1; sz = it.b.z }
        val c = if (freeCam.on) freeCam.pos else sm.renderPos; val lk = if (freeCam.on) freeCam.look else sm.cam.look
        val dx = sx - c.x; val dy = sy - c.y; val dz = sz - c.z; val d = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
        var fx = lk.x - c.x; var fz = lk.z - c.z; val fl = kotlin.math.sqrt(fx * fx + fz * fz).coerceAtLeast(1e-6); fx /= fl; fz /= fl
        // right vector of the camera on the ground plane
        val rx = -fz; val rz = fx
        val pan = if (d < 1.5) 0.0 else ((dx * rx + dz * rz) / d) * .85
        val vol = (1.35 - d / 28).coerceIn(.22, 1.0)
        au.sfx(n, a, vol.toFloat(), pan.toFloat())
    }

    private fun makeSim(pn: Int, world: World, gen: JSONObject, f: Fx): Sim = Parts.make(pn, world, gen, f)

    private inner class R(val part: String, val bake: Boolean) : GLSurfaceView.Renderer {
        lateinit var wr: WorldRenderer; lateinit var env: Env; val cam = CamState()
        var endT = 1200.0; var w = 1; var h = 1; val t0 = SystemClock.uptimeMillis()
        var done = false; var frameN = 0
        var rw: Rewind? = null; var introDue = false; var settle = 0; var sliceEnd = 0L; var settleLog = ""; var target = -1.0; var seekFrom = 0.0; var seekT0 = 0L; var drawn = 0; var sinceSeek = 0.0
        var watchAcc = 0.0; var bossWas = ""; var slow = 0.0; val introduced = HashSet<String>(); var shotI = 0; var soakT = 0L
        var fpsFrames = 0; var fpsT0 = 0L; var slowSecs = 0
        var wx: Weather? = null; var lastStrike = -1.0; var doneSaved = false
        var sim: com.mintplay.mcultimate.engine.Sim? = null
        var lastFrameEnd = 0L; var fx: Fx? = null; var acc = 0.0; var last = 0L; var moodKey = ""

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            if (sim != null) return
            val pn = part.removePrefix("p").toInt()
            env = Env(pn)
            val world = assets.open("native/$part.muw").use { World.load(it) }.also { it.part = pn }
            val meta = JSONObject(assets.open("native/$part.meta.json").bufferedReader().readText())
            val tk = meta.getJSONArray("tkeys")
            env.tkeys = Array(tk.length()) { i -> tk.getJSONArray(i).let { doubleArrayOf(it.getDouble(0), it.getDouble(1)) } }
            endT = meta.getDouble("end")
            wr = WorldRenderer(assets, world, env); wr.init()
            wx = Weather(pn).also { it.init() }; wr.weather = wx
            wr.pixelRatio = minOf(resources.displayMetrics.density.toDouble(), 1.75)
            if (!bake && pn <= Parts.LAST) {
                // the other dimensions unpack side by side
                val names = assets.list("native")!!.toSet()
                (1..4).filter { "$part.d$it.muw" in names }.map { d -> Thread { assets.open("native/$part.d$d.muw").use { world.loadDim(d, it) } }.apply { start() } }.forEach { it.join() }
                val gen = JSONObject(assets.open("native/$part.gen.json").bufferedReader().readText())
                val f = Fx(Particles(1500, false), Particles(1500, true)); fx = f
                if (traceMode) {
                    val t = makeSim(pn, world, gen, f); val arr = JSONArray(); t.resetSim(); t.FAST = true; var next = 0.0
                    while (t.simT < endT) { t.simStep(1.0 / 60)
                        if (t.simT >= next) { next += 5; t.updateCamera(0.0, t.simT, true)
                            arr.put(JSONObject().put("t", t.simT).put("bx", t.bot.b.x).put("by", t.bot.b.y).put("bz", t.bot.b.z).put("yaw", t.bot.yaw)
                                .put("mobs", t.mobs.size).put("cx", t.renderPos.x).put("cy", t.renderPos.y).put("cz", t.renderPos.z).put("fov", t.cam.fov)
                                .put("key", t.camKey).put("mined", t.stats["mined"]).put("placed", t.stats["placed"])) } }
                    val dir = File(getExternalFilesDir(null), "m1"); dir.mkdirs(); File(dir, "trace.json").writeText(arr.toString()); File(dir, "done").writeText("1")
                    runOnUiThread { finish() }; return
                }
                rw = Rewind(maxOf(20.0, endT / 60))
                sim = makeSim(pn, world, gen, f).also { attach(it); it.resetSim() }
                if (seekReq < 0) seekReq = if (shots.isNotEmpty()) shots[0] else seekT
            }
        }

        /** Connects a (new or restored) simulation to sound and sky. */
        fun attach(sm: Sim) { sm.sfxHook = { n, a -> if (playing) placeSfx(sm, n, a) }; env.hook = { tt -> sm.envHook(tt) } }

        /** Works on a pending seek for a slice of time; true while it is still running. */
        fun seekSlice(): Boolean {
            val sr = seekReq
            if (sr >= 0) {
                seekReq = -1.0; target = sr; hs.t = sr; hs.seeking = true; seekT0 = SystemClock.uptimeMillis(); fx!!.debris.clear(); fx!!.sparks.clear()
                if (moodKey.isNotEmpty()) { moodKey = ""; runOnUiThread { audio?.stopMusic() } }
                val cur = sim!!; val best = rw!!.best(sr)
                // go on from here when that is nearest, else from the closest saved moment, else from the start
                if (sr < cur.simT || best > cur.simT + 1) { val s = if (best >= 0) rw!!.restore(sr) else null; if (s != null) { sim = s; attach(s) } else if (sr < cur.simT) cur.resetSim() }
                seekFrom = sim!!.simT
            }
            if (target < 0) return false
            val now = SystemClock.uptimeMillis(); val sm = sim!!
            // where showing a frame itself takes long, do more work per frame
            val until = now + (if (sliceEnd == 0L) 200L else ((now - sliceEnd) * 2).coerceIn(200, 1500)); sm.FAST = true
            while (sm.simT < target) { sm.simStep(1.0 / 60); rw!!.offer(sm); if (SystemClock.uptimeMillis() > until) break }
            sliceEnd = SystemClock.uptimeMillis(); sm.FAST = false; hs.seekP = if (target > seekFrom) ((sm.simT - seekFrom) / (target - seekFrom)).toFloat().coerceIn(0f, 1f) else 1f
            if (sm.simT < target) return true
            sliceEnd = 0L
            settleLog = "seek done $part $target from $seekFrom in ${SystemClock.uptimeMillis() - seekT0} ms saves=${rw!!.count} err=${rw!!.error}"; settle = 2
            introDue = false; introduced.clear(); target = -1.0; wr.rebuildDirty(99999); sm.updateCamera(0.0, sm.simT, true); acc = 0.0; last = 0L; sinceSeek = 0.0; bossWas = ""; slow = 0.0
            if (freeCam.on) freeCam.enter()
            ui?.let { narr?.resync(it, sm.simT) }
            return false
        }

        /** Renders the current view into its own target and returns it (photo mode, preview pictures). */
        fun capture(c: CamState, t: Double, s: Double, cw: Int, ch: Int, parts: List<Particles>): Bitmap {
            val tx = IntArray(1); val fb = IntArray(1); glGenTextures(1, tx, 0); glBindTexture(GL_TEXTURE_2D, tx[0])
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, cw, ch, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR); glGenFramebuffers(1, fb, 0); glBindFramebuffer(GL_FRAMEBUFFER, fb[0])
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, tx[0], 0)
            wr.hq = true; wr.shadowSize = 2048; wr.bloom = true
            // photos always get every effect; the measuring option keeps its chosen set
            val pick = intent.hasExtra("q"); wr.fxReflect = !pick || pset.fxReflect; wr.fxRays = !pick || pset.fxRays; wr.fxAo = !pick || pset.fxAo
            wr.outFbo = fb[0]; wr.render(c, t, s, cw, ch, sim!!.roots, parts); wr.outFbo = 0
            glBindFramebuffer(GL_FRAMEBUFFER, fb[0]); val px = ByteBuffer.allocateDirect(cw * ch * 4); glPixelStorei(GL_PACK_ALIGNMENT, 1); glReadPixels(0, 0, cw, ch, GL_RGBA, GL_UNSIGNED_BYTE, px)
            glBindFramebuffer(GL_FRAMEBUFFER, 0); glDeleteFramebuffers(1, fb, 0); glDeleteTextures(1, tx, 0)
            val bmp = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888); px.rewind(); bmp.copyPixelsFromBuffer(px)
            return Bitmap.createBitmap(bmp, 0, 0, cw, ch, android.graphics.Matrix().apply { preScale(1f, -1f) }, false)
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) { w = width; h = height }

        override fun onDrawFrame(gl: GL10?) {
            if (bake) { if (!done) { done = true; bakeViews(); runOnUiThread { finish() } }; return }
            val s = (SystemClock.uptimeMillis() - t0) / 1000.0
            if (sim != null && seekSlice()) { glBindFramebuffer(GL_FRAMEBUFFER, 0); glClearColor(.03f, .04f, .05f, 1f); glClear(GL_COLOR_BUFFER_BIT); return }
            val sm = sim
            if (frameN++ % 300 == 0) android.util.Log.i("MU", "frame $frameN sim=${sm != null} t=${sm?.simT}")
            if (sm != null) {
                val STEP = 1.0 / 60
                val now = SystemClock.uptimeMillis(); var dt = if (last == 0L) 0.0 else minOf((now - last) / 1000.0, .1); last = now
                if (!playing || settle > 0) dt = 0.0
                val realDt = dt; sinceSeek += realDt
                if (slow > 0) { slow -= realDt; dt *= if (slow > .5) .28 else 1 - .72 * (slow / .5).coerceIn(0.0, 1.0) }   // the final blow, in slow motion
                dt *= pset.speed * rate
                if (playing) { watchAcc += realDt; if (watchAcc >= 10) { records.addWatch(watchAcc.toInt()); watchAcc = 0.0; achieve() } }
                if (rate != 1.0 && playing && settle == 0) dt = rate   // long-run check: a fixed stretch of the story per frame
                acc = if (rate != 1.0) dt else minOf(acc + dt, .5)
                while (acc >= STEP) { acc -= STEP; sm.simStep(STEP) }
                if (playing) rw!!.offer(sm)
                hs.ended = sm.simT >= endT - .05
                if (hs.ended && !doneSaved) { doneSaved = true; prefs.edit().putBoolean("done_" + part, true).apply(); achieve() }
                if (sm.simT >= endT) { sm.simT = endT; if (playing) runOnUiThread { if (playing) togglePlay() } }
                sm.updateCamera(dt, sm.simT, false)
                val ff = fx!!; ff.debris.update(dt); ff.sparks.update(dt)
                // HUD snapshot
                hs.t = sm.simT; hs.hp = sm.bot.hp; hs.tier = sm.bot.tier; hs.fps = sm.camFps; hs.hurt = sm.hurtFlash
                val hb = sm.hotbar(sm.simT); hs.heldSlot = hb.sel; hs.counts = hb.counts; hs.labels = hb.labels; hs.tiers = hb.tiers
                hs.mined = sm.stats["mined"] ?: 0; hs.placed = sm.stats["placed"] ?: 0; hs.kills = sm.stats["kills"] ?: 0; hs.diamonds = sm.stats["diamonds"] ?: 0
                hs.bx = kotlin.math.floor(sm.bot.b.x).toInt(); hs.by = kotlin.math.floor(sm.bot.b.y).toInt(); hs.bz = kotlin.math.floor(sm.bot.b.z).toInt()
                sm.overlay(sm.simT).let { o -> hs.dark = o?.dark ?: 0.0; hs.curse = o?.curse ?: 0.0; hs.whiteF = o?.flash ?: 0.0; hs.warp = o?.warp ?: 0.0; hs.alert = o?.alert ?: -1.0 }
                if (freeCam.on) { freeCam.update(sm, realDt.coerceAtLeast(if (playing) 0.0 else 1.0 / 60)); sm.bot.ent.head.visible = true; if (sm.hideBodyFps) sm.bot.ent.root.visible = true }
                val eye = if (freeCam.on) freeCam.pos else sm.renderPos; val eyeL = if (freeCam.on) freeCam.look else sm.cam.look
                val bb = sm.bossBar(sm.simT)
                // boss entrances get a name card; a defeat seen live gets slow motion and goes into the records
                if (bb != null && bb.first != bossWas) { if (sinceSeek > 1 && playing && introduced.add(bb.first)) { introDue = true; android.util.Log.i("MU", "boss in ${bb.first} t=${sm.simT}") }; hs.introName = bb.first; bossWas = bb.first }
                else if (bb == null && bossWas.isNotEmpty()) { if (playing && sm.mobs.any { !it.alive() && it.dead < 1 && it.maxHp >= 12 }) { android.util.Log.i("MU", "boss down $bossWas t=${sm.simT}"); if (pset.bossFx && sm.mobs.none { it.alive() && it.maxHp == 12.0 }) slow = 1.9; records.addBoss(bossWas); achieve() }; bossWas = "" }
                // a chapter title at the same moment goes first
                if (introDue && bb != null && ui?.cards?.none { sm.simT >= it.t && sm.simT - it.t < 5.2 } != false && ui?.banners?.none { sm.simT >= it.t && sm.simT - it.t < 3.4 } != false) { introDue = false; hs.introAt = SystemClock.uptimeMillis() }
                hs.bossFrac = bb?.second ?: -1.0; hs.bossName = bb?.first ?: ""
                ui?.let { u -> narr?.update(u, sm.simT, playing && !hs.seeking) }
                val mk = if (playing && !hs.seeking) sm.moodAt(sm.simT) else ""
                if (mk != moodKey) { moodKey = mk; val tt = sm.simT; runOnUiThread { if (mk.isEmpty()) audio?.stopMusic() else audio?.bgm(mk, tt, true) } }
                // effective quality: "standard" steps down by itself when the device cannot keep ~24 fps
                val q = if (hs.autoLow && pset.autoQ && pset.quality == 1) 2 else pset.quality.coerceIn(0, 2)
                fx?.density = if (q == 2) .5 else 1.0
                wr.hq = q <= 1; wr.shadowSize = intArrayOf(2048, 1024, 0)[q]; wr.bloom = q <= 1 || hs.photo
                wr.fxReflect = pset.fxReflect && q <= 1; wr.fxRays = pset.fxRays && q <= 1; wr.fxAo = pset.fxAo && q <= 1; wr.filter = if (hs.photo) hs.filter else 0
                val hide = hs.photo && hs.hideHero; if (hide) sm.bot.ent.root.visible = false else if (hs.photo) sm.bot.ent.root.visible = true
                if (hs.photo) sm.bot.ent.shadow?.visible = !hide
                fpsFrames++; val fnow = SystemClock.uptimeMillis()
                if (fpsT0 == 0L) fpsT0 = fnow
                if (fnow - fpsT0 >= 1000) { hs.fpsNow = fpsFrames * 1000.0 / (fnow - fpsT0); fpsFrames = 0; fpsT0 = fnow
                    if (playing && !hs.seeking && sinceSeek > 4) { slowSecs = if (hs.fpsNow < 22 && !hs.photo) slowSecs + 1 else 0
                        if (slowSecs >= 4 && !hs.autoLow && pset.autoQ && pset.quality == 1) { hs.autoLow = true; runOnUiThread { applyQuality() } } } }
                wr.rebuildDirty(3)
                val b = sm.bot.b; val sk = sm.world.skyAt(kotlin.math.floor(b.x).toInt(), kotlin.math.floor(b.y + 1).toInt(), kotlin.math.floor(b.z).toInt())
                val tr = lerp(14.0, 4.0, env.day * sk); val tr2 = if (sm.camFps) tr * 1.2 else tr
                val L = wr.lights
                L[0] = b.x.toFloat(); L[1] = (b.y + 1.6).toFloat(); L[2] = b.z.toFloat(); L[3] = tr2.toFloat()
                wr.ents.torchPos.set(b.x, b.y + 1.6, b.z); wr.ents.torchDist = maxOf(tr2, 1.0); wr.ents.torchI = if (tr2 > 6) 1.3 else .3
                env.apply(sm.simT, sm.world.DIM, eye.y, 0.0, sk)
                audio?.let { au -> val cx = kotlin.math.floor(eye.x).toInt(); val cy = kotlin.math.floor(eye.y).toInt(); val cz = kotlin.math.floor(eye.z).toInt()
                    au.underwater = runCatching { sm.world.id(cx, cy, cz) == com.mintplay.mcultimate.engine.B.WATER }.getOrDefault(false)
                    au.cave = sm.world.DIM == 0 && sm.world.skyAt(cx, cy, cz) < .15 }
                wx?.let { w -> w.update(sm.simT, if (sm.world.DIM == 0) sk else 0.0); w.tint(env); hs.flash = w.flash
                    if (w.strikeAt >= 0 && w.strikeAt != lastStrike) { lastStrike = w.strikeAt
                        if (playing && !hs.seeking) runOnUiThread { view.postDelayed({ if (playing) audio?.sfx("boom", null) }, 450) } } }
                val rp = eye
                val ls = sm.lamps.sortedBy { (it.x - rp.x) * (it.x - rp.x) + (it.y - rp.y) * (it.y - rp.y) + (it.z - rp.z) * (it.z - rp.z) }
                for (j in 0 until 7) { val o = (j + 1) * 4
                    if (j < ls.size) { val q = ls[j]; L[o] = (q.x + .5f); L[o + 1] = (q.y + .5f); L[o + 2] = (q.z + .5f); L[o + 3] = q.r.toFloat() }
                    else { L[o] = 0f; L[o + 1] = 0f; L[o + 2] = 0f; L[o + 3] = 0f } }
                val zoom = if (slow > 0 && !freeCam.on) 1 - .16 * sstep(0.0, .6, slow) else 1.0
                val c = CamState(eye, eyeL, if (freeCam.on) 62.0 else sm.cam.fov * zoom)
                val fS = SystemClock.uptimeMillis()
                wr.render(c, sm.simT, s, w, h, sm.roots, listOf(ff.debris, ff.sparks))
                // the progress screen stays until a finished picture is really there
                if (settle > 0 && --settle == 0) { glFinish(); android.util.Log.i("MU", "$settleLog shown=${SystemClock.uptimeMillis() - seekT0}"); last = 0L; if (seekReq < 0) hs.seeking = false }
                if (frameN <= 6) { glFinish(); android.util.Log.i("MU", "frame $frameN render ${SystemClock.uptimeMillis() - fS} ms ${w}x$h") }
                if (snapMode && ++drawn == 4) snapFrame()
                if (photoReq) { photoReq = false
                    val k = 2560.0 / maxOf(w, h); val bmp = runCatching { capture(c, sm.simT, s, (w * k).toInt(), (h * k).toInt(), listOf(ff.debris, ff.sparks)) }.getOrNull()
                    Thread { val msg = try { PhotoSaver.save(this@NativeViewerActivity, bmp!!).also { records.addPhoto(); android.util.Log.i("MU", "photo saved ${bmp!!.width}x${bmp.height}") } } catch (e: Throwable) { android.util.Log.e("MU", "photo", e); "写真を保存できませんでした" }
                        runOnUiThread { ctl?.showToast(msg, 2600); view.postDelayed({ achieve() }, 2600) } }.start() }
                if (shots.isNotEmpty() && ++drawn >= 12) { drawn = 0   // preview pictures: let effects settle for a few frames, save, go on
                    val dir = File(getExternalFilesDir(null), "shots").apply { mkdirs() }; val bmp = capture(c, sm.simT, s, 1280, 720, listOf(ff.debris, ff.sparks))
                    File(dir, "${part}_${shots[shotI].toInt()}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }; android.util.Log.i("MU", "shot $part ${shots[shotI]}")
                    if (++shotI < shots.size) seekReq = shots[shotI] else { File(dir, "$part.done").writeText("1"); shots = emptyList(); runOnUiThread { finish() } } }
                if (rate != 1.0 && now - soakT > 30000) { soakT = now; android.util.Log.i("MU", "SOAK t=${sm.simT.toInt()} pss=${android.os.Debug.getPss() / 1024}MB java=${(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576}MB fps=${"%.1f".format(hs.fpsNow)} saves=${rw!!.count} err=${rw!!.error} roots=${sm.roots.size}") }
                // battery saver: hold the frame rate near 30 fps
                if (pset.quality == 2) { val el = SystemClock.uptimeMillis() - lastFrameEnd; if (el in 0..31) Thread.sleep(32 - el) }
                lastFrameEnd = SystemClock.uptimeMillis()
                return
            }
            val t = (s * 8) % endT
            val a = s * .05
            cam.pos.set(64 + cos(a) * 70, 52.0, 64 + sin(a) * 70); cam.look.set(64.0, 22.0, 64.0); cam.fov = 70.0
            env.apply(t, 0)
            wr.render(cam, t, s, w, h)
        }

        /** Saves the frame just drawn to the default framebuffer as m1/live.png (emulator check). */
        fun snapFrame() {
            val px = ByteBuffer.allocateDirect(w * h * 4); glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, px)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); px.rewind(); bmp.copyPixelsFromBuffer(px)
            val m = android.graphics.Matrix().apply { preScale(1f, -1f) }; val fl = Bitmap.createBitmap(bmp, 0, 0, w, h, m, false)
            val dir = File(getExternalFilesDir(null), "m1"); dir.mkdirs()
            File(dir, "live.png").outputStream().use { fl.compress(Bitmap.CompressFormat.PNG, 90, it) }; File(dir, "done").writeText("1")
            android.util.Log.i("MU", "snap saved")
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

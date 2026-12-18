package com.mintplay.mcultimate.engine

import android.opengl.GLES30.*
import java.nio.ByteBuffer
import kotlin.math.exp
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/** Builds a texture from a top-down RGBA canvas (rows flipped like three.js flipY). */
fun canvasTexture(w: Int, h: Int, px: ByteArray, nearest: Boolean): Int {
    val b = ByteBuffer.allocateDirect(w * h * 4)
    for (y in h - 1 downTo 0) b.put(px, y * w * 4, w * 4)
    b.position(0)
    val t = IntArray(1); glGenTextures(1, t, 0); glBindTexture(GL_TEXTURE_2D, t[0])
    glPixelStorei(GL_UNPACK_ALIGNMENT, 1)
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, b)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, if (nearest) GL_NEAREST else GL_LINEAR)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, if (nearest) GL_NEAREST else GL_LINEAR_MIPMAP_LINEAR)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
    if (!nearest) glGenerateMipmap(GL_TEXTURE_2D)
    return t[0]
}

class HumanoidOpts(val skin: Int, val eye: Int, val mouth: Int, val hair: Int, val shirt: Int, val pants: Int,
                   val sleeve: Int? = null, val angry: Boolean = false, val scale: Double = 1.0, val skinCss: Int = skin)

/** Entity model as built by makeHumanoid / Pig etc. */
class Ent {
    val mats = ArrayList<Mat>(); val root = Obj()
    lateinit var legL: Obj; lateinit var legR: Obj; lateinit var body: Obj; lateinit var armL: Obj; lateinit var armR: Obj
    lateinit var head: Obj; lateinit var hand: Obj
    var hair: List<Obj> = emptyList(); var legs: List<Obj> = emptyList(); var phase = 0.0; var amp = 0.0; var vyaw = Double.NaN
    var shadow: Obj? = null; var heldKey: String? = null
    val wings = ArrayList<Pair<Obj, Int>>()
}

object Models {
    /** faceTexture(skin,eye,mouth,angry): 16x16 nearest. */
    fun faceTexture(skin: Int, eye: Int, mouth: Int, angry: Boolean): Int {
        val px = ByteArray(16 * 16 * 4)
        fun rect(x: Int, y: Int, w: Int, h: Int, c: Int) { for (j in y until y + h) for (i in x until x + w) { val o = (j * 16 + i) * 4; px[o] = (c shr 16).toByte(); px[o + 1] = (c shr 8).toByte(); px[o + 2] = c.toByte(); px[o + 3] = -1 } }
        rect(0, 0, 16, 16, skin); rect(3, 6, 3, 3, eye); rect(10, 6, 3, 3, eye)
        if (angry) { rect(3, 5, 3, 1, skin); rect(10, 5, 3, 1, skin) }
        rect(5, 11, 6, 2, mouth)
        return canvasTexture(16, 16, px, true)
    }

    fun humanoid(o: HumanoidOpts): Ent {
        val e = Ent()
        fun M(hex: Int) = Mat(true, hexColor(hex)).also { e.mats.add(it) }
        fun limb(w: Double, h: Double, d: Double, col: Int, px: Double, py: Double): Obj {
            val m = Obj(); m.geo = BoxGeo(w, h, d, 0.0, -h / 2, 0.0); m.mats = listOf(M(col)); m.pos.set(px, py, 0.0); e.root.add(m); return m
        }
        e.legL = limb(.25, .75, .25, o.pants, -.125, .75); e.legR = limb(.25, .75, .25, o.pants, .125, .75)
        e.body = Obj().apply { geo = BoxGeo(.5, .75, .25); mats = listOf(M(o.shirt)); pos.set(0.0, 1.125, 0.0) }; e.root.add(e.body)
        e.armL = limb(.25, .75, .25, o.sleeve ?: o.shirt, -.375, 1.5); e.armR = limb(.25, .75, .25, o.sleeve ?: o.shirt, .375, 1.5)
        val skinM = M(o.skin)
        val fm = Mat(true).apply { map = faceTexture(o.skinCss, o.eye, o.mouth, o.angry) }; e.mats.add(fm)
        e.head = Obj().apply { geo = BoxGeo(.5, .5, .5, 0.0, .25, 0.0); mats = listOf(skinM, skinM, skinM, skinM, fm, skinM); pos.set(0.0, 1.5, 0.0) }; e.root.add(e.head)
        val hm = M(o.hair)
        val top = box(.56, .14, .56, hm, 0.0, .5, 0.0); val back = box(.56, .4, .12, hm, 0.0, .3, -.22)
        val s1 = box(.1, .3, .5, hm, .25, .3, 0.0); val s2 = box(.1, .3, .5, hm, -.25, .3, 0.0)
        e.hair = listOf(top, back, s1, s2); e.hair.forEach { e.head.add(it) }
        e.hand = Obj(); e.hand.pos.set(0.0, -.72, .06); e.armR.add(e.hand)
        e.root.scale.set(o.scale, o.scale, o.scale)
        return e
    }

    /** animHumanoid(ent,dt,moving,spd,mode) */
    fun animHumanoid(e: Ent, dt: Double, moving: Boolean, spd: Double, mode: String?, simClock: Double) {
        if (moving) e.phase += dt * (2.6 + spd * 1.1)
        // smooth start/stop of the walk cycle and ease limbs toward their pose
        val k = 1 - exp(-dt * 12)
        e.amp += ((if (moving) min(.9, .35 + spd * .12) else 0.0) - e.amp) * k
        val sw = sin(e.phase) * e.amp
        e.legL.rot.x = sw; e.legR.rot.x = -sw
        val ka = 1 - exp(-dt * 16)
        fun ease(o: Obj, t: Double) { o.rot.x += (t - o.rot.x) * ka }
        if (mode == "zombie") {
            ease(e.armL, -1.45 + sin(e.phase * .7) * .08); ease(e.armR, -1.45 - sin(e.phase * .7) * .08)
        } else {
            val tr = when (mode) {
                "work" -> -1.05 + sin(simClock * 15) * .75
                "aim" -> -1.45
                "swing" -> -1.6 + sin(simClock * 18) * .6
                else -> sw * .9 - .2 * (1 - e.amp / .9)
            }
            if (mode == "work" || mode == "swing") e.armR.rot.x = tr else ease(e.armR, tr)
            ease(e.armL, if (mode == "aim") -1.4 else -sw * .9)
        }
    }

    /** Visual-only turn: the drawn body follows the target heading quickly instead of snapping. */
    fun turn(e: Ent, yaw: Double, dt: Double): Double {
        if (e.vyaw.isNaN() || dt <= 0) { e.vyaw = yaw; return yaw }
        var d = (yaw - e.vyaw) % (2 * PI); if (d > PI) d -= 2 * PI; if (d < -PI) d += 2 * PI
        e.vyaw = if (abs(d) > 2.6) yaw else e.vyaw + d * (1 - exp(-dt * 14))
        return e.vyaw
    }

    fun tint(e: Ent, r: Double) { for (m in e.mats) m.emissive.set(r, r * .1, r * .1) }

    val TIERC = intArrayOf(0x9a7040, 0x8a8a90, 0xe8e8f0, 0x4ee8ec)
    val PCOL: Array<DoubleArray?> = arrayOf(null, doubleArrayOf(.35, .62, .23), doubleArrayOf(.45, .31, .2), doubleArrayOf(.5, .5, .52), doubleArrayOf(.85, .8, .55), doubleArrayOf(.2, .4, .8), doubleArrayOf(.4, .3, .18), doubleArrayOf(.2, .5, .2), doubleArrayOf(.72, .56, .33), doubleArrayOf(.45, .45, .47), doubleArrayOf(.2, .2, .22), doubleArrayOf(.75, .55, .45), doubleArrayOf(.35, .9, .95), doubleArrayOf(.8, .9, .95), doubleArrayOf(1.0, .9, .5), doubleArrayOf(.7, .5, .3), doubleArrayOf(.45, .45, .47), doubleArrayOf(.6, .45, .3), doubleArrayOf(.8, .2, .2), doubleArrayOf(.92, .92, .92), doubleArrayOf(.55, .35, .15))

    private fun bm(w: Double, h: Double, d: Double, col: Vec3, x: Double, y: Double, z: Double, basic: Boolean = false) = box(w, h, d, Mat(!basic, col), x, y, z)
    private fun bm(w: Double, h: Double, d: Double, col: Int, x: Double, y: Double, z: Double, basic: Boolean = false) = bm(w, h, d, hexColor(col), x, y, z, basic)

    private val KC = mapOf("bucket" to 0xb8bcc4, "water" to 0x3a78ff, "flint" to 0x58585e, "rod" to 0xf0b020, "pearl" to 0x1e8a78, "eye" to 0x4be08a,
        "gold" to 0xf0d040, "rocket" to 0xd04040, "star" to 0xffffd8, "shell" to 0xb070c0, "skull" to 0x25252b, "chorus" to 0xb080c8, "emerald" to 0x30d070,
        "diamond" to 0x60f0f0, "totem" to 0xf0c040, "horn" to 0xd8c8a0, "tnt" to 0xd04030, "potion" to 0x60a0ff)

    /** makeItem(kind,tier); kind is a String or a block id (Int). */
    fun item(kind: Any, tier: Int): Obj {
        val g = Obj(); val hc = 0x6a4a24; val tc = TIERC[tier]
        when (kind) {
            "axe" -> { g.add(bm(.07, .55, .07, hc, 0.0, .25, 0.0)); g.add(bm(.07, .22, .26, tc, 0.0, .5, .1)) }
            "pickaxe" -> { g.add(bm(.07, .6, .07, hc, 0.0, .28, 0.0)); g.add(bm(.07, .1, .5, tc, 0.0, .58, 0.0)); g.add(bm(.07, .16, .08, tc, 0.0, .52, .27)); g.add(bm(.07, .16, .08, tc, 0.0, .52, -.27)) }
            "sword" -> { g.add(bm(.07, .16, .07, hc, 0.0, .05, 0.0)); g.add(bm(.07, .06, .3, 0x555560, 0.0, .15, 0.0)); g.add(bm(.05, .62, .14, tc, 0.0, .5, 0.0)) }
            "bow" -> { for (i in 0 until 7) { val a = (i / 6.0 - .5) * 2.2; g.add(bm(.06, .14, .06, hc, 0.0, .3 + sin(a) * .3, cos(a) * .1 - .1)) }; g.add(bm(.015, .62, .015, 0xdddddd, 0.0, .3, -.15)) }
            "torch" -> { g.add(bm(.08, .4, .08, hc, 0.0, .18, 0.0)); g.add(bm(.12, .12, .12, 0xffc34a, 0.0, .42, 0.0, true)) }
            is String -> g.add(bm(.26, .26, .26, KC[kind] ?: 0xaaaaaa, 0.0, .14, 0.0, kind == "eye" || kind == "rod"))
            else -> { val c = PCOL.getOrNull(kind as Int) ?: doubleArrayOf(.7, .7, .7); g.add(bm(.28, .28, .28, Vec3(c[0], c[1], c[2]), 0.0, .14, 0.0)) }
        }
        return g
    }
    private val ITEMS = HashMap<String, Obj>()
    fun itemFor(kind: Any, tier: Int): Obj = ITEMS.getOrPut("$kind:$tier") { item(kind, tier).also { it.rot.set(PI * .5, 0.0, 0.0) } }
    fun setHeld(e: Ent, kind: Any?, tier: Int) {
        val k = "$kind:$tier"; if (e.heldKey == k) return; e.heldKey = k
        while (e.hand.children.isNotEmpty()) e.hand.remove(e.hand.children[0])
        if (kind == null || kind == "" || kind == 0) return
        val it = itemFor(kind, tier); it.parent?.remove(it); e.hand.add(it)
    }

    var shadowTex = 0
    fun shadow(sz: Double): Obj = Obj().apply {
        geo = ShadowGeo; mats = listOf(Mat(false).apply { map = shadowTex; transparent = true; depthWrite = false; fog = false })
        scale.set(sz, 1.0, sz); renderOrder = 1
    }
    fun placeShadow(sh: Obj, w: World, x: Double, y: Double, z: Double) {
        var gy = y
        for (k in 0 until 8) { if (w.isSolid(floor(x).toInt(), floor(gy).toInt(), floor(z).toInt())) { gy = floor(gy) + 1; break }; gy -= 1; if (gy < 1) break }
        sh.pos.set(x, maxOf(gy, 0.0) + .03, z)
    }

    /** Pig(x,z,kind) model: pig, cow or sheep. */
    fun animal(kind: String): Ent {
        val e = Ent()
        fun M(hex: Int) = Mat(true, hexColor(hex)).also { e.mats.add(it) }
        fun bx(w: Double, h: Double, d: Double, col: Int, px: Double, py: Double, pz: Double, par: Obj = e.root) = box(w, h, d, M(col), px, py, pz).also { par.add(it) }
        val cow = kind == "cow"; val sheep = kind == "sheep"
        val c1 = if (cow) 0x4a3328 else if (sheep) 0xeeeeea else 0xf0a0a8
        val hc = if (cow) 0x3a2a22 else if (sheep) 0x3a3a3a else 0xf0a0a8
        val sc = if (cow) 0xd8c8b0 else if (sheep) 0x4a4a4a else 0xd87882
        val lc = if (cow) 0x3a2a22 else if (sheep) 0xd8d0c0 else 0xe08890
        bx(.6, .52, .95, c1, 0.0, .58, 0.0); if (cow) bx(.62, .2, .4, 0xeeeeea, 0.0, .66, .1)
        val hd = bx(.46, .42, .4, hc, 0.0, .7, .62)
        bx(.26, .18, .1, sc, 0.0, -.06, .24, hd); bx(.07, .07, .02, 0x222222, -.13, .08, .21, hd); bx(.07, .07, .02, 0x222222, .13, .08, .21, hd)
        e.legs = listOf(bx(.16, .34, .16, lc, -.2, .17, .3), bx(.16, .34, .16, lc, .2, .17, .3), bx(.16, .34, .16, lc, -.2, .17, -.3), bx(.16, .34, .16, lc, .2, .17, -.3))
        if (cow) e.root.scale.set(1.3, 1.3, 1.3)
        e.shadow = shadow(1.2)
        return e
    }

    /** The player (mkBot) with folded elytra wings. */
    fun bot(): Ent {
        val e = humanoid(HumanoidOpts(skin = 0xf0c49c, eye = 0x2a2f55, mouth = 0xb0645a, hair = 0x58e0b0, shirt = 0xff9a3c, sleeve = 0xff9a3c, pants = 0x3a4468))
        e.shadow = shadow(1.1); e.root.rotOrder = "YXZ"
        val wm = Mat(true, hexColor(0x8a8a9a)).apply { emissive.copy(hexColor(0x1c1c26)); doubleSide = true }; e.mats.add(wm)
        for (sd in intArrayOf(-1, 1)) {
            val pv = Obj(); pv.pos.set(sd * .2, 1.5, -.17)
            pv.add(box(.9, .62, .03, wm, sd * .45, -.22, 0.0)); pv.add(box(.5, .4, .03, wm, sd * .7, -.46, .01))
            pv.visible = false; e.root.add(pv); e.wings.add(pv to sd)
        }
        return e
    }

    fun zombieOpts(kind: String, boss: Boolean): HumanoidOpts = when {
        kind == "villager" -> HumanoidOpts(0xc79a78, 0x2a5a30, 0x8a5a4a, 0x5a4030, 0x7a5a3a, 0x6a4a30, sleeve = 0x7a5a3a)
        kind == "ender" -> HumanoidOpts(0x17131f, 0xf050ff, 0x17131f, 0x17131f, 0x17131f, 0x17131f, sleeve = 0x17131f, scale = 1.45)
        kind == "pig" -> HumanoidOpts(0xd9958a, 0x201010, 0x7a3a3a, 0xe6c25a, 0x8a5a3a, 0x6a4a30)
        kind == "piglin" -> HumanoidOpts(0xe3a193, 0x2a1410, 0x8a4040, 0xf2c94a, 0xe0b030, 0x7a5a2a, sleeve = 0xe0b030)
        boss -> HumanoidOpts(0x8a4a9a, 0xff3030, 0x2a0a2a, 0xffc83a, 0x4a1a5a, 0x2a2a3a, angry = true, scale = 2.4, skinCss = 0x7a3a8a)
        else -> HumanoidOpts(0x6aa050, 0x101818, 0x2a3a22, 0x3d5a30, 0x2f6f8f, 0x363a88, skinCss = 0x5b8c4a)
    }

    /** Zombie(...) model part. */
    fun zombie(kind: String, boss: Boolean): Ent {
        val e = humanoid(zombieOpts(kind, boss))
        if (boss) e.head.add(bm(.62, .14, .62, 0xffd25a, 0.0, .62, 0.0, true))
        e.shadow = shadow(if (boss) 3.0 else if (kind == "ender") 1.5 else 1.1)
        if (kind == "ender") { e.armL.scale.y = 1.3; e.armR.scale.y = 1.3 }
        return e
    }
}

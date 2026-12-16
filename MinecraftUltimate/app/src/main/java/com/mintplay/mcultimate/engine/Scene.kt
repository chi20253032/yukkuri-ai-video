package com.mintplay.mcultimate.engine

import android.opengl.GLES30.*
import android.opengl.Matrix
import kotlin.math.cos
import kotlin.math.sin

/** Minimal three.js (r128) style object graph used for entities, items, shadows and drops. */
open class Obj {
    companion object { private var nextId = 0 }
    val id = nextId++
    val pos = Vec3(); val rot = Vec3(); var rotOrder = "XYZ"; val scale = Vec3(1.0, 1.0, 1.0)
    var visible = true; var renderOrder = 0
    val children = ArrayList<Obj>(); var parent: Obj? = null
    var geo: Geo? = null; var mats: List<Mat> = emptyList()
    val world = FloatArray(16)
    /** Explicit rotation (set by lookAt); overrides the Euler angles when non-null. */
    var rotMat: FloatArray? = null

    /** three.js Object3D.lookAt for non-cameras: +Z axis points at the target. */
    fun lookAt(tx: Double, ty: Double, tz: Double) {
        var zx = tx - pos.x; var zy = ty - pos.y; var zz = tz - pos.z
        var l = kotlin.math.sqrt(zx * zx + zy * zy + zz * zz); if (l == 0.0) { zz = 1.0; l = 1.0 }
        zx /= l; zy /= l; zz /= l
        var xx = zz; var xy = 0.0; var xz = -zx
        var xl = kotlin.math.sqrt(xx * xx + xz * xz)
        if (xl == 0.0) { zz += .0001; xx = zz; xz = -zx; xl = kotlin.math.sqrt(xx * xx + xz * xz) }
        xx /= xl; xz /= xl
        val yx = zy * xz - zz * xy; val yy = zz * xx - zx * xz; val yz = zx * xy - zy * xx
        rotMat = floatArrayOf(xx.toFloat(), xy.toFloat(), xz.toFloat(), 0f, yx.toFloat(), yy.toFloat(), yz.toFloat(), 0f, zx.toFloat(), zy.toFloat(), zz.toFloat(), 0f, 0f, 0f, 0f, 1f)
    }

    fun add(o: Obj): Obj { o.parent?.children?.remove(o); o.parent = this; children.add(o); return o }
    fun remove(o: Obj) { if (children.remove(o)) o.parent = null }

    fun localMatrix(out: FloatArray) {
        val rx = rotM(rot.x, 1.0, 0.0, 0.0); val ry = rotM(rot.y, 0.0, 1.0, 0.0); val rz = rotM(rot.z, 0.0, 0.0, 1.0)
        val r = FloatArray(16); val t = FloatArray(16)
        // three.js: order "XYZ" means R = Rx*Ry*Rz
        val seq = rotOrder.map { when (it) { 'X' -> rx; 'Y' -> ry; else -> rz } }
        val rm = rotMat
        if (rm != null) System.arraycopy(rm, 0, r, 0, 16) else { Matrix.multiplyMM(t, 0, seq[0], 0, seq[1], 0); Matrix.multiplyMM(r, 0, t, 0, seq[2], 0) }
        Matrix.setIdentityM(out, 0); Matrix.translateM(out, 0, pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat())
        Matrix.multiplyMM(t, 0, out, 0, r, 0)
        Matrix.scaleM(t, 0, scale.x.toFloat(), scale.y.toFloat(), scale.z.toFloat())
        System.arraycopy(t, 0, out, 0, 16)
    }
    private fun rotM(a: Double, x: Double, y: Double, z: Double): FloatArray {
        val m = FloatArray(16); Matrix.setIdentityM(m, 0)
        val c = cos(a).toFloat(); val s = sin(a).toFloat()
        when {
            x > 0 -> { m[5] = c; m[6] = s; m[9] = -s; m[10] = c }
            y > 0 -> { m[0] = c; m[2] = -s; m[8] = s; m[10] = c }
            else -> { m[0] = c; m[1] = s; m[4] = -s; m[5] = c }
        }
        return m
    }
    fun updateWorld(parentM: FloatArray?) {
        val l = FloatArray(16); localMatrix(l)
        if (parentM == null) System.arraycopy(l, 0, world, 0, 16) else Matrix.multiplyMM(world, 0, parentM, 0, l, 0)
        for (c in children) c.updateWorld(world)
    }
}

/** Material: Lambert (lit) or Basic (unlit). Colours are raw linear values as in r128. */
class Mat(var lambert: Boolean, val color: Vec3 = Vec3(1.0, 1.0, 1.0)) {
    val emissive = Vec3(); var map = 0; var opacity = 1.0; var transparent = false
    var depthWrite = true; var fog = true; var doubleSide = false; var additive = false
}

fun hexColor(h: Int) = Vec3(((h shr 16) and 255) / 255.0, ((h shr 8) and 255) / 255.0, (h and 255) / 255.0)

/** three.js BoxGeometry with normals, uvs and the 6 per-face groups; optional translate. */
interface Geo { fun gl(): GlMesh }

/** PlaneGeometry(1,1) rotated -90deg about X (ground shadow quad), normal +Y. */
object ShadowGeo : Geo {
    private var mesh: GlMesh? = null
    override fun gl(): GlMesh = mesh ?: GlMesh(floatArrayOf(
        -.5f, 0f, -.5f, 0f, 1f, 0f, 0f, 1f,  .5f, 0f, -.5f, 0f, 1f, 0f, 1f, 1f,
        -.5f, 0f, .5f, 0f, 1f, 0f, 0f, 0f,  .5f, 0f, .5f, 0f, 1f, 0f, 1f, 0f), 4, 8, intArrayOf(3, 3, 2),
        intArrayOf(0, 2, 1, 2, 3, 1), 6).also { mesh = it }
}

class BoxGeo(val w: Double, val h: Double, val d: Double, val tx: Double = 0.0, val ty: Double = 0.0, val tz: Double = 0.0) : Geo {
    private var mesh: GlMesh? = null
    override fun gl(): GlMesh {
        mesh?.let { return it }
        val v = ArrayList<Float>(); val ind = ArrayList<Int>()
        fun plane(u: Int, vAx: Int, wAx: Int, udir: Int, vdir: Int, width: Double, height: Double, depth: Double) {
            val n0 = v.size / 8
            for (iy in 0..1) for (ix in 0..1) {
                val p = DoubleArray(3); val n = DoubleArray(3)
                p[u] = (ix * width - width / 2) * udir; p[vAx] = (iy * height - height / 2) * vdir; p[wAx] = depth / 2
                n[wAx] = if (depth > 0) 1.0 else -1.0
                v.add((p[0] + tx).toFloat()); v.add((p[1] + ty).toFloat()); v.add((p[2] + tz).toFloat())
                v.add(n[0].toFloat()); v.add(n[1].toFloat()); v.add(n[2].toFloat())
                v.add(ix.toFloat()); v.add((1 - iy).toFloat())
            }
            ind.addAll(listOf(n0, n0 + 2, n0 + 1, n0 + 2, n0 + 3, n0 + 1))
        }
        plane(2, 1, 0, -1, -1, d, h, w); plane(2, 1, 0, 1, -1, d, h, -w)
        plane(0, 2, 1, 1, 1, w, d, h); plane(0, 2, 1, 1, -1, w, d, -h)
        plane(0, 1, 2, 1, -1, w, h, d); plane(0, 1, 2, -1, -1, w, h, -d)
        return GlMesh(v.toFloatArray(), v.size / 8, 8, intArrayOf(3, 3, 2), ind.toIntArray(), ind.size).also { mesh = it }
    }
}

fun box(w: Double, h: Double, d: Double, m: Mat, x: Double = 0.0, y: Double = 0.0, z: Double = 0.0) =
    Obj().apply { geo = BoxGeo(w, h, d); mats = listOf(m); pos.set(x, y, z) }

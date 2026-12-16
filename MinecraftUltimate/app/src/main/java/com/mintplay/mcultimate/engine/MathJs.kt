package com.mintplay.mcultimate.engine

import kotlin.math.floor
import kotlin.math.sqrt

/** Helpers with the exact semantics of the episode engine's JavaScript. */
fun clamp(x: Double, a: Double, b: Double) = if (x < a) a else if (x > b) b else x
fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t
fun sstep(a: Double, b: Double, x0: Double): Double { val x = clamp((x0 - a) / (b - a), 0.0, 1.0); return x * x * (3 - 2 * x) }
/** JavaScript Math.round: halves round toward +infinity. */
fun jsRound(x: Double) = floor(x + 0.5)

class Vec3(@JvmField var x: Double = 0.0, @JvmField var y: Double = 0.0, @JvmField var z: Double = 0.0) {
    fun set(a: Double, b: Double, c: Double): Vec3 { x = a; y = b; z = c; return this }
    fun copy(v: Vec3): Vec3 { x = v.x; y = v.y; z = v.z; return this }
    fun length() = sqrt(x * x + y * y + z * z)
    fun normalize(): Vec3 { val l = length(); if (l > 0) { x /= l; y /= l; z /= l }; return this }
    fun addScaled(v: Vec3, s: Double): Vec3 { x += v.x * s; y += v.y * s; z += v.z * s; return this }
    fun lerp(v: Vec3, t: Double): Vec3 { x += (v.x - x) * t; y += (v.y - y) * t; z += (v.z - z) * t; return this }
    fun clone() = Vec3(x, y, z)
}

/** The episode's mulberry32 generator (JS mulberry(seed)). */
class Mulberry(seed: Int) {
    private var a = seed
    fun next(): Double {
        a += 0x6D2B79F5
        var t = a
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        return ((t xor (t ushr 14)).toLong() and 0xffffffffL) / 4294967296.0
    }
}

/** JavaScript Math functions with V8's exact results (fdlibm-based sin/cos/atan2/exp, V8's hypot). */
object JM {
    fun sin(x: Double) = StrictMath.sin(x)
    fun cos(x: Double) = StrictMath.cos(x)
    fun atan2(y: Double, x: Double) = StrictMath.atan2(y, x)
    fun exp(x: Double) = StrictMath.exp(x)
    fun pow(a: Double, b: Double) = StrictMath.pow(a, b)
    fun hypot(vararg v: Double): Double {
        var max = 0.0
        for (x in v) { val a = kotlin.math.abs(x); if (a.isInfinite()) return Double.POSITIVE_INFINITY; if (a > max) max = a }
        if (max == 0.0) return 0.0
        var sum = 0.0; var comp = 0.0
        for (x in v) { val n = kotlin.math.abs(x) / max; val s = n * n - comp; val p = sum + s; comp = (p - sum) - s; sum = p }
        return kotlin.math.sqrt(sum) * max
    }
    fun floorI(x: Double) = kotlin.math.floor(x).toInt()
    /** angDiff(a,b) */
    fun angDiff(a: Double, b: Double): Double { var d = (b - a) % (Math.PI * 2); if (d > Math.PI) d -= Math.PI * 2; if (d < -Math.PI) d += Math.PI * 2; return d }
}

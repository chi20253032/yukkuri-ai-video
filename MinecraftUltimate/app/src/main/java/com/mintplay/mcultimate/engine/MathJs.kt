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

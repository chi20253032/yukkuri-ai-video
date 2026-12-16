package com.mintplay.mcultimate.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Uniforms and scene settings computed each frame from the episode clock (port of applyEnv). */
class Env {
    val skyTop = Vec3(.3, .55, .95); val skyBot = Vec3(.6, .8, .98); val sunDir = Vec3(0.0, 1.0, 0.0); var glow = 0.0
    val fogC = Vec3(.6, .8, 1.0); var fogNear = 40.0; var fogFar = 120.0
    val amb = Vec3(1.0, 1.0, 1.0); var uMin = .035
    val clear = Vec3()
    var showSky = true; var sunVisible = true; var sunOpacity = 1.0; var cloudsVisible = true
    val cloudColor = Vec3(1.0, 1.0, 1.0)
    /** Entity (Lambert) lighting: ambient colour, sun colour and intensity. */
    val ambL = Vec3(1.0, 1.0, 1.0); val sunL = Vec3(1.0, 1.0, 1.0); var sunI = .6
    var day = 1.0; var elev = 1.0; var phase = 0.0

    private val C_NT = Vec3(.01, .02, .07); private val C_NB = Vec3(.035, .05, .12)
    private val C_DT = Vec3(.28, .52, .95); private val C_DB = Vec3(.62, .8, .98); private val C_DUSK = Vec3(1.0, .5, .28)

    /** [time, phase] key frames of the day cycle (the part's TKEYS). */
    var tkeys: Array<DoubleArray> = arrayOf(doubleArrayOf(0.0, .06))

    fun phaseAt(t: Double): Double {
        for (i in 0 until tkeys.size - 1) {
            if (t <= tkeys[i + 1][0]) return lerp(tkeys[i][1], tkeys[i + 1][1], clamp((t - tkeys[i][0]) / (tkeys[i + 1][0] - tkeys[i][0]), 0.0, 1.0))
        }
        return tkeys.last()[1]
    }

    /**
     * @param dim world dimension, @param underwater camera below the ocean surface (part 5),
     * @param uwDepth 0..1 depth factor when underwater, @param skyExp sky exposure at the camera.
     */
    fun apply(t: Double, dim: Int, underwater: Boolean = false, uwDepth: Double = 0.0, skyExp: Double = 1.0) {
        val p = phaseAt(t); val ang = p * PI * 2; var e = sin(ang)
        var d = sstep(-.12, .28, e); var dusk = clamp(1 - abs(e) / .3, 0.0, 1.0) * (if (e > -.25) 1 else 0)
        val deep = dim == 2; val forest = dim == 3
        if (dim == 1) { d = 1.0; dusk = 0.0; e = .9 }
        if (forest) { d = .42; dusk = .1; e = .5 }
        day = if (deep) 0.0 else d; elev = e; phase = p
        sunDir.set(cos(ang), max(e, .05), .35).normalize()
        skyTop.copy(C_NT).lerp(C_DT, d)
        val c2 = Vec3().copy(C_NB).lerp(C_DB, d).lerp(C_DUSK, dusk * .85)
        skyBot.copy(c2); glow = dusk * .9
        fogC.copy(c2); fogNear = lerp(30.0, 46.0, d); fogFar = lerp(95.0, 125.0, d)
        uMin = .035
        var ar = lerp(.14, 1.0, d); var ag = lerp(.18, .98, d); var ab = lerp(.32, .94, d)
        ar = lerp(ar, 1.0, dusk * .35 * d); ag = lerp(ag, .66, dusk * .35 * d); ab = lerp(ab, .45, dusk * .35 * d)
        var sky = true
        if (underwater) {
            val dp = uwDepth
            c2.set(lerp(.06, .02, dp), lerp(.36, .14, dp), lerp(.62, .3, dp))
            fogC.copy(c2); fogNear = 1.0; fogFar = lerp(54.0, 34.0, dp)
            ar = lerp(.5, .3, dp); ag = lerp(.82, .55, dp); ab = lerp(1.0, .8, dp); sky = false
        }
        if (deep) {
            c2.set(.006, .025, .03); fogC.set(.006, .025, .03); fogNear = 3.0; fogFar = 52.0
            ar = .2; ag = .3; ab = .34; sky = false; uMin = .05
        }
        if (forest) {
            c2.set(.2, .26, .23); skyTop.set(.16, .22, .22); skyBot.copy(c2)
            fogC.set(.2, .26, .23); fogNear = 8.0; fogFar = 66.0
            ar = .5; ag = .6; ab = .56
        }
        clear.copy(c2)
        showSky = sky
        val vis = sky && !deep
        sunVisible = vis && !forest
        amb.set(ar, ag, ab)
        sunOpacity = sstep(-.15, .05, e)
        val cc = lerp(.22, 1.0, d)
        cloudColor.set(cc * (1 + dusk * .0), cc * (1 - dusk * .18), cc * (1 - dusk * .3))
        cloudsVisible = vis && !forest
        val ex = .35 + .65 * skyExp
        ambL.set(max(ar * ex, .22), max(ag * ex, .25), max(ab * ex, .36))
        sunL.set(1.0, .92 - dusk * .2, .8 - dusk * .3)
        sunI = if (deep || underwater || forest) .12 else .7 * d * skyExp
        if (deep) ambL.set(.2, .3, .34)
    }
}

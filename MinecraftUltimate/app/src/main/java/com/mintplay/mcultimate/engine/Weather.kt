package com.mintplay.mcultimate.engine

import android.opengl.GLES30.*
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Rain and thunderstorms the web episodes do not have. A schedule per part (story moments that suit a storm),
 * driven by the episode clock so seeking lands on the same weather. Rain streaks are drawn around the camera.
 */
class Weather(part: Int) {
    private class Win(val t0: Double, val t1: Double, val rain: Double, val thunder: Boolean)
    private val wins = when (part) {
        1 -> listOf(Win(770.0, 975.0, 1.0, true), Win(1080.0, 1185.0, 0.0, true))   // the first night, the zombie king
        4 -> listOf(Win(2690.0, 3290.0, .8, true))                                    // the wither fight
        5 -> listOf(Win(1860.0, 2550.0, .7, false))                                   // the village raid
        else -> emptyList()
    }
    var rain = 0.0; private set
    var flash = 0.0; private set
    /** Strike time of the bolt whose thunder should play next (seconds of episode time), or -1. */
    var strikeAt = -1.0; private set

    private fun hash(k: Int): Double { var h = k * 374761393 + 668265263; h = (h xor (h ushr 13)) * 1274126177; return ((h xor (h ushr 16)) and 0xffff) / 65535.0 }

    fun update(t: Double, skyExposure: Double) {
        var r = 0.0; var th = 0.0
        for (w in wins) { val f = min(min((t - w.t0) / 8, (w.t1 - t) / 8), 1.0); if (f > 0) { r = max(r, f * w.rain); if (w.thunder) th = max(th, f) } }
        rain = r * skyExposure
        flash = 0.0; strikeAt = -1.0
        if (th > 0) {
            val cell = 9.0; val k = floor(t / cell).toInt(); val ts = k * cell + hash(k) * 6
            val dt = t - ts
            if (dt >= 0 && dt < 1.2) { flash = th * (exp(-dt * 7) + .6 * exp(-max(0.0, dt - .18) * 9) * (if (dt > .18) 1.0 else 0.0)); strikeAt = ts }
        }
    }

    /** Greys and darkens the sky and light while it rains; lightning brightens everything for a moment. */
    fun tint(env: Env) {
        val g = rain * .55; val f = flash * min(1.0, rain + .5)
        fun grey(v: Vec3, k: Double) { val l = (v.x + v.y + v.z) / 3; v.set((v.x + (l - v.x) * g) * k, (v.y + (l - v.y) * g) * k, (v.z + (l - v.z) * g) * k) }
        val dark = 1 - rain * .35
        grey(env.skyTop, dark); grey(env.skyBot, dark); grey(env.fogC, dark); grey(env.clear, dark); grey(env.amb, 1 - rain * .25); grey(env.cloudColor, 1 - rain * .45)
        if (f > 0) { env.amb.set(env.amb.x + f * .9, env.amb.y + f * .92, env.amb.z + f); env.skyTop.set(env.skyTop.x + f * .5, env.skyTop.y + f * .52, env.skyTop.z + f * .6); env.skyBot.set(env.skyBot.x + f * .5, env.skyBot.y + f * .52, env.skyBot.z + f * .6) }
        if (rain > .05) { env.fogNear *= 1 - rain * .4; env.fogFar *= 1 - rain * .35 }
    }

    companion object {
        const val VS = """#version 300 es
precision highp float;
in vec4 drop; uniform mat4 vp; uniform vec3 uCam; uniform float uT;
out float vA;
void main(){vec3 box=vec3(34.,26.,34.);vec3 vel=vec3(-2.5,-24.,-1.2);
vec3 p=drop.xyz+vel*uT;p=uCam+mod(p-uCam+box*.5,box)-box*.5;
p-=normalize(vel)*1.1*drop.w;vA=1.-drop.w*.85;gl_Position=vp*vec4(p,1.);}"""
        const val FS = """#version 300 es
precision highp float;
in float vA; uniform float uRain; out vec4 fragColor;
void main(){fragColor=vec4(.78,.83,.92,.62*uRain*vA);}"""
    }
    private var prog = 0; private var vao = 0; private val N = 1400
    fun init() {
        prog = com.mintplay.mcultimate.engine.Gl.program(VS, FS, "drop")
        val r = Mulberry(31); val v = FloatArray(N * 8)
        for (i in 0 until N) { val x = (r.next() * 34).toFloat(); val y = (r.next() * 26).toFloat(); val z = (r.next() * 34).toFloat()
            v[i * 8] = x; v[i * 8 + 1] = y; v[i * 8 + 2] = z; v[i * 8 + 3] = 0f; v[i * 8 + 4] = x; v[i * 8 + 5] = y; v[i * 8 + 6] = z; v[i * 8 + 7] = 1f }
        val a = IntArray(1); glGenVertexArrays(1, a, 0); vao = a[0]; glBindVertexArray(vao)
        val b = IntArray(1); glGenBuffers(1, b, 0); glBindBuffer(GL_ARRAY_BUFFER, b[0])
        glBufferData(GL_ARRAY_BUFFER, v.size * 4, com.mintplay.mcultimate.engine.Gl.floats(v), GL_STATIC_DRAW)
        glEnableVertexAttribArray(0); glVertexAttribPointer(0, 4, GL_FLOAT, false, 16, 0); glBindVertexArray(0)
    }
    fun draw(vp: FloatArray, cam: Vec3, uTime: Double) {
        if (rain < .02 || prog == 0) return
        glUseProgram(prog); glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA); glDepthMask(false)
        glUniformMatrix4fv(glGetUniformLocation(prog, "vp"), 1, false, vp, 0)
        glUniform3f(glGetUniformLocation(prog, "uCam"), cam.x.toFloat(), cam.y.toFloat(), cam.z.toFloat())
        glUniform1f(glGetUniformLocation(prog, "uT"), (uTime % 1000).toFloat()); glUniform1f(glGetUniformLocation(prog, "uRain"), rain.toFloat())
        glBindVertexArray(vao); glDrawArrays(GL_LINES, 0, (N * 2 * min(1.0, rain + .2)).toInt() / 2 * 2); glBindVertexArray(0)
        glDepthMask(true); glDisable(GL_BLEND)
    }
}

package com.mintplay.mcultimate.engine

import android.opengl.GLES30.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random
import kotlin.math.sqrt
import kotlin.math.min
import kotlin.math.cos
import kotlin.math.sin

/** Port of the episode's Particles (point sprites: debris normal-blended, sparks additive). */
class Particles(val n: Int, val additive: Boolean) {
    val pos = FloatArray(n * 3); val vel = FloatArray(n * 3); val col = FloatArray(n * 3); val sz = FloatArray(n); val al = FloatArray(n)
    val life = FloatArray(n); val max = FloatArray(n); val grav = FloatArray(n); var head = 0
    var renderOrder = 3
    init { for (i in 0 until n) pos[i * 3 + 1] = -999f }

    fun add(x: Double, y: Double, z: Double, vx: Double, vy: Double, vz: Double, r: Double, g: Double, b: Double, size: Double, lf: Double, gr: Double) {
        val i = head; head = (i + 1) % n
        pos[i*3] = x.toFloat(); pos[i*3+1] = y.toFloat(); pos[i*3+2] = z.toFloat(); vel[i*3] = vx.toFloat(); vel[i*3+1] = vy.toFloat(); vel[i*3+2] = vz.toFloat()
        col[i*3] = r.toFloat(); col[i*3+1] = g.toFloat(); col[i*3+2] = b.toFloat(); sz[i] = size.toFloat(); life[i] = lf.toFloat(); max[i] = lf.toFloat(); grav[i] = gr.toFloat(); al[i] = 1f
    }
    fun update(dt: Double) {
        val d = dt.toFloat()
        for (i in 0 until n) {
            if (life[i] <= 0) { if (pos[i*3+1] > -900) pos[i*3+1] = -999f; continue }
            life[i] -= d; vel[i*3+1] += grav[i] * d
            pos[i*3] += vel[i*3] * d; pos[i*3+1] += vel[i*3+1] * d; pos[i*3+2] += vel[i*3+2] * d
            al[i] = (life[i] / max[i] * 1.6f).coerceIn(0f, 1f)
            if (life[i] <= 0) pos[i*3+1] = -999f
        }
    }
    fun clear() { for (i in 0 until n) { life[i] = 0f; pos[i*3+1] = -999f } }

    companion object {
        const val VS = """#version 300 es
precision highp float;
in vec3 position; in vec3 color; in float size; in float alpha;
uniform mat4 modelView; uniform mat4 projectionMatrix; uniform float uScale; out vec3 vC; out float vA;
void main(){vC=color;vA=alpha;vec4 mv=modelView*vec4(position,1.);gl_Position=projectionMatrix*mv;gl_PointSize=clamp(size*uScale/max(-mv.z,.1),1.,48.);}"""
        const val FS = """#version 300 es
precision highp float; in vec3 vC; in float vA; out vec4 fragColor; void main(){fragColor=vec4(vC,vA);}"""
        private var prog = 0
    }
    private var vao = 0; private var vbo = 0
    private var buf = ByteBuffer.allocateDirect(n * 8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    /** uScale = drawing-buffer height / (2 tan(fov/2)). */
    fun draw(view: FloatArray, proj: FloatArray, uScale: Double) {
        if (prog == 0) prog = Gl.program(VS, FS, "position", "color", "size", "alpha")
        if (vao == 0) {
            val a = IntArray(1); glGenVertexArrays(1, a, 0); vao = a[0]; glBindVertexArray(vao)
            glGenBuffers(1, a, 0); vbo = a[0]; glBindBuffer(GL_ARRAY_BUFFER, vbo)
            glBufferData(GL_ARRAY_BUFFER, n * 8 * 4, null, GL_DYNAMIC_DRAW)
            val st = 8 * 4
            glEnableVertexAttribArray(0); glVertexAttribPointer(0, 3, GL_FLOAT, false, st, 0)
            glEnableVertexAttribArray(1); glVertexAttribPointer(1, 3, GL_FLOAT, false, st, 12)
            glEnableVertexAttribArray(2); glVertexAttribPointer(2, 1, GL_FLOAT, false, st, 24)
            glEnableVertexAttribArray(3); glVertexAttribPointer(3, 1, GL_FLOAT, false, st, 28)
        }
        buf.position(0)
        for (i in 0 until n) { buf.put(pos[i*3]); buf.put(pos[i*3+1]); buf.put(pos[i*3+2]); buf.put(col[i*3]); buf.put(col[i*3+1]); buf.put(col[i*3+2]); buf.put(sz[i]); buf.put(al[i]) }
        buf.position(0)
        glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, vbo); glBufferSubData(GL_ARRAY_BUFFER, 0, n * 32, buf)
        glUseProgram(prog)
        glUniformMatrix4fv(glGetUniformLocation(prog, "modelView"), 1, false, view, 0)
        glUniformMatrix4fv(glGetUniformLocation(prog, "projectionMatrix"), 1, false, proj, 0)
        glUniform1f(glGetUniformLocation(prog, "uScale"), uScale.toFloat())
        glEnable(GL_BLEND); glDepthMask(false)
        if (additive) glBlendFunc(GL_SRC_ALPHA, GL_ONE) else glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        glDrawArrays(GL_POINTS, 0, n)
        glBindVertexArray(0); glDepthMask(true); glDisable(GL_BLEND)
    }
}

/** burst / sparkBurst / blockBurst (visual only; use Math.random like the page). */
class Fx(val debris: Particles, val sparks: Particles) {
    var fast = false
    /** Share of particles actually spawned (lowered on slow devices; visual only). */
    var density = 1.0
    private fun cnt(n: Int) = if (density >= 1) n else kotlin.math.max(1, (n * density).toInt())
    private fun r() = Random.nextDouble()
    fun burst(x: Double, y: Double, z: Double, c: DoubleArray, n: Int, sp: Double, size: Double, life: Double, grav: Double = -14.0) {
        if (fast) return
        repeat(cnt(n)) {
            val a = r() * 6.283; val u = r() * 2 - 1; val s = sqrt(1 - u * u); val k = sp * (.4 + r() * .8); val sh = .75 + r() * .4
            debris.add(x + (r() - .5) * .3, y + (r() - .5) * .3, z + (r() - .5) * .3, cos(a) * s * k, u * k * .8 + sp * .3, sin(a) * s * k,
                c[0] * sh, c[1] * sh, c[2] * sh, size, life * (.6 + r() * .6), grav)
        }
    }
    fun sparkBurst(x: Double, y: Double, z: Double, c: DoubleArray, n: Int, sp: Double, size: Double, life: Double) {
        if (fast) return
        repeat(cnt(n)) {
            val a = r() * 6.283; val u = r() * 2 - 1; val s = sqrt(1 - u * u); val k = sp * (.5 + r() * .6)
            sparks.add(x, y, z, cos(a) * s * k, u * k, sin(a) * s * k, c[0], c[1], c[2], size, life * (.7 + r() * .5), -5.0)
        }
    }
    fun blockBurst(x: Int, y: Int, z: Int, id: Int, n: Int = 14) {
        val c = P6COL[id] ?: Models.PCOL.getOrNull(id) ?: doubleArrayOf(.5, .5, .5)
        burst(x + .5, y + .5, z + .5, c, n, 3.0, .16, .7, -16.0)
        // soft dust puff around the broken block (visual only)
        val d = doubleArrayOf(min(1.0, c[0] * .6 + .35), min(1.0, c[1] * .6 + .35), min(1.0, c[2] * .6 + .35))
        burst(x + .5, y + .5, z + .5, d, maxOf(3, n / 3), 1.1, .34, .55, -1.5)
    }
}

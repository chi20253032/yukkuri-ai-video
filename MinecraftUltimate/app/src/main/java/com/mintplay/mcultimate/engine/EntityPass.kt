package com.mintplay.mcultimate.engine

import android.opengl.GLES30.*
import android.opengl.Matrix

/** Draws the object graph like three.js r128 (Lambert per-vertex lighting, Basic, linear fog, sorting). */
class EntityPass {
    companion object {
        const val VS = """#version 300 es
precision highp float;
in vec3 position; in vec3 normal; in vec2 uv;
uniform mat4 modelView; uniform mat4 projectionMatrix; uniform mat3 normalMatrix; uniform mat4 viewMatrix;
uniform int lambert; uniform vec3 ambient; uniform vec3 dirColor; uniform vec3 dirDir;
uniform vec3 ptColor; uniform vec3 ptPos; uniform float ptDist; uniform float ptDecay;
out vec2 vUv; out vec3 vLF; out vec3 vLB; out float fogDepth;
void main(){vUv=uv;vec4 mv=modelView*vec4(position,1.);gl_Position=projectionMatrix*mv;fogDepth=-mv.z;
vLF=vec3(1.);vLB=vec3(1.);
if(lambert==1){vec3 n=normalize(normalMatrix*normal);vec3 dv=normalize((viewMatrix*vec4(dirDir,0.)).xyz);
vec3 lp=(viewMatrix*vec4(ptPos,1.)).xyz-mv.xyz;float ld=length(lp);vec3 pl=normalize(lp);
float att=1.;if(ptDist>0.&&ptDecay>0.)att=pow(clamp(-ld/ptDist+1.,0.,1.),ptDecay);
vLF=ambient+clamp(dot(n,dv),0.,1.)*dirColor+clamp(dot(n,pl),0.,1.)*ptColor*att;
vLB=ambient+clamp(-dot(n,dv),0.,1.)*dirColor+clamp(-dot(n,pl),0.,1.)*ptColor*att;}}"""
        const val FS = """#version 300 es
precision highp float;
in vec2 vUv; in vec3 vLF; in vec3 vLB; in float fogDepth;
uniform vec3 diffuse; uniform vec3 emissive; uniform float opacity; uniform int useMap; uniform sampler2D map;
uniform int useFog; uniform vec3 fogColor; uniform float fogNear; uniform float fogFar; uniform int dbl;
out vec4 fragColor;
void main(){vec4 c=vec4(diffuse,opacity);if(useMap==1)c*=texture(map,vUv);
vec3 L=(dbl==1&&!gl_FrontFacing)?vLB:vLF;vec3 o=c.rgb*L+emissive;fragColor=vec4(o,c.a);
if(useFog==1){float f=smoothstep(fogNear,fogFar,fogDepth);fragColor.rgb=mix(fragColor.rgb,fogColor,f);}}"""
    }
    private var p = 0
    private val loc = HashMap<String, Int>()
    /** Torch point light (setTorch). */
    val torchPos = Vec3(); var torchDist = 14.0; var torchI = 0.0

    fun init() { p = Gl.program(VS, FS, "position", "normal", "uv") }
    private fun L(n: String) = loc.getOrPut(n) { glGetUniformLocation(p, n) }

    private class Item(val o: Obj, val mi: Int, val m: Mat, val z: Float)

    /** Phase "opaque" or "transparent" of the given roots, drawn with view/proj. */
    fun draw(roots: List<Obj>, env: Env, view: FloatArray, proj: FloatArray, transparent: Boolean, orderMin: Int = Int.MIN_VALUE, orderMax: Int = Int.MAX_VALUE) {
        val items = ArrayList<Item>(); val vp = FloatArray(16); Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
        fun walk(o: Obj) {
            if (!o.visible) return
            val g = o.geo
            if (g != null && o.renderOrder in orderMin..orderMax) {
                val q = FloatArray(4); Matrix.multiplyMV(q, 0, vp, 0, floatArrayOf(o.world[12], o.world[13], o.world[14], 1f), 0)
                o.mats.forEachIndexed { i, m -> if (m.transparent == transparent) items.add(Item(o, i, m, q[2] / q[3])) }
            }
            for (c in o.children) walk(c)
        }
        roots.forEach { it.updateWorld(null); walk(it) }
        if (items.isEmpty()) return
        if (transparent) items.sortWith(compareBy({ it.o.renderOrder }, { -it.z }, { it.o.id }))
        else items.sortWith(compareBy({ it.o.renderOrder }, { it.z }, { it.o.id }))
        glUseProgram(p)
        glUniformMatrix4fv(L("projectionMatrix"), 1, false, proj, 0); glUniformMatrix4fv(L("viewMatrix"), 1, false, view, 0)
        glUniform3f(L("ambient"), env.ambL.x.toFloat(), env.ambL.y.toFloat(), env.ambL.z.toFloat())
        val si = env.sunI
        glUniform3f(L("dirColor"), (env.sunL.x * si).toFloat(), (env.sunL.y * si).toFloat(), (env.sunL.z * si).toFloat())
        glUniform3f(L("dirDir"), env.sunDir.x.toFloat(), env.sunDir.y.toFloat(), env.sunDir.z.toFloat())
        glUniform3f(L("ptColor"), (1.0 * torchI).toFloat(), (0xb0 / 255.0 * torchI).toFloat(), (0x60 / 255.0 * torchI).toFloat())
        glUniform3f(L("ptPos"), torchPos.x.toFloat(), torchPos.y.toFloat(), torchPos.z.toFloat())
        glUniform1f(L("ptDist"), torchDist.toFloat()); glUniform1f(L("ptDecay"), 1.6f)
        glUniform3f(L("fogColor"), env.fogC.x.toFloat(), env.fogC.y.toFloat(), env.fogC.z.toFloat())
        glUniform1f(L("fogNear"), env.fogNear.toFloat()); glUniform1f(L("fogFar"), env.fogFar.toFloat())
        glUniform1i(L("map"), 0)
        val mv = FloatArray(16); val inv = FloatArray(16); val nm = FloatArray(9)
        for (it in items) {
            val m = it.m; val o = it.o
            Matrix.multiplyMM(mv, 0, view, 0, o.world, 0)
            Matrix.invertM(inv, 0, mv, 0)
            for (r in 0..2) for (c in 0..2) nm[c * 3 + r] = inv[r * 4 + c]
            glUniformMatrix4fv(L("modelView"), 1, false, mv, 0); glUniformMatrix3fv(L("normalMatrix"), 1, false, nm, 0)
            glUniform1i(L("lambert"), if (m.lambert) 1 else 0)
            glUniform3f(L("diffuse"), m.color.x.toFloat(), m.color.y.toFloat(), m.color.z.toFloat())
            glUniform3f(L("emissive"), m.emissive.x.toFloat(), m.emissive.y.toFloat(), m.emissive.z.toFloat())
            glUniform1f(L("opacity"), m.opacity.toFloat())
            glUniform1i(L("useMap"), if (m.map != 0) 1 else 0); if (m.map != 0) { glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, m.map) }
            glUniform1i(L("useFog"), if (m.fog) 1 else 0); glUniform1i(L("dbl"), if (m.doubleSide) 1 else 0)
            if (m.doubleSide) glDisable(GL_CULL_FACE) else { glEnable(GL_CULL_FACE); glCullFace(GL_BACK) }
            glDepthMask(m.depthWrite)
            if (m.transparent) { glEnable(GL_BLEND); if (m.additive) glBlendFunc(GL_SRC_ALPHA, GL_ONE) else glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA) } else glDisable(GL_BLEND)
            val gm = o.geo!!.gl()
            glBindVertexArray(gm.vao)
            if (o.mats.size == 1) glDrawElements(GL_TRIANGLES, gm.count, GL_UNSIGNED_INT, 0)
            else glDrawElements(GL_TRIANGLES, 6, GL_UNSIGNED_INT, it.mi * 6 * 4)
        }
        glBindVertexArray(0); glDepthMask(true); glDisable(GL_BLEND)
    }
}

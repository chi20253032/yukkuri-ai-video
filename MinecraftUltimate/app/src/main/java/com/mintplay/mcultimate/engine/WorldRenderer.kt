package com.mintplay.mcultimate.engine

import android.content.res.AssetManager
import android.opengl.GLES30.*
import android.opengl.Matrix
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Camera as the episode drives it: position, look-at target, vertical fov (degrees). */
class CamState(val pos: Vec3 = Vec3(), val look: Vec3 = Vec3(0.0, 0.0, -1.0), var fov: Double = 70.0)

/**
 * GLES 3.0 port of the episode's three.js (r128) world rendering: block shader, water pass,
 * sky dome, sun sprite and drifting clouds, drawn in three.js's sort order.
 */
class WorldRenderer(private val am: AssetManager, val world: World, val env: Env) {
    companion object {
        const val NEAR = .1f; const val FAR = 420f

        const val BLOCK_VS = """#version 300 es
precision highp float;
in vec3 position; in vec2 uv; in vec3 light;
uniform mat4 viewMatrix; uniform mat4 projectionMatrix;
out vec2 vUv; out vec3 vL; out vec3 vW; out float vD;
void main(){vUv=uv;vL=light;vec4 wp=vec4(position,1.);vW=wp.xyz;vec4 mv=viewMatrix*wp;vD=length(mv.xyz);gl_Position=projectionMatrix*mv;}"""

        const val BLOCK_FS = """#version 300 es
precision highp float; precision highp int;
uniform sampler2D map;uniform float uTime;uniform vec3 uSunD;uniform vec3 uAmb;uniform vec3 uFogC;uniform vec2 uFogR;uniform vec4 uLights[8];uniform float uAlpha;uniform float uMin;uniform vec3 uCam;uniform vec3 uSkyT;uniform vec3 uSkyB;uniform float uHQ;
in vec2 vUv;in vec3 vL;in vec3 vW;in float vD;
out vec4 fragColor;
void main(){vec4 t=texture(map,vUv);if(t.a<.5)discard;vec3 tor=vec3(0.);
for(int i=0;i<8;i++){float r=uLights[i].w;if(r>0.){float k=clamp(1.-distance(vW,uLights[i].xyz)/r,0.,1.);tor+=vec3(1.,.72,.42)*k*k*.95;}}
vec3 nrm=normalize(cross(dFdx(vW),dFdy(vW)));
float day=clamp(dot(uAmb,vec3(.333))*1.25,0.,1.);
vec3 sunD=normalize(uSunD);float sun=max(dot(nrm,sunD),0.)*smoothstep(-.02,.25,sunD.y);
vec2 cq=vW.xz*.035+vec2(uTime*.012,uTime*.007);float cl=sin(cq.x*2.1+sin(cq.y*1.7))*sin(cq.y*2.3+sin(cq.x*1.3));sun*=.62+.38*smoothstep(-.35,.25,cl);
float side=.70+.30*abs(nrm.y)+.05*nrm.z;
vec3 sky=uAmb*vL.y*(side+.62*sun*day);
vec3 lit=(sky+tor+vec3(uMin))*(.28+.72*vL.x*vL.x)+vec3(vL.z)*1.15;
lit=mix(lit,lit*vec3(.86,.92,1.08),(1.-vL.x)*.5*day);
lit*=mix(vec3(1.),vec3(1.06,1.0,.92),sun*day*vL.y);
float gr=fract(sin(dot(floor(vW-nrm*.01),vec3(12.9898,78.233,37.719)))*43758.5453);
vec3 col=t.rgb*lit*(.955+.09*gr);
if(uAlpha<.99){float w=sin(vW.x*1.7+uTime*1.3)*sin(vW.z*1.3-uTime*1.1);col+=vec3(.08,.12,.16)*smoothstep(.55,1.,w)*day;col=mix(col,col*vec3(.75,.9,1.1),.25);
if(uHQ>.5&&nrm.y>.5){vec3 V=normalize(uCam-vW);
vec2 q=vW.xz;vec3 n2=normalize(vec3(.07*sin(q.x*2.3+uTime*1.7)+.05*sin(q.y*3.1-uTime*1.3+q.x),1.,.07*cos(q.y*2.1+uTime*1.5)+.05*sin(q.x*2.9+uTime*1.1)));
float fr=pow(1.-max(dot(V,n2),0.),4.);vec3 R=reflect(-V,n2);vec3 sk=mix(uSkyB,uSkyT,pow(clamp(R.y,0.,1.),.5));
col=mix(col,sk*.95,clamp(fr*.75,0.,.75)*vL.y);
float g=pow(max(dot(R,sunD),0.),140.)*smoothstep(-.02,.2,sunD.y)*vL.y;col+=vec3(1.,.93,.78)*g*2.2*day;}}
float l=dot(col,vec3(.2126,.7152,.0722));col=mix(vec3(l),col,1.12);
col=(col*(2.51*col+.03))/(col*(2.43*col+.59)+.14)*1.08;
float fz=smoothstep(uFogR.x,uFogR.y,vD);fz=fz*fz*(3.-2.*fz);
col=mix(col,uFogC,fz);float a=uAlpha;
if(uAlpha<.99&&uHQ>.5){vec3 V=normalize(uCam-vW);a=mix(uAlpha,.9,pow(1.-abs(dot(V,nrm)),3.)*.8);}
fragColor=vec4(col,a);}"""

        const val SKY_VS = """#version 300 es
precision highp float;
in vec3 position; uniform mat4 mvp; out vec3 vD;
void main(){vD=position;gl_Position=mvp*vec4(position,1.);}"""
        const val SKY_FS = """#version 300 es
precision highp float;
in vec3 vD;uniform vec3 uTop;uniform vec3 uBot;uniform vec3 uSunDir;uniform float uGlow; out vec4 fragColor;
void main(){vec3 d=normalize(vD);float h=clamp(d.y,0.,1.);vec3 c=mix(uBot,uTop,pow(h,.5));float s=max(dot(d,normalize(uSunDir)),0.);
c+=vec3(1.,.55,.25)*pow(s,8.)*uGlow*.5;c+=vec3(1.,.8,.55)*pow(s,70.)*uGlow;c=mix(c,uBot*1.06,exp(-abs(d.y)*14.)*.35);
c+=(fract(sin(dot(gl_FragCoord.xy,vec2(12.9898,78.233)))*43758.5453)-.5)/255.;fragColor=vec4(c,1.);}"""

        /** three.js SpriteMaterial (r128) without rotation, center (.5,.5). */
        const val SPRITE_VS = """#version 300 es
precision highp float;
in vec3 position; in vec2 uv; uniform mat4 modelView; uniform mat4 projectionMatrix; uniform vec2 scale; out vec2 vUv;
void main(){vUv=uv;vec4 mv=modelView*vec4(0.,0.,0.,1.);mv.xy+=position.xy*scale;gl_Position=projectionMatrix*mv;}"""
        const val SPRITE_FS = """#version 300 es
precision highp float;
in vec2 vUv; uniform sampler2D map; uniform float opacity; out vec4 fragColor;
void main(){vec4 c=vec4(1.,1.,1.,opacity);c*=texture(map,vUv);fragColor=c;}"""

        /** three.js PointsMaterial (r128), no size attenuation. */
        const val POINTS_VS = """#version 300 es
precision highp float;
in vec3 position; uniform mat4 mvp; uniform float size; void main(){gl_Position=mvp*vec4(position,1.);gl_PointSize=size;}"""

        /** three.js MeshBasicMaterial with a flat colour. */
        const val BASIC_VS = """#version 300 es
precision highp float;
in vec3 position; uniform mat4 mvp; void main(){gl_Position=mvp*vec4(position,1.);}"""
        const val BASIC_FS = """#version 300 es
precision highp float;
uniform vec3 diffuse; uniform float opacity; out vec4 fragColor; void main(){fragColor=vec4(diffuse,opacity);}"""
    }

    private var blockP = 0; private var skyP = 0; private var spriteP = 0; private var basicP = 0; private var pointsP = 0
    private var atlasTex = 0; private var sunTex = 0; private var moonTex = 0
    private lateinit var stars: GlMesh
    /** Device pixels per CSS pixel of the page (star point size). */
    var pixelRatio = 1.0
    private val chunkO = arrayOfNulls<GlMesh>(world.NCX * world.NCZ)
    private val chunkW = arrayOfNulls<GlMesh>(world.NCX * world.NCZ)
    private lateinit var skyMesh: GlMesh; private lateinit var quad: GlMesh; private lateinit var box: GlMesh
    private lateinit var mesher: Mesher
    val lights = FloatArray(32)
    /** High quality: water reflections and glints. */
    var hq = true
    private val camPos = Vec3()
    private val cq = FloatArray(4); private val cp = FloatArray(4)
    /** True when the chunk's box may be on screen (all 8 corners outside one clip plane -> hidden). */
    private fun chunkVisible(ci: Int): Boolean {
        val x0 = (ci % world.NCX) * World.CH.toFloat(); val z0 = (ci / world.NCX) * World.CH.toFloat(); val s = World.CH.toFloat(); val hh = world.H.toFloat()
        var out = 0x3F
        for (k in 0 until 8) {
            cp[0] = x0 + (if (k and 1 != 0) s else 0f); cp[1] = if (k and 2 != 0) hh else 0f; cp[2] = z0 + (if (k and 4 != 0) s else 0f); cp[3] = 1f
            Matrix.multiplyMV(cq, 0, vp, 0, cp, 0); val w = cq[3]
            var m = 0
            if (cq[0] > -w) m = m or 1; if (cq[0] < w) m = m or 2; if (cq[1] > -w) m = m or 4; if (cq[1] < w) m = m or 8; if (cq[2] > -w) m = m or 16; if (cq[2] < w) m = m or 32
            out = out and m.inv()
            if (out == 0) return true
        }
        return out == 0
    }

    private class Cloud(val sx: Double, val sy: Double, val sz: Double, val x: Double, val y: Double, val z: Double)
    private val clouds = ArrayList<Cloud>()

    private val view = FloatArray(16); private val proj = FloatArray(16); private val tmp = FloatArray(16)
    private val model = FloatArray(16); private val mvp = FloatArray(16); private val vp = FloatArray(16)

    val ents = EntityPass()

    fun init() {
        ents.init()
        Models.shadowTex = Gl.texture(am, "native/shadow.png", true).also { glBindTexture(GL_TEXTURE_2D, it); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR) }
        blockP = Gl.program(BLOCK_VS, BLOCK_FS, "position", "uv", "light")
        skyP = Gl.program(SKY_VS, SKY_FS, "position")
        spriteP = Gl.program(SPRITE_VS, SPRITE_FS, "position", "uv")
        basicP = Gl.program(BASIC_VS, BASIC_FS, "position")
        pointsP = Gl.program(POINTS_VS, BASIC_FS, "position")
        atlasTex = Gl.texture(am, "native/atlas.png", false)
        val atlasRows = Gl.loadRgba(am, "native/atlas.png").second / 16
        sunTex = Gl.texture(am, "native/sun.png", true)
        moonTex = Gl.texture(am, "native/moon.png", true)
        val sr = Mulberry(99); val sp = FloatArray(900 * 3)
        for (i in 0 until 900) {
            val u = sr.next() * .96 + .04; val th = sr.next() * 6.2832; val sq = kotlin.math.sqrt(1 - u * u)
            sp[i * 3] = (280 * sq * cos(th)).toFloat(); sp[i * 3 + 1] = (280 * u).toFloat(); sp[i * 3 + 2] = (280 * sq * sin(th)).toFloat()
        }
        stars = GlMesh(sp, 900, 3, intArrayOf(3), null, 900)
        mesher = Mesher(world, atlasRows)
        for (ci in chunkO.indices) rebuildChunk(ci)
        skyMesh = sphere(300.0, 24, 14)
        quad = GlMesh(floatArrayOf(-.5f, -.5f, 0f, 0f, 0f, .5f, -.5f, 0f, 1f, 0f, .5f, .5f, 0f, 1f, 1f, -.5f, .5f, 0f, 0f, 1f),
            4, 5, intArrayOf(3, 2), intArrayOf(0, 1, 2, 0, 2, 3), 6)
        box = boxGeometry()
        val r = Mulberry(5)
        repeat(30) {
            val sx = 10 + r.next() * 16; val sy = 2.2; val sz = 8 + r.next() * 12
            val x = r.next() * (world.W + 100) - 50; val z = r.next() * world.D * 1.2 - 10; val y = 72 + r.next() * 5
            clouds.add(Cloud(sx, sy, sz, x, y, z))
        }
    }

    fun rebuildChunk(ci: Int) {
        chunkO[ci]?.delete(); chunkW[ci]?.delete(); chunkO[ci] = null; chunkW[ci] = null
        val (o, w) = mesher.build(ci % world.NCX, ci / world.NCX)
        if (o != null) chunkO[ci] = GlMesh(o.verts, o.vcount, 8, intArrayOf(3, 2, 3), o.index, o.icount)
        if (w != null) chunkW[ci] = GlMesh(w.verts, w.vcount, 8, intArrayOf(3, 2, 3), w.index, w.icount)
        world.dirty[ci] = false
    }

    /** Rebuilds up to [max] dirty chunks in index order, like rebuildDirty(max). */
    fun rebuildDirty(max: Int): Int {
        var n = 0
        for (ci in chunkO.indices) if (world.dirty[ci]) { rebuildChunk(ci); if (++n >= max) break }
        return n
    }

    /** three.js SphereGeometry(r, ws, hs) positions and indices. */
    private fun sphere(r: Double, ws: Int, hs: Int): GlMesh {
        val v = FloatArray((ws + 1) * (hs + 1) * 3); var k = 0
        val grid = Array(hs + 1) { IntArray(ws + 1) }; var idx = 0
        for (iy in 0..hs) {
            val vv = iy.toDouble() / hs
            for (ix in 0..ws) {
                val u = ix.toDouble() / ws
                v[k++] = (-r * cos(u * PI * 2) * sin(vv * PI)).toFloat()
                v[k++] = (r * cos(vv * PI)).toFloat()
                v[k++] = (r * sin(u * PI * 2) * sin(vv * PI)).toFloat()
                grid[iy][ix] = idx++
            }
        }
        val ind = ArrayList<Int>()
        for (iy in 0 until hs) for (ix in 0 until ws) {
            val a = grid[iy][ix + 1]; val b = grid[iy][ix]; val c = grid[iy + 1][ix]; val d = grid[iy + 1][ix + 1]
            if (iy != 0) { ind.add(a); ind.add(b); ind.add(d) }
            if (iy != hs - 1) { ind.add(b); ind.add(c); ind.add(d) }
        }
        return GlMesh(v, idx, 3, intArrayOf(3), ind.toIntArray(), ind.size)
    }

    /** three.js BoxGeometry(1,1,1): 6 faces of 4 vertices in px,nx,py,ny,pz,nz order. */
    private fun boxGeometry(): GlMesh {
        val v = ArrayList<Float>(); val ind = ArrayList<Int>()
        fun plane(u: Int, w: Int, vAx: Int, udir: Int, vdir: Int, depth: Double) {
            val n0 = v.size / 3
            for (iy in 0..1) for (ix in 0..1) {
                val p = DoubleArray(3)
                p[u] = (ix - .5) * udir; p[vAx] = (iy - .5) * vdir; p[w] = depth / 2
                v.add(p[0].toFloat()); v.add(p[1].toFloat()); v.add(p[2].toFloat())
            }
            val a = n0; val b = n0 + 2; val c = n0 + 3; val d = n0 + 1
            ind.addAll(listOf(a, b, d, b, c, d))
        }
        plane(2, 0, 1, -1, -1, 1.0); plane(2, 0, 1, 1, -1, -1.0)
        plane(0, 1, 2, 1, 1, 1.0); plane(0, 1, 2, 1, -1, -1.0)
        plane(0, 2, 1, 1, -1, 1.0); plane(0, 2, 1, -1, -1, -1.0)
        return GlMesh(v.toFloatArray(), v.size / 3, 3, intArrayOf(3), ind.toIntArray(), ind.size)
    }

    private fun u3(p: Int, n: String, v: Vec3) = glUniform3f(glGetUniformLocation(p, n), v.x.toFloat(), v.y.toFloat(), v.z.toFloat())
    private fun u1(p: Int, n: String, v: Double) = glUniform1f(glGetUniformLocation(p, n), v.toFloat())
    private fun m4(p: Int, n: String, m: FloatArray) = glUniformMatrix4fv(glGetUniformLocation(p, n), 1, false, m, 0)

    /**
     * Draws one frame into the bound framebuffer of size [w]x[h]. [env] must already be applied for
     * the frame; [t] is the episode clock (cloud drift), [uTime] the shader animation clock.
     */
    fun render(cam: CamState, t: Double, uTime: Double, w: Int, h: Int, roots: List<Obj> = emptyList(), parts: List<Particles> = emptyList()) {
        val c = cam.pos; camPos.set(c.x, c.y, c.z)
        Matrix.setLookAtM(view, 0, c.x.toFloat(), c.y.toFloat(), c.z.toFloat(),
            cam.look.x.toFloat(), cam.look.y.toFloat(), cam.look.z.toFloat(), 0f, 1f, 0f)
        Matrix.perspectiveM(proj, 0, cam.fov.toFloat(), w.toFloat() / h, NEAR, FAR)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        glViewport(0, 0, w, h)
        glClearColor(env.clear.x.toFloat(), env.clear.y.toFloat(), env.clear.z.toFloat(), 1f)
        glDepthMask(true); glColorMask(true, true, true, true)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        glEnable(GL_DEPTH_TEST); glDepthFunc(GL_LEQUAL); glFrontFace(GL_CCW)
        glDisable(GL_BLEND)

        // sky dome (renderOrder -10, BackSide, no depth write)
        if (env.showSky) {
            glUseProgram(skyP)
            Matrix.setIdentityM(model, 0); Matrix.translateM(model, 0, c.x.toFloat(), c.y.toFloat(), c.z.toFloat())
            Matrix.multiplyMM(mvp, 0, vp, 0, model, 0); m4(skyP, "mvp", mvp)
            u3(skyP, "uTop", env.skyTop); u3(skyP, "uBot", env.skyBot); u3(skyP, "uSunDir", env.sunDir); u1(skyP, "uGlow", env.glow)
            glEnable(GL_CULL_FACE); glCullFace(GL_FRONT); glDepthMask(false)
            skyMesh.draw()
            glDepthMask(true)
        }

        // opaque chunks
        glUseProgram(blockP); blockUniforms(1.0, uTime)
        glEnable(GL_CULL_FACE); glCullFace(GL_BACK)
        for (i in chunkO.indices) { val m = chunkO[i] ?: continue; if (chunkVisible(i)) m.draw() }
        ents.draw(roots, env, view, proj, false)

        // transparent pass: sprite (-9), clouds (0, far to near), water (2)
        glEnable(GL_BLEND); glBlendEquation(GL_FUNC_ADD)
        glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        // sun and moon sprites (renderOrder -9, far to near), then stars (-8)
        val bodies = ArrayList<Triple<Int, Double, Float>>()
        if (env.sunVisible) bodies.add(Triple(0, 250.0, ndcZ(c, env.sunDir, 250.0)))
        if (env.moonVisible) bodies.add(Triple(1, -250.0, ndcZ(c, env.sunDir, -250.0)))
        bodies.sortWith(compareBy({ -it.third }, { it.first }))
        for ((which, dist, _) in bodies) {
            glUseProgram(spriteP); glDisable(GL_CULL_FACE); glDepthMask(false)
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, (c.x + env.sunDir.x * dist).toFloat(), (c.y + env.sunDir.y * dist).toFloat(), (c.z + env.sunDir.z * dist).toFloat())
            Matrix.multiplyMM(tmp, 0, view, 0, model, 0); m4(spriteP, "modelView", tmp); m4(spriteP, "projectionMatrix", proj)
            val sc = if (which == 0) 70f else 44f
            glUniform2f(glGetUniformLocation(spriteP, "scale"), sc, sc); u1(spriteP, "opacity", if (which == 0) env.sunOpacity else env.moonOpacity)
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, if (which == 0) sunTex else moonTex); glUniform1i(glGetUniformLocation(spriteP, "map"), 0)
            quad.draw()
            glDepthMask(true)
        }
        if (env.starsVisible) {
            glUseProgram(pointsP); glDepthMask(false)
            Matrix.setIdentityM(model, 0); Matrix.translateM(model, 0, c.x.toFloat(), c.y.toFloat(), c.z.toFloat())
            Matrix.multiplyMM(mvp, 0, vp, 0, model, 0); m4(pointsP, "mvp", mvp)
            u1(pointsP, "size", 2 * pixelRatio); glUniform3f(glGetUniformLocation(pointsP, "diffuse"), 1f, 1f, 1f); u1(pointsP, "opacity", env.starsOpacity)
            glBindVertexArray(stars.vao); glDrawArrays(GL_POINTS, 0, 900); glBindVertexArray(0)
            glDepthMask(true)
        }
        if (env.cloudsVisible) {
            glUseProgram(basicP); glEnable(GL_CULL_FACE); glCullFace(GL_BACK); glDepthMask(true)
            u3(basicP, "diffuse", env.cloudColor); u1(basicP, "opacity", .8)
            val ord = clouds.indices.map { i ->
                val cl = clouds[i]; val x = ((cl.x + t * 1.3 + 50) % (world.W + 100)) - 50
                val p = floatArrayOf(x.toFloat(), cl.y.toFloat(), cl.z.toFloat(), 1f); val q = FloatArray(4)
                Matrix.multiplyMV(q, 0, vp, 0, p, 0)
                Triple(i, x, q[2] / q[3])
            }.sortedWith(compareBy({ -it.third }, { it.first }))
            for ((i, x, _) in ord) {
                val cl = clouds[i]
                Matrix.setIdentityM(model, 0); Matrix.translateM(model, 0, x.toFloat(), cl.y.toFloat(), cl.z.toFloat())
                Matrix.scaleM(model, 0, cl.sx.toFloat(), cl.sy.toFloat(), cl.sz.toFloat())
                Matrix.multiplyMM(mvp, 0, vp, 0, model, 0); m4(basicP, "mvp", mvp)
                box.draw()
            }
        }
        ents.draw(roots, env, view, proj, true, Int.MIN_VALUE, 1)
        glEnable(GL_BLEND); glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        glUseProgram(blockP); blockUniforms(.62, uTime)
        glDisable(GL_CULL_FACE); glDepthMask(false)
        for (i in chunkW.indices) { val m = chunkW[i] ?: continue; if (chunkVisible(i)) m.draw() }
        glDepthMask(true); glDisable(GL_BLEND)
        ents.draw(roots, env, view, proj, true, 2, Int.MAX_VALUE)
        val us = h / (2 * kotlin.math.tan(cam.fov * PI / 360))
        for (p in parts) p.draw(view, proj, us)
    }

    private fun ndcZ(c: Vec3, d: Vec3, k: Double): Float {
        val q = FloatArray(4)
        Matrix.multiplyMV(q, 0, vp, 0, floatArrayOf((c.x + d.x * k).toFloat(), (c.y + d.y * k).toFloat(), (c.z + d.z * k).toFloat(), 1f), 0)
        return q[2] / q[3]
    }

    private fun blockUniforms(alpha: Double, uTime: Double) {
        m4(blockP, "viewMatrix", view); m4(blockP, "projectionMatrix", proj)
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, atlasTex); glUniform1i(glGetUniformLocation(blockP, "map"), 0)
        u1(blockP, "uTime", uTime); u3(blockP, "uSunD", env.sunDir); u3(blockP, "uAmb", env.amb); u3(blockP, "uFogC", env.fogC)
        glUniform2f(glGetUniformLocation(blockP, "uFogR"), env.fogNear.toFloat(), env.fogFar.toFloat())
        glUniform4fv(glGetUniformLocation(blockP, "uLights"), 8, lights, 0)
        u1(blockP, "uAlpha", alpha); u1(blockP, "uMin", env.uMin)
        u3(blockP, "uCam", camPos); u3(blockP, "uSkyT", env.skyTop); u3(blockP, "uSkyB", env.skyBot); u1(blockP, "uHQ", if (hq) 1.0 else 0.0)
    }
}

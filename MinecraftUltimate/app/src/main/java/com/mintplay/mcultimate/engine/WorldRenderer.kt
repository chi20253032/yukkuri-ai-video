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
uniform mat4 viewMatrix; uniform mat4 projectionMatrix; uniform float uTime; uniform float uSway; uniform float uWave;
out vec2 vUv; out vec3 vL; out vec3 vW; out float vD; out float vUw;
void main(){vUv=uv;vUw=step(1.5,light.x);vL=vec3(light.x-2.*vUw,light.y,max(light.z,0.));vec4 wp=vec4(position,1.);
if(light.z<-.5){float ph=dot(position,vec3(.71,.37,.93));float amt=light.z<-1.5?step(.01,fract(position.y))*2.2:1.;float gust=.6+.4*sin(uTime*.45+position.x*.08+position.z*.05);
wp.xyz+=vec3(sin(uTime*1.9+ph)*.07+sin(uTime*.8+ph*.4)*.05,sin(uTime*2.3+ph*1.7)*.025,cos(uTime*1.6+ph*1.2)*.07)*gust*uSway*amt;}
if(uWave>0.&&light.z<.5)wp.y+=(sin(wp.x*.9+uTime*1.6)*.035+sin(wp.z*1.15-uTime*1.25+wp.x*.35)*.03)*uWave;
vW=wp.xyz;vec4 mv=viewMatrix*wp;vD=length(mv.xyz);gl_Position=projectionMatrix*mv;}"""
        /** Depth-only pass for the sun's shadow map (alpha-tested leaves and glass). */
        const val SHADOW_FS = """#version 300 es
precision highp float;
uniform sampler2D map; in vec2 vUv; in vec3 vL; in vec3 vW; in float vD; in float vUw; out vec4 fragColor;
void main(){if(texture(map,vUv).a<.5)discard;fragColor=vec4(1.);}"""

        const val CLOUD_VS = """#version 300 es
precision highp float;
in vec3 position; uniform mat4 mvp; uniform mat4 model; out vec3 vW;
void main(){vW=(model*vec4(position,1.)).xyz;gl_Position=mvp*vec4(position,1.);}"""
        /** Shaded cloud puffs: bright tops, darker bellies, warm undersides at sunset, fading into the sky with distance. */
        const val CLOUD_FS = """#version 300 es
precision highp float;
uniform vec3 diffuse; uniform float opacity; uniform vec3 uSunDir; uniform vec3 uCam; uniform vec3 uFogC; uniform float uDay; in vec3 vW; out vec4 fragColor;
void main(){vec3 n=normalize(cross(dFdx(vW),dFdy(vW)));vec3 sd=normalize(uSunDir);
float sh=n.y>.5?1.:(n.y<-.5?.66:.84);sh+=.12*max(dot(n,sd),0.)*uDay;
vec3 c=diffuse*sh;float low=smoothstep(.5,0.,sd.y)*smoothstep(-.22,.02,sd.y);
c=mix(c,c*vec3(1.25,.72,.55)+vec3(.12,.03,0.),low*(n.y<-.5?1.:.55));
float d=length(vW-uCam);c=mix(c,uFogC,smoothstep(140.,320.,d)*.55);
fragColor=vec4(c,opacity);}"""
        const val FULL_VS = """#version 300 es
precision highp float;
in vec2 p; out vec2 uv; void main(){uv=p*.5+.5;gl_Position=vec4(p,0.,1.);}"""
        /** Bright pass: keeps what is near white (lamps, lava, the sun, lit water glints). */
        const val BRIGHT_FS = """#version 300 es
precision highp float;
uniform sampler2D src; uniform vec2 texel; in vec2 uv; out vec4 fragColor;
void main(){vec3 c=vec3(0.);
for(int i=0;i<4;i++){vec2 o=vec2(float(i&1)-.5,float(i>>1)-.5)*texel*2.;c+=texture(src,uv+o).rgb;}c*=.25;
float l=dot(c,vec3(.2126,.7152,.0722));float k=smoothstep(.86,1.,l);fragColor=vec4(c*k*k,1.);}"""
        const val BLUR_FS = """#version 300 es
precision highp float;
uniform sampler2D src; uniform vec2 dir; in vec2 uv; out vec4 fragColor;
void main(){vec3 c=texture(src,uv).rgb*.227;
c+=(texture(src,uv+dir*1.384).rgb+texture(src,uv-dir*1.384).rgb)*.316;
c+=(texture(src,uv+dir*3.23).rgb+texture(src,uv-dir*3.23).rgb)*.07;fragColor=vec4(c,1.);}"""
        const val COMP_FS = """#version 300 es
precision highp float;
uniform sampler2D scene; uniform sampler2D bloom; uniform sampler2D rays; uniform vec3 rayC; uniform float strength; uniform int filt; in vec2 uv; out vec4 fragColor;
void main(){vec3 c=texture(scene,uv).rgb;vec3 b=texture(bloom,uv).rgb;c=c+b*strength*(1.-c);
c+=rayC*texture(rays,uv).r*(1.-c*.7);float l=dot(c,vec3(.2126,.7152,.0722));
if(filt==1)c=mix(c,c*vec3(1.12,1.,.82)+vec3(.03,.01,0.),.9);
else if(filt==2)c=vec3(smoothstep(-.03,1.02,l));
else if(filt==3){c=mix(c,mix(vec3(.02,.09,.13),vec3(1.05,.93,.78),l),.3);c=(c-.5)*1.12+.49;}
else if(filt==4)c=mix(vec3(l),c,1.35)*1.03;
if(filt==3||filt==2){vec2 q=uv-.5;c*=1.-dot(q,q)*.75;}
fragColor=vec4(clamp(c,0.,1.),1.);}"""
        /** Contact shadows in corners and under objects, from the depth picture (half size). */
        const val AO_FS = """#version 300 es
precision highp float;
uniform highp sampler2D dep; uniform vec2 tanH; uniform vec2 px; in vec2 uv; out vec4 fragColor;
float lin(float d){return 2.*.1*420./(420.1-(d*2.-1.)*419.9);}
vec3 vp(vec2 q){float z=lin(textureLod(dep,q,0.).r);return vec3((q*2.-1.)*tanH*z,-z);}
void main(){float d0=textureLod(dep,uv,0.).r;if(d0>.99999){fragColor=vec4(1.);return;}
vec3 p=vp(uv);if(-p.z>70.){fragColor=vec4(1.);return;}
vec3 l=p-vp(uv-vec2(px.x,0.)),r=vp(uv+vec2(px.x,0.))-p,b=p-vp(uv-vec2(0.,px.y)),t=vp(uv+vec2(0.,px.y))-p;
vec3 dx=abs(l.z)<abs(r.z)?l:r;vec3 dy=abs(b.z)<abs(t.z)?b:t;vec3 n=normalize(cross(dx,dy));
ivec2 ip=ivec2(gl_FragCoord.xy)&3;float a=float((ip.x*5+ip.y*7)&15)/16.*6.2832;float o=0.;
float rad=.85;vec2 rs=rad/(tanH*2.*-p.z);
for(int i=0;i<12;i++){float k=(float(i)+.5)/12.;float an=a+float(i)*2.39996;vec2 q=uv+vec2(cos(an),sin(an))*rs*sqrt(k);
vec3 v=vp(q)-p;float vv=dot(v,v);o+=max(dot(v,n)-.03-.002*-p.z,0.)/(sqrt(vv)+.02)*(1.-smoothstep(rad*rad*.5,rad*rad*2.2,vv));}
float ao=1.-clamp(o/12.*1.9,0.,.62);fragColor=vec4(vec3(mix(ao,1.,smoothstep(35.,70.,-p.z))),1.);}"""
        const val AOBLUR_FS = """#version 300 es
precision highp float;
uniform sampler2D src; uniform highp sampler2D dep; uniform vec2 px; in vec2 uv; out vec4 fragColor;
float lin(float d){return 2.*.1*420./(420.1-(d*2.-1.)*419.9);}
void main(){float z=lin(textureLod(dep,uv,0.).r);float s=0.,w=0.;
for(int i=-2;i<2;i++)for(int j=-2;j<2;j++){vec2 q=uv+(vec2(float(i),float(j))+.5)*px;float k=abs(lin(textureLod(dep,q,0.).r)-z)<.25+z*.03?1.:.02;s+=texture(src,q).r*k;w+=k;}
fragColor=vec4(vec3(s/w),1.);}"""
        /** Light shafts: open sky seen on the way from the pixel to the sun. */
        const val RAYS_FS = """#version 300 es
precision highp float;
uniform highp sampler2D dep; uniform vec2 sun; uniform float asp; in vec2 uv; out vec4 fragColor;
void main(){vec2 st=(sun-uv)/30.;float j=fract(sin(dot(gl_FragCoord.xy,vec2(12.9898,78.233)))*43758.5453);vec2 q=uv+st*j;float a=0.,w=1.,tw=0.;
for(int i=0;i<30;i++){vec2 c=clamp(q,vec2(.002),vec2(.998));a+=step(.99999,textureLod(dep,c,0.).r)*w;tw+=w;w*=.965;q+=st;}
vec2 v=(uv-sun)*vec2(asp,1.);fragColor=vec4(vec3(a/tw*exp(-dot(v,v)*1.6)),1.);}"""

        const val BLOCK_FS = """#version 300 es
precision highp float; precision highp int;
uniform sampler2D map;uniform float uTime;uniform vec3 uSunD;uniform vec3 uAmb;uniform vec3 uFogC;uniform vec2 uFogR;uniform vec4 uLights[8];uniform float uAlpha;uniform float uMin;uniform vec3 uCam;uniform vec3 uSkyT;uniform vec3 uSkyB;uniform float uHQ;uniform highp sampler2DShadow uShadow;uniform mat4 uShadowM;uniform float uShOn;uniform float uShTexel;uniform float uSSR;uniform highp sampler2D uScene;uniform highp sampler2D uSceneD;uniform mat4 uVP;
in vec2 vUv;in vec3 vL;in vec3 vW;in float vD;in float vUw;
out vec4 fragColor;
float linD(float d){return 2.*.1*420./(420.1-(d*2.-1.)*419.9);}
/* Screen-space reflection: walks the mirrored ray through the picture drawn so far. rgb + how sure (0 = no hit). */
vec4 ssr(vec3 p,vec3 dir){float s=.35;for(int i=0;i<26;i++){vec4 c=uVP*vec4(p+dir*s,1.);if(c.w<=.1)break;vec2 q=c.xy/c.w*.5+.5;
if(q.x<0.||q.x>1.||q.y<0.||q.y>1.)break;float d=textureLod(uSceneD,q,0.).r;float ld=linD(d);float df=c.w-ld;
if(d<.99999&&df>0.&&df<.6+s*.16){vec2 e=min(q,1.-q);return vec4(textureLod(uScene,q,0.).rgb,smoothstep(0.,.12,min(e.x,e.y))*(1.-smoothstep(30.,60.,s)));}
s*=1.21;}return vec4(0.);}
void main(){vec4 t=texture(map,vUv);if(t.a<.5)discard;vec3 tor=vec3(0.);
for(int i=0;i<8;i++){float r=uLights[i].w;if(r>0.){float k=clamp(1.-distance(vW,uLights[i].xyz)/r,0.,1.);tor+=vec3(1.,.72,.42)*k*k*.95*(.9+.07*sin(uTime*11.+float(i)*2.1)+.05*sin(uTime*23.7+float(i)*5.3));}}
vec3 nrm=normalize(cross(dFdx(vW),dFdy(vW)));
float day=clamp(dot(uAmb,vec3(.333))*1.25,0.,1.);
vec3 sunD=normalize(uSunD);float sun=max(dot(nrm,sunD),0.)*smoothstep(-.02,.25,sunD.y);
if(uShOn>.5&&sun>0.){vec4 sc=uShadowM*vec4(vW+nrm*.06,1.);sc.xyz/=sc.w;
if(sc.x>0.&&sc.x<1.&&sc.y>0.&&sc.y<1.&&sc.z<1.){float b=.0015;float sh=0.;
for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)sh+=texture(uShadow,vec3(sc.xy+vec2(float(i),float(j))*uShTexel,sc.z-b));sh/=9.;
vec2 e=min(sc.xy,1.-sc.xy);float edge=smoothstep(0.,.08,min(e.x,e.y));sun*=mix(1.,sh,edge*.92);}}
vec2 cq=vW.xz*.035+vec2(uTime*.012,uTime*.007);float cl=sin(cq.x*2.1+sin(cq.y*1.7))*sin(cq.y*2.3+sin(cq.x*1.3));sun*=.62+.38*smoothstep(-.35,.25,cl);
float side=.70+.30*abs(nrm.y)+.05*nrm.z;
vec3 sky=uAmb*vL.y*(side+.62*sun*day);
vec3 lit=(sky+tor+vec3(uMin))*(.28+.72*vL.x*vL.x)+vec3(vL.z)*1.15;
lit=mix(lit,lit*vec3(.86,.92,1.08),(1.-vL.x)*.5*day);
float low=smoothstep(.5,.0,sunD.y)*smoothstep(-.15,.03,sunD.y);
lit*=mix(vec3(1.),mix(vec3(1.06,1.0,.92),vec3(1.4,.8,.5),low),sun*day*vL.y);
lit=mix(lit,lit*vec3(.92,.88,1.08),low*(1.-sun)*.5*vL.y);
float gr=fract(sin(dot(floor(vW-nrm*.01),vec3(12.9898,78.233,37.719)))*43758.5453);
float mir=0.;vec3 col=t.rgb*lit*(.955+.09*gr);
if(vUw>.5){vec2 q=vW.xz*1.15+vW.y*.2;float c1=sin(q.x*1.7+uTime*1.2+sin(q.y*1.3+uTime*.8)*1.6);float c2=sin(q.y*1.9-uTime*1.0+sin(q.x*1.1-uTime*.6)*1.6);
float ca=pow(1.-abs(c1+c2)*.5,7.);float up=max(nrm.y,0.)*.8+.35;
col=col*vec3(.78,.93,1.02)+t.rgb*vec3(.45,.75,.8)*ca*up*(.25+.75*day)*(.4+.6*vL.y)*1.3;}
if(uAlpha<.99){float w=sin(vW.x*1.7+uTime*1.3)*sin(vW.z*1.3-uTime*1.1);col+=vec3(.08,.12,.16)*smoothstep(.55,1.,w)*day;col=mix(col,col*vec3(.75,.9,1.1),.25);
if(uHQ>.5&&nrm.y>.5){vec3 V=normalize(uCam-vW);
vec2 q=vW.xz;vec3 n2=normalize(vec3(.07*sin(q.x*2.3+uTime*1.7)+.05*sin(q.y*3.1-uTime*1.3+q.x),1.,.07*cos(q.y*2.1+uTime*1.5)+.05*sin(q.x*2.9+uTime*1.1)));
float fr=pow(1.-max(dot(V,n2),0.),4.);vec3 R=reflect(-V,n2);vec3 sk=mix(uSkyB,uSkyT,pow(clamp(R.y,0.,1.),.5));
float rk=clamp(fr*.75,0.,.75)*vL.y;vec3 rc=sk*.95;
if(uSSR>.5&&V.y>0.&&vL.z<.5){vec3 n3=normalize(vec3(n2.x*.35,1.,n2.z*.35));vec4 h=ssr(vW,reflect(-V,n3));rc=mix(rc,h.rgb,h.a);rk=mix(rk,clamp(.34+fr*.9,0.,.88),h.a);mir=h.a*rk;}
col=mix(col,rc,rk);
float g=pow(max(dot(R,sunD),0.),140.)*smoothstep(-.02,.2,sunD.y)*vL.y;col+=vec3(1.,.93,.78)*g*2.2*day;}}
float l=dot(col,vec3(.2126,.7152,.0722));col=mix(vec3(l),col,1.12);
col=(col*(2.51*col+.03))/(col*(2.43*col+.59)+.14)*1.08;
float fz=smoothstep(uFogR.x,uFogR.y,vD);fz=fz*fz*(3.-2.*fz);
vec3 fogc=uFogC;if(low>0.){float tow=pow(max(dot(normalize(vW-uCam),sunD),0.),2.);fogc=mix(fogc,fogc*vec3(1.25,.82,.62)+vec3(.1,.03,0.),low*tow);}
col=mix(col,fogc,fz);float a=uAlpha;
if(uAlpha<.99&&uHQ>.5){vec3 V=normalize(uCam-vW);a=mix(uAlpha,.9,pow(1.-abs(dot(V,nrm)),3.)*.8);a=mix(a,1.,mir*.8);}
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
vec3 sd=normalize(uSunDir);float low=smoothstep(.5,0.,sd.y)*smoothstep(-.22,.02,sd.y);
if(low>0.){float hb=exp(-max(d.y+.02,0.)*4.5);float az=pow(max(dot(normalize(d.xz+1e-4),normalize(sd.xz+1e-4)),0.)*.5+.5,3.);
c=mix(c,mix(vec3(.98,.42,.24),vec3(1.,.72,.35),az),low*hb*(.35+.65*az)*.8);c=mix(c,c*vec3(1.08,.78,1.12),low*(1.-hb)*.45);}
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
    /** Sun shadow map size (0 = off) and bloom on/off; set from the quality setting. */
    var shadowSize = 1024; var bloom = true
    /** Optional effects, each with its own setting. They need the off-screen picture, so they are off when [bloom] is. */
    var fxReflect = true; var fxRays = true; var fxAo = true
    /** Photo look: 0 none, 1 warm, 2 mono, 3 cinema, 4 vivid. */
    var filter = 0
    /** Where the finished picture goes (0 = screen); the photo mode renders into its own target. */
    var outFbo = 0
    private var aoP = 0; private var aoBlurP = 0; private var raysP = 0
    private var cpFbo = 0; private var cpTex = 0; private var cpDep = 0; private var cpW = 0; private var cpH = 0
    private val aFbo = IntArray(2); private val aTex = IntArray(2); private var rFbo = 0; private var rTex = 0; private var copied = false; private var raysOn = 0.0
    private var cloudP = 0; private val puffs = ArrayList<FloatArray>()
    private var shadowP = 0; private var brightP = 0; private var blurP = 0; private var compP = 0
    private var shFbo = 0; private var shTex = 0; private var shCur = 0
    private val lView = FloatArray(16); private val lProj = FloatArray(16); private val lVp = FloatArray(16); private val shM = FloatArray(16)
    private var shOn = false
    /** Set when the GPU refuses a framebuffer; the effect then stays off. */
    private var shBroken = false; private var postBroken = false
    private lateinit var full: GlMesh
    private var scFbo = 0; private var scTex = 0; private var scDepth = 0; private var scW = 0; private var scH = 0
    private val bFbo = IntArray(2); private val bTex = IntArray(2); private var bW = 0; private var bH = 0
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
    var weather: Weather? = null

    fun init() {
        ents.init()
        Models.shadowTex = Gl.texture(am, "native/shadow.png", true).also { glBindTexture(GL_TEXTURE_2D, it); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR) }
        blockP = Gl.program(BLOCK_VS, BLOCK_FS, "position", "uv", "light")
        skyP = Gl.program(SKY_VS, SKY_FS, "position")
        spriteP = Gl.program(SPRITE_VS, SPRITE_FS, "position", "uv")
        basicP = Gl.program(BASIC_VS, BASIC_FS, "position")
        pointsP = Gl.program(POINTS_VS, BASIC_FS, "position")
        cloudP = Gl.program(CLOUD_VS, CLOUD_FS, "position")
        shadowP = Gl.program(BLOCK_VS, SHADOW_FS, "position", "uv", "light")
        brightP = Gl.program(FULL_VS, BRIGHT_FS, "p"); blurP = Gl.program(FULL_VS, BLUR_FS, "p"); compP = Gl.program(FULL_VS, COMP_FS, "p")
        aoP = Gl.program(FULL_VS, AO_FS, "p"); aoBlurP = Gl.program(FULL_VS, AOBLUR_FS, "p"); raysP = Gl.program(FULL_VS, RAYS_FS, "p")
        full = GlMesh(floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f), 4, 2, intArrayOf(2), intArrayOf(0, 1, 2, 0, 2, 3), 6)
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
        // extra puffs per cloud (own seed so the original cloud layout stays identical)
        val pr = Mulberry(77)
        for (cl in clouds) {
            val a = ArrayList<Float>()
            repeat(2 + (pr.next() * 3).toInt()) {
                val fx = (pr.next() - .5) * cl.sx * .8; val fz = (pr.next() - .5) * cl.sz * .8
                val sx = cl.sx * (.35 + pr.next() * .35); val sz = cl.sz * (.35 + pr.next() * .35); val sy = cl.sy * (1.2 + pr.next() * 1.3)
                a.addAll(listOf(fx.toFloat(), (sy / 2 - cl.sy / 2 + .01).toFloat(), fz.toFloat(), sx.toFloat(), sy.toFloat(), sz.toFloat()))
            }
            puffs.add(a.toFloatArray())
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


    private fun tex2d(w: Int, h: Int, linear: Boolean): Int {
        val t = IntArray(1); glGenTextures(1, t, 0); glBindTexture(GL_TEXTURE_2D, t[0])
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
        val f = if (linear) GL_LINEAR else GL_NEAREST
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, f); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, f)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        return t[0]
    }
    private fun fbo(tex: Int, depthRb: Int): Int {
        val f = IntArray(1); glGenFramebuffers(1, f, 0); glBindFramebuffer(GL_FRAMEBUFFER, f[0])
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, tex, 0)
        if (depthRb != 0) glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depthRb)
        return f[0]
    }

    private fun ensureShadow(size: Int) {
        if (shCur == size) return
        if (shFbo != 0) { glDeleteFramebuffers(1, intArrayOf(shFbo), 0); glDeleteTextures(1, intArrayOf(shTex), 0); shFbo = 0; shTex = 0 }
        shCur = size; if (size == 0) return
        val t = IntArray(1); glGenTextures(1, t, 0); shTex = t[0]; glBindTexture(GL_TEXTURE_2D, shTex)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, size, size, 0, GL_DEPTH_COMPONENT, GL_UNSIGNED_INT, null)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_FUNC, GL_LEQUAL)
        val f = IntArray(1); glGenFramebuffers(1, f, 0); shFbo = f[0]; glBindFramebuffer(GL_FRAMEBUFFER, shFbo)
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, shTex, 0)
        glDrawBuffers(1, intArrayOf(GL_NONE), 0); glReadBuffer(GL_NONE)
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) { glBindFramebuffer(GL_FRAMEBUFFER, 0); ensureShadow(0); shBroken = true }
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
    }

    private fun ensureScene(w: Int, h: Int) {
        if (w == scW && h == scH && scFbo != 0) return
        if (scFbo != 0) {
            glDeleteFramebuffers(1, intArrayOf(scFbo), 0); glDeleteTextures(1, intArrayOf(scTex), 0); glDeleteTextures(1, intArrayOf(scDepth), 0)
            glDeleteFramebuffers(2, bFbo, 0); glDeleteTextures(2, bTex, 0)
            glDeleteFramebuffers(4, intArrayOf(cpFbo, aFbo[0], aFbo[1], rFbo), 0); glDeleteTextures(5, intArrayOf(cpTex, cpDep, aTex[0], aTex[1], rTex), 0)
        }
        scW = w; scH = h
        scTex = tex2d(w, h, true)
        scDepth = depthTex(w, h); scFbo = fboD(scTex, scDepth)
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) postBroken = true
        cpW = maxOf(1, w / 2); cpH = maxOf(1, h / 2); cpTex = tex2d(cpW, cpH, true); cpDep = depthTex(cpW, cpH); cpFbo = fboD(cpTex, cpDep)
        for (i in 0..1) { aTex[i] = tex2d(cpW, cpH, true); aFbo[i] = fbo(aTex[i], 0) }
        rTex = tex2d(maxOf(1, w / 4), maxOf(1, h / 4), true); rFbo = fbo(rTex, 0)
        bW = maxOf(1, w / 4); bH = maxOf(1, h / 4)
        for (i in 0..1) { bTex[i] = tex2d(bW, bH, true); bFbo[i] = fbo(bTex[i], 0) }
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) postBroken = true
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
    }

    private fun depthTex(w: Int, h: Int): Int {
        val t = IntArray(1); glGenTextures(1, t, 0); glBindTexture(GL_TEXTURE_2D, t[0])
        glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, w, h, 0, GL_DEPTH_COMPONENT, GL_UNSIGNED_INT, null)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        return t[0]
    }
    private fun fboD(col: Int, dep: Int): Int { val f = fbo(col, 0); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, dep, 0); return f }
    private fun bind(p: Int, n: String, unit: Int, tex: Int) { glActiveTexture(GL_TEXTURE0 + unit); glBindTexture(GL_TEXTURE_2D, tex); glUniform1i(glGetUniformLocation(p, n), unit); glActiveTexture(GL_TEXTURE0) }

    /** Copies the solid scene (colour + depth) at half size and derives corner shadows and light shafts from it. */
    private fun depthEffects(w: Int, h: Int, fov: Double) {
        glBindFramebuffer(GL_READ_FRAMEBUFFER, scFbo); glBindFramebuffer(GL_DRAW_FRAMEBUFFER, cpFbo)
        glBlitFramebuffer(0, 0, w, h, 0, 0, cpW, cpH, GL_COLOR_BUFFER_BIT, GL_LINEAR)
        glBlitFramebuffer(0, 0, w, h, 0, 0, cpW, cpH, GL_DEPTH_BUFFER_BIT, GL_NEAREST)
        copied = true
        glDisable(GL_DEPTH_TEST); glDisable(GL_CULL_FACE); glDisable(GL_BLEND); glDepthMask(false)
        if (fxAo) {
            val th = kotlin.math.tan(fov * PI / 360).toFloat()
            glViewport(0, 0, cpW, cpH); glBindFramebuffer(GL_FRAMEBUFFER, aFbo[0]); glUseProgram(aoP); bind(aoP, "dep", 0, cpDep)
            glUniform2f(glGetUniformLocation(aoP, "tanH"), th * w / h, th); glUniform2f(glGetUniformLocation(aoP, "px"), 1f / cpW, 1f / cpH); full.draw()
            glBindFramebuffer(GL_FRAMEBUFFER, aFbo[1]); glUseProgram(aoBlurP); bind(aoBlurP, "src", 0, aTex[0]); bind(aoBlurP, "dep", 1, cpDep)
            glUniform2f(glGetUniformLocation(aoBlurP, "px"), 1f / cpW, 1f / cpH); full.draw()
            glBindFramebuffer(GL_FRAMEBUFFER, scFbo); glViewport(0, 0, w, h); glEnable(GL_BLEND); glBlendFuncSeparate(GL_ZERO, GL_SRC_COLOR, GL_ZERO, GL_ONE)
            glUseProgram(spriteCopyP()); bind(spriteCopyP(), "src", 0, aTex[1]); full.draw(); glDisable(GL_BLEND)
        }
        raysOn = 0.0
        if (fxRays && env.showSky && env.sunVisible && world.DIM == 0) {
            val q = FloatArray(4); val d = env.sunDir
            Matrix.multiplyMV(q, 0, vp, 0, floatArrayOf((camPos.x + d.x * 250).toFloat(), (camPos.y + d.y * 250).toFloat(), (camPos.z + d.z * 250).toFloat(), 1f), 0)
            if (q[3] > 0) {
                val sx = q[0] / q[3] * .5 + .5; val sy = q[1] / q[3] * .5 + .5; val off = maxOf(0.0, maxOf(kotlin.math.abs(sx - .5), kotlin.math.abs(sy - .5)) - .5)
                raysOn = clamp(1 - off / .45, 0.0, 1.0) * sstep(-.06, .1, d.y) * env.sunOpacity * (.3 + .3 * (1 - sstep(.1, .7, d.y)))
                if (raysOn > .005) { glBindFramebuffer(GL_FRAMEBUFFER, rFbo); glViewport(0, 0, maxOf(1, w / 4), maxOf(1, h / 4)); glUseProgram(raysP); bind(raysP, "dep", 0, cpDep)
                    glUniform2f(glGetUniformLocation(raysP, "sun"), sx.toFloat(), sy.toFloat()); u1(raysP, "asp", w.toDouble() / h); full.draw() }
            }
        }
        glBindFramebuffer(GL_FRAMEBUFFER, scFbo); glViewport(0, 0, w, h); glDepthMask(true); glEnable(GL_DEPTH_TEST)
    }
    private var copyP = 0
    private fun spriteCopyP(): Int { if (copyP == 0) copyP = Gl.program(FULL_VS, """#version 300 es
precision highp float;
uniform sampler2D src; in vec2 uv; out vec4 fragColor; void main(){fragColor=texture(src,uv);}""", "p"); return copyP }

    /** Renders opaque chunks into the sun's depth map around the camera. */
    private fun shadowPass(c: Vec3, uTime: Double) {
        shOn = false
        if (shBroken || shadowSize <= 0 || !env.showSky || env.sunDir.y < .04 || world.DIM != 0) return
        ensureShadow(shadowSize); if (shFbo == 0) return
        val R = 52f; val d = env.sunDir; val dl = kotlin.math.sqrt(d.x * d.x + d.y * d.y + d.z * d.z)
        // snap the centre to shadow texels so edges do not crawl while the camera moves
        val texel = 2 * R / shadowSize; val cx = (kotlin.math.floor(c.x / texel) * texel).toFloat(); val cz = (kotlin.math.floor(c.z / texel) * texel).toFloat(); val cy = c.y.toFloat()
        val ex = cx + (d.x / dl * 120).toFloat(); val ey = cy + (d.y / dl * 120).toFloat(); val ez = cz + (d.z / dl * 120).toFloat()
        val upZ = if (kotlin.math.abs(d.y / dl) > .98) 1f else 0f
        Matrix.setLookAtM(lView, 0, ex, ey, ez, cx, cy, cz, 0f, 1f - upZ, upZ)
        Matrix.orthoM(lProj, 0, -R, R, -R, R, 1f, 260f)
        Matrix.multiplyMM(lVp, 0, lProj, 0, lView, 0)
        glBindFramebuffer(GL_FRAMEBUFFER, shFbo); glViewport(0, 0, shadowSize, shadowSize)
        glClear(GL_DEPTH_BUFFER_BIT); glEnable(GL_DEPTH_TEST); glDepthFunc(GL_LEQUAL); glDepthMask(true); glDisable(GL_BLEND)
        glEnable(GL_POLYGON_OFFSET_FILL); glPolygonOffset(1.6f, 4f); glDisable(GL_CULL_FACE)
        glUseProgram(shadowP)
        m4(shadowP, "viewMatrix", lView); m4(shadowP, "projectionMatrix", lProj); u1(shadowP, "uTime", uTime); u1(shadowP, "uSway", 1.0)
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, atlasTex); glUniform1i(glGetUniformLocation(shadowP, "map"), 0)
        System.arraycopy(vp, 0, tmp, 0, 16); System.arraycopy(lVp, 0, vp, 0, 16)
        for (i in chunkO.indices) { val m = chunkO[i] ?: continue; if (chunkVisible(i)) m.draw() }
        System.arraycopy(tmp, 0, vp, 0, 16)
        glDisable(GL_POLYGON_OFFSET_FILL)
        // world -> shadow texture coords (bias maps clip -1..1 to 0..1)
        val bias = floatArrayOf(.5f, 0f, 0f, 0f, 0f, .5f, 0f, 0f, 0f, 0f, .5f, 0f, .5f, .5f, .5f, 1f)
        Matrix.multiplyMM(shM, 0, bias, 0, lVp, 0)
        shOn = true
    }

    /** Bright pass, two blur passes at quarter size, then scene + glow to the screen. */
    private fun postPass(w: Int, h: Int) {
        glDisable(GL_DEPTH_TEST); glDisable(GL_BLEND); glDisable(GL_CULL_FACE); glDepthMask(false)
        glActiveTexture(GL_TEXTURE0)
        glBindFramebuffer(GL_FRAMEBUFFER, bFbo[0]); glViewport(0, 0, bW, bH)
        glUseProgram(brightP); glBindTexture(GL_TEXTURE_2D, scTex); glUniform1i(glGetUniformLocation(brightP, "src"), 0)
        glUniform2f(glGetUniformLocation(brightP, "texel"), 1f / w, 1f / h); full.draw()
        glUseProgram(blurP); glUniform1i(glGetUniformLocation(blurP, "src"), 0)
        repeat(2) {
            glBindFramebuffer(GL_FRAMEBUFFER, bFbo[1]); glBindTexture(GL_TEXTURE_2D, bTex[0]); glUniform2f(glGetUniformLocation(blurP, "dir"), 1f / bW, 0f); full.draw()
            glBindFramebuffer(GL_FRAMEBUFFER, bFbo[0]); glBindTexture(GL_TEXTURE_2D, bTex[1]); glUniform2f(glGetUniformLocation(blurP, "dir"), 0f, 1f / bH); full.draw()
        }
        glBindFramebuffer(GL_FRAMEBUFFER, outFbo); glViewport(0, 0, w, h)
        glUseProgram(compP)
        bind(compP, "rays", 2, rTex); val rk = (if (copied) raysOn else 0.0).toFloat(); val lowSun = 1f - sstep(.05, .5, env.sunDir.y).toFloat()
        glUniform3f(glGetUniformLocation(compP, "rayC"), rk, rk * (.92f - .27f * lowSun), rk * (.74f - .42f * lowSun)); glUniform1i(glGetUniformLocation(compP, "filt"), filter)
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, scTex); glUniform1i(glGetUniformLocation(compP, "scene"), 0)
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, bTex[0]); glUniform1i(glGetUniformLocation(compP, "bloom"), 1)
        u1(compP, "strength", if (world.DIM != 0) 1.0 else .55); full.draw()
        glActiveTexture(GL_TEXTURE0); glDepthMask(true); glEnable(GL_DEPTH_TEST)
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

        shadowPass(c, uTime)
        if (bloom && !postBroken && w > 8 && h > 8) ensureScene(w, h)
        val post = bloom && !postBroken && w > 8 && h > 8
        copied = false; raysOn = 0.0
        glBindFramebuffer(GL_FRAMEBUFFER, if (post) scFbo else outFbo)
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
        if (post && (fxReflect || fxRays || fxAo)) depthEffects(w, h, cam.fov)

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
            glUseProgram(cloudP); glEnable(GL_CULL_FACE); glCullFace(GL_BACK); glDepthMask(true)
            u3(cloudP, "diffuse", env.cloudColor); u1(cloudP, "opacity", .88); u3(cloudP, "uSunDir", env.sunDir); u3(cloudP, "uCam", c); u3(cloudP, "uFogC", env.fogC)
            u1(cloudP, "uDay", kotlin.math.min(1.0, (env.amb.x + env.amb.y + env.amb.z) / 3 * 1.25))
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
                Matrix.multiplyMM(mvp, 0, vp, 0, model, 0); m4(cloudP, "mvp", mvp); m4(cloudP, "model", model)
                box.draw()
                val pf = puffs[i]
                for (k in pf.indices step 6) {
                    Matrix.setIdentityM(model, 0); Matrix.translateM(model, 0, x.toFloat() + pf[k], cl.y.toFloat() + pf[k + 1], cl.z.toFloat() + pf[k + 2])
                    Matrix.scaleM(model, 0, pf[k + 3], pf[k + 4], pf[k + 5])
                    Matrix.multiplyMM(mvp, 0, vp, 0, model, 0); m4(cloudP, "mvp", mvp); m4(cloudP, "model", model)
                    box.draw()
                }
            }
        }
        ents.draw(roots, env, view, proj, true, Int.MIN_VALUE, 1)
        glEnable(GL_BLEND); glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        glUseProgram(blockP); blockUniforms(.62, uTime); u1(blockP, "uWave", if (hq) 1.0 else 0.0)
        val ssr = copied && fxReflect && hq; u1(blockP, "uSSR", if (ssr) 1.0 else 0.0); m4(blockP, "uVP", vp)
        if (ssr) { bind(blockP, "uScene", 4, cpTex); bind(blockP, "uSceneD", 5, cpDep) }
        glDisable(GL_CULL_FACE); glDepthMask(false)
        for (i in chunkW.indices) { val m = chunkW[i] ?: continue; if (chunkVisible(i)) m.draw() }
        glDepthMask(true); glDisable(GL_BLEND)
        ents.draw(roots, env, view, proj, true, 2, Int.MAX_VALUE)
        weather?.draw(vp, c, uTime)
        val us = h / (2 * kotlin.math.tan(cam.fov * PI / 360))
        for (p in parts) p.draw(view, proj, us)
        if (post) postPass(w, h)
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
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
        u1(blockP, "uSway", 1.0); u1(blockP, "uShOn", if (shOn) 1.0 else 0.0)
        if (shOn) { glActiveTexture(GL_TEXTURE3); glBindTexture(GL_TEXTURE_2D, shTex); glActiveTexture(GL_TEXTURE0); m4(blockP, "uShadowM", shM); u1(blockP, "uShTexel", 1.0 / shadowSize) }
        glUniform1i(glGetUniformLocation(blockP, "uShadow"), 3); glUniform1i(glGetUniformLocation(blockP, "uScene"), 4); glUniform1i(glGetUniformLocation(blockP, "uSceneD"), 5)
        u1(blockP, "uWave", 0.0); u1(blockP, "uSSR", 0.0)
    }
}

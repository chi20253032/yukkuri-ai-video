package com.mintplay.mcultimate.engine

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES30.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer

object Gl {
    fun floats(a: FloatArray, n: Int = a.size): FloatBuffer =
        ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a, 0, n); position(0) }
    fun ints(a: IntArray, n: Int = a.size): IntBuffer =
        ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asIntBuffer().apply { put(a, 0, n); position(0) }

    private fun shader(type: Int, src: String): Int {
        val s = glCreateShader(type); glShaderSource(s, src); glCompileShader(s)
        val ok = IntArray(1); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("shader: " + glGetShaderInfoLog(s) + "\n" + src)
        return s
    }

    /** Links a program; attribute locations are bound in the order given. */
    fun program(vs: String, fs: String, vararg attrs: String): Int {
        val p = glCreateProgram()
        glAttachShader(p, shader(GL_VERTEX_SHADER, vs)); glAttachShader(p, shader(GL_FRAGMENT_SHADER, fs))
        attrs.forEachIndexed { i, a -> glBindAttribLocation(p, i, a) }
        glLinkProgram(p)
        val ok = IntArray(1); glGetProgramiv(p, GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("link: " + glGetProgramInfoLog(p))
        return p
    }

    /** Straight (non-premultiplied) RGBA bytes of a PNG asset, rows flipped bottom-up like three.js flipY. */
    fun loadRgba(am: AssetManager, path: String): Triple<Int, Int, ByteBuffer> {
        val opt = BitmapFactory.Options().apply { inPremultiplied = false; inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false }
        val bm = am.open(path).use { BitmapFactory.decodeStream(it, null, opt)!! }
        val w = bm.width; val h = bm.height
        val raw = ByteBuffer.allocate(w * h * 4); bm.copyPixelsToBuffer(raw); bm.recycle()
        val out = ByteBuffer.allocateDirect(w * h * 4)
        val a = raw.array(); val row = w * 4
        for (y in h - 1 downTo 0) out.put(a, y * row, row)
        out.position(0)
        return Triple(w, h, out)
    }

    fun texture(am: AssetManager, path: String, mipmap: Boolean): Int {
        val (w, h, px) = loadRgba(am, path)
        val t = IntArray(1); glGenTextures(1, t, 0); glBindTexture(GL_TEXTURE_2D, t[0])
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, px)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, if (mipmap) GL_LINEAR_MIPMAP_LINEAR else GL_NEAREST)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        if (mipmap) glGenerateMipmap(GL_TEXTURE_2D)
        return t[0]
    }
}

/** A VAO with an interleaved float vertex buffer and optional int index buffer. */
class GlMesh(verts: FloatArray, vcount: Int, stride: Int, layout: IntArray, index: IntArray?, icount: Int) {
    val vao: Int; private val vbo: Int; private val ibo: Int; val count: Int; val indexed = index != null
    init {
        val a = IntArray(1); glGenVertexArrays(1, a, 0); vao = a[0]; glBindVertexArray(vao)
        val b = IntArray(2); glGenBuffers(2, b, 0); vbo = b[0]; ibo = b[1]
        glBindBuffer(GL_ARRAY_BUFFER, vbo)
        glBufferData(GL_ARRAY_BUFFER, vcount * stride * 4, Gl.floats(verts, vcount * stride), GL_STATIC_DRAW)
        var off = 0
        layout.forEachIndexed { i, n -> glEnableVertexAttribArray(i); glVertexAttribPointer(i, n, GL_FLOAT, false, stride * 4, off * 4); off += n }
        if (index != null) {
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ibo)
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, icount * 4, Gl.ints(index, icount), GL_STATIC_DRAW)
            count = icount
        } else count = vcount
        glBindVertexArray(0)
    }
    fun draw() {
        glBindVertexArray(vao)
        if (indexed) glDrawElements(GL_TRIANGLES, count, GL_UNSIGNED_INT, 0) else glDrawArrays(GL_TRIANGLES, 0, count)
        glBindVertexArray(0)
    }
    fun delete() { glDeleteVertexArrays(1, intArrayOf(vao), 0); glDeleteBuffers(2, intArrayOf(vbo, ibo), 0) }
}

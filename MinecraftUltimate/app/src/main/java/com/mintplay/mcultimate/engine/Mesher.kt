package com.mintplay.mcultimate.engine

/** Chunk mesh data: interleaved per vertex [x,y,z, u,v, shade*ao, sky, emit] + triangle indices. */
class MeshData(val verts: FloatArray, val vcount: Int, val index: IntArray, val icount: Int)

/** Transcription of the episode's chunk mesher (faces, ambient occlusion, sky exposure, water and portal quads). */
class Mesher(private val w: World, private val atlasRows: Int) {
    private val FD = arrayOf(intArrayOf(1,0,0), intArrayOf(-1,0,0), intArrayOf(0,1,0), intArrayOf(0,-1,0), intArrayOf(0,0,1), intArrayOf(0,0,-1))
    private val AXV = arrayOf(intArrayOf(1,0,0), intArrayOf(0,1,0), intArrayOf(0,0,1))
    private val AOF = doubleArrayOf(.5, .68, .84, 1.0)
    private val ORD_P = arrayOf(intArrayOf(0,0), intArrayOf(1,0), intArrayOf(1,1), intArrayOf(0,1))
    private val ORD_N = arrayOf(intArrayOf(0,0), intArrayOf(0,1), intArrayOf(1,1), intArrayOf(1,0))
    private val ATR = atlasRows.toDouble()

    private class Buf {
        var v = FloatArray(8 * 4096); var n = 0
        var ix = IntArray(6 * 4096); var ni = 0
        fun vert(x: Double, y: Double, z: Double, u: Double, vv: Double, l0: Double, l1: Double, l2: Double) {
            if ((n + 1) * 8 > v.size) v = v.copyOf(v.size * 2)
            val o = n * 8
            v[o] = x.toFloat(); v[o+1] = y.toFloat(); v[o+2] = z.toFloat(); v[o+3] = u.toFloat(); v[o+4] = vv.toFloat()
            v[o+5] = l0.toFloat(); v[o+6] = l1.toFloat(); v[o+7] = l2.toFloat(); n++
        }
        fun tri(a: Int, b: Int, c: Int) { if (ni + 3 > ix.size) ix = ix.copyOf(ix.size * 2); ix[ni++] = a; ix[ni++] = b; ix[ni++] = c }
        fun data() = if (n == 0) null else MeshData(v, n, ix, ni)
    }

    /** Decorative grass and flowers on open grass tops (render only; emit -2 = sways at the top). */
    private fun plant(o: Buf, x: Int, y: Int, z: Int) {
        var h = x * 374761393 + z * 668265263; h = (h xor (h ushr 13)) * 1274126177; val r = ((h xor (h ushr 16)) and 0xffff) / 65535.0
        val tile = when { r < .16 -> 96; r < .175 -> 97; r < .19 -> 98; r < .197 -> 99; else -> return }
        val tx = tile and 7; val ty = tile shr 3
        val u0 = tx / 8.0 + .002; val u1 = (tx + 1) / 8.0 - .002; val v0 = 1 - (ty + 1) / ATR + .002; val v1 = 1 - ty / ATR - .002
        val sky = w.skyAt(x, y, z); val hgt = if (tile == 96) .55 + r * 1.6 else .75
        val j = (r * 977 % 1) * .3 - .15
        val cx = x + .5 + j; val cz = z + .5 - j
        for (diag in 0..1) {
            val dx = if (diag == 0) .42 else .42; val dz = if (diag == 0) .42 else -.42
            for (side in 0..1) {
                val n0 = o.n
                o.vert(cx - dx, y.toDouble(), cz - dz, u0, v0, .9, sky, -2.0)
                o.vert(cx + dx, y.toDouble(), cz + dz, u1, v0, .9, sky, -2.0)
                o.vert(cx + dx, y + hgt, cz + dz, u1, v1, .9, sky, -2.0)
                o.vert(cx - dx, y + hgt, cz - dz, u0, v1, .9, sky, -2.0)
                if (side == 0) { o.tri(n0, n0 + 1, n0 + 2); o.tri(n0, n0 + 2, n0 + 3) } else { o.tri(n0, n0 + 2, n0 + 1); o.tri(n0, n0 + 3, n0 + 2) }
            }
        }
    }

    private fun underWater(x: Int, y: Int, z: Int): Boolean {
        for (k in 1..10) { if (y + k >= w.H) return false; val b = w.id(x, y + k, z); if (b == B.WATER) return true; if (b != 0 && B.TRANSP[b] == 0) return false }
        return false
    }

    private fun occ(x: Int, y: Int, z: Int): Int { val b = w.getB(x, y, z); return if (b != 0 && b != B.WATER) 1 else 0 }

    private fun addFace(o: Buf, x: Int, y: Int, z: Int, f: Int, id: Int) {
        val d = FD[f]; val a = f shr 1; val s = if ((f and 1) != 0) -1 else 1; val b = (a + 1) % 3; val c = (a + 2) % 3
        val fc = B.FACE[id]!!
        val tile = if (f == 2) fc[0] else if (f == 3) fc[2] else fc[1]
        val tx = tile and 7; val ty = tile shr 3
        val u0 = tx / 8.0 + .002; val u1 = (tx + 1) / 8.0 - .002; val v0 = 1 - (ty + 1) / ATR + .002; val v1 = 1 - ty / ATR - .002
        val nx = x + d[0]; val ny = y + d[1]; val nz = z + d[2]
        val sky = w.skyAt(nx, ny, nz)
        val shade = if (f == 2) 1.0 else if (f == 3) .55 else if (a == 0) .82 else .7
        // Leaves carry emit = -1: the block shader reads it as "sways in the wind" (no light).
        val emit = if (id == B.LEAVES) -1.0 else B.EMIT[id]
        val order = if (s > 0) ORD_P else ORD_N; val n0 = o.n
        // Under water (water somewhere above within 10 blocks): +2 on the light channel tells the shader to draw caustics.
        val uw = if (underWater(x, y, z)) 2.0 else 0.0
        val base = intArrayOf(x, y, z); val ao = IntArray(4); val pos = IntArray(3)
        for (k in 0 until 4) {
            val i = order[k][0]; val j = order[k][1]
            pos[a] = base[a] + (if (s > 0) 1 else 0); pos[b] = base[b] + i; pos[c] = base[c] + j
            val du = if (i != 0) 1 else -1; val dv = if (j != 0) 1 else -1; val ab = AXV[b]; val ac = AXV[c]
            val s1 = occ(nx + ab[0]*du, ny + ab[1]*du, nz + ab[2]*du)
            val s2 = occ(nx + ac[0]*dv, ny + ac[1]*dv, nz + ac[2]*dv)
            val cr = occ(nx + ab[0]*du + ac[0]*dv, ny + ab[1]*du + ac[1]*dv, nz + ab[2]*du + ac[2]*dv)
            val av = if (s1 != 0 && s2 != 0) 0 else 3 - (s1 + s2 + cr); ao[k] = av
            val uu: Int; val vv: Int
            if (a == 0) { uu = j; vv = i } else { uu = i; vv = j }
            o.vert(pos[0].toDouble(), pos[1].toDouble(), pos[2].toDouble(), if (uu != 0) u1 else u0, if (vv != 0) v1 else v0, shade * AOF[av] + uw, sky, emit)
        }
        if (ao[0] + ao[2] > ao[1] + ao[3]) { o.tri(n0, n0+1, n0+2); o.tri(n0, n0+2, n0+3) } else { o.tri(n0+1, n0+2, n0+3); o.tri(n0+1, n0+3, n0) }
    }

    /** Returns opaque and water/portal meshes of one 16x16 column chunk. */
    fun build(cx: Int, cz: Int): Pair<MeshData?, MeshData?> {
        val o = Buf(); val wq = Buf()
        val x0 = cx * World.CH; val z0 = cz * World.CH
        val wt = B.FACE[B.WATER]!![0]; val wtx = wt and 7; val wty = wt shr 3
        val u0 = wtx / 8.0; val u1 = (wtx + 1) / 8.0; val v0 = 1 - (wty + 1) / ATR; val v1 = 1 - wty / ATR
        for (y in 0 until w.H) for (z in z0 until z0 + World.CH) for (x in x0 until x0 + World.CH) {
            val id = w.id(x, y, z); if (id == 0) continue
            if (id == B.PORTAL) {
                val pn = wq.n
                wq.vert(x.toDouble(), y.toDouble(), z + .5, 6/8.0, 1 - 4/ATR, 1.0, 1.0, .9)
                wq.vert(x + 1.0, y.toDouble(), z + .5, 7/8.0, 1 - 4/ATR, 1.0, 1.0, .9)
                wq.vert(x + 1.0, y + 1.0, z + .5, 7/8.0, 1 - 3/ATR, 1.0, 1.0, .9)
                wq.vert(x.toDouble(), y + 1.0, z + .5, 6/8.0, 1 - 3/ATR, 1.0, 1.0, .9)
                wq.tri(pn, pn+1, pn+2); wq.tri(pn, pn+2, pn+3); continue
            }
            if (id == B.ENDPORTAL) {
                val en = o.n; val ey = y + .8
                o.vert(x.toDouble(), ey, z.toDouble(), 4/8.0, 1 - 5/ATR + .003, 1.0, 1.0, .85)
                o.vert(x.toDouble(), ey, z + 1.0, 4/8.0, 1 - 4/ATR - .003, 1.0, 1.0, .85)
                o.vert(x + 1.0, ey, z + 1.0, 5/8.0, 1 - 4/ATR - .003, 1.0, 1.0, .85)
                o.vert(x + 1.0, ey, z.toDouble(), 5/8.0, 1 - 5/ATR + .003, 1.0, 1.0, .85)
                o.tri(en, en+1, en+2); o.tri(en, en+2, en+3); continue
            }
            if (id == B.WATER) {
                if (y + 1 >= w.H || w.id(x, y + 1, z) == 0) {
                    val n0 = wq.n; val sk = w.skyAt(x, y + 1, z); val yy = y + .9
                    wq.vert(x.toDouble(), yy, z.toDouble(), u0, v0, 1.0, sk, 0.0)
                    wq.vert(x.toDouble(), yy, z + 1.0, u0, v1, 1.0, sk, 0.0)
                    wq.vert(x + 1.0, yy, z + 1.0, u1, v1, 1.0, sk, 0.0)
                    wq.vert(x + 1.0, yy, z.toDouble(), u1, v0, 1.0, sk, 0.0)
                    wq.tri(n0, n0+1, n0+2); wq.tri(n0, n0+2, n0+3)
                }
                continue
            }
            if (id == B.GRASS && w.DIM == 0 && y + 1 < w.H && w.id(x, y + 1, z) == 0) plant(o, x, y + 1, z)
            for (f in 0 until 6) {
                val d = FD[f]; val nb = w.getB(x + d[0], y + d[1], z + d[2])
                if (B.TRANSP[nb] == 0 || nb == id) continue
                addFace(o, x, y, z, f, id)
            }
        }
        return o.data() to wq.data()
    }
}

package com.mintplay.mcultimate.engine

import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream

/** Voxel world: same layout and rules as the episode engine (index x + W*(z + D*y)). */
class World(val W: Int = 128, val D: Int = 128, val H: Int = 64) {
    companion object {
        const val CH = 16
        /** Loads a world baked by tools/bake/world.js. */
        fun load(input: InputStream): World {
            val all = GZIPInputStream(input).readBytes()
            val bb = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN)
            val magic = String(all, 0, 4)
            require(magic == "MUW1") { "bad world file" }
            bb.position(4)
            val w = World(bb.int, bb.int, bb.int)
            bb.get(w.blocks)
            for (i in 0 until w.W * w.D) w.topY[i] = bb.short.toInt()
            w.baseBlocks = w.blocks.copyOf(); w.baseTop = w.topY.copyOf()
            return w
        }
    }

    val NCX = W / CH
    val NCZ = D / CH
    val blocks = ByteArray(W * D * H)
    val topY = IntArray(W * D)
    var baseBlocks: ByteArray = ByteArray(0)
    var baseTop: IntArray = IntArray(0)
    val dirty = BooleanArray(NCX * NCZ) { true }
    val edited = BooleanArray(NCX * NCZ)
    /** 0 overworld, 1 nether, 2 the End, 3 outer islands / mansion forest (per part). */
    var DIM = 0
    /** Episode part (1..5): parts override skyAt differently. */
    var part = 5

    fun id(x: Int, y: Int, z: Int): Int = blocks[x + W * (z + D * y)].toInt() and 0xff

    fun getB(x: Int, y: Int, z: Int): Int {
        if (x < 0 || x >= W || z < 0 || z >= D || y < 0) return B.STONE
        if (y >= H) return 0
        return id(x, y, z)
    }

    fun isSolid(x: Int, y: Int, z: Int) = B.SOLID[getB(x, y, z)] == 1

    fun rawSet(x: Int, y: Int, z: Int, id: Int) {
        if (x < 0 || x >= W || z < 0 || z >= D || y < 0 || y >= H) return
        blocks[x + W * (z + D * y)] = id.toByte()
    }

    fun markDirty(x: Int, z: Int) {
        val cx = x shr 4; val cz = z shr 4
        if (cx < 0 || cz < 0 || cx >= NCX || cz >= NCZ) return
        fun m(i: Int) { dirty[i] = true; edited[i] = true }
        m(cz * NCX + cx)
        if ((x and 15) == 0 && cx > 0) m(cz * NCX + cx - 1)
        if ((x and 15) == 15 && cx < NCX - 1) m(cz * NCX + cx + 1)
        if ((z and 15) == 0 && cz > 0) m((cz - 1) * NCX + cx)
        if ((z and 15) == 15 && cz < NCZ - 1) m((cz + 1) * NCX + cx)
    }

    private fun countsAsTop(id: Int) = id != 0 && id != B.WATER && id != B.LEAVES

    fun recalcTop(x: Int, z: Int) {
        var y = H - 1
        while (y > 0 && !countsAsTop(id(x, y, z))) y--
        topY[x + W * z] = y
    }

    fun setB(x: Int, y: Int, z: Int, id: Int) {
        if (x < 0 || x >= W || z < 0 || z >= D || y < 0 || y >= H) return
        blocks[x + W * (z + D * y)] = id.toByte()
        val k = x + W * z
        if (countsAsTop(id)) { if (y > topY[k]) topY[k] = y } else if (y >= topY[k]) recalcTop(x, z)
        markDirty(x, z)
    }

    /** Sky exposure used for block lighting (1 = open sky). */
    fun skyAt(x: Int, y: Int, z: Int): Double {
        if (part == 2) { if (DIM == 1) return 1.0 } else if (part >= 3) { if (DIM >= 1) return 1.0 }
        if (x < 0 || x >= W || z < 0 || z >= D) return 1.0
        val d = topY[x + W * z] - y
        return if (d < 0) 1.0 else maxOf(.06, 1.0 - d * .18)
    }

    /** Start-of-episode blocks/tops of the other dimensions (index = DIM), baked as <part>.d<N>.muw. */
    val dimBase = arrayOfNulls<Pair<ByteArray, IntArray>>(5)
    private val dimStore = arrayOfNulls<Pair<ByteArray, IntArray>>(5)

    fun loadDim(d: Int, input: InputStream) { val w = load(input); dimBase[d] = w.blocks to w.topY }

    /** setDim: keeps the edits of the dimension being left and restores (or starts) the other one. */
    fun setDim(d: Int) {
        if (d == DIM) return
        dimStore[DIM] = blocks.copyOf() to topY.copyOf()
        DIM = d
        val st = dimStore[d] ?: dimBase[d]
        if (st != null) { st.first.copyInto(blocks); st.second.copyInto(topY) }
        dirty.fill(true); edited.fill(true)
    }

    /** The kept other dimensions; the stored arrays are never written again, so sharing them is safe. */
    fun stores() = dimStore.copyOf()

    /** Puts back a saved state and marks only the chunks that differ. */
    fun restore(d: Int, b: ByteArray, top: IntArray, st: Array<Pair<ByteArray, IntArray>?>) {
        if (d != DIM) dirty.fill(true) else for (z in 0 until D) for (x in 0 until W) {
            if (topY[x + W * z] != top[x + W * z]) { for (dx in -1..1) for (dz in -1..1) markDirty(x + dx, z + dz); continue }
            for (y in 0 until H) { val i = x + W * (z + D * y); if (blocks[i] != b[i]) { for (dx in -1..1) for (dz in -1..1) markDirty(x + dx, z + dz); break } }
        }
        DIM = d; b.copyInto(blocks); top.copyInto(topY); st.copyInto(dimStore)
    }

    fun resetToBase() { DIM = 0; dimStore.fill(null); baseBlocks.copyInto(blocks); baseTop.copyInto(topY); dirty.fill(true) }
}

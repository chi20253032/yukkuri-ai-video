package com.mintplay.mcultimate.engine

import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.IdentityHashMap
import java.util.concurrent.Executors
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Copies a live [Sim] with everything it reaches, including the suspended script coroutine, so a seek can start from a
 * saved moment instead of replaying the episode from 0. The world, particles, JSON and GPU meshes are shared, not copied.
 * A type it does not know throws [Unsupported]; the caller then simply keeps the slower full replay.
 */
class GraphCopy {
    class Unsupported(m: String) : Exception(m)
    private class Info(val fields: Array<Field>, val statics: Array<Field>)
    companion object {
        private val infos = HashMap<Class<*>, Info>()
        private val unsafe: Any; private val alloc: java.lang.reflect.Method
        init {
            val c = Class.forName("sun.misc.Unsafe"); val f = c.getDeclaredField("theUnsafe"); f.isAccessible = true
            unsafe = f.get(null)!!; alloc = c.getMethod("allocateInstance", Class::class.java)
        }
        private fun info(c: Class<*>): Info = infos.getOrPut(c) {
            val fs = ArrayList<Field>(); var k: Class<*>? = c
            while (k != null && k != Any::class.java) {
                if (k.name.startsWith("java.")) throw Unsupported(c.name)
                for (f in k.declaredFields) if (!Modifier.isStatic(f.modifiers)) { f.isAccessible = true; fs.add(f) }
                k = k.superclass
            }
            Info(fs.toTypedArray(), c.declaredFields.filter { Modifier.isStatic(it.modifiers) && it.type.isAssignableFrom(c) && !it.type.isPrimitive }.onEach { it.isAccessible = true }.toTypedArray())
        }
    }

    private val map = IdentityHashMap<Any, Any>()
    private val todo = ArrayDeque<() -> Unit>()

    private fun shared(o: Any): Boolean = o is String || o is Number || o is Boolean || o is Char || o is Enum<*> || o is Class<*> ||
        o is World || o is Fx || o is Particles || o is Geo || o is GlMesh || o is org.json.JSONObject || o is org.json.JSONArray

    @Suppress("UNCHECKED_CAST")
    private fun cp(o: Any?): Any? {
        if (o == null || shared(o)) return o
        map[o]?.let { return it }
        val c = o.javaClass
        if (c.isArray) return when (o) {
            is DoubleArray -> o.clone(); is IntArray -> o.clone(); is FloatArray -> o.clone(); is ByteArray -> o.clone(); is BooleanArray -> o.clone(); is LongArray -> o.clone()
            is Array<*> -> { val a = java.lang.reflect.Array.newInstance(c.componentType!!, o.size) as Array<Any?>; map[o] = a; todo.add { for (i in o.indices) a[i] = cp(o[i]) }; return a }
            else -> throw Unsupported(c.name)
        }.also { map[o] = it }
        when (c.name) {
            "java.util.ArrayList" -> { val s = o as ArrayList<Any?>; val a = ArrayList<Any?>(s.size); map[o] = a; todo.add { for (x in s) a.add(cp(x)) }; return a }
            "java.util.Arrays\$ArrayList", "java.util.Collections\$SingletonList" -> {
                // read-only lists from listOf(): same type is not required, only the order
                val s = o as List<Any?>; val a = arrayOfNulls<Any?>(s.size); val l = java.util.Arrays.asList(*a) as MutableList<Any?>; map[o] = l
                todo.add { for (i in s.indices) l[i] = cp(s[i]) }; return l }
            "java.util.HashMap", "java.util.LinkedHashMap" -> {
                val s = o as Map<Any?, Any?>; val m: MutableMap<Any?, Any?> = if (c.name.endsWith("LinkedHashMap")) LinkedHashMap() else HashMap()
                map[o] = m; for (k in s.keys) if (k != null && !shared(k)) throw Unsupported("map key " + k.javaClass.name)
                todo.add { for ((k, v) in s) m[k] = cp(v) }; return m }
            "java.util.HashSet", "java.util.LinkedHashSet" -> {
                val s = o as Set<Any?>; for (k in s) if (k != null && !shared(k)) throw Unsupported("set item " + k.javaClass.name)
                val m: MutableSet<Any?> = if (c.name.endsWith("LinkedHashSet")) LinkedHashSet(s) else HashSet(s); map[o] = m; return m }
        }
        val inf = info(c)
        // singletons (Kotlin objects, empty contexts) stay themselves
        for (f in inf.statics) if (f.get(null) === o) { map[o] = o; return o }
        val n = alloc.invoke(unsafe, c)!!; map[o] = n
        todo.add {
            for (f in inf.fields) when (f.type) {
                java.lang.Double.TYPE -> f.setDouble(n, f.getDouble(o)); Integer.TYPE -> f.setInt(n, f.getInt(o)); java.lang.Boolean.TYPE -> f.setBoolean(n, f.getBoolean(o))
                java.lang.Float.TYPE -> f.setFloat(n, f.getFloat(o)); java.lang.Long.TYPE -> f.setLong(n, f.getLong(o)); java.lang.Byte.TYPE -> f.setByte(n, f.getByte(o))
                java.lang.Short.TYPE -> f.setShort(n, f.getShort(o)); Character.TYPE -> f.setChar(n, f.getChar(o))
                else -> { val v = f.get(o); try { f.set(n, cp(v)) } catch (e: Unsupported) { throw Unsupported(c.name + "." + f.name + " <- " + e.message) } }
            }
        }
        return n
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> copy(o: T): T { val r = cp(o) as T; while (todo.isNotEmpty()) todo.removeLast()(); return r }
}

/** List iteration for script loops that wait inside: java.util iterators cannot be copied by [GraphCopy], this one can. */
class Each<T>(private val l: List<T>) : Iterator<T> { private var i = 0; override fun hasNext() = i < l.size; override fun next() = l[i++] }
fun <T> List<T>.each() = Each(this)

/** Saved moments of one episode run, taken every [every] seconds of episode time. */
class Rewind(val every: Double) {
    private class WorldState(val dim: Int, blocks: ByteArray, val top: IntArray, val stores: Array<Pair<ByteArray, IntArray>?>) {
        private val size = blocks.size
        @Volatile private var raw: ByteArray? = blocks; @Volatile private var packed: ByteArray? = null
        fun pack() {
            val src = raw ?: return; val d = Deflater(1); d.setInput(src); d.finish()
            val out = java.io.ByteArrayOutputStream(64 * 1024); val buf = ByteArray(32 * 1024)
            while (!d.finished()) out.write(buf, 0, d.deflate(buf)); d.end(); packed = out.toByteArray(); raw = null
        }
        fun blocks(): ByteArray { raw?.let { return it }; val r = ByteArray(size); val i = Inflater(); i.setInput(packed!!); var n = 0; while (n < size) { val k = i.inflate(r, n, size - n); if (k <= 0) break; n += k }; i.end(); return r }
    }
    private class Snap(val t: Double, val sim: Sim, val world: WorldState)
    private val snaps = ArrayList<Snap>()
    private val packer = Executors.newSingleThreadExecutor { Thread(it, "rewind-pack").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    var error: String? = null; private set
    /** Moments that could not be saved (a script held a type we cannot copy); they are tried again shortly after. */
    val skipped = LinkedHashSet<String>()
    private var retryAt = 0.0
    val count get() = snaps.size

    /** Call after each step: saves the moment when the next multiple of [every] is reached for the first time. */
    fun offer(s: Sim) {
        if (error != null) return
        val want = ((snaps.lastOrNull()?.t ?: 0.0) / every).let { Math.floor(it + 1e-6) + 1 } * every
        if (s.simT < want || s.simT < retryAt) return
        val hook = s.sfxHook; s.sfxHook = null
        try {
            val c = GraphCopy().copy(s); val w = s.world
            val ws = WorldState(w.DIM, w.blocks.copyOf(), w.topY.copyOf(), w.stores())
            snaps.add(Snap(s.simT, c, ws)); packer.execute { ws.pack() }
        } catch (e: GraphCopy.Unsupported) { skipped.add(e.message ?: "?"); retryAt = s.simT + 1
        } catch (e: Throwable) { error = e.toString(); snaps.clear() } finally { s.sfxHook = hook }
    }

    /** Latest saved time not after [t], or -1. */
    fun best(t: Double): Double = snaps.lastOrNull { it.t <= t }?.t ?: -1.0

    /** Puts the shared world back to the best moment before [t] and returns a fresh simulation that continues from it. */
    fun restore(t: Double): Sim? {
        val sn = snaps.lastOrNull { it.t <= t } ?: return null
        return try {
            val s = GraphCopy().copy(sn.sim); s.world.restore(sn.world.dim, sn.world.blocks(), sn.world.top, sn.world.stores); s
        } catch (e: Throwable) { error = e.toString(); snaps.clear(); null }
    }
    fun close() { packer.shutdownNow(); snaps.clear() }
}

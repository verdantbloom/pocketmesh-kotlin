package bar.verdantbloom.mesh.core

/** A growing list of ints without boxing. */
internal class Ints(capacity: Int = 16) {
    private var data = IntArray(maxOf(4, capacity))
    var size = 0
        private set

    fun add(value: Int) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = value
    }

    operator fun get(i: Int) = data[i]
    operator fun set(i: Int, value: Int) {
        data[i] = value
    }

    fun toArray() = data.copyOf(size)
}

/** Maps pairs of vertices, in either order, to ints. Open addressing, no boxing. */
internal class PairMap(expected: Int) {
    private var keys = LongArray(Integer.highestOneBit(maxOf(8, expected) * 2 - 1) * 2) { EMPTY }
    private var values = IntArray(keys.size)
    private var size = 0

    /** -1 when absent. */
    operator fun get(a: Int, b: Int): Int {
        val slot = slot(key(a, b))
        return if (keys[slot] == EMPTY) -1 else values[slot]
    }

    operator fun set(a: Int, b: Int, value: Int) {
        if (size * 2 >= keys.size) grow()
        val key = key(a, b)
        val slot = slot(key)
        if (keys[slot] == EMPTY) size++
        keys[slot] = key
        values[slot] = value
    }

    private fun slot(key: Long): Int {
        val h = key * -7046029254386353131L
        var i = (h xor (h ushr 32)).toInt() and (keys.size - 1)
        while (keys[i] != EMPTY && keys[i] != key) i = (i + 1) and (keys.size - 1)
        return i
    }

    private fun grow() {
        val (oldKeys, oldValues) = keys to values
        keys = LongArray(oldKeys.size * 2) { EMPTY }
        values = IntArray(keys.size)
        for (i in oldKeys.indices) if (oldKeys[i] != EMPTY) slot(oldKeys[i]).let {
            keys[it] = oldKeys[i]
            values[it] = oldValues[i]
        }
    }

    companion object {
        private const val EMPTY = -1L
        fun key(a: Int, b: Int) = (minOf(a, b).toLong() shl 32) or maxOf(a, b).toLong()
    }
}

/** The values of the listed corners, [size] numbers each. */
internal fun DoubleArray.pick(from: IntArray, size: Int) = DoubleArray(from.size * size) { this[from[it / size] * size + it % size] }

internal fun IntArray.pick(from: IntArray) = IntArray(from.size) { this[from[it]] }

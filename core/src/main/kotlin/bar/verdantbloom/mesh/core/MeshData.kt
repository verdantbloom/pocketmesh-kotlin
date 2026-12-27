package bar.verdantbloom.mesh.core

import java.util.TreeMap

/** Attributes of listed edges. Pairs have the smaller vertex first and are sorted. */
class EdgeAttrs(val edges: IntArray, val crease: DoubleArray?, val sharp: IntArray?, val seam: IntArray?) {
    /** Moves each entry to the edges that [expand] emits for its pair. Later duplicates are dropped. */
    internal fun map(expand: (a: Int, b: Int, emit: (Int, Int) -> Unit) -> Unit): EdgeAttrs {
        val from = TreeMap<Long, Int>()
        for (i in 0 until edges.size / 2) {
            expand(edges[2 * i], edges[2 * i + 1]) { a, b -> from.putIfAbsent(PairMap.key(a, b), i) }
        }
        val source = from.values.toIntArray()
        val pairs = IntArray(source.size * 2)
        from.keys.forEachIndexed { i, key ->
            pairs[2 * i] = (key shr 32).toInt()
            pairs[2 * i + 1] = key.toInt()
        }
        return EdgeAttrs(pairs, crease?.pick(source, 1), sharp?.pick(source), seam?.pick(source))
    }
}

/**
 * A mesh as the shared format stores it. The arrays must not be changed after construction, so states of
 * the undo history can share them.
 */
class MeshData private constructor(
    val positions: DoubleArray,
    val faceSizes: IntArray,
    val corners: IntArray,
    val faceMaterial: IntArray?,
    val faceSmooth: IntArray?,
    val looseEdges: IntArray?,
    val edgeAttrs: EdgeAttrs?,
    /** Two per corner. */
    val uv0: DoubleArray?,
    /** Four per corner. */
    val color0: DoubleArray?,
    knownTopology: Lazy<Topology>?,
) {
    constructor(
        positions: DoubleArray,
        faceSizes: IntArray,
        corners: IntArray,
        faceMaterial: IntArray? = null,
        faceSmooth: IntArray? = null,
        looseEdges: IntArray? = null,
        edgeAttrs: EdgeAttrs? = null,
        uv0: DoubleArray? = null,
        color0: DoubleArray? = null,
    ) : this(positions, faceSizes, corners, faceMaterial, faceSmooth, looseEdges, edgeAttrs, uv0, color0, null)

    val vertexCount get() = positions.size / 3
    val faceCount get() = faceSizes.size

    private val lazyTopology = knownTopology ?: lazy { Topology(vertexCount, faceSizes, corners, looseEdges) }
    val topology by lazyTopology

    /** The same mesh with its vertices elsewhere. Shares everything else. */
    fun withPositions(moved: DoubleArray): MeshData {
        require(moved.size == positions.size)
        return MeshData(moved, faceSizes, corners, faceMaterial, faceSmooth, looseEdges, edgeAttrs, uv0, color0, lazyTopology)
    }

    companion object {
        /** An axis-aligned cube around the origin. */
        fun cube(size: Double): MeshData {
            val h = size / 2
            return MeshData(
                doubleArrayOf(
                    -h, -h, -h, h, -h, -h, h, h, -h, -h, h, -h,
                    -h, -h, h, h, -h, h, h, h, h, -h, h, h,
                ),
                IntArray(6) { 4 },
                intArrayOf(0, 3, 2, 1, 4, 5, 6, 7, 0, 1, 5, 4, 1, 2, 6, 5, 2, 3, 7, 6, 3, 0, 4, 7),
            )
        }
    }
}

/** Edges and adjacency derived from the corner list. */
class Topology internal constructor(vertexCount: Int, faceSizes: IntArray, corners: IntArray, looseEdges: IntArray?) {
    /** First corner of each face, plus the total at the end. */
    val starts = IntArray(faceSizes.size + 1)
    val cornerFace = IntArray(corners.size)

    /** Edge from a corner to the next corner of its face. */
    val cornerEdge = IntArray(corners.size)

    /** Two vertices per edge, in the direction of the first corner that uses it. */
    val edges: IntArray

    /** Edges below this number belong to a face; the rest are loose. */
    val faceEdges: Int

    /** Number of faces on each edge. */
    val uses: IntArray

    /** First and second corner on each edge, or -1. */
    val first: IntArray
    val second: IntArray

    /** True when every edge has exactly two faces, which run along it in opposite directions. */
    val closed: Boolean
    private val byPair = PairMap(corners.size / 2 + (looseEdges?.size ?: 0) / 2)

    val edgeCount get() = uses.size

    init {
        val ends = Ints(corners.size)
        val count = Ints(corners.size / 2)
        val one = Ints(corners.size / 2)
        val two = Ints(corners.size / 2)
        fun edgeOf(a: Int, b: Int): Int {
            require(a in 0 until vertexCount && b in 0 until vertexCount)
            val known = byPair[a, b]
            if (known >= 0) return known
            val e = count.size
            byPair[a, b] = e
            ends.add(a)
            ends.add(b)
            count.add(0)
            one.add(-1)
            two.add(-1)
            return e
        }
        var c = 0
        for (f in faceSizes.indices) {
            starts[f] = c
            val end = c + faceSizes[f]
            while (c < end) {
                val e = edgeOf(corners[c], corners[if (c + 1 < end) c + 1 else starts[f]])
                cornerFace[c] = f
                cornerEdge[c] = e
                if (count[e] == 0) one[e] = c else if (count[e] == 1) two[e] = c
                count[e] = count[e] + 1
                c++
            }
        }
        starts[faceSizes.size] = c
        faceEdges = count.size
        looseEdges?.let { for (i in it.indices step 2) edgeOf(it[i], it[i + 1]) }
        edges = ends.toArray()
        uses = count.toArray()
        first = one.toArray()
        second = two.toArray()
        closed = faceSizes.isNotEmpty() && (0 until faceEdges).all { uses[it] == 2 && corners[first[it]] != corners[second[it]] }
    }

    /** The edge between two vertices, or -1. */
    fun edgeBetween(a: Int, b: Int) = byPair[a, b]

    fun nextCorner(c: Int): Int = cornerFace[c].let { if (c + 1 < starts[it + 1]) c + 1 else starts[it] }
    fun previousCorner(c: Int): Int = cornerFace[c].let { if (c > starts[it]) c - 1 else starts[it + 1] - 1 }

    /**
     * Joins the corners at each vertex that can reach one another by stepping across edges with exactly two
     * faces for which [crossable] holds. Returns one representative corner per corner.
     */
    internal fun cornerFans(corners: IntArray, crossable: (edge: Int) -> Boolean = { true }): IntArray {
        val parent = IntArray(corners.size) { it }
        fun find(start: Int): Int {
            var c = start
            while (parent[c] != c) {
                parent[c] = parent[parent[c]]
                c = parent[c]
            }
            return c
        }
        for (e in 0 until faceEdges) {
            if (uses[e] != 2 || !crossable(e)) continue
            val a = first[e]
            val b = second[e]
            val same = corners[a] == corners[b]
            parent[find(a)] = find(if (same) b else nextCorner(b))
            parent[find(nextCorner(a))] = find(if (same) nextCorner(b) else b)
        }
        return IntArray(parent.size) { find(it) }
    }
}

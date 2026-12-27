package bar.verdantbloom.mesh.core

private const val NONE = -1

/**
 * The structure that tools change: vertices, edges, loops (a face corner each) and faces in flat arrays, tied
 * together by three kinds of cycle. "Disk" is the edges around a vertex, "loop" the corners around a face,
 * "radial" the loops around an edge. It holds n-gons, wire edges and edges with any number of faces.
 *
 * All tools go through the make and kill functions, so the cycles are maintained in this file only. A killed
 * element leaves a dead slot; [toMesh] leaves those out.
 */
class EditMesh {
    private var vertSlots = 0
    private var edgeSlots = 0
    private var loopSlots = 0
    private var faceSlots = 0

    private var co = DoubleArray(0)
    private var vertDead = BooleanArray(0)
    private var vertEdge = IntArray(0)

    /** Two vertices per edge. */
    private var edgeVert = IntArray(0)

    /** Next and previous edge around each end: entry 2 * e + side. */
    private var diskNext = IntArray(0)
    private var diskPrev = IntArray(0)
    private var edgeLoop = IntArray(0)
    private var edgeDead = BooleanArray(0)

    /** Entry in the source mesh's edge attributes, or -1. */
    private var edgeAttr = IntArray(0)

    private var loopVert = IntArray(0)
    private var loopEdge = IntArray(0)
    private var loopFace = IntArray(0)
    private var loopNext = IntArray(0)
    private var loopPrev = IntArray(0)
    private var radialNext = IntArray(0)
    private var radialPrev = IntArray(0)

    /** Corner of the source mesh whose values this loop has. */
    private var loopSource = IntArray(0)

    private var faceLoop = IntArray(0)
    private var faceLen = IntArray(0)

    /** Face of the source mesh whose values this face has. */
    private var faceSource = IntArray(0)

    fun hasVert(v: Int) = v in 0 until vertSlots && !vertDead[v]
    fun hasEdge(e: Int) = e in 0 until edgeSlots && !edgeDead[e]
    fun hasFace(f: Int) = f in 0 until faceSlots && faceLen[f] > 0

    fun verts() = (0 until vertSlots).filter { !vertDead[it] }
    fun edges() = (0 until edgeSlots).filter { !edgeDead[it] }
    fun faces() = (0 until faceSlots).filter { faceLen[it] > 0 }

    fun position(v: Int) = co.point(v)

    /** Loops of a face, in order. */
    fun loopsOf(f: Int) = cycle(faceLoop[f]) { loopNext[it] }
    fun vertsOf(f: Int) = loopsOf(f).map { loopVert[it] }

    /** Loops that run along an edge, one for each of its faces. */
    fun loopsAround(e: Int) = cycle(edgeLoop[e]) { radialNext[it] }
    fun edgesAt(v: Int) = cycle(vertEdge[v]) { diskNext[end(it, v)] }
    fun edgeOfLoop(l: Int) = loopEdge[l]
    fun faceOfLoop(l: Int) = loopFace[l]

    fun findEdge(a: Int, b: Int): Int {
        val first = vertEdge[a]
        if (first == NONE) return NONE
        var e = first
        do {
            if (edgeVert[2 * e] == b || edgeVert[2 * e + 1] == b) return e
            e = diskNext[end(e, a)]
        } while (e != first)
        return NONE
    }

    fun makeVert(p: Vec3): Int {
        val v = vertSlots++
        co = co.grown(3 * v + 3)
        vertDead = vertDead.grown(v + 1)
        vertEdge = vertEdge.grown(v + 1)
        for (k in 0..2) co[3 * v + k] = p[k]
        vertEdge[v] = NONE
        return v
    }

    /** Returns the edge between two vertices, making it when there is none: two edges never share a pair. */
    fun makeEdge(a: Int, b: Int): Int {
        require(a != b && hasVert(a) && hasVert(b)) { "no edge can join $a and $b" }
        val existing = findEdge(a, b)
        if (existing != NONE) return existing
        val e = edgeSlots++
        edgeVert = edgeVert.grown(2 * e + 2)
        diskNext = diskNext.grown(2 * e + 2)
        diskPrev = diskPrev.grown(2 * e + 2)
        edgeLoop = edgeLoop.grown(e + 1)
        edgeDead = edgeDead.grown(e + 1)
        edgeAttr = edgeAttr.grown(e + 1)
        edgeVert[2 * e] = a
        edgeVert[2 * e + 1] = b
        edgeLoop[e] = NONE
        edgeAttr[e] = NONE
        for (side in 0..1) {
            val v = edgeVert[2 * e + side]
            val at = 2 * e + side
            val first = vertEdge[v]
            if (first == NONE) {
                vertEdge[v] = e
                diskNext[at] = e
                diskPrev[at] = e
            } else {
                val last = diskPrev[end(first, v)]
                diskNext[end(last, v)] = e
                diskPrev[at] = last
                diskNext[at] = first
                diskPrev[end(first, v)] = e
            }
        }
        return e
    }

    /**
     * Makes a face, and the edges it still needs. It takes the values of the source mesh's face [source], and
     * its corners those of the corners [sources].
     */
    fun makeFace(verts: List<Int>, source: Int, sources: List<Int>): Int {
        require(verts.size >= 3 && verts.toSet().size == verts.size) { "a face needs 3 or more different vertices" }
        require(sources.size == verts.size)
        val n = verts.size
        val edges = IntArray(n) { makeEdge(verts[it], verts[(it + 1) % n]) }
        val f = faceSlots++
        faceLoop = faceLoop.grown(f + 1)
        faceLen = faceLen.grown(f + 1)
        faceSource = faceSource.grown(f + 1)
        val start = loopSlots
        loopSlots += n
        loopVert = loopVert.grown(loopSlots)
        loopEdge = loopEdge.grown(loopSlots)
        loopFace = loopFace.grown(loopSlots)
        loopNext = loopNext.grown(loopSlots)
        loopPrev = loopPrev.grown(loopSlots)
        radialNext = radialNext.grown(loopSlots)
        radialPrev = radialPrev.grown(loopSlots)
        loopSource = loopSource.grown(loopSlots)
        faceLoop[f] = start
        faceLen[f] = n
        faceSource[f] = source
        for (i in 0 until n) {
            val l = start + i
            val e = edges[i]
            loopVert[l] = verts[i]
            loopEdge[l] = e
            loopFace[l] = f
            loopSource[l] = sources[i]
            loopNext[l] = start + (i + 1) % n
            loopPrev[l] = start + (i + n - 1) % n
            val first = edgeLoop[e]
            if (first == NONE) {
                edgeLoop[e] = l
                radialNext[l] = l
                radialPrev[l] = l
            } else {
                val last = radialPrev[first]
                radialNext[last] = l
                radialPrev[l] = last
                radialNext[l] = first
                radialPrev[first] = l
            }
        }
        return f
    }

    /** Removes a face. Its edges and vertices stay. */
    fun killFace(f: Int) {
        require(hasFace(f)) { "there is no face $f" }
        for (l in loopsOf(f)) {
            val e = loopEdge[l]
            val next = radialNext[l]
            val previous = radialPrev[l]
            radialNext[previous] = next
            radialPrev[next] = previous
            if (edgeLoop[e] == l) edgeLoop[e] = if (next == l) NONE else next
            loopFace[l] = NONE
        }
        faceLen[f] = 0
    }

    /** Removes an edge that no face uses. */
    fun killEdge(e: Int) {
        require(hasEdge(e) && edgeLoop[e] == NONE) { "edge $e is missing or in use" }
        for (side in 0..1) {
            val v = edgeVert[2 * e + side]
            val next = diskNext[2 * e + side]
            val previous = diskPrev[2 * e + side]
            diskNext[end(previous, v)] = next
            diskPrev[end(next, v)] = previous
            if (vertEdge[v] == e) vertEdge[v] = if (next == e) NONE else next
        }
        edgeDead[e] = true
    }

    /** Removes a vertex that no edge uses. */
    fun killVert(v: Int) {
        require(hasVert(v) && vertEdge[v] == NONE) { "vertex $v is missing or in use" }
        vertDead[v] = true
    }

    fun faceSource(f: Int) = faceSource[f]
    fun loopSource(l: Int) = loopSource[l]
    fun vertOfLoop(l: Int) = loopVert[l]

    fun copyEdgeAttributes(from: Int, to: Int) {
        edgeAttr[to] = edgeAttr[from]
    }

    /** The file form. [source] is the mesh this one was made from; attributes are taken from it. */
    fun toMesh(source: MeshData): MeshData {
        val index = IntArray(vertSlots)
        val verts = verts()
        verts.forEachIndexed { i, v -> index[v] = i }
        val faces = faces()
        val loops = faces.flatMap(::loopsOf)
        val corners = IntArray(loops.size) { loopSource[loops[it]] }
        val material = IntArray(faces.size) { faceSource[faces[it]] }
        val loose = edges().filter { edgeLoop[it] == NONE }
        return MeshData(
            co.pick(verts.toIntArray(), 3),
            IntArray(faces.size) { faceLen[faces[it]] },
            IntArray(loops.size) { index[loopVert[loops[it]]] },
            source.faceMaterial?.pick(material),
            source.faceSmooth?.pick(material),
            if (source.looseEdges == null && loose.isEmpty()) null
            else loose.flatMap { listOf(index[edgeVert[2 * it]], index[edgeVert[2 * it + 1]]) }.toIntArray(),
            source.edgeAttrs?.let { a ->
                val listed = edges().filter { edgeAttr[it] != NONE }
                    .sortedBy { PairMap.key(index[edgeVert[2 * it]], index[edgeVert[2 * it + 1]]) }
                val from = IntArray(listed.size) { edgeAttr[listed[it]] }
                val pairs = listed.flatMap { listOf(index[edgeVert[2 * it]], index[edgeVert[2 * it + 1]]).sorted() }
                EdgeAttrs(pairs.toIntArray(), a.crease?.pick(from, 1), a.sharp?.pick(from), a.seam?.pick(from))
            },
            source.uv0?.pick(corners, 2),
            source.color0?.pick(corners, 4),
        )
    }

    /** Checks every link of the structure and returns what is broken. Used after each operator in the tests. */
    fun validate(): List<String> {
        val out = ArrayList<String>()
        fun check(ok: Boolean, message: () -> String) {
            if (!ok && out.size < 20) out += message()
        }

        /** Members of a cycle, or null when it does not close. */
        fun walk(first: Int, limit: Int, step: (Int) -> Int): List<Int>? {
            val seen = LinkedHashSet<Int>()
            var i = first
            do {
                if (i < 0 || seen.size > limit || !seen.add(i)) return null
                i = step(i)
            } while (i != first)
            return seen.toList()
        }

        val inDisks = IntArray(edgeSlots)
        for (v in verts()) {
            check(position(v).run { x.isFinite() && y.isFinite() && z.isFinite() }) { "vertex $v has a non-finite coordinate" }
            if (vertEdge[v] == NONE) continue
            val disk = walk(vertEdge[v], edgeSlots) { diskNext[end(it, v)] }
            check(disk != null) { "the disk cycle of vertex $v does not close" }
            for (e in disk.orEmpty()) {
                check(hasEdge(e)) { "vertex $v refers to the dead edge $e" }
                check(edgeVert[2 * e] == v || edgeVert[2 * e + 1] == v) { "edge $e is in the disk of $v but does not touch it" }
                check(diskPrev[end(diskNext[end(e, v)], v)] == e) { "disk links of $e at $v are not inverse" }
                inDisks[e]++
            }
        }
        val pairs = HashSet<Long>()
        val inRadials = IntArray(loopSlots)
        for (e in edges()) {
            val a = edgeVert[2 * e]
            val b = edgeVert[2 * e + 1]
            check(a != b && hasVert(a) && hasVert(b)) { "edge $e has bad ends" }
            check(inDisks[e] == 2) { "edge $e is not in the disk of both its ends" }
            check(pairs.add(PairMap.key(a, b))) { "two edges join $a and $b" }
            if (edgeLoop[e] == NONE) continue
            val radial = walk(edgeLoop[e], loopSlots) { radialNext[it] }
            check(radial != null) { "the radial cycle of edge $e does not close" }
            for (l in radial.orEmpty()) {
                check(loopEdge[l] == e) { "loop $l is in the radial cycle of the wrong edge" }
                check(loopFace[l] != NONE) { "edge $e refers to a loop of a dead face" }
                check(radialPrev[radialNext[l]] == l) { "radial links of loop $l are not inverse" }
                inRadials[l]++
            }
        }
        for (f in faces()) {
            val loops = walk(faceLoop[f], loopSlots) { loopNext[it] }
            check(loops?.size == faceLen[f] && faceLen[f] >= 3) { "face $f does not have ${faceLen[f]} corners" }
            if (loops == null) continue
            check(loops.map { loopVert[it] }.toSet().size == loops.size) { "face $f repeats a vertex" }
            for (l in loops) {
                val e = loopEdge[l]
                check(loopFace[l] == f) { "loop $l names the wrong face" }
                check(hasEdge(e)) { "loop $l refers to a dead edge" }
                check(loopPrev[loopNext[l]] == l) { "links of loop $l are not inverse" }
                check(setOf(edgeVert[2 * e], edgeVert[2 * e + 1]) == setOf(loopVert[l], loopVert[loopNext[l]])) {
                    "the edge of loop $l does not join its ends"
                }
                check(inRadials[l] == 1) { "loop $l is not exactly once in a radial cycle" }
            }
        }
        return out
    }

    /** Position of the links of [e] that belong to its end [v]. */
    private fun end(e: Int, v: Int) = if (edgeVert[2 * e] == v) 2 * e else 2 * e + 1

    private inline fun cycle(first: Int, next: (Int) -> Int): List<Int> {
        if (first == NONE) return emptyList()
        val out = ArrayList<Int>(4)
        var i = first
        do {
            out += i
            i = next(i)
        } while (i != first)
        return out
    }

    companion object {
        /** Vertices and faces get the numbers they have in [mesh]. */
        fun of(mesh: MeshData): EditMesh {
            val out = EditMesh()
            for (v in 0 until mesh.vertexCount) out.makeVert(mesh.positions.point(v))
            var c = 0
            for ((f, n) in mesh.faceSizes.withIndex()) {
                out.makeFace(List(n) { mesh.corners[c + it] }, f, List(n) { c + it })
                c += n
            }
            mesh.looseEdges?.let { for (i in it.indices step 2) out.makeEdge(it[i], it[i + 1]) }
            mesh.edgeAttrs?.edges?.let {
                for (i in it.indices step 2) {
                    val e = out.findEdge(it[i], it[i + 1])
                    if (e != NONE) out.edgeAttr[e] = i / 2
                }
            }
            return out
        }

        private fun room(size: Int, needed: Int) = maxOf(needed, 2 * size, 16)
        private fun IntArray.grown(needed: Int) = if (needed <= size) this else copyOf(room(size, needed))
        private fun DoubleArray.grown(needed: Int) = if (needed <= size) this else copyOf(room(size, needed))
        private fun BooleanArray.grown(needed: Int) = if (needed <= size) this else copyOf(room(size, needed))
    }
}

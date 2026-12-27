package bar.verdantbloom.mesh.core

/**
 * Extrudes faces as regions, in place. Each region of faces joined by edges gets new vertices at the old
 * positions, and a quad along every edge of its outline. Moving the new faces is up to the caller.
 *
 * A region that touches no other face, such as a single quad, keeps its old faces turned over, so that moving
 * the new ones gives a closed solid.
 *
 * Returns the new faces that took the place of [faces].
 */
fun EditMesh.extrude(faces: Collection<Int>): List<Int> {
    val selected = faces.toSet()
    val tops = ArrayList<Int>()
    val oldEdges = LinkedHashSet<Int>()
    val oldVerts = LinkedHashSet<Int>()

    class Old(val face: Int) {
        val loops = loopsOf(face)
        val verts = loops.map(::vertOfLoop)
        val edges = loops.map(::edgeOfLoop)
        val sources = loops.map(::loopSource)
        val source = faceSource(face)
    }

    /** A side of the region: corner [i] of [old] and the one after it. */
    class Side(val old: Old, val i: Int) {
        val j = (i + 1) % old.verts.size
    }

    for (region in regions(selected)) {
        val copies = HashMap<Int, Int>()
        fun copy(v: Int) = copies.getOrPut(v) { makeVert(position(v)) }
        val old = region.map { Old(it) }
        // Everything is decided before anything changes, because new faces would alter the answers.
        val outline = old.flatMap { o ->
            o.loops.indices.filter { i -> loopsAround(o.edges[i]).none { it != o.loops[i] && faceOfLoop(it) in selected } }.map { Side(o, it) }
        }
        val attached = outline.any { loopsAround(it.old.edges[it.i]).size > 1 }
        for (o in old) {
            val top = makeFace(o.verts.map(::copy), o.source, o.sources)
            tops += top
            loopsOf(top).forEachIndexed { i, l -> copyEdgeAttributes(o.edges[i], edgeOfLoop(l)) }
            oldEdges += o.edges
            oldVerts += o.verts
        }
        for (s in outline) {
            val o = s.old
            makeFace(
                listOf(o.verts[s.i], o.verts[s.j], copy(o.verts[s.j]), copy(o.verts[s.i])), o.source,
                listOf(o.sources[s.i], o.sources[s.j], o.sources[s.j], o.sources[s.i]),
            )
        }
        for (o in old) {
            if (outline.isNotEmpty() && !attached) makeFace(o.verts.reversed(), o.source, o.sources.reversed())
            killFace(o.face)
        }
    }
    for (e in oldEdges) if (loopsAround(e).isEmpty()) killEdge(e)
    for (v in oldVerts) if (edgesAt(v).isEmpty()) killVert(v)
    return tops
}

/** Groups faces that are joined by an edge. */
private fun EditMesh.regions(selected: Set<Int>): List<List<Int>> {
    val seen = HashSet<Int>()
    // A sequence, because finding one region decides which faces can still start another.
    return selected.asSequence().filter(seen::add).map { first ->
        val region = arrayListOf(first)
        var i = 0
        while (i < region.size) {
            for (l in loopsOf(region[i++])) for (other in loopsAround(edgeOfLoop(l))) {
                val f = faceOfLoop(other)
                if (f in selected && seen.add(f)) region += f
            }
        }
        region
    }.toList()
}

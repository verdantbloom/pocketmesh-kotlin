package bar.verdantbloom.mesh.core

enum class SelectMode { VERTEX, EDGE, FACE }

/** Selected vertices, edges (numbered as in the mesh's [Topology]) or faces. */
data class Selection(val mode: SelectMode = SelectMode.FACE, val items: Set<Int> = emptySet()) {

    fun toggled(item: Int) = copy(items = if (item in items) items - item else items + item)

    fun vertices(mesh: MeshData): BooleanArray {
        val t = mesh.topology
        val out = BooleanArray(mesh.vertexCount)
        for (i in items) when (mode) {
            SelectMode.VERTEX -> out[i] = true
            SelectMode.EDGE -> for (side in 0..1) out[t.edges[2 * i + side]] = true
            SelectMode.FACE -> for (c in t.starts[i] until t.starts[i + 1]) out[mesh.corners[c]] = true
        }
        return out
    }

    /** Selected edges, or those whose parts are all selected. Selected faces give all of their edges. */
    fun edges(mesh: MeshData): BooleanArray {
        val t = mesh.topology
        val out = BooleanArray(t.edgeCount)
        when (mode) {
            SelectMode.VERTEX -> vertices(mesh).let { v -> for (e in out.indices) out[e] = v[t.edges[2 * e]] && v[t.edges[2 * e + 1]] }
            SelectMode.EDGE -> for (i in items) out[i] = true
            SelectMode.FACE -> for (i in items) for (c in t.starts[i] until t.starts[i + 1]) out[t.cornerEdge[c]] = true
        }
        return out
    }

    /** Selected faces, or those whose parts are all selected. */
    fun faces(mesh: MeshData): BooleanArray {
        val t = mesh.topology
        val out = BooleanArray(mesh.faceCount)
        fun all(test: (corner: Int) -> Boolean) {
            for (f in out.indices) out[f] = (t.starts[f] until t.starts[f + 1]).all(test)
        }
        when (mode) {
            SelectMode.VERTEX -> vertices(mesh).let { v -> all { v[mesh.corners[it]] } }
            SelectMode.EDGE -> edges(mesh).let { e -> all { e[t.cornerEdge[it]] } }
            SelectMode.FACE -> for (i in items) out[i] = true
        }
        return out
    }

    /** Going up (vertex to edge to face) keeps only complete elements; going down keeps every part. */
    fun converted(mesh: MeshData, to: SelectMode): Selection = if (to == mode) this else of(mesh, to, this)

    companion object {
        fun all(mesh: MeshData, mode: SelectMode) = Selection(
            mode,
            when (mode) {
                SelectMode.VERTEX -> 0 until mesh.vertexCount
                SelectMode.EDGE -> 0 until mesh.topology.edgeCount
                SelectMode.FACE -> 0 until mesh.faceCount
            }.toSet(),
        )

        private fun of(mesh: MeshData, mode: SelectMode, from: Selection): Selection {
            val on = when (mode) {
                SelectMode.VERTEX -> from.vertices(mesh)
                SelectMode.EDGE -> from.edges(mesh)
                SelectMode.FACE -> from.faces(mesh)
            }
            return Selection(mode, on.indices.filterTo(LinkedHashSet()) { on[it] })
        }
    }
}

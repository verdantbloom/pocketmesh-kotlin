package bar.verdantbloom.mesh.core

/** One visible object, ready to be drawn and picked. */
class DisplayItem(
    val objectId: String,
    /** The stored mesh while the object is edited, otherwise the result of its modifiers. */
    private val mesh: MeshData,
    private val transform: Transform,
) {
    /** [mesh] in world space. */
    val world: MeshData = mesh.withPositions(transform.points(mesh.positions))
    val triangles: Triangles = world.triangulate()
    val normals: DoubleArray = world.cornerNormals(world.normalGroups()).also {
        // A mirrored object has its faces turned inside out.
        if (transform.determinant < 0) for (i in it.indices) it[i] = -it[i]
    }

    fun shows(mesh: MeshData, transform: Transform) = mesh === this.mesh && transform == this.transform
}

/**
 * Vertex data for the 3D view, relative to [origin], where 32-bit floats are precise.
 * [triangles] has x, y, z, nx, ny, nz, r, g, b per corner; [lines] both ends and r, g, b per edge;
 * [points] x, y, z, r, g, b per vertex.
 */
class Drawing(val origin: Vec3, val triangles: FloatArray, val lines: FloatArray, val points: FloatArray)

/** Everything derived from one state of the editor. Immutable. */
class Display internal constructor(
    val state: EditorState,
    val items: List<DisplayItem>,
    /** One line for each modifier that could not be applied. */
    val issues: List<String>,
    val drawing: Drawing,
    val bounds: Bounds?,
    internal val evaluated: Map<String, Evaluated>,
) {
    internal class Evaluated(val source: MeshData, val modifiers: List<Modifier>, val result: Evaluation)

    companion object {
        /** Work done for [previous] is used again where nothing changed. */
        fun of(state: EditorState, previous: Display? = null): Display {
            val document = state.document
            val evaluated = HashMap<String, Evaluated>()
            val known = previous?.items.orEmpty().associateBy { it.objectId }
            val items = document.objects.filter { it.visible }.mapNotNull { o ->
                val source = document.meshOf(o) ?: return@mapNotNull null
                val edited = state.editing && o.id == state.objectId
                val result = previous?.evaluated?.get(o.id)?.takeIf { it.source === source && it.modifiers === o.modifiers }
                    ?: if (edited) null else Evaluated(source, o.modifiers, evaluate(source, o.modifiers))
                result?.let { evaluated[o.id] = it }
                val mesh = if (edited || result == null) source else result.result.mesh
                val transform = document.worldTransforms.getValue(o.id)
                known[o.id]?.takeIf { it.shows(mesh, transform) } ?: DisplayItem(o.id, mesh, transform)
            }
            val issues = document.objects.flatMap { o -> evaluated[o.id]?.result?.issues.orEmpty().map { "\"${o.label}\": $it" } }
            val bounds = items.mapNotNull { boundsOf(it.world.positions) }.reduceOrNull(Bounds::plus)
            return Display(state, items, issues, draw(state, items, bounds), bounds, evaluated)
        }

        private fun draw(state: EditorState, items: List<DisplayItem>, bounds: Bounds?): Drawing {
            val origin = bounds?.center ?: Vec3.ZERO
            val edited = if (state.editing) items.find { it.objectId == state.objectId } else null
            val triangles = FloatArray(items.sumOf { it.triangles.count } * 27)
            val lines = FloatArray(items.sumOf { it.world.topology.edgeCount } * 9)
            val showPoints = edited != null && state.selection.mode == SelectMode.VERTEX
            val points = FloatArray(if (showPoints) edited.world.vertexCount * 6 else 0)
            var t = 0
            var l = 0
            for (item in items) {
                val mesh = item.world
                val p = mesh.positions
                fun put(out: FloatArray, at: Int, v: Int) {
                    out[at] = (p[3 * v] - origin.x).toFloat()
                    out[at + 1] = (p[3 * v + 1] - origin.y).toFloat()
                    out[at + 2] = (p[3 * v + 2] - origin.z).toFloat()
                }
                val faces = if (item === edited) state.selection.faces(mesh) else null
                val edges = if (item === edited) state.selection.edges(mesh) else null
                val body = if (state.editing && item !== edited) OTHER_BODY else BODY
                for (i in item.triangles.corners.indices) {
                    val c = item.triangles.corners[i]
                    put(triangles, t, mesh.corners[c])
                    for (k in 0..2) triangles[t + 3 + k] = item.normals[3 * c + k].toFloat()
                    (if (faces != null && faces[item.triangles.face[i / 3]]) SELECTED_BODY else body).copyInto(triangles, t + 6)
                    t += 9
                }
                val outlined = !state.editing && item.objectId == state.objectId
                val ends = mesh.topology.edges
                for (e in 0 until mesh.topology.edgeCount) {
                    put(lines, l, ends[2 * e])
                    put(lines, l + 3, ends[2 * e + 1])
                    (if (outlined || (edges != null && edges[e])) SELECTED else LINE).copyInto(lines, l + 6)
                    l += 9
                }
                if (item === edited && showPoints) {
                    val vertices = state.selection.vertices(mesh)
                    for (v in vertices.indices) {
                        put(points, 6 * v, v)
                        (if (vertices[v]) SELECTED else LINE).copyInto(points, 6 * v + 3)
                    }
                }
            }
            return Drawing(origin, triangles, lines, points)
        }

        private val BODY = floatArrayOf(0.70f, 0.72f, 0.75f)
        private val OTHER_BODY = floatArrayOf(0.45f, 0.46f, 0.48f)
        private val SELECTED_BODY = floatArrayOf(0.98f, 0.62f, 0.22f)
        private val SELECTED = floatArrayOf(1.0f, 0.45f, 0.0f)
        private val LINE = floatArrayOf(0.08f, 0.09f, 0.11f)
    }
}

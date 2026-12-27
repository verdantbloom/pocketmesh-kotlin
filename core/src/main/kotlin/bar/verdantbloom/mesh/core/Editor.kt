package bar.verdantbloom.mesh.core

import java.util.Collections
import java.util.IdentityHashMap

/** What the user sees and can undo. Immutable. */
data class EditorState(
    val document: Document,
    /** The selected object, which is also the one that Edit Mode works on. */
    val objectId: String? = null,
    val editing: Boolean = false,
    /** Only used while [editing]. */
    val selection: Selection = Selection(),
) {
    val activeObject get() = document.objectById(objectId)

    /** The stored mesh of the selected object. */
    val mesh get() = document.meshOf(activeObject)
}

/** Which way a drag moves the selection. */
enum class Constraint { NORMAL, FREE, X, Y, Z }

/**
 * The document, the selection and the undo history. Not thread-safe: the app uses it from its main thread.
 * Changes that cannot be made throw an [EditException] and leave everything as it was.
 */
class Editor(document: Document = Document.default(), private val maxHistoryBytes: Long = 64L shl 20) {
    var state = opened(document)
        private set
    private val past = ArrayDeque<EditorState>()
    private val future = ArrayDeque<EditorState>()

    /** The drag in progress. While there is one, nothing else can change the document. */
    private var drag: Drag? = null
    val busy get() = drag != null
    val canUndo get() = past.isNotEmpty() && !busy
    val canRedo get() = future.isNotEmpty() && !busy

    private fun opened(document: Document) = EditorState(document, document.objects.firstOrNull { it.visible && it.mesh != null }?.id)

    /** Replaces the document. This can be undone, so nothing is lost by opening another file. */
    fun open(document: Document) {
        val before = state
        select(opened(document))
        record(before)
    }

    fun undo(): Boolean = swap(past, future)
    fun redo(): Boolean = swap(future, past)

    private fun swap(from: ArrayDeque<EditorState>, to: ArrayDeque<EditorState>): Boolean {
        if (busy || from.isEmpty()) return false
        to.addLast(state)
        state = from.removeLast()
        return true
    }

    private fun select(next: EditorState) {
        if (busy) throw EditException("Finish moving first")
        state = next
    }

    fun selectObject(id: String?) = select(state.copy(objectId = id?.takeIf { state.document.objectById(it) != null }, editing = false))

    fun setEditing(on: Boolean) {
        if (on && state.activeObject == null) throw EditException("Tap an object first, then edit it")
        if (on && state.mesh == null) throw EditException("This object has no mesh to edit")
        // The mesh may have changed since the last visit, so an old selection would mean something else.
        select(state.copy(editing = on, selection = Selection(state.selection.mode)))
    }

    fun setSelectMode(mode: SelectMode) =
        select(state.copy(selection = state.mesh?.takeIf { state.editing }?.let { state.selection.converted(it, mode) } ?: Selection(mode)))

    /** A tap on element [item] of the current kind, or on nothing. [add] keeps the rest of the selection. */
    fun tapElement(item: Int?, add: Boolean) {
        val s = state.selection
        select(
            state.copy(
                selection = when {
                    item != null -> if (add) s.toggled(item) else Selection(s.mode, setOf(item))
                    add -> s
                    else -> Selection(s.mode)
                },
            ),
        )
    }

    fun selectAll(on: Boolean) {
        val mesh = state.mesh ?: return
        select(state.copy(selection = if (on) Selection.all(mesh, state.selection.mode) else Selection(state.selection.mode)))
    }

    /** World positions of the selected vertices, or of the selected object's own point in Object Mode. */
    fun selectedPoints(): List<Vec3> {
        val o = state.activeObject ?: return emptyList()
        val transform = state.document.worldTransforms.getValue(o.id)
        if (!state.editing) return listOf(transform.move)
        val mesh = state.mesh ?: return emptyList()
        val on = state.selection.vertices(mesh)
        return on.indices.filter { on[it] }.map { transform.point(mesh.positions.point(it)) }
    }

    /** Starts moving the selected elements, or the selected object in Object Mode. */
    fun beginMove(constraint: Constraint): Drag {
        val o = state.activeObject ?: throw EditException("Select an object to move")
        if (state.editing && state.selection.items.isEmpty()) throw EditException("Select something to move")
        val axis = axis(if (!state.editing && constraint == Constraint.NORMAL) Constraint.FREE else constraint)
        return begin(if (state.editing) VertexDrag(state, state, axis) else ObjectDrag(state, o, axis))
    }

    /** Extrudes the selected faces and starts moving the new ones. The whole drag is one undo step. */
    fun beginExtrude(constraint: Constraint): Drag {
        val mesh = state.mesh
        if (!state.editing || mesh == null) throw EditException("Switch to Edit Mode to extrude")
        val on = state.selection.faces(mesh)
        val faces = on.indices.filter { on[it] }
        if (faces.isEmpty()) throw EditException("Select at least one face to extrude")
        val axis = axis(constraint)
        val work = EditMesh.of(mesh)
        val tops = work.extrude(faces).toSet()
        val after = work.toMesh(mesh)
        val selected = work.faces().withIndex().filter { it.value in tops }.mapTo(LinkedHashSet()) { it.index }
        val extruded = state.copy(
            document = state.document.withMesh(state.activeObject!!.mesh!!, after),
            selection = Selection(SelectMode.FACE, selected).converted(after, state.selection.mode),
        )
        return begin(VertexDrag(state, extruded, axis))
    }

    private fun begin(next: Drag): Drag {
        if (busy) throw EditException("Finish moving first")
        drag = next
        state = next.start
        return next
    }

    private fun axis(constraint: Constraint): Vec3? = when (constraint) {
        Constraint.FREE -> null
        Constraint.X -> Vec3.X
        Constraint.Y -> Vec3.Y
        Constraint.Z -> Vec3.Z
        Constraint.NORMAL -> selectionNormal() ?: throw EditException("The selection does not face one way; choose Free, X, Y or Z")
    }

    /** Average world normal of the selected faces, or of the faces that touch the selection. */
    private fun selectionNormal(): Vec3? {
        val mesh = state.mesh ?: return null
        val transform = state.document.worldTransforms.getValue(state.objectId!!)
        val world = mesh.withPositions(transform.points(mesh.positions))
        val whole = state.selection.faces(mesh)
        val t = mesh.topology
        val faces = if (true in whole) whole.indices.filter { whole[it] } else {
            val on = state.selection.vertices(mesh)
            mesh.faceSizes.indices.filter { f -> (t.starts[f] until t.starts[f + 1]).any { on[mesh.corners[it]] } }
        }
        var size = 0.0
        val sum = faces.fold(Vec3.ZERO) { sum, f -> world.faceNormal(f).let { size += it.length; sum + it } }
        // Opposite faces cancel out; what rounding leaves of them is no direction.
        if (sum.length <= 1e-9 * size) return null
        val unit = sum.normalized() ?: return null
        return if (transform.determinant < 0) unit * -1.0 else unit
    }

    private fun record(before: EditorState) {
        future.clear()
        past.addLast(before)
        while (past.size > 1 && (past.size > MAX_STEPS || historyBytes() > maxHistoryBytes)) past.removeFirst()
    }

    /** States share most arrays, so each one counts once. */
    private fun historyBytes(): Long {
        val seen = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        var bytes = 0L
        fun count(array: Any?, size: Int) {
            if (array != null && seen.add(array)) bytes += size
        }
        for (s in past) for (m in s.document.meshes) {
            count(m.data.positions, m.data.positions.size * 8)
            // The derived topology takes about nine more numbers per corner.
            count(m.data.corners, m.data.corners.size * 40)
            count(m.data.uv0, (m.data.uv0?.size ?: 0) * 8)
            count(m.data.color0, (m.data.color0?.size ?: 0) * 8)
        }
        return bytes
    }

    /** A move in progress. End it with [commit] or [cancel]. */
    abstract inner class Drag internal constructor(private val before: EditorState, internal val start: EditorState, /** Unit vector, or null to move freely. */ val axis: Vec3?) {
        var delta = Vec3.ZERO
            private set

        /** Moves by [delta] in world space, always counted from the start of the drag. */
        fun update(delta: Vec3) {
            check(drag === this)
            state = moved(delta)
            this.delta = delta
        }

        internal abstract fun moved(delta: Vec3): EditorState

        /** Makes this one undo step. Without movement nothing changes at all. */
        fun commit() {
            if (delta == Vec3.ZERO) return cancel()
            check(drag === this)
            drag = null
            record(before)
        }

        fun cancel() {
            check(drag === this)
            drag = null
            state = before
        }
    }

    private inner class VertexDrag(before: EditorState, start: EditorState, axis: Vec3?) : Drag(before, start, axis) {
        private val meshId = start.activeObject!!.mesh!!
        private val mesh = start.mesh!!
        private val moving = start.selection.vertices(mesh)
        private val transform = start.document.worldTransforms.getValue(start.objectId!!)

        override fun moved(delta: Vec3): EditorState {
            val d = transform.directionBack(delta) ?: throw EditException("This object is too flat to edit")
            val positions = mesh.positions.copyOf()
            for (v in moving.indices) if (moving[v]) for (k in 0..2) positions[3 * v + k] += d[k]
            return start.copy(document = start.document.withMesh(meshId, mesh.withPositions(positions)))
        }
    }

    private inner class ObjectDrag(before: EditorState, private val moving: SceneObject, axis: Vec3?) : Drag(before, before, axis) {
        private val parent = moving.parent?.let { before.document.worldTransforms.getValue(it) } ?: Transform.IDENTITY

        override fun moved(delta: Vec3): EditorState {
            val d = parent.directionBack(delta) ?: throw EditException("The parent of this object is too flat to move in")
            return start.copy(document = start.document.withObject(moving.movedTo(moving.translate + d)))
        }
    }

    private companion object {
        const val MAX_STEPS = 500
    }
}

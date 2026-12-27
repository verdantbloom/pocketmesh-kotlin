package bar.verdantbloom.mesh.core

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class EditorTest {
    private fun editing(mode: SelectMode = SelectMode.FACE, vararg items: Int) = Editor().apply {
        setEditing(true)
        setSelectMode(mode)
        items.forEach { tapElement(it, add = true) }
    }

    private fun Editor.bounds() = boundsOf(state.mesh!!.positions)!!

    @Test fun moveAlongAnAxisUndoAndRedo() {
        val e = editing(SelectMode.FACE, 1)
        val start = e.state.mesh!!.positions
        e.beginMove(Constraint.X).apply { update(axis!! * 3.0); update(axis * 4.0); commit() }
        val moved = e.state.mesh!!.positions
        for (v in 0..7) assertEquals(start.point(v) + (if (v >= 4) Vec3(4.0, 0.0, 0.0) else Vec3.ZERO), moved.point(v))
        assertTrue(e.undo())
        assertSame(start, e.state.mesh!!.positions)
        assertFalse(e.canUndo)
        assertTrue(e.redo())
        assertSame(moved, e.state.mesh!!.positions)
        assertEquals(setOf(1), e.state.selection.items)
    }

    @Test fun moveAlongTheNormal() {
        val e = editing(SelectMode.FACE, 3)
        val drag = e.beginMove(Constraint.NORMAL)
        assertEquals(Vec3.X, drag.axis)
        drag.update(Vec3(5.0, 0.0, 0.0))
        drag.commit()
        assertEquals(Bounds(Vec3(-10.0, -10.0, -10.0), Vec3(15.0, 10.0, 10.0)), e.bounds())
    }

    @Test fun extrudeIsOneStep() {
        val e = editing(SelectMode.FACE, 1)
        val before = e.state
        e.beginExtrude(Constraint.NORMAL).apply { update(axis!! * 5.0); commit() }
        assertEquals(10, e.state.mesh!!.faceCount)
        assertEquals(10000.0, e.state.mesh!!.measure().volume, 1e-6)
        assertEquals(15.0, e.bounds().max.z)
        assertEquals(1, e.state.selection.items.size)
        // The new top is selected, so the next extrusion goes on from there.
        e.beginExtrude(Constraint.NORMAL).apply { update(axis!! * 5.0); commit() }
        assertEquals(12000.0, e.state.mesh!!.measure().volume, 1e-6)
        e.undo()
        e.undo()
        assertEquals(before, e.state)
    }

    @Test fun lShapedBlock() {
        val e = editing(SelectMode.FACE, 1)
        e.beginExtrude(Constraint.NORMAL).apply { update(axis!! * 20.0); commit() }
        val mesh = e.state.mesh!!
        val side = mesh.faceSizes.indices.single { f ->
            mesh.faceNormal(f).normalized() == Vec3.X && mesh.positions.point(mesh.corners[mesh.topology.starts[f] + 2]).z == 30.0
        }
        e.tapElement(side, add = false)
        e.beginExtrude(Constraint.NORMAL).apply { update(axis!! * 20.0); commit() }
        val back = DocumentReader.read(e.state.document.write()).meshes.single().data
        assertTrue(back.topology.closed)
        assertEquals(24000.0, back.measure().volume, 1e-6)
    }

    @Test fun cancelledOrUnmovedDragsLeaveNothing() {
        val e = editing(SelectMode.FACE, 1)
        val before = e.state
        e.beginExtrude(Constraint.NORMAL).apply { update(axis!! * 5.0); cancel() }
        assertSame(before, e.state)
        e.beginExtrude(Constraint.Z).commit()
        assertSame(before, e.state)
        assertFalse(e.canUndo)
        e.beginMove(Constraint.Z)
        assertFalse(e.undo())
        assertFailsWith<EditException> { e.setEditing(false) }
    }

    @Test fun refusalsAreReadable() {
        val e = Editor()
        assertEquals("Switch to Edit Mode to extrude", assertFailsWith<EditException> { e.beginExtrude(Constraint.NORMAL) }.message)
        e.setEditing(true)
        assertEquals("Select at least one face to extrude", assertFailsWith<EditException> { e.beginExtrude(Constraint.NORMAL) }.message)
        e.selectAll(true)
        assertFailsWith<EditException> { e.beginMove(Constraint.NORMAL) }
        e.setEditing(false)
        e.selectObject(null)
        assertFailsWith<EditException> { e.setEditing(true) }
        assertFailsWith<EditException> { e.beginMove(Constraint.FREE) }
    }

    @Test fun selectionConverts() {
        val e = editing(SelectMode.FACE, 1)
        e.setSelectMode(SelectMode.EDGE)
        assertEquals(4, e.state.selection.items.size)
        e.setSelectMode(SelectMode.VERTEX)
        assertEquals(setOf(4, 5, 6, 7), e.state.selection.items)
        e.setSelectMode(SelectMode.FACE)
        assertEquals(setOf(1), e.state.selection.items)
        e.setSelectMode(SelectMode.VERTEX)
        e.tapElement(4, add = true)
        e.setSelectMode(SelectMode.EDGE)
        assertEquals(2, e.state.selection.items.size)
        e.setSelectMode(SelectMode.FACE)
        assertEquals(emptySet(), e.state.selection.items)
    }

    private val family = DocumentReader.read(
        """{"format":"pocketmesh","version":1,"materials":[],"extras":{"node":{"camera":[1,2]}},"later":true,
        "meshes":[{"id":"m","positions":[0,0,0,1,0,0,1,1,0,0,1,0],"faceSizes":[4],"corners":[0,1,2,3],"weights":[0.10,2],
          "edgeAttrs":{"edges":[0,1],"crease":[1],"bevel":[3]}}],
        "objects":[{"id":"a","translate":[5,0,0],"rotate":[0,0,90],"scale":[2,2,2]},
          {"id":"b","parent":"a","mesh":"m","translate":[1,0,0],"rotate":[0,0,0],"scale":[1,1,-1],"tag":"x"}]}""",
    )

    @Test fun movesFollowTheWorldAxes() {
        val e = Editor(family)
        assertEquals("b", e.state.objectId)
        // b sits at (5, 2, 0); a turns it by 90 degrees and doubles it.
        e.beginMove(Constraint.X).apply { update(axis!! * 4.0); commit() }
        assertEquals(Vec3(1.0, -2.0, 0.0), e.state.activeObject!!.translate)
        assertEquals(Vec3(9.0, 2.0, 0.0), e.state.document.worldTransforms.getValue("b").move)
        e.setEditing(true)
        e.tapElement(0, add = false)
        val drag = e.beginMove(Constraint.NORMAL)
        // The object is mirrored, which flips the side its face looks to.
        assertEquals(Vec3(0.0, 0.0, -1.0), drag.axis!! + Vec3.ZERO)
        drag.update(drag.axis * 2.0)
        assertEquals(1.0, e.state.mesh!!.positions[2])
        assertEquals(-2.0, e.state.selectedPoints()[0].z)
    }

    @Test fun editingKeepsUnknownKeys() {
        val e = Editor(family)
        e.setEditing(true)
        e.tapElement(0, add = false)
        e.beginExtrude(Constraint.Z).apply { update(Vec3.Z); commit() }
        val text = e.state.document.write()
        for (kept in listOf("\"later\":true", "\"node\":{\"camera\":[1,2]}", "\"weights\":[0.10,2]", "\"bevel\":[3]", "\"tag\":\"x\"")) {
            assertTrue(kept in text, "$kept in $text")
        }
        assertContentEquals(e.state.mesh!!.positions, DocumentReader.read(text).meshById("m")!!.data.positions)
    }

    @Test fun openingAFileCanBeUndone() {
        val e = editing(SelectMode.FACE, 1)
        e.beginMove(Constraint.Z).apply { update(Vec3.Z); commit() }
        val mine = e.state
        e.open(family)
        assertFalse(e.state.editing)
        e.undo()
        assertEquals(mine, e.state)
    }

    @Test fun historyIsBounded() {
        val e = Editor(maxHistoryBytes = 5000)
        repeat(100) { e.beginMove(Constraint.X).apply { update(Vec3.X); commit() } }
        e.setEditing(true)
        e.selectAll(true)
        repeat(100) { e.beginMove(Constraint.X).apply { update(Vec3.X); commit() } }
        var steps = 0
        while (e.undo()) steps++
        assertTrue(steps in 5..60, "$steps steps")
    }

    @Test fun picksEachCubeFaceFromItsSide() {
        val e = editing()
        val display = Display.of(e.state)
        // Direction of the viewer and the face that looks that way.
        val views = mapOf((0.0 to -90.0) to 0, (0.0 to 90.0) to 1, (-90.0 to 0.0) to 2, (0.0 to 0.0) to 3, (90.0 to 0.0) to 4, (180.0 to 0.0) to 5)
        for ((view, face) in views) {
            val picker = Picker(display, OrbitCamera(yaw = view.first, pitch = view.second, halfHeight = 20.0), 400, 400)
            assertEquals(face, picker.element(210.0, 190.0, SelectMode.FACE, 24.0))
            assertNull(picker.element(20.0, 20.0, SelectMode.FACE, 24.0))
        }
    }

    @Test fun picksVerticesAndEdgesButNotHiddenOnes() {
        val e = editing(SelectMode.VERTEX)
        val camera = OrbitCamera(yaw = -60.0, pitch = 30.0, halfHeight = 20.0)
        val display = Display.of(e.state)
        val picker = Picker(display, camera, 800, 800)
        val p = e.state.mesh!!.positions
        // The corner farthest from the viewer is hidden behind the cube.
        val hidden = (0..7).minBy { p.point(it) dot camera.toViewer }
        for (v in 0..7) {
            val at = camera.project(p.point(v), 800, 800)
            assertEquals(if (v == hidden) null else v, picker.element(at.x + 5, at.y - 5, SelectMode.VERTEX, 24.0), "vertex $v")
        }
        val t = e.state.mesh!!.topology
        for (i in 0 until t.edgeCount) {
            val ends = listOf(t.edges[2 * i], t.edges[2 * i + 1])
            val at = camera.project((p.point(ends[0]) + p.point(ends[1])) * 0.5, 800, 800)
            assertEquals(if (hidden in ends) null else i, picker.element(at.x + 4, at.y, SelectMode.EDGE, 24.0), "edge $i")
        }
    }

    @Test fun displayReusesWork() {
        val e = Editor()
        val first = Display.of(e.state)
        e.setEditing(true)
        val second = Display.of(e.state, first)
        assertSame(first.items[0], second.items[0])
        assertEquals(12 * 27, second.drawing.triangles.size)
        assertEquals(12 * 9, second.drawing.lines.size)
        assertEquals(0, second.drawing.points.size)
    }

    @Test fun largeMeshesStayUsable() {
        var mesh = MeshData.cube(20.0)
        repeat(7) { mesh = subdivideOnce(mesh, smooth = false) }
        val e = Editor(Document.default().withMesh("cube", mesh))
        e.setEditing(true)
        e.tapElement(100, add = false)
        fun <T> timed(what: String, block: () -> T): T {
            val start = System.nanoTime()
            return block().also { println("${mesh.faceCount} faces: $what ${(System.nanoTime() - start) / 1_000_000} ms") }
        }
        val display = timed("display") { Display.of(e.state) }
        timed("pick") { Picker(display, OrbitCamera().fit(display.bounds!!, 1000, 2000), 1000, 2000).element(500.0, 1000.0, SelectMode.VERTEX, 60.0) }
        val drag = timed("extrude") { e.beginExtrude(Constraint.NORMAL) }
        var last = display
        repeat(5) { last = timed("drag step") { drag.update(Vec3.Z * it.toDouble()); Display.of(e.state, last) } }
        drag.commit()
        assertTrue(e.state.mesh!!.topology.closed)
    }
}

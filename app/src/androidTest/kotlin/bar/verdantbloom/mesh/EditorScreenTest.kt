package bar.verdantbloom.mesh

import android.app.KeyguardManager
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import bar.verdantbloom.mesh.core.DocumentReader
import bar.verdantbloom.mesh.core.MeshData
import bar.verdantbloom.mesh.core.SelectMode
import bar.verdantbloom.mesh.core.Vec3
import bar.verdantbloom.mesh.core.boundsOf
import bar.verdantbloom.mesh.core.measure
import bar.verdantbloom.mesh.core.point
import java.io.File
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Drives the real screen, so it is skipped while the device is locked. Checks coordinates, not pixels. */
@RunWith(AndroidJUnit4::class)
class EditorScreenTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var model: EditorViewModel
    private val view get() = compose.onNodeWithContentDescription("3D view", substring = true)
    private val state get() = model.ui.value.editor
    private val mesh get() = state.mesh!!
    private val cube = MeshData.cube(20.0).positions

    @Before fun launch() {
        assumeFalse("the device is locked", context.getSystemService(KeyguardManager::class.java).isKeyguardLocked)
        scenario = ActivityScenario.launch(MainActivity::class.java).onActivity {
            model = ViewModelProvider(it)[EditorViewModel::class.java]
        }
        until { !model.ui.value.busy }
        compose.runOnUiThread { model.newDocument() }
        until { model.ui.value.display?.state == state && model.fitted === model.ui.value.fit }
    }

    @After fun close() {
        scenario?.close()
    }

    private fun until(condition: () -> Boolean) = compose.waitUntil(10_000, condition)
    private fun press(text: String) = compose.onNodeWithText(text).performClick()

    private fun shows(text: String) = until { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** Where a point in millimetres is on the view, in pixels. */
    private fun onScreen(p: Vec3): Offset {
        val size = view.fetchSemanticsNode().size
        return model.camera.project(p, size.width, size.height).let { Offset(it.x.toFloat(), it.y.toFloat()) }
    }

    private fun tapAt(p: Vec3) = onScreen(p).let { at -> view.performTouchInput { click(at) } }

    /** Drags so that a point under the finger would go from [from] to [to]. The first move only starts the drag. */
    private fun dragFrom(from: Vec3, to: Vec3) {
        val start = onScreen(from)
        val way = onScreen(to) - start
        view.performTouchInput {
            down(start)
            moveBy(Offset(0f, viewConfiguration.touchSlop * 2))
            repeat(4) { moveBy(way / 4f) }
            up()
        }
        compose.waitForIdle()
    }

    private fun editTopFace() {
        press("Edit")
        tapAt(Vec3(0.0, 0.0, 10.0))
        until { state.selection.items == setOf(1) }
    }

    @Test fun moveAlongAnAxisAndUndo() {
        editTopFace()
        shows("1 selected · Centre X 0  Y 0  Z 10 mm")
        press("Move")
        press("X")
        dragFrom(Vec3(0.0, 0.0, 10.0), Vec3(7.0, 0.0, 10.0))
        for (v in 0..7) {
            val expected = cube.point(v) + if (v >= 4) Vec3(7.0, 0.0, 0.0) else Vec3.ZERO
            assertTrue("vertex $v is at ${mesh.positions.point(v)}, expected $expected", (mesh.positions.point(v) - expected).length < 0.01)
        }
        press("Undo")
        assertArrayEquals(cube, mesh.positions, 0.0)
        compose.onNodeWithText("Redo").performClick()
        assertEquals(17.0, boundsOf(mesh.positions)!!.max.x, 0.01)
    }

    @Test fun moveAFaceAlongItsNormal() {
        editTopFace()
        press("Move")
        dragFrom(Vec3(0.0, 0.0, 10.0), Vec3(0.0, 0.0, 14.0))
        assertEquals(20.0 * 20 * 24, mesh.measure().volume, 5.0)
        assertEquals(14.0, boundsOf(mesh.positions)!!.max.z, 0.01)
    }

    @Test fun extrudeUndoAndRedo() {
        editTopFace()
        press("Extrude")
        dragFrom(Vec3(0.0, 0.0, 10.0), Vec3(0.0, 0.0, 18.0))
        fun assertExtruded() {
            val m = mesh.measure()
            assertEquals(listOf(12, 20, 10), listOf(m.vertices, m.edges, m.faces))
            assertTrue(m.closed)
            assertEquals(18.0, m.bounds!!.max.z, 0.01)
            assertEquals(20.0 * 20 * 28, m.volume, 5.0)
            for (v in 0 until 8) assertEquals("the old vertices stay", cube.point(v), mesh.positions.point(v))
        }
        assertExtruded()
        press("Undo")
        assertArrayEquals(cube, mesh.positions, 0.0)
        assertEquals(6, mesh.faceCount)
        press("Redo")
        assertExtruded()
    }

    @Test fun aSecondFingerTakesTheDragBack() {
        editTopFace()
        press("Extrude")
        view.performTouchInput {
            down(0, center)
            moveBy(0, Offset(0f, -viewConfiguration.touchSlop * 2))
            moveBy(0, Offset(0f, -100f))
        }
        compose.waitForIdle()
        assertEquals(10, mesh.faceCount)
        view.performTouchInput {
            down(1, center + Offset(200f, 0f))
            up(1)
            up(0)
        }
        compose.waitForIdle()
        assertEquals(6, mesh.faceCount)
        assertArrayEquals(cube, mesh.positions, 0.0)
    }

    @Test fun selectVerticesAndEdges() {
        press("Edit")
        press("Vertex")
        tapAt(Vec3(10.0, -10.0, 10.0))
        until { state.selection.items == setOf(5) }
        press("Add")
        tapAt(Vec3(10.0, 10.0, 10.0))
        until { state.selection.items == setOf(5, 6) }
        press("Edge")
        assertEquals(1, state.selection.items.size)
        press("Add")
        tapAt(Vec3(0.0, -10.0, 10.0))
        until {
            val e = state.selection.items.singleOrNull()
            state.selection.mode == SelectMode.EDGE && e != null && e == mesh.topology.edgeBetween(4, 5)
        }
        press("Move")
        press("Z")
        dragFrom(Vec3(0.0, -10.0, 10.0), Vec3(0.0, -10.0, 13.0))
        assertEquals(listOf(13.0, 13.0, 10.0, 10.0), (4..7).map { Math.round(mesh.positions.point(it).z * 100) / 100.0 })
        // Empty space lets go of everything.
        press("Orbit")
        view.performTouchInput { click(Offset(20f, center.y + height / 5)) }
        until { state.selection.items.isEmpty() }
    }

    @Test fun moveAnObject() {
        press("Move")
        press("Y")
        dragFrom(Vec3.ZERO, Vec3(0.0, 6.0, 0.0))
        assertArrayEquals("the mesh itself stays", cube, mesh.positions, 0.0)
        val place = state.activeObject!!.translate
        assertEquals(0.0, place.x, 0.0)
        assertEquals(6.0, place.y, 0.01)
        press("Undo")
        assertEquals(Vec3.ZERO, state.activeObject!!.translate)
        press("Orbit")
        view.performTouchInput { click(Offset(20f, center.y + height / 5)) }
        until { state.objectId == null }
        tapAt(Vec3(0.0, 0.0, 10.0))
        until { state.objectId == "cube" }
    }

    @Test fun orbitPanZoomAndFit() {
        val fitted = model.camera
        view.performTouchInput { swipe(center, center + Offset(200f, 0f)) }
        val orbited = model.camera
        assertNotEquals(fitted.yaw, orbited.yaw, 1.0)
        assertEquals("orbiting must not move the target", fitted.target, orbited.target)
        view.performTouchInput {
            pinch(center - Offset(50f, 0f), center - Offset(200f, 0f), center + Offset(50f, 0f), center + Offset(200f, 0f))
        }
        val zoomed = model.camera
        assertTrue("spreading two fingers zooms in", zoomed.halfHeight < orbited.halfHeight / 2)
        assertEquals("zooming must not turn the view", orbited.yaw, zoomed.yaw, 1e-9)
        view.performTouchInput {
            val step = Offset(0f, 100f)
            pinch(center, center + step, center + Offset(150f, 0f), center + Offset(150f, 0f) + step)
        }
        assertNotEquals("two fingers pan", zoomed.target, model.camera.target)
        assertEquals("panning must not zoom", zoomed.halfHeight, model.camera.halfHeight, 1e-3 * zoomed.halfHeight)
        view.performTouchInput { doubleClick(center) }
        until { model.camera.target == fitted.target }
        assertEquals(fitted.halfHeight, model.camera.halfHeight, 1e-9)
    }

    @Test fun savesOpensAndExports() {
        editTopFace()
        press("Extrude")
        dragFrom(Vec3(0.0, 0.0, 10.0), Vec3(0.0, 0.0, 18.0))
        val file = File(context.cacheDir, "test.pmesh")
        val glb = File(context.cacheDir, "test.glb")
        compose.runOnUiThread { model.saveFile(Uri.fromFile(file)) }
        until { model.ui.value.notice == "Saved" }
        compose.runOnUiThread { model.exportGlb(Uri.fromFile(glb)) }
        until { model.ui.value.notice == "Exported 20 triangles" }
        assertEquals("glTF", glb.readBytes().copyOf(4).decodeToString())

        // A key from another app comes back out after opening, editing and saving.
        file.writeText(file.readText().replaceFirst("{", "{\"later\":{\"keep\":[1,2]},"))
        val before = mesh.positions
        compose.runOnUiThread { model.openFile(Uri.fromFile(file)) }
        until { "later" in state.document.write() }
        assertArrayEquals(before, mesh.positions, 0.0)
        press("Move")
        press("X")
        dragFrom(Vec3.ZERO, Vec3(3.0, 0.0, 0.0))
        compose.runOnUiThread { model.saveFile(Uri.fromFile(file)) }
        until { model.ui.value.notice == "Saved" }
        val back = DocumentReader.read(file.readText())
        assertTrue("\"later\":{\"keep\":[1,2]}" in file.readText())
        assertEquals(3.0, back.objects.single().translate.x, 0.01)
    }

    @Test fun brokenFilesGiveAMessageAndChangeNothing() {
        val before = state
        val file = File(context.cacheDir, "broken.pmesh")
        file.writeText(state.document.write().replace("\"parent\":null", "\"parent\":\"cube\""))
        compose.runOnUiThread { model.openFile(Uri.fromFile(file)) }
        until { model.ui.value.error != null }
        shows("Object \"cube\" has the parent \"cube\", which is not an earlier object")
        assertEquals(before, state)
        press("Dismiss")
        assertNull(model.ui.value.error)
        press("Edit")
        press("Extrude")
        view.performTouchInput { swipe(center, center + Offset(100f, 0f)) }
        shows("Select at least one face to extrude")
    }

    @Test fun turningThePhoneKeepsTheWork() {
        editTopFace()
        press("Extrude")
        dragFrom(Vec3(0.0, 0.0, 10.0), Vec3(0.0, 0.0, 18.0))
        val before = state
        scenario!!.recreate()
        compose.waitForIdle()
        assertEquals(before, state)
        shows("12 vertices · 20 edges · 10 faces")
        press("Undo")
        shows("8 vertices · 12 edges · 6 faces")
        compose.onNodeWithText("Redo").assertExists()
        press("Orbit")
        compose.onNodeWithText("Normal").assertDoesNotExist()
    }
}

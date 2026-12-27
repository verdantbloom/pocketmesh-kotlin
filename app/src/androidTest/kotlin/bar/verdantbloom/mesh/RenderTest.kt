package bar.verdantbloom.mesh

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES30
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import bar.verdantbloom.mesh.core.Constraint
import bar.verdantbloom.mesh.core.Display
import bar.verdantbloom.mesh.core.DocumentReader
import bar.verdantbloom.mesh.core.Editor
import bar.verdantbloom.mesh.core.OrbitCamera
import bar.verdantbloom.mesh.core.Picker
import bar.verdantbloom.mesh.core.SelectMode
import java.nio.ByteBuffer
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Draws into an offscreen surface, so it needs a GPU but no screen. */
@RunWith(AndroidJUnit4::class)
class RenderTest {
    private val size = 512
    private val eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private lateinit var renderer: MeshRenderer

    @Before fun openContext() {
        val version = IntArray(2)
        assertTrue(EGL14.eglInitialize(eglDisplay, version, 0, version, 1))
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val wanted = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_DEPTH_SIZE, 24,
            EGL14.EGL_NONE,
        )
        assertTrue(EGL14.eglChooseConfig(eglDisplay, wanted, 0, configs, 0, 1, count, 0) && count[0] > 0)
        val context = EGL14.eglCreateContext(
            eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
        )
        val surface = EGL14.eglCreatePbufferSurface(
            eglDisplay, configs[0], intArrayOf(EGL14.EGL_WIDTH, size, EGL14.EGL_HEIGHT, size, EGL14.EGL_NONE), 0,
        )
        assertTrue(EGL14.eglMakeCurrent(eglDisplay, surface, surface, context))
        renderer = MeshRenderer(1f)
        renderer.onSurfaceCreated(null, null)
        renderer.onSurfaceChanged(null, size, size)
    }

    @After fun closeContext() {
        EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglReleaseThread()
    }

    /** Red, green and blue of each pixel, from the top left. */
    private fun draw(display: Display, camera: OrbitCamera): Array<IntArray> {
        renderer.frame = Frame(display.drawing, display.bounds, camera)
        renderer.onDrawFrame(null)
        assertEquals(GLES30.GL_NO_ERROR, GLES30.glGetError())
        val data = ByteBuffer.allocateDirect(size * size * 4)
        GLES30.glReadPixels(0, 0, size, size, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, data)
        return Array(size * size) { i ->
            val p = ((size - 1 - i / size) * size + i % size) * 4
            IntArray(3) { data[p + it].toInt() and 0xFF }
        }
    }

    private fun isGrey(p: IntArray) = p[0] > 100 && abs(p[0] - p[2]) < 25
    private fun isOrange(p: IntArray) = p[0] > 100 && p[0] - p[2] > 60 && p[1] > 90

    @Test fun selectedFacesAndEdgesAreOrange() {
        val editor = Editor()
        editor.setEditing(true)
        // From above, the 20 mm top face covers a quarter of a 40 mm view.
        val top = OrbitCamera(yaw = -90.0, pitch = 90.0, halfHeight = 20.0)
        val plain = draw(Display.of(editor.state), top)
        val quarter = size * size / 4
        assertTrue("${plain.count(::isGrey)} grey pixels", abs(plain.count(::isGrey) - quarter) < quarter / 20)
        assertEquals(0, plain.count(::isOrange))
        editor.tapElement(1, add = false)
        val selected = draw(Display.of(editor.state), top)
        assertTrue("${selected.count(::isOrange)} orange pixels", abs(selected.count(::isOrange) - quarter) < quarter / 20)
    }

    @Test fun drawingAndPickingAgree() {
        val editor = Editor()
        editor.setEditing(true)
        editor.setSelectMode(SelectMode.VERTEX)
        val camera = OrbitCamera(halfHeight = 20.0)
        for (v in 0..7) {
            editor.tapElement(v, add = false)
            val display = Display.of(editor.state)
            val at = camera.project(editor.state.selectedPoints().single(), size, size)
            val seen = isOrange(draw(display, camera)[at.y.toInt() * size + at.x.toInt()])
            val picked = Picker(display, camera, size, size).element(at.x, at.y, SelectMode.VERTEX, 5.0) == v
            assertEquals("vertex $v", picked, seen)
        }
    }

    @Test fun largeMeshesDrawQuickly() {
        val text = Editor().state.document.write().replace(
            "\"modifiers\":[]", "\"modifiers\":[{\"id\":\"s\",\"type\":\"subdivide\",\"enabled\":true,\"params\":{\"levels\":6,\"scheme\":\"catmull-clark\"}}]",
        )
        fun <T> timed(what: String, count: Int = 1, block: () -> T): T {
            val start = System.nanoTime()
            return block().also { Log.i("pocketmesh", "$what: ${(System.nanoTime() - start) / 1e6 / count} ms") }
        }
        val editor = Editor(DocumentReader.read(text))
        val display = timed("6 levels of subdivision, to 24576 faces") { Display.of(editor.state) }
        assertEquals(49152 * 27, display.drawing.triangles.size)
        var camera = OrbitCamera(halfHeight = 15.0)
        draw(display, camera)
        timed("49152 triangles with edges, offscreen frame", 60) {
            repeat(60) {
                camera = camera.orbit(5.0, 1.0, size)
                renderer.frame = Frame(display.drawing, display.bounds, camera)
                renderer.onDrawFrame(null)
                GLES30.glFinish()
            }
        }
        val large = Editor(editor.state.document.withMesh("cube", display.items[0].world))
        large.setEditing(true)
        large.tapElement(7, add = false)
        var last = Display.of(large.state)
        val drag = timed("24576 faces: extrude") { large.beginExtrude(Constraint.NORMAL) }
        timed("24576 faces: one step of a drag", 20) {
            repeat(20) {
                drag.update(drag.axis!! * (it + 1.0))
                last = Display.of(large.state, last)
            }
        }
    }
}

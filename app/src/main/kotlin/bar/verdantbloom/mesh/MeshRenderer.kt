package bar.verdantbloom.mesh

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.util.Log
import bar.verdantbloom.mesh.core.Bounds
import bar.verdantbloom.mesh.core.Drawing
import bar.verdantbloom.mesh.core.OrbitCamera
import bar.verdantbloom.mesh.core.Vec3
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Everything one frame needs. Immutable, so the UI thread may replace it while another thread draws. */
data class Frame(
    val drawing: Drawing? = null,
    val bounds: Bounds? = null,
    val camera: OrbitCamera = OrbitCamera(),
    val dark: Boolean = true,
)

/** Draws faces, then edges and vertices as flat shapes of a fixed size on screen, on top of a ground grid. */
class MeshRenderer(private val density: Float) : GLSurfaceView.Renderer {
    @Volatile var frame = Frame()

    private var width = 1
    private var height = 1
    private var solidProgram = 0
    private var lineProgram = 0
    private var uploaded: Drawing? = null
    private var solid: Buffer? = null
    private var lines: Buffer? = null
    private var points: Buffer? = null

    private data class GridPlace(val step: Double, val x: Double, val y: Double, val dark: Boolean)

    private var gridPlace: GridPlace? = null
    private var grid: Buffer? = null

    /** [count] is the number of corners or, for lines and points, of instances. */
    private class Buffer(val array: Int, val data: Int, val count: Int)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // A new surface means a new context: every earlier GL object is gone.
        solidProgram = program(SOLID_VERTEX, SOLID_FRAGMENT)
        lineProgram = program(LINE_VERTEX, LINE_FRAGMENT)
        uploaded = null
        solid = null
        lines = null
        points = null
        gridPlace = null
        grid = null
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        this.width = maxOf(1, width)
        this.height = maxOf(1, height)
        GLES30.glViewport(0, 0, this.width, this.height)
    }

    override fun onDrawFrame(gl: GL10?) {
        val f = frame
        val back = if (f.dark) DARK else LIGHT
        GLES30.glClearColor(back[0], back[1], back[2], 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val camera = f.camera
        val step = 10.0.pow(floor(log10(camera.halfHeight / 1.5)))
        val depth = 2 * GRID_LINES * step + (f.bounds?.let { (it.center - camera.target).length + it.diagonal } ?: 0.0)
        val pixel = (camera.mmPerPixel(height) * density / depth).toFloat()

        // The grid follows the view in steps of ten squares.
        val place = GridPlace(step, Math.rint(camera.target.x / step / 10) * step * 10, Math.rint(camera.target.y / step / 10) * step * 10, f.dark)
        if (place != gridPlace) {
            grid?.let(::delete)
            grid = grid(place)
            gridPlace = place
        }
        grid?.let { flat(it, camera.clipMatrix(Vec3(place.x, place.y, 0.0), depth, width, height), 1f, 0f) }

        val drawing = f.drawing ?: return
        if (drawing !== uploaded) upload(drawing)
        val clip = camera.clipMatrix(drawing.origin, depth, width, height)
        solid?.let {
            GLES30.glUseProgram(solidProgram)
            GLES30.glUniformMatrix4fv(at(solidProgram, "uClip"), 1, false, clip, 0)
            direction("uRight", camera.right)
            direction("uUp", camera.up)
            direction("uViewer", camera.toViewer)
            // Faces sit slightly behind the edges and vertices that lie on them, more so when they slope.
            GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
            GLES30.glPolygonOffset(2f, 2f)
            GLES30.glBindVertexArray(it.array)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, it.count)
            GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)
        }
        lines?.let { flat(it, clip, 1.6f, pixel) }
        // Lifted further than half their size, so that edges running towards the viewer do not cover them.
        points?.let { flat(it, clip, 7f, 10 * pixel) }
        GLES30.glBindVertexArray(0)
        val error = GLES30.glGetError()
        if (error != GLES30.GL_NO_ERROR) Log.e(TAG, "OpenGL error 0x${error.toString(16)}")
    }

    private fun flat(b: Buffer, clip: FloatArray, size: Float, towardsViewer: Float) {
        GLES30.glUseProgram(lineProgram)
        GLES30.glUniformMatrix4fv(at(lineProgram, "uClip"), 1, false, clip, 0)
        GLES30.glUniform2f(at(lineProgram, "uHalf"), size * density / width, size * density / height)
        GLES30.glUniform2f(at(lineProgram, "uView"), width.toFloat(), height.toFloat())
        GLES30.glUniform1f(at(lineProgram, "uLift"), towardsViewer)
        GLES30.glBindVertexArray(b.array)
        GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, b.count)
    }

    private fun upload(d: Drawing) {
        listOfNotNull(solid, lines, points).forEach(::delete)
        solid = buffer(d.triangles, 9, intArrayOf(0, 3, 6), perInstance = false)
        lines = buffer(d.lines, 9, intArrayOf(0, 3, 6), perInstance = true)
        // A point is a line whose ends are the same.
        points = buffer(d.points, 6, intArrayOf(0, 0, 3), perInstance = true)
        uploaded = d
    }

    private fun grid(place: GridPlace): Buffer? {
        val step = place.step
        val half = GRID_LINES * step
        val out = ArrayList<Float>()
        fun line(a: Vec3, b: Vec3, c: FloatArray) {
            for (p in listOf(a, b)) for (k in 0..2) out += p[k].toFloat()
            c.forEach { out += it }
        }
        for (i in -GRID_LINES..GRID_LINES) {
            val c = when {
                i % 10 != 0 -> if (place.dark) MINOR_DARK else MINOR_LIGHT
                else -> if (place.dark) MAJOR_DARK else MAJOR_LIGHT
            }
            val at = i * step
            line(Vec3(at, -half, 0.0), Vec3(at, half, 0.0), if (Math.rint((at + place.x) / step) == 0.0) GREEN else c)
            line(Vec3(-half, at, 0.0), Vec3(half, at, 0.0), if (Math.rint((at + place.y) / step) == 0.0) RED else c)
        }
        line(Vec3(-place.x, -place.y, -half), Vec3(-place.x, -place.y, half), BLUE)
        return buffer(out.toFloatArray(), 9, intArrayOf(0, 3, 6), perInstance = true)
    }

    /** Three attributes of three floats each, at [offsets] within every group of [stride] floats. */
    private fun buffer(data: FloatArray, stride: Int, offsets: IntArray, perInstance: Boolean): Buffer? {
        if (data.isEmpty()) return null
        val ids = IntArray(2)
        GLES30.glGenVertexArrays(1, ids, 0)
        GLES30.glGenBuffers(1, ids, 1)
        GLES30.glBindVertexArray(ids[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[1])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, FloatBuffer.wrap(data), GLES30.GL_STATIC_DRAW)
        for ((i, offset) in offsets.withIndex()) {
            GLES30.glEnableVertexAttribArray(i)
            GLES30.glVertexAttribPointer(i, 3, GLES30.GL_FLOAT, false, stride * 4, offset * 4)
            if (perInstance) GLES30.glVertexAttribDivisor(i, 1)
        }
        GLES30.glBindVertexArray(0)
        return Buffer(ids[0], ids[1], data.size / stride)
    }

    private fun delete(b: Buffer) {
        GLES30.glDeleteVertexArrays(1, intArrayOf(b.array), 0)
        GLES30.glDeleteBuffers(1, intArrayOf(b.data), 0)
    }

    private fun direction(name: String, v: Vec3) =
        GLES30.glUniform3f(at(solidProgram, name), v.x.toFloat(), v.y.toFloat(), v.z.toFloat())

    private fun at(program: Int, name: String) = GLES30.glGetUniformLocation(program, name)

    private fun program(vertex: String, fragment: String): Int {
        val program = GLES30.glCreateProgram()
        for ((type, source) in listOf(GLES30.GL_VERTEX_SHADER to vertex, GLES30.GL_FRAGMENT_SHADER to fragment)) {
            val shader = GLES30.glCreateShader(type)
            GLES30.glShaderSource(shader, source)
            GLES30.glCompileShader(shader)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "shader: ${GLES30.glGetShaderInfoLog(shader)}" }
            GLES30.glAttachShader(program, shader)
            GLES30.glDeleteShader(shader)
        }
        GLES30.glLinkProgram(program)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "shader program: ${GLES30.glGetProgramInfoLog(program)}" }
        return program
    }

    private companion object {
        const val TAG = "pocketmesh"
        const val GRID_LINES = 40
        val DARK = floatArrayOf(0.17f, 0.18f, 0.20f)
        val LIGHT = floatArrayOf(0.90f, 0.91f, 0.93f)
        val MINOR_DARK = floatArrayOf(0.22f, 0.23f, 0.26f)
        val MAJOR_DARK = floatArrayOf(0.31f, 0.33f, 0.36f)
        val MINOR_LIGHT = floatArrayOf(0.83f, 0.84f, 0.86f)
        val MAJOR_LIGHT = floatArrayOf(0.70f, 0.72f, 0.75f)
        val RED = floatArrayOf(0.85f, 0.27f, 0.30f)
        val GREEN = floatArrayOf(0.40f, 0.70f, 0.22f)
        val BLUE = floatArrayOf(0.27f, 0.50f, 0.92f)

        const val SOLID_VERTEX = """#version 300 es
layout(location = 0) in vec3 aPosition;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec3 aColor;
uniform mat4 uClip;
uniform vec3 uRight;
uniform vec3 uUp;
uniform vec3 uViewer;
out vec3 vNormal;
out vec3 vColor;
void main() {
    gl_Position = uClip * vec4(aPosition, 1.0);
    vNormal = vec3(dot(aNormal, uRight), dot(aNormal, uUp), dot(aNormal, uViewer));
    vColor = aColor;
}"""

        // The light is fixed to the viewer. Faces seen from behind are darker, which shows wrong winding.
        const val SOLID_FRAGMENT = """#version 300 es
precision highp float;
in vec3 vNormal;
in vec3 vColor;
out vec4 color;
void main() {
    vec3 n = normalize(vNormal);
    float side = n.z < 0.0 ? 0.6 : 1.0;
    n *= n.z < 0.0 ? -1.0 : 1.0;
    float light = 0.35 + 0.65 * max(0.0, dot(n, normalize(vec3(-0.30, 0.45, 0.80))));
    color = vec4(vColor * light * side, 1.0);
}"""

        const val LINE_VERTEX = """#version 300 es
layout(location = 0) in vec3 aFrom;
layout(location = 1) in vec3 aTo;
layout(location = 2) in vec3 aColor;
uniform mat4 uClip;
uniform vec2 uHalf;
uniform vec2 uView;
uniform float uLift;
out vec3 vColor;
void main() {
    vec4 a = uClip * vec4(aFrom, 1.0);
    vec4 b = uClip * vec4(aTo, 1.0);
    vec2 along = (b.xy - a.xy) * uView;
    float size = length(along);
    along = size > 0.0 ? along / size : vec2(1.0, 0.0);
    float end = float(gl_VertexID & 1);
    float side = float(gl_VertexID >> 1) * 2.0 - 1.0;
    gl_Position = mix(a, b, end);
    gl_Position.xy += (along * (end * 2.0 - 1.0) + vec2(-along.y, along.x) * side) * uHalf;
    gl_Position.z -= uLift;
    vColor = aColor;
}"""

        const val LINE_FRAGMENT = """#version 300 es
precision mediump float;
in vec3 vColor;
out vec4 color;
void main() { color = vec4(vColor, 1.0); }"""
    }
}

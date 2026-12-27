package bar.verdantbloom.mesh

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ViewConfiguration
import bar.verdantbloom.mesh.core.Bounds
import bar.verdantbloom.mesh.core.OrbitCamera
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import kotlin.math.hypot

/** What touches mean. Positions are in pixels. */
interface TouchTarget {
    var camera: OrbitCamera

    fun tap(x: Float, y: Float, width: Int, height: Int)
    fun doubleTap()

    /** One finger starts to drag. False means that no tool wants it, so it turns the view. */
    fun dragStart(): Boolean

    /** The finger is now ([dx], [dy]) away from where the drag started. */
    fun drag(dx: Float, dy: Float, height: Int)
    fun dragEnd(cancelled: Boolean)
    fun twoFingerTap()
    fun threeFingerTap()
}

/**
 * The 3D view. One finger taps, orbits or uses the chosen tool; two fingers pan and zoom. A second finger that
 * comes down during a tool's drag takes the drag back. It draws only when something changed.
 */
@SuppressLint("ViewConstructor")
class MeshView(context: Context, private val target: TouchTarget) : GLSurfaceView(context) {
    private enum class Gesture { NONE, WAITING, ORBIT, TOOL, NAVIGATE }

    private val renderer = MeshRenderer(resources.displayMetrics.density)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val nearby = 24 * resources.displayMetrics.density

    private var gesture = Gesture.NONE
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var lastSpan = 0f
    private var fingers = 0
    private var mostFingers = 0
    private var fingersMoved = false
    private var tapTime = 0L
    private var tapX = 0f
    private var tapY = 0f

    /** Set while the view has no size yet. */
    private var fitWanted: Bounds? = null

    var frame: Frame
        get() = renderer.frame
        set(value) {
            if (value == renderer.frame) return
            renderer.frame = value
            requestRender()
        }

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(::chooseConfig)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
        frame = frame.copy(camera = target.camera)
    }

    fun fit(bounds: Bounds) {
        if (width == 0 || height == 0) {
            fitWanted = bounds
            return
        }
        fitWanted = null
        look(target.camera.fit(bounds, width, height))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fitWanted?.let { post { fit(it) } }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gesture = Gesture.WAITING
                mostFingers = 1
                fingersMoved = false
                startX = event.x
                startY = event.y
                follow(event)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (gesture == Gesture.TOOL) target.dragEnd(cancelled = true)
                // A finger that was already dragging makes this no tap.
                if (gesture != Gesture.WAITING && gesture != Gesture.NAVIGATE) fingersMoved = true
                gesture = Gesture.NAVIGATE
                mostFingers = maxOf(mostFingers, event.pointerCount)
                follow(event)
                startX = lastX
                startY = lastY
            }
            MotionEvent.ACTION_MOVE -> move(event)
            // Lifting a finger only moves the reference point, so the view does not jump.
            MotionEvent.ACTION_POINTER_UP -> follow(event, lifted = event.actionIndex)
            MotionEvent.ACTION_UP -> {
                when (gesture) {
                    Gesture.WAITING -> tap(event)
                    Gesture.TOOL -> target.dragEnd(cancelled = false)
                    Gesture.NAVIGATE -> if (!fingersMoved && event.eventTime - event.downTime < 300) {
                        if (mostFingers == 2) target.twoFingerTap() else if (mostFingers == 3) target.threeFingerTap()
                    }
                    else -> Unit
                }
                gesture = Gesture.NONE
            }
            MotionEvent.ACTION_CANCEL -> {
                if (gesture == Gesture.TOOL) target.dragEnd(cancelled = true)
                gesture = Gesture.NONE
            }
        }
        return true
    }

    private fun tap(event: MotionEvent) {
        val again = event.eventTime - tapTime < ViewConfiguration.getDoubleTapTimeout() && hypot(event.x - tapX, event.y - tapY) < nearby
        tapTime = if (again) 0 else event.eventTime
        tapX = event.x
        tapY = event.y
        if (again) target.doubleTap() else target.tap(startX, startY, width, height)
    }

    private fun move(event: MotionEvent) {
        val oldX = lastX
        val oldY = lastY
        val oldSpan = lastSpan
        val oldFingers = fingers
        if (gesture == Gesture.WAITING) {
            if (hypot(event.x - startX, event.y - startY) <= slop) return
            gesture = if (target.dragStart()) Gesture.TOOL else Gesture.ORBIT
            startX = event.x
            startY = event.y
            follow(event)
            return
        }
        follow(event)
        val dx = (lastX - oldX).toDouble()
        val dy = (lastY - oldY).toDouble()
        val camera = target.camera
        when (gesture) {
            Gesture.TOOL -> target.drag(event.x - startX, event.y - startY, height)
            Gesture.ORBIT -> look(camera.orbit(dx, dy, height))
            // The last finger of two does nothing, so that it cannot start a tool or turn the view by accident.
            Gesture.NAVIGATE -> if (fingers >= 2 && fingers == oldFingers) {
                val factor = if (oldSpan > 10 && lastSpan > 10) (lastSpan / oldSpan).toDouble() else 1.0
                if (hypot(lastX - startX, lastY - startY) > slop || kotlin.math.abs(factor - 1) > 0.02) fingersMoved = true
                look(camera.pan(dx, dy, height).zoom(factor, lastX.toDouble(), lastY.toDouble(), width, height))
            }
            else -> Unit
        }
    }

    /** Remembers the middle of the first two fingers and how far apart they are. */
    private fun follow(event: MotionEvent, lifted: Int = -1) {
        val down = (0 until event.pointerCount).filter { it != lifted }
        fingers = down.size
        val used = down.take(2)
        lastX = used.map(event::getX).average().toFloat()
        lastY = used.map(event::getY).average().toFloat()
        lastSpan = if (used.size < 2) 0f else hypot(event.getX(used[0]) - event.getX(used[1]), event.getY(used[0]) - event.getY(used[1]))
    }

    private fun look(camera: OrbitCamera) {
        target.camera = camera
        frame = frame.copy(camera = camera)
    }

    /** Smooth edges where the device offers them. */
    private fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        for (samples in intArrayOf(4, 0)) {
            val wanted = intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, 0x40, EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 24, EGL10.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0, EGL10.EGL_SAMPLES, samples, EGL10.EGL_NONE,
            )
            val found = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            if (egl.eglChooseConfig(display, wanted, found, 1, count) && count[0] > 0) return found[0]!!
        }
        error("this device has no OpenGL ES 3 screen format")
    }
}
